package dev.ide.lang.kotlin.analysis

import dev.ide.analysis.ActionProvider
import dev.ide.analysis.CodeActionKind
import dev.ide.analysis.EditorActionContext
import dev.ide.analysis.FixContext
import dev.ide.analysis.QuickFix
import dev.ide.analysis.WorkspaceEdit
import dev.ide.kotlin.syntax.psi.KtBlockExpression
import dev.ide.kotlin.syntax.psi.KtCallExpression
import dev.ide.kotlin.syntax.psi.KtDoWhileExpression
import dev.ide.kotlin.syntax.psi.KtElement
import dev.ide.kotlin.syntax.psi.KtExpression
import dev.ide.kotlin.syntax.psi.KtFile
import dev.ide.kotlin.syntax.psi.KtForExpression
import dev.ide.kotlin.syntax.psi.KtIfExpression
import dev.ide.kotlin.syntax.psi.KtLambdaExpression
import dev.ide.kotlin.syntax.psi.KtNameReferenceExpression
import dev.ide.kotlin.syntax.psi.KtNamedFunction
import dev.ide.kotlin.syntax.psi.KtParameter
import dev.ide.kotlin.syntax.psi.KtProperty
import dev.ide.kotlin.syntax.psi.KtReturnExpression
import dev.ide.kotlin.syntax.psi.KtTryExpression
import dev.ide.kotlin.syntax.psi.KtWhileExpression
import dev.ide.lang.incremental.DocumentEdit
import dev.ide.lang.kotlin.KotlinLanguageBackend
import dev.ide.lang.kotlin.parse.KotlinDomNode

/**
 * The Kotlin refactorings that rewrite more than the caret's own statement: Inline (variable and
 * function), Change signature, and Unwrap/Remove. Registered beside the intentions in
 * [KotlinEditorActions]; like them they decide applicability on structure alone and speak the
 * neutral [QuickFix] currency.
 *
 * Scope, honestly: call sites are the ones in the same file (found by walking its PSI for calls
 * of the same name), so removing/moving a parameter and deleting an inlined declaration are only
 * offered for a `private` or local function, where no other file can call it. Adding a parameter
 * always carries a default, so existing call sites keep compiling untouched. Titles carry no
 * symbol name so the UI's backend-text table can translate them whole.
 */
private val KOTLIN = KotlinLanguageBackend.LANGUAGE_ID

private fun EditorActionContext.psi(): KtElement? = (node as? KotlinDomNode)?.psi

private fun KtElement.ancestors(): List<KtElement> {
    val out = ArrayList<KtElement>()
    var n: KtElement? = parent
    while (n != null) {
        out += n
        n = n.parent
    }
    return out
}

private inline fun <reified T : KtElement> EditorActionContext.nearest(): T? {
    val start = psi() ?: return null
    if (start is T) return start
    return start.ancestors().filterIsInstance<T>().firstOrNull()
}

private fun KtElement.walk(out: MutableList<KtElement> = ArrayList()): List<KtElement> {
    out += this
    children.forEach { it.walk(out) }
    return out
}

private fun EditorActionContext.filePsi(): KtFile? = nearest<KtFile>()

private fun lineIndent(text: CharSequence, offset: Int): String {
    var start = offset.coerceIn(0, text.length)
    while (start > 0 && text[start - 1] != '\n') start--
    var i = start
    while (i < text.length && (text[i] == ' ' || text[i] == '\t')) i++
    return text.subSequence(start, i).toString()
}

/** The whole line(s) [start, end) sits on, when nothing else shares them: deleting a declaration
 *  should not leave a blank line or eat a neighbour. Falls back to the span itself. */
private fun wholeLineSpan(text: CharSequence, start: Int, end: Int): Pair<Int, Int> {
    var s = start
    while (s > 0 && text[s - 1] != '\n') {
        if (text[s - 1] != ' ' && text[s - 1] != '\t') return start to end
        s--
    }
    var e = end
    while (e < text.length && text[e] != '\n') {
        if (text[e] != ' ' && text[e] != '\t' && text[e] != '\r') return start to end
        e++
    }
    if (e < text.length) e++ // the newline
    return s to e
}

private fun fix(title: String, edits: List<DocumentEdit>): QuickFix = object : QuickFix {
    override val title = title
    override val kind = CodeActionKind.REFACTOR
    override suspend fun computeEdits(ctx: FixContext): WorkspaceEdit =
        WorkspaceEdit(mapOf(ctx.target.file to edits))
}

/** Call sites of [name] in this file: calls whose callee is that bare name, outside [decl]. */
private fun callSites(file: KtFile, name: String, decl: KtElement): List<KtCallExpression> =
    file.walk().filterIsInstance<KtCallExpression>().filter { call ->
        (call.calleeExpression as? KtNameReferenceExpression)?.getReferencedName() == name &&
            !(call.textRange.startOffset >= decl.textRange.startOffset &&
                call.textRange.endOffset <= decl.textRange.endOffset)
    }

private fun KtNamedFunction.isFileLocal(): Boolean =
    parent is KtBlockExpression || modifierList?.text?.contains("private") == true

// ---------------------------------------------------------------------------------------------------
// Inline
// ---------------------------------------------------------------------------------------------------

/**
 * Inline a local variable (its initializer takes the place of each use, the declaration goes) or a
 * function whose body is one expression / one `return` (each same-file call becomes the body with
 * the arguments substituted). A variable with several uses is only inlined when the initializer
 * cannot have a side effect worth repeating (a literal or a name); a reassigned variable, a
 * recursive function, and a call that passes a trailing lambda are left alone.
 */
class KotlinInlineActionProvider : ActionProvider {
    override val languages = setOf(KOTLIN)

    override fun actions(ctx: EditorActionContext): List<QuickFix> =
        listOfNotNull(inlineVariable(ctx), inlineFunction(ctx))

    private fun inlineVariable(ctx: EditorActionContext): QuickFix? {
        val prop = ctx.nearest<KtProperty>() ?: return null
        val nameRange = prop.nameIdentifier?.textRange ?: return null
        if (ctx.range.start < nameRange.startOffset || ctx.range.start > nameRange.endOffset) return null
        val block = prop.parent as? KtBlockExpression ?: return null
        val name = prop.name ?: return null
        val initializer = prop.initializer ?: return null
        if (prop.delegate != null || prop.accessors.isNotEmpty()) return null
        val text = ctx.target.parsed.text()
        val inBlock = block.walk()
        // A nested declaration of the same name would shadow some uses; do not guess which.
        if (inBlock.any {
                (it is KtProperty && it !== prop && it.name == name) ||
                    (it is KtParameter && it.name == name)
            }
        ) return null
        val uses = inBlock.filterIsInstance<KtNameReferenceExpression>().filter {
            it.getReferencedName() == name &&
                it.textRange.startOffset >= prop.textRange.endOffset
        }
        if (uses.isEmpty()) return null
        // Reassigned anywhere after the declaration: inlining would freeze the first value.
        val after = text.subSequence(prop.textRange.endOffset, block.textRange.endOffset).toString()
        if (Regex("""\b${Regex.escape(name)}\s*(\+\+|--|\+=|-=|\*=|/=|=(?!=))""").containsMatchIn(after)) return null
        val initText = text.subSequence(initializer.textRange.startOffset, initializer.textRange.endOffset).toString()
        val pure = initializer is dev.ide.kotlin.syntax.psi.KtConstantExpression ||
            initializer is KtNameReferenceExpression ||
            initializer is dev.ide.kotlin.syntax.psi.KtStringTemplateExpression
        if (uses.size > 1 && !pure) return null
        val replacement = if (pure || initializer is KtCallExpression ||
            initializer is dev.ide.kotlin.syntax.psi.KtQualifiedExpression
        ) initText else "($initText)"
        val (delStart, delEnd) = wholeLineSpan(text, prop.textRange.startOffset, prop.textRange.endOffset)
        val edits = uses.map {
            DocumentEdit(it.textRange.startOffset, it.textRange.length, replacement)
        } + DocumentEdit(delStart, delEnd - delStart, "")
        return fix("Inline variable", edits)
    }

    private fun inlineFunction(ctx: EditorActionContext): QuickFix? {
        val fn = ctx.nearest<KtNamedFunction>() ?: return null
        val nameRange = fn.nameIdentifier?.textRange ?: return null
        if (ctx.range.start < nameRange.startOffset || ctx.range.start > nameRange.endOffset) return null
        val name = fn.name ?: return null
        val file = ctx.filePsi() ?: return null
        val body = fn.bodyExpression ?: return null
        val bodyExpr: KtExpression = when {
            body is KtBlockExpression -> {
                val only = body.statements.singleOrNull() as? KtReturnExpression ?: return null
                if (only.getLabelName() != null) return null
                only.returnedExpression ?: return null
            }
            else -> body
        }
        if (fn.valueParameters.any { it.isVarArg }) return null
        val text = ctx.target.parsed.text()
        val bodyText = text.subSequence(bodyExpr.textRange.startOffset, bodyExpr.textRange.endOffset).toString()
        if (Regex("""\b${Regex.escape(name)}\s*\(""").containsMatchIn(bodyText)) return null // recursive
        val calls = callSites(file, name, fn)
        if (calls.isEmpty()) return null
        val params = fn.valueParameters
        val edits = ArrayList<DocumentEdit>()
        for (call in calls) {
            if (call.lambdaArguments.isNotEmpty()) return null
            val args = call.valueArguments
            val byParam = HashMap<String, String>()
            var positional = 0
            for (arg in args) {
                val argExpr = arg.getArgumentExpression() ?: return null
                val argText = text.subSequence(argExpr.textRange.startOffset, argExpr.textRange.endOffset).toString()
                val named = arg.getArgumentName()?.asName?.identifier
                val param = if (named != null) {
                    params.firstOrNull { it.name == named } ?: return null
                } else {
                    params.getOrNull(positional++) ?: return null
                }
                if (byParam.put(param.name ?: return null, argText) != null) return null
            }
            for (param in params) {
                if (param.name !in byParam) {
                    val default = param.defaultValue ?: return null
                    byParam[param.name!!] =
                        text.subSequence(default.textRange.startOffset, default.textRange.endOffset).toString()
                }
            }
            // Substitute by PSI range, innermost name references only, so a parameter name inside a
            // string or a member name is never rewritten.
            var rendered = bodyText
            val refs = bodyExpr.walk().filterIsInstance<KtNameReferenceExpression>()
                .filter { it.getReferencedName() in byParam }
                .sortedByDescending { it.textRange.startOffset }
            for (ref in refs) {
                val s = ref.textRange.startOffset - bodyExpr.textRange.startOffset
                val e = ref.textRange.endOffset - bodyExpr.textRange.startOffset
                rendered = rendered.substring(0, s) + "(" + byParam[ref.getReferencedName()] + ")" +
                    rendered.substring(e)
            }
            val wrapped = if (bodyExpr is KtCallExpression || bodyExpr is KtNameReferenceExpression ||
                bodyExpr is dev.ide.kotlin.syntax.psi.KtConstantExpression
            ) rendered else "($rendered)"
            edits += DocumentEdit(call.textRange.startOffset, call.textRange.length, wrapped)
        }
        // The declaration goes only when nothing outside this file can call it.
        if (fn.isFileLocal()) {
            val (s, e) = wholeLineSpan(text, fn.textRange.startOffset, fn.textRange.endOffset)
            edits += DocumentEdit(s, e - s, "")
        }
        return fix("Inline function", edits)
    }
}

// ---------------------------------------------------------------------------------------------------
// Change signature
// ---------------------------------------------------------------------------------------------------

/**
 * Change a function's signature from its declaration: add a parameter (with a default, so call
 * sites are untouched and the user renames/retypes it in place), remove the parameter under the
 * caret when the body never uses it, or move it left/right. Remove/move rewrite the same-file
 * call sites' arguments to match and are only offered for a `private` or local function.
 */
class KotlinChangeSignatureActionProvider : ActionProvider {
    override val languages = setOf(KOTLIN)

    override fun actions(ctx: EditorActionContext): List<QuickFix> {
        val fn = ctx.nearest<KtNamedFunction>() ?: return emptyList()
        val nameRange = fn.nameIdentifier?.textRange ?: return emptyList()
        val paramList = fn.valueParameterList ?: return emptyList()
        val inSignature = ctx.range.start in nameRange.startOffset..paramList.textRange.endOffset
        if (!inSignature) return emptyList()
        val text = ctx.target.parsed.text()
        val out = ArrayList<QuickFix>()

        // Add a parameter with a default: every existing call keeps compiling.
        val params = fn.valueParameters
        val fresh = generateSequence(1) { it + 1 }.map { if (it == 1) "newParam" else "newParam$it" }
            .first { candidate -> params.none { it.name == candidate } }
        val insertAt = paramList.textRange.endOffset - 1 // before the ')'
        val addition = if (params.isEmpty()) "$fresh: Any? = null" else ", $fresh: Any? = null"
        out += fix(
            "Change signature: add parameter with default",
            listOf(DocumentEdit(insertAt, 0, addition)),
        )

        val param = ctx.nearest<KtParameter>()?.takeIf { it in params } ?: return out
        if (!fn.isFileLocal() || param.isVarArg) return out
        val file = ctx.filePsi() ?: return out
        val name = fn.name ?: return out
        val index = params.indexOf(param)
        val calls = callSites(file, name, fn)

        // Remove: only a parameter the body never reads.
        val body = fn.bodyExpression
        val usedInBody = body?.walk()?.filterIsInstance<KtNameReferenceExpression>()
            ?.any { it.getReferencedName() == param.name } == true
        if (!usedInBody) {
            val edits = ArrayList<DocumentEdit>()
            edits += removeFromList(text, params.map { it.textRange.startOffset to it.textRange.endOffset }, index)
            var ok = true
            for (call in calls) {
                val arg = argumentFor(call, params, index)
                if (arg == null) {
                    if (call.valueArguments.size > index || call.valueArguments.any {
                            it.getArgumentName()?.asName?.identifier == param.name
                        }
                    ) ok = false
                    continue
                }
                val spans = call.valueArguments.map {
                    it.textRange.startOffset to it.textRange.endOffset
                }
                edits += removeFromList(text, spans, call.valueArguments.indexOf(arg))
            }
            if (ok) out += fix("Change signature: remove parameter", edits)
        }

        // Move left / right, swapping the arguments at every call site to match.
        for ((title, other) in listOf(
            "Change signature: move parameter left" to index - 1,
            "Change signature: move parameter right" to index + 1,
        )) {
            if (other !in params.indices) continue
            if (params[other].isVarArg) continue
            val edits = ArrayList<DocumentEdit>()
            edits += swapInList(text, params.map { it.textRange.startOffset to it.textRange.endOffset }, index, other)
            var ok = true
            for (call in calls) {
                // A named or omitted argument has no position to swap.
                if (call.valueArguments.any { it.getArgumentName() != null } ||
                    call.valueArguments.size <= maxOf(index, other)
                ) {
                    ok = false
                    break
                }
                val spans = call.valueArguments.map { it.textRange.startOffset to it.textRange.endOffset }
                edits += swapInList(text, spans, index, other)
            }
            if (ok) out += fix(title, edits)
        }
        return out
    }

    /** The argument bound to parameter [index] at [call] (named or positional), or null. */
    private fun argumentFor(
        call: KtCallExpression,
        params: List<KtParameter>,
        index: Int,
    ): dev.ide.kotlin.syntax.psi.KtValueArgument? {
        var positional = 0
        for (arg in call.valueArguments) {
            val named = arg.getArgumentName()?.asName?.identifier
            val bound = if (named != null) params.indexOfFirst { it.name == named } else positional++
            if (bound == index) return arg
        }
        return null
    }

    /** Delete item [index] of a comma list whose item spans are [spans], comma included. */
    private fun removeFromList(text: CharSequence, spans: List<Pair<Int, Int>>, index: Int): DocumentEdit {
        val (s, e) = spans[index]
        return when {
            spans.size == 1 -> DocumentEdit(s, e - s, "")
            index < spans.lastIndex -> {
                // Up to the next item's start: the item, its comma and the gap after it.
                DocumentEdit(s, spans[index + 1].first - s, "")
            }
            else -> {
                // From the previous item's end: the comma and gap before this item, plus the item.
                DocumentEdit(spans[index - 1].second, e - spans[index - 1].second, "")
            }
        }
    }

    private fun swapInList(
        text: CharSequence,
        spans: List<Pair<Int, Int>>,
        a: Int,
        b: Int,
    ): List<DocumentEdit> {
        val (s1, e1) = spans[a]
        val (s2, e2) = spans[b]
        return listOf(
            DocumentEdit(s1, e1 - s1, text.subSequence(s2, e2).toString()),
            DocumentEdit(s2, e2 - s2, text.subSequence(s1, e1).toString()),
        )
    }
}

// ---------------------------------------------------------------------------------------------------
// Unwrap / Remove
// ---------------------------------------------------------------------------------------------------

/**
 * Unwrap the innermost `if` / loop / `try` / lambda around the caret — the construct goes, its
 * body stays, dedented to where the construct stood — or remove the whole construct. Both are
 * offered, as in IntelliJ's Unwrap/Remove, because which one the user means is theirs to say.
 */
class KotlinUnwrapActionProvider : ActionProvider {
    override val languages = setOf(KOTLIN)

    override fun actions(ctx: EditorActionContext): List<QuickFix> {
        val start = ctx.psi() ?: return emptyList()
        val chain = listOf(start) + start.ancestors()
        val text = ctx.target.parsed.text()
        for (node in chain) {
            when (node) {
                is KtIfExpression -> return unwrapIf(ctx, text, node)
                is KtForExpression -> return unwrapBody(text, node, node.body, "for")
                is KtWhileExpression -> return unwrapBody(text, node, node.body, "while")
                is KtDoWhileExpression -> return unwrapBody(text, node, node.body, "do-while")
                is KtTryExpression -> return unwrapTry(ctx, text, node)
                is KtLambdaExpression -> unwrapLambda(text, node)?.let { return it }
                is KtNamedFunction, is KtFile -> return emptyList()
                else -> {}
            }
        }
        return emptyList()
    }

    private fun unwrapIf(ctx: EditorActionContext, text: CharSequence, node: KtIfExpression): List<QuickFix> {
        // An `else if` chain: unwrapping the inner if is the innermost construct, which is what the
        // chain walk found; the outer if is a separate invocation from outside it.
        val out = ArrayList<QuickFix>()
        node.then?.let { out += unwrapFix(text, node, it, "Unwrap 'if'") }
        node.`else`?.takeIf { it !is KtIfExpression }?.let { out += unwrapFix(text, node, it, "Unwrap 'else'") }
        out += removeFix(text, node, "Remove 'if'")
        return out
    }

    private fun unwrapTry(ctx: EditorActionContext, text: CharSequence, node: KtTryExpression): List<QuickFix> {
        val out = ArrayList<QuickFix>()
        out += unwrapFix(text, node, node.tryBlock, "Unwrap 'try'")
        val caret = ctx.range.start
        node.catchClauses.firstOrNull {
            caret in it.textRange.startOffset..it.textRange.endOffset
        }?.catchBody?.let { out += unwrapFix(text, node, it, "Unwrap 'catch'") }
        node.finallyBlock?.finalExpression?.let { out += unwrapFix(text, node, it, "Unwrap 'finally'") }
        out += removeFix(text, node, "Remove 'try'")
        return out
    }

    private fun unwrapBody(
        text: CharSequence,
        node: KtExpression,
        body: KtExpression?,
        label: String,
    ): List<QuickFix> {
        val out = ArrayList<QuickFix>()
        body?.let { out += unwrapFix(text, node, it, "Unwrap '$label'") }
        out += removeFix(text, node, "Remove '$label'")
        return out
    }

    private fun unwrapLambda(text: CharSequence, node: KtLambdaExpression): List<QuickFix>? {
        // Only a lambda standing as a statement (itself, or the trailing lambda of a statement
        // call): unwrapping one that produces a value would leave the body where a value belongs.
        val statement: KtElement = when (val p = node.parent) {
            is KtBlockExpression -> node
            is KtCallExpression -> if (p.parent is KtBlockExpression) p else return null
            else -> return null
        }
        val body = node.bodyExpression ?: return null
        val params = node.functionLiteral.valueParameters.mapNotNull { it.name }
        val usesParam = body.walk().filterIsInstance<KtNameReferenceExpression>()
            .any { it.getReferencedName() == "it" || it.getReferencedName() in params }
        if (usesParam) return null
        return listOf(
            unwrapFix(text, statement, body, "Unwrap lambda"),
            removeFix(text, statement, "Remove lambda"),
        )
    }

    /** Replace [construct] with [body]'s statements, dedented to the construct's indent. */
    private fun unwrapFix(
        text: CharSequence,
        construct: KtElement,
        body: KtExpression,
        title: String,
    ): QuickFix {
        val indent = lineIndent(text, construct.textRange.startOffset)
        val replacement = if (body is KtBlockExpression) {
            val inner = text.subSequence(body.textRange.startOffset + 1, body.textRange.endOffset - 1).toString()
            dedentBlock(inner, indent)
        } else {
            text.subSequence(body.textRange.startOffset, body.textRange.endOffset).toString()
        }
        return fix(
            title,
            listOf(
                DocumentEdit(
                    construct.textRange.startOffset,
                    construct.textRange.length,
                    replacement,
                ),
            ),
        )
    }

    private fun removeFix(text: CharSequence, construct: KtElement, title: String): QuickFix {
        val (s, e) = wholeLineSpan(text, construct.textRange.startOffset, construct.textRange.endOffset)
        return fix(title, listOf(DocumentEdit(s, e - s, "")))
    }

    /** A block's inner text as statements at [indent]: blank edges trimmed, the first line's own
     *  indent taken off every line, [indent] put back on the lines after the first (the first
     *  lands where the construct stood, already indented). */
    private fun dedentBlock(inner: String, indent: String): String {
        val lines = inner.trim('\n', '\r').lines().dropWhile { it.isBlank() }.dropLastWhile { it.isBlank() }
        if (lines.isEmpty()) return ""
        val bodyIndent = lines.first().takeWhile { it == ' ' || it == '\t' }
        return lines.mapIndexed { i, line ->
            val stripped = if (line.startsWith(bodyIndent)) line.substring(bodyIndent.length) else line.trimStart()
            if (i == 0 || stripped.isBlank()) stripped else indent + stripped
        }.joinToString("\n")
    }
}
