package dev.ide.lang.java.analysis

import com.intellij.psi.PsiBlockStatement
import com.intellij.psi.PsiCodeBlock
import com.intellij.psi.PsiDoWhileStatement
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiExpressionStatement
import com.intellij.psi.PsiForeachStatement
import com.intellij.psi.PsiForStatement
import com.intellij.psi.PsiIfStatement
import com.intellij.psi.PsiLambdaExpression
import com.intellij.psi.PsiMethod
import com.intellij.psi.PsiStatement
import com.intellij.psi.PsiTryStatement
import com.intellij.psi.PsiWhileStatement
import dev.ide.analysis.ActionProvider
import dev.ide.analysis.AnalysisTarget
import dev.ide.analysis.CodeActionKind
import dev.ide.analysis.FixContext
import dev.ide.analysis.QuickFix
import dev.ide.analysis.WorkspaceEdit
import dev.ide.lang.LanguageId
import dev.ide.lang.dom.TextRange
import dev.ide.lang.incremental.DocumentEdit
import dev.ide.lang.java.parse.JavaParsedFile
import dev.ide.psi.IntellijPsiHost

/**
 * Unwrap/Remove for Java, on the IntelliJ-PSI backend (the neutral DOM does not name statement
 * kinds, so this cannot live with the JDT intentions): the innermost `if` / loop / `try` / lambda
 * around the caret loses its wrapper and keeps its body, dedented to where the construct stood —
 * or the whole construct is removed. Both are offered; which one is meant is the user's to say.
 * A lambda is only unwrapped in statement position, and never when its body reads a parameter.
 */
internal class JavaUnwrapActionProvider : ActionProvider {
    override val languages = setOf(LanguageId("java"))

    override fun actions(target: AnalysisTarget, range: TextRange): List<QuickFix> =
        IntellijPsiHost.withParseLock {
            val file = (target.parsed as? JavaParsedFile)?.javaFile ?: return@withParseLock emptyList()
            val text = target.parsed.text()
            val offset = range.start.coerceIn(0, (file.textLength - 1).coerceAtLeast(0))
            var node: PsiElement? = file.findElementAt(offset)
            while (node != null) {
                when (val n = node) {
                    is PsiIfStatement -> return@withParseLock unwrapIf(text, n)
                    is PsiForStatement -> return@withParseLock unwrapBody(text, n, n.body, "for")
                    is PsiForeachStatement -> return@withParseLock unwrapBody(text, n, n.body, "for")
                    is PsiWhileStatement -> return@withParseLock unwrapBody(text, n, n.body, "while")
                    is PsiDoWhileStatement -> return@withParseLock unwrapBody(text, n, n.body, "do-while")
                    is PsiTryStatement -> return@withParseLock unwrapTry(text, n, range.start)
                    is PsiLambdaExpression -> unwrapLambda(text, n)?.let { return@withParseLock it }
                    is PsiMethod -> return@withParseLock emptyList()
                    else -> {}
                }
                node = node.parent
            }
            emptyList()
        }

    private fun unwrapIf(text: CharSequence, node: PsiIfStatement): List<QuickFix> {
        val out = ArrayList<QuickFix>()
        node.thenBranch?.let { out += unwrapFix(text, node, it, "Unwrap 'if'") }
        node.elseBranch?.takeIf { it !is PsiIfStatement }?.let { out += unwrapFix(text, node, it, "Unwrap 'else'") }
        out += removeFix(text, node, "Remove 'if'")
        return out
    }

    private fun unwrapTry(text: CharSequence, node: PsiTryStatement, caret: Int): List<QuickFix> {
        val out = ArrayList<QuickFix>()
        node.tryBlock?.let { out += unwrapFix(text, node, it, "Unwrap 'try'") }
        node.catchSections.firstOrNull { caret in it.textRange.startOffset..it.textRange.endOffset }
            ?.catchBlock?.let { out += unwrapFix(text, node, it, "Unwrap 'catch'") }
        node.finallyBlock?.let { out += unwrapFix(text, node, it, "Unwrap 'finally'") }
        out += removeFix(text, node, "Remove 'try'")
        return out
    }

    private fun unwrapBody(
        text: CharSequence,
        node: PsiStatement,
        body: PsiStatement?,
        label: String,
    ): List<QuickFix> {
        val out = ArrayList<QuickFix>()
        body?.let { out += unwrapFix(text, node, it, "Unwrap '$label'") }
        out += removeFix(text, node, "Remove '$label'")
        return out
    }

    private fun unwrapLambda(text: CharSequence, node: PsiLambdaExpression): List<QuickFix>? {
        val statement: PsiElement = when (val p = node.parent) {
            is PsiExpressionStatement -> p
            // A trailing/argument lambda of a statement call: `list.forEach(x -> { … });`
            is com.intellij.psi.PsiExpressionList -> {
                val call = p.parent as? com.intellij.psi.PsiMethodCallExpression ?: return null
                if (call.parent is PsiExpressionStatement) call.parent else return null
            }
            else -> return null
        }
        val body = node.body as? PsiCodeBlock ?: return null
        val params = node.parameterList.parameters.mapNotNull { it.name }
        val bodyText = text.subSequence(body.textRange.startOffset, body.textRange.endOffset).toString()
        if (params.any { Regex("""\b${Regex.escape(it)}\b""").containsMatchIn(bodyText) }) return null
        return listOf(
            unwrapFix(text, statement, body, "Unwrap lambda"),
            removeFix(text, statement, "Remove lambda"),
        )
    }

    /** Replace [construct] with [body]'s statements, dedented to the construct's indent. [body] is
     *  a block, a block statement, or a single statement. */
    private fun unwrapFix(text: CharSequence, construct: PsiElement, body: PsiElement, title: String): QuickFix {
        val indent = lineIndent(text, construct.textRange.startOffset)
        val block = when (body) {
            is PsiCodeBlock -> body
            is PsiBlockStatement -> body.codeBlock
            else -> null
        }
        val replacement = if (block != null) {
            val inner = text.subSequence(block.textRange.startOffset + 1, block.textRange.endOffset - 1).toString()
            dedentBlock(inner, indent)
        } else {
            text.subSequence(body.textRange.startOffset, body.textRange.endOffset).toString()
        }
        return fix(
            title,
            listOf(DocumentEdit(construct.textRange.startOffset, construct.textRange.length, replacement)),
        )
    }

    private fun removeFix(text: CharSequence, construct: PsiElement, title: String): QuickFix {
        val (s, e) = wholeLineSpan(text, construct.textRange.startOffset, construct.textRange.endOffset)
        return fix(title, listOf(DocumentEdit(s, e - s, "")))
    }

    private fun fix(title: String, edits: List<DocumentEdit>): QuickFix = object : QuickFix {
        override val title = title
        override val kind = CodeActionKind.REFACTOR
        override suspend fun computeEdits(ctx: FixContext): WorkspaceEdit =
            WorkspaceEdit(mapOf(ctx.target.file to edits))
    }

    private fun lineIndent(text: CharSequence, offset: Int): String {
        var start = offset.coerceIn(0, text.length)
        while (start > 0 && text[start - 1] != '\n') start--
        var i = start
        while (i < text.length && (text[i] == ' ' || text[i] == '\t')) i++
        return text.subSequence(start, i).toString()
    }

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
        if (e < text.length) e++
        return s to e
    }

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
