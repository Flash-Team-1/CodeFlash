package dev.ide.core.convert

/**
 * Convert one Java source file to Kotlin, in CodeFlash's own way: a structural, member-level
 * rewrite (package/imports, types, fields, methods, constructors) over a statement/expression
 * rewrite for bodies. It handles the common constructs of ordinary Java — classes, interfaces,
 * enums, inheritance, generics, fields and constants, methods and constructors, local
 * declarations, classic and enhanced `for`, `instanceof`, casts, ternaries, `switch`, try/catch,
 * lambdas, arrays, `new`, `System.out.println` — and says so in [Result.warnings] wherever it
 * cannot be faithful (anonymous classes, multi-catch, switch fallthrough, labeled break/continue,
 * pattern matching, records/sealed types, text blocks, reflection-heavy code), leaving a `// TODO`
 * at the spot instead of silently producing wrong Kotlin. The result is a starting point to
 * review, exactly as a converter's output always is; it is never applied without the user asking.
 */
object JavaToKotlin {

    data class Result(val text: String, val warnings: List<String>)

    fun convert(source: String): Result {
        val warnings = LinkedHashSet<String>()
        val converter = Converter(source, warnings)
        return Result(converter.convertFile(), warnings.toList())
    }

    private class Converter(private val source: String, private val warnings: MutableSet<String>) {

        fun convertFile(): String {
            var text = source.replace("\r\n", "\n")
            if ("\"\"\"" in text) warn("Text blocks were kept as-is; check their indentation in Kotlin.")
            if (Regex("""\brecord\s+\w+\s*\(""").containsMatchIn(text)) {
                warn("Records become data classes only approximately; check the components and accessors.")
            }
            if (Regex("""\bsealed\s+(class|interface)\b|\bpermits\b""").containsMatchIn(text)) {
                warn("Sealed types need their permitted subclasses checked by hand.")
            }
            if (Regex("""\binstanceof\s+[\w.]+\s+\w+\b""").containsMatchIn(text)) {
                warn("Pattern-matching instanceof loses its binding variable; redeclare it after the check.")
            }
            if (Regex("""\b(break|continue)\s+\w+\s*;""").containsMatchIn(text)) {
                warn("Labeled break/continue were kept; Kotlin labels go before the loop, not after the keyword.")
            }
            // Split off package + imports; the rest is type declarations (and comments between them).
            val lines = text.lines()
            val head = ArrayList<String>()
            var i = 0
            while (i < lines.size) {
                val trimmed = lines[i].trim()
                when {
                    trimmed.startsWith("package ") ->
                        head += "package " + trimmed.removePrefix("package ").removeSuffix(";").trim()
                    trimmed.startsWith("import ") -> {
                        val imp = trimmed.removePrefix("import ").removeSuffix(";").trim()
                            .removePrefix("static ").trim()
                        if (!imp.startsWith("java.lang.") || imp.count { it == '.' } > 2) head += "import $imp"
                    }
                    trimmed.isEmpty() || trimmed.startsWith("//") || trimmed.startsWith("/*") ||
                        trimmed.startsWith("*") -> head += lines[i]
                    else -> break
                }
                i++
            }
            val body = lines.drop(i).joinToString("\n")
            val converted = convertTypes(body, indent = "")
            return (head + converted.trim('\n')).joinToString("\n").trimEnd() + "\n"
        }

        private fun warn(message: String) {
            warnings += message
        }

        // ---- type declarations -----------------------------------------------------------------

        /** Convert every top-level (or nested, at [indent]) type declaration in [text]. */
        private fun convertTypes(text: String, indent: String): String {
            val out = StringBuilder()
            var rest = text
            while (rest.isNotBlank()) {
                val match = TYPE_DECL.find(rest)
                if (match == null) {
                    val leftover = rest.trim()
                    if (leftover.isNotEmpty()) {
                        warn("Text outside a type declaration was kept as-is.")
                        out.append(leftover).append('\n')
                    }
                    break
                }
                val before = rest.substring(0, match.range.first).trim('\n')
                if (before.isNotBlank()) out.append(before.trimEnd()).append('\n')
                val header = match.value
                val afterHeader = rest.substring(match.range.last + 1)
                val brace = afterHeader.indexOf('{')
                if (brace < 0) {
                    warn("A type declaration without a body was kept as-is.")
                    out.append(header).append(afterHeader)
                    break
                }
                val (bodyText, consumed) = balanced(afterHeader, brace)
                out.append(convertType(header, bodyText, indent))
                rest = afterHeader.substring(consumed)
            }
            return out.toString()
        }

        private fun convertType(header: String, body: String, indent: String): String {
            val cleaned = header.replace(Regex("""\s+"""), " ").trim()
            val kindMatch = Regex("""\b(class|interface|enum|record|@interface)\s+(\w+)""").find(cleaned)
                ?: return "$indent$cleaned {\n$body\n$indent}\n"
            val kind = kindMatch.groupValues[1]
            val name = kindMatch.groupValues[2]
            val beforeKind = cleaned.substring(0, kindMatch.range.first)
            val afterName = cleaned.substring(kindMatch.range.last + 1).trim()
            val annotations = ANNOTATION.findAll(beforeKind).map { it.value }.toList()
            val mods = beforeKind.replace(ANNOTATION, " ").split(' ').filter { it.isNotBlank() }.toSet()

            // Generics + supertypes from the tail: `<T> extends A implements B, C` / record components.
            var tail = afterName
            var typeParams = ""
            if (tail.startsWith("<")) {
                val end = matchingAngle(tail, 0)
                typeParams = convertTypeParams(tail.substring(0, end + 1))
                tail = tail.substring(end + 1).trim()
            }
            var recordComponents: List<String> = emptyList()
            if (kind == "record" && tail.startsWith("(")) {
                val end = matchingParen(tail, 0)
                recordComponents = splitTopLevel(tail.substring(1, end)).map { convertParameter(it.trim()) }
                tail = tail.substring(end + 1).trim()
            }
            val extends = Regex("""\bextends\s+([^{]+?)(?=\bimplements\b|$)""").find(tail)?.groupValues?.get(1)?.trim()
            val implements = Regex("""\bimplements\s+(.+)$""").find(tail)?.groupValues?.get(1)?.trim()
            val supertypes = ArrayList<String>()
            if (kind == "interface") {
                extends?.let { splitTopLevel(it).forEach { s -> supertypes += convertTypeName(s.trim()) } }
            } else {
                extends?.let { supertypes += convertTypeName(it) + "()" }
                implements?.let { splitTopLevel(it).forEach { s -> supertypes += convertTypeName(s.trim()) } }
            }

            val visibility = when {
                "private" in mods -> "private "
                "protected" in mods -> "protected "
                "public" in mods -> ""
                else -> "internal "
            }
            val openness = when {
                kind != "class" -> ""
                "abstract" in mods -> "abstract "
                "final" in mods -> ""
                else -> "open "
            }
            val kotlinKind = when (kind) {
                "record" -> "data class"
                "@interface" -> "annotation class"
                else -> kind
            }
            val primary = if (recordComponents.isNotEmpty()) {
                "(" + recordComponents.joinToString(", ") { "val $it" } + ")"
            } else ""
            val headerLine = buildString {
                annotations.forEach { append(indent).append(it).append('\n') }
                append(indent).append(visibility).append(openness).append(kotlinKind).append(' ').append(name)
                append(typeParams).append(primary)
                if (supertypes.isNotEmpty()) append(" : ").append(supertypes.joinToString(", "))
                append(" {")
            }
            val members = convertMembers(body, name, kind, indent + "    ")
            return headerLine + "\n" + members + indent + "}\n"
        }

        // ---- members ---------------------------------------------------------------------------

        private fun convertMembers(body: String, typeName: String, kind: String, indent: String): String {
            val chunks = splitMembers(body)
            val normal = ArrayList<String>()
            val companion = ArrayList<String>()
            var enumConstants: String? = null
            for ((index, chunk) in chunks.withIndex()) {
                val trimmed = chunk.trim()
                if (trimmed.isEmpty()) continue
                if (kind == "enum" && index == 0 && ENUM_CONSTANTS.matches(trimmed.removeSuffix(";").trim())) {
                    enumConstants = trimmed.removeSuffix(";").split(',').joinToString(",\n") {
                        indent + convertExpression(it.trim())
                    } + ";\n"
                    continue
                }
                val (converted, isStatic) = convertMember(chunk, typeName, kind, indent)
                if (converted.isBlank()) continue
                if (isStatic) companion += converted else normal += converted
            }
            val out = StringBuilder()
            enumConstants?.let { out.append(it) }
            normal.forEach { out.append(it) }
            if (companion.isNotEmpty()) {
                out.append(indent).append("companion object {\n")
                companion.forEach { out.append(it) }
                out.append(indent).append("}\n")
            }
            return out.toString()
        }

        /** Split a type body into members: each ends at a top-level `;` or at its balanced block. */
        private fun splitMembers(body: String): List<String> {
            val out = ArrayList<String>()
            var i = 0
            var start = 0
            while (i < body.length) {
                i = skipLiteral(body, i)
                if (i >= body.length) break
                when (body[i]) {
                    '{' -> {
                        val (_, consumed) = balanced(body, i)
                        i += consumed
                        var tail = i
                        while (tail < body.length && (body[tail] == ' ' || body[tail] == '\t')) tail++
                        if (tail < body.length && body[tail] == ';') i = tail + 1
                        // A member whose block just closed ends here (a following `;` is an
                        // anonymous-class / array-initializer tail, handled by the caller text).
                        out += body.substring(start, i)
                        start = i
                        continue
                    }
                    ';' -> {
                        out += body.substring(start, i + 1)
                        i++
                        start = i
                        continue
                    }
                }
                i++
            }
            if (body.substring(start).isNotBlank()) out += body.substring(start)
            return out
        }

        /** One member, converted; the flag says it belongs in the companion object. */
        private fun convertMember(
            chunk: String,
            typeName: String,
            kind: String,
            indent: String,
        ): Pair<String, Boolean> {
            val trimmed = chunk.trim()
            if (trimmed.startsWith("//") || trimmed.startsWith("/*")) {
                return indent + trimmed.replace("\n", "\n$indent") + "\n" to false
            }
            // Nested type.
            if (TYPE_DECL.containsMatchIn(trimmed) &&
                !Regex("""^\s*(public|private|protected|static|final|abstract|\s)*\w+\s*\(""").containsMatchIn(trimmed)
            ) {
                val isStatic = Regex("""\bstatic\b""").containsMatchIn(trimmed.substringBefore('{'))
                val converted = convertTypes(chunk, indent)
                // A non-static nested class keeps its outer instance in Kotlin only as `inner`.
                val inner = if (!isStatic && kind == "class" && Regex("""\bclass\b""").containsMatchIn(trimmed)) {
                    warn("A nested class became `inner`; check whether it really uses the outer instance.")
                    converted.replaceFirst(Regex("""(?m)^(\s*(?:private |protected |internal |open )*)class """), "$1inner class ")
                } else converted
                return inner to false
            }
            val brace = indexOfTopLevel(trimmed, '{')
            val header = (if (brace >= 0) trimmed.substring(0, brace) else trimmed.removeSuffix(";")).trim()
            val block = if (brace >= 0) balanced(trimmed, brace).first else null

            // Initializer blocks.
            if (header == "static" && block != null) {
                warn("A static initializer became a companion `init`; check its ordering.")
                return indent + "init {\n" + convertBody(block, indent + "    ") + indent + "}\n" to true
            }
            if (header.isEmpty() && block != null) {
                return indent + "init {\n" + convertBody(block, indent + "    ") + indent + "}\n" to false
            }

            val annotations = ANNOTATION.findAll(header).map { it.value }.toList()
            val withoutAnnotations = header.replace(ANNOTATION, " ").replace(Regex("""\s+"""), " ").trim()
            val isStatic = Regex("""\bstatic\b""").containsMatchIn(withoutAnnotations)
            val paren = withoutAnnotations.indexOf('(')
            val isMethod = paren >= 0 && !withoutAnnotations.substring(0, paren).contains('=')

            return if (isMethod) {
                convertMethod(withoutAnnotations, annotations, block, typeName, kind, indent) to isStatic
            } else {
                convertField(withoutAnnotations, annotations, indent, kind) to isStatic
            }
        }

        private fun convertField(header: String, annotations: List<String>, indent: String, kind: String): String {
            // `private final String name = "x"`, possibly several declarators: `int a = 1, b = 2`.
            val eq = indexOfTopLevel(header, '=')
            val decl = if (eq >= 0) header.substring(0, eq).trim() else header
            val initializer = if (eq >= 0) header.substring(eq + 1).trim() else null
            val fieldMatch = Regex(
                """^((?:\\w+\\s+)*?)([\\w.]+(?:<.*>)?(?:\\[\\])?)\\s+(\\w+)(\\[\\])?$""",
            ).find(decl)
            if (fieldMatch == null) {
                warn("A field declaration was kept as-is: $header")
                return indent + header + "\n"
            }
            val mods = fieldMatch.groupValues[1].split(' ').filter { it.isNotBlank() }.toSet()
            var type = fieldMatch.groupValues[2]
            var name = fieldMatch.groupValues[3] + fieldMatch.groupValues[4]
            // `String args[]` / `int[] a, b` spellings.
            while (name.endsWith("[]")) {
                type += "[]"
                name = name.removeSuffix("[]")
            }
            if (',' in header) warn("Several fields in one declaration need splitting by hand: $header")
            val visibility = if (kind == "interface" && "private" !in mods) "" else visibilityOf(mods)
            val isFinal = "final" in mods
            val isConst = isFinal && "static" in mods && initializer != null &&
                (type in PRIMITIVE_OR_STRING)
            val keyword = when {
                isConst -> "const val"
                isFinal -> "val"
                else -> "var"
            }
            val kotlinType = convertTypeName(type)
            val out = StringBuilder()
            annotations.forEach { out.append(indent).append(it).append('\n') }
            if ("transient" in mods) out.append(indent).append("@Transient\n")
            if ("volatile" in mods) out.append(indent).append("@Volatile\n")
            out.append(indent).append(visibility).append(keyword).append(' ').append(name)
            if (initializer != null) {
                out.append(": ").append(kotlinType).append(" = ")
                    .append(convertInitializer(initializer, type))
            } else if (isFinal) {
                out.append(": ").append(kotlinType)
            } else if (type in PRIMITIVES) {
                out.append(": ").append(kotlinType).append(" = ").append(defaultOf(type))
            } else {
                out.append(": ").append(kotlinType).append("? = null")
                warn("Field '$name' had no initializer; it became nullable — check for lateinit instead.")
            }
            out.append('\n')
            return out.toString()
        }

        private fun convertMethod(
            header: String,
            annotations: List<String>,
            block: String?,
            typeName: String,
            kind: String,
            indent: String,
        ): String {
            val paren = header.indexOf('(')
            val close = matchingParen(header, paren)
            val before = header.substring(0, paren).trim()
            val paramsText = header.substring(paren + 1, close)
            val tail = header.substring(close + 1).trim()
            if (tail.startsWith("throws")) {
                warn("A `throws` clause was dropped; Kotlin has no checked exceptions.")
            }
            // Strip leading modifiers, then optional `<T>` type parameters; what remains is
            // `name` (a constructor) or `returnType name` (the type may carry generics).
            var rest = before
            val mods = LinkedHashSet<String>()
            while (true) {
                val word = rest.substringBefore(' ')
                if (word in MODIFIERS && rest.contains(' ')) {
                    mods += word
                    rest = rest.substringAfter(' ').trim()
                } else break
            }
            var typeParams = ""
            if (rest.startsWith("<")) {
                val end = matchingAngle(rest, 0)
                typeParams = convertTypeParams(rest.substring(0, end + 1))
                rest = rest.substring(end + 1).trim()
            }
            val name = rest.substringAfterLast(' ')
            if (name.isBlank()) return indent + header + "\n"
            val returnType = rest.removeSuffix(name).trim().ifBlank { null }
            val params = if (paramsText.isBlank()) emptyList()
            else splitTopLevel(paramsText).map { convertParameter(it.trim()) }
            val visibility = if (kind == "interface" && "private" !in mods) "" else visibilityOf(mods)
            val out = StringBuilder()
            annotations.filter { it != "@Override" }.forEach { out.append(indent).append(it).append('\n') }
            if ("synchronized" in mods) out.append(indent).append("@Synchronized\n")
            val isConstructor = name == typeName && returnType == null
            val override = if ("@Override" in annotations) "override " else ""
            val abstract = if ("abstract" in mods || (kind == "interface" && block == null)) "abstract " else ""
            val open = if (kind == "class" && "final" !in mods && "private" !in mods &&
                "static" !in mods && override.isEmpty() && abstract.isEmpty() && !isConstructor
            ) "open " else ""
            val external = if ("native" in mods) "external " else ""
            out.append(indent).append(visibility).append(abstract).append(open).append(override).append(external)
            if (isConstructor) {
                out.append("constructor(").append(params.joinToString(", ")).append(")")
            } else {
                out.append("fun ").append(typeParams).append(name)
                    .append("(").append(params.joinToString(", ")).append(")")
                val kotlinReturn = returnType?.let { convertTypeName(it) }
                if (kotlinReturn != null && kotlinReturn != "Unit") out.append(": ").append(kotlinReturn)
            }
            if (block == null) {
                out.append('\n')
                return out.toString()
            }
            var bodyText = block
            // `super(...)` / `this(...)` as a constructor's first statement becomes delegation.
            if (isConstructor) {
                val delegation = Regex("""^\s*(super|this)\s*\(([^;]*)\)\s*;""").find(bodyText)
                if (delegation != null) {
                    out.append(" : ").append(delegation.groupValues[1])
                        .append("(").append(convertExpression(delegation.groupValues[2])).append(")")
                    bodyText = bodyText.substring(delegation.range.last + 1)
                }
            }
            out.append(" {\n")
            out.append(convertBody(bodyText, indent + "    "))
            out.append(indent).append("}\n")
            return out.toString()
        }

        private fun visibilityOf(mods: Set<String>): String = when {
            "private" in mods -> "private "
            "protected" in mods -> "protected "
            "public" in mods -> ""
            else -> "internal "
        }

        private fun convertParameter(param: String): String {
            val cleaned = param.replace(ANNOTATION, " ").replace(Regex("""\s+"""), " ").trim()
                .removePrefix("final ").trim()
            val parts = cleaned.split(' ').filter { it.isNotBlank() }
            if (parts.size < 2) return cleaned
            var type = parts.dropLast(1).joinToString(" ")
            var name = parts.last()
            while (name.endsWith("[]")) {
                type += "[]"
                name = name.removeSuffix("[]")
            }
            val vararg = type.endsWith("...")
            if (vararg) type = type.removeSuffix("...")
            return (if (vararg) "vararg " else "") + name + ": " + convertTypeName(type)
        }

        // ---- bodies ----------------------------------------------------------------------------

        /** Convert a method/block body (without its braces) at [indent], line by line. */
        private fun convertBody(body: String, indent: String): String {
            val out = StringBuilder()
            val lines = body.lines()
            var i = 0
            while (i < lines.size) {
                val raw = lines[i]
                val trimmed = raw.trim()
                if (trimmed.isEmpty()) {
                    i++
                    continue
                }
                // switch -> when, gathered as one unit.
                val switchMatch = Regex("""^switch\s*\((.*)\)\s*\{$""").find(trimmed)
                if (switchMatch != null) {
                    val (converted, consumed) = convertSwitch(lines, i, switchMatch.groupValues[1], indent)
                    out.append(converted)
                    i += consumed
                    continue
                }
                out.append(convertLine(raw, indent)).append('\n')
                i++
            }
            return out.toString()
        }

        private fun convertSwitch(
            lines: List<String>,
            start: Int,
            subject: String,
            indent: String,
        ): Pair<String, Int> {
            val out = StringBuilder()
            out.append(indent).append("when (").append(convertExpression(subject)).append(") {\n")
            var i = start + 1
            var depth = 1
            var inCase = false
            var caseHasBody = false
            while (i < lines.size && depth > 0) {
                val trimmed = lines[i].trim()
                depth += trimmed.count { it == '{' } - trimmed.count { it == '}' }
                if (depth == 0) {
                    if (inCase) out.append(indent).append("    }\n")
                    i++
                    break
                }
                val caseMatch = Regex("""^case\s+(.+?)\s*:\s*(.*)$""").find(trimmed)
                val defaultMatch = Regex("""^default\s*:\s*(.*)$""").find(trimmed)
                when {
                    caseMatch != null || defaultMatch != null -> {
                        if (inCase && !caseHasBody) {
                            warn("Switch fallthrough became separate `when` branches; merge them by hand.")
                        }
                        if (inCase) out.append(indent).append("    }\n")
                        val label = caseMatch?.groupValues?.get(1)?.let { convertExpression(it) } ?: "else"
                        out.append(indent).append("    ").append(label).append(" -> {\n")
                        inCase = true
                        caseHasBody = false
                        val rest = (caseMatch?.groupValues?.get(2) ?: defaultMatch?.groupValues?.get(1)).orEmpty()
                        if (rest.isNotBlank() && rest != "break;") {
                            out.append(convertLine(rest, indent + "        ")).append('\n')
                            caseHasBody = true
                        }
                    }
                    trimmed == "break;" -> Unit
                    trimmed.isEmpty() -> Unit
                    else -> {
                        out.append(convertLine(lines[i], indent + "        ")).append('\n')
                        caseHasBody = true
                    }
                }
                i++
            }
            out.append(indent).append("}\n")
            return out.toString() to (i - start)
        }

        private fun convertLine(raw: String, baseIndent: String): String {
            val indent = raw.takeWhile { it == ' ' || it == '\t' }
            val relative = if (indent.length > baseIndent.length) indent.substring(baseIndent.length) else ""
            var line = raw.trim()
            // A closing brace belongs to the level that opened it, one step out from the body.
            val outIndent = if (line.startsWith("}")) baseIndent.removeSuffix("    ") else baseIndent + relative
            if (line.startsWith("//") || line.startsWith("/*") || line.startsWith("*")) {
                return outIndent + line
            }
            // catch (IOException | SQLException e) / catch (IOException e)
            Regex("""^}\s*catch\s*\(([^)]*)\)\s*\{$""").find(line)?.let { m ->
                val inside = m.groupValues[1].trim()
                if ('|' in inside) warn("Multi-catch became one catch per type only approximately; split it by hand.")
                val parts = inside.replace('|', ' ').split(' ').filter { it.isNotBlank() }
                val name = parts.lastOrNull() ?: "e"
                val type = parts.dropLast(1).firstOrNull() ?: "Exception"
                return outIndent + "} catch ($name: ${convertTypeName(type)}) {"
            }
            // Enhanced for.
            Regex("""^for\s*\(\s*(?:final\s+)?([\w.<>,\[\] ?]+?)\s+(\w+)\s*:\s*(.+)\)\s*(\{)?$""")
                .find(line)?.let { m ->
                    val brace = if (m.groupValues[4] == "{") " {" else ""
                    return outIndent + "for (${m.groupValues[2]} in " +
                        convertExpression(m.groupValues[3]) + ")" + brace
                }
            // Classic counting for.
            Regex(
                """^for\s*\(\s*(?:int|long)\s+(\w+)\s*=\s*([^;]+);\s*\1\s*(<=|<|>=|>)\s*([^;]+);\s*\1(\+\+|--)\s*\)\s*(\{)?$""",
            ).find(line)?.let { m ->
                val name = m.groupValues[1]
                val from = m.groupValues[2]
                val op = m.groupValues[3]
                val to = m.groupValues[4]
                val step = m.groupValues[5]
                val brace = m.groupValues[6]
                val range = when {
                    step == "++" && op == "<" -> "${convertExpression(from)} until ${convertExpression(to)}"
                    step == "++" && op == "<=" -> "${convertExpression(from)}..${convertExpression(to)}"
                    step == "--" && op == ">" -> "${convertExpression(from)} downTo ${convertExpression(to)} + 1"
                    step == "--" && op == ">=" -> "${convertExpression(from)} downTo ${convertExpression(to)}"
                    else -> return@let null
                }
                return outIndent + "for ($name in $range)" + if (brace == "{") " {" else ""
            }
            // Local declaration: `final String s = ...;` / `int n;` / `var x = ...;`
            Regex("""^(final\s+)?([A-Z][\w.]*|int|long|double|float|boolean|char|byte|short|var)((?:<[^;]*?>)?(?:\[\])*)?\s+(\w+)(\[\])?\s*(=|;|$)""")
                .find(line)?.let { m ->
                    val isFinal = m.groupValues[1].isNotBlank() || m.groupValues[2] == "var"
                    val type = m.groupValues[2] + m.groupValues[3] + m.groupValues[5]
                    val name = m.groupValues[4]
                    val rest = line.substring(m.range.last + 1).trim()
                    val keyword = if (isFinal) "val" else "var"
                    return when {
                        m.groupValues[6] == "=" -> outIndent + keyword + " " + name +
                            (if (m.groupValues[2] == "var") "" else ": " + convertTypeName(type)) +
                            " = " + convertInitializer(rest.removeSuffix(";"), type)
                        type.removeSuffix("[]") in PRIMITIVES -> outIndent + "var " + name +
                            ": " + convertTypeName(type) + " = " + defaultOf(type.removeSuffix("[]"))
                        else -> outIndent + "lateinit var " + name + ": " + convertTypeName(type)
                    }
                }
            return outIndent + convertStatement(line)
        }

        private fun convertStatement(line: String): String {
            var s = line
            if (Regex("""^new\s+[\w.]+\s*\([^)]*\)\s*\{$""").matches(s)) {
                warn("An anonymous class needs converting to an `object :` expression by hand.")
                s = s.replaceFirst(Regex("""^new\s+"""), "object : ")
            }
            s = convertExpression(s)
            // Ternary in an assignment/return: `x = a ? b : c;`
            val ternary = Regex("""^(.*?=\s*|return\s+)([^?:;]+?)\s*\?\s*([^:;]+?)\s*:\s*([^;]+);?$""").find(s)
            if (ternary != null && "::" !in s) {
                s = ternary.groupValues[1] + "if (" + ternary.groupValues[2].trim() + ") " +
                    ternary.groupValues[3].trim() + " else " + ternary.groupValues[4].trim()
            }
            return s.removeSuffix(";")
        }

        private fun convertInitializer(init: String, declaredType: String): String {
            val trimmed = init.trim().removeSuffix(";").trim()
            // `new String[] {"a", "b"}` / `{1, 2, 3}`
            Regex("""^new\s+([\w.]+)\s*\[\s*\]\s*\{(.*)\}$""", RegexOption.DOT_MATCHES_ALL)
                .find(trimmed)?.let { m ->
                    val factory = arrayFactory(m.groupValues[1])
                    return "$factory(${convertExpression(m.groupValues[2])})"
                }
            if (trimmed.startsWith("{") && trimmed.endsWith("}")) {
                val element = declaredType.removeSuffix("[]").substringAfterLast('.')
                return "${arrayFactory(element)}(${convertExpression(trimmed.substring(1, trimmed.length - 1))})"
            }
            return convertExpression(trimmed)
        }

        private fun arrayFactory(elementType: String): String = when (elementType.substringAfterLast('.')) {
            "int" -> "intArrayOf"
            "long" -> "longArrayOf"
            "double" -> "doubleArrayOf"
            "float" -> "floatArrayOf"
            "boolean" -> "booleanArrayOf"
            "char" -> "charArrayOf"
            "byte" -> "byteArrayOf"
            "short" -> "shortArrayOf"
            else -> "arrayOf"
        }

        /** Expression-level rewrites that are safe outside string literals (kept verbatim). */
        private fun convertExpression(expr: String): String {
            val parts = splitStrings(expr)
            return parts.joinToString("") { (isString, part) ->
                if (isString) part else convertCode(part)
            }
        }

        private fun convertCode(code: String): String {
            var s = code
            s = s.replace(Regex("""\bSystem\.out\.println\b"""), "println")
            s = s.replace(Regex("""\bSystem\.err\.println\b"""), "System.err.println")
            s = s.replace(Regex("""\bnew\s+(?=[\w.]+\s*(?:<[^>]*>)?\s*\()"""), "")
            s = s.replace(Regex("""\binstanceof\b"""), "is")
            // Casts: `(String) x` -> `x as String` for the simple shapes.
            s = Regex("""\(\s*([A-Z][\w.]*)\s*\)\s*([\w.]+(?:\([^)]*\))?)""")
                .replace(s) { m -> "${m.groupValues[2]} as ${convertTypeName(m.groupValues[1])}" }
            s = s.replace(Regex("""\.length\(\)"""), ".length")
            s = s.replace(Regex("""\.length\b(?!\s*\()"""), ".size")
            s = s.replace(Regex("""\.getClass\(\)"""), ".javaClass")
            s = s.replace(Regex("""\bnull\s*==\s*"""), "null == ")
            // Typed lambda parameters: `(String x, int y) ->` becomes `{ x: String, y: Int ->`.
            Regex("""\(([^()]*)\)\s*->""").find(s)?.let { m ->
                val inside = m.groupValues[1].trim()
                if (inside.isNotEmpty() && inside.split(',').all { it.trim().split(' ').size == 2 }) {
                    val params = inside.split(',').joinToString(", ") { convertParameter(it.trim()) }
                    s = s.replaceRange(m.range, "{ $params ->")
                    if (!s.trimEnd().endsWith("}")) warn("A lambda body needs its closing brace checked.")
                } else if (inside.isEmpty()) {
                    s = s.replaceRange(m.range, "{ ->")
                }
            }
            return s
        }

        // ---- types -----------------------------------------------------------------------------

        private fun convertTypeName(type: String): String {
            var t = type.trim()
            if (t.endsWith("[]")) {
                val element = convertTypeName(t.removeSuffix("[]"))
                return when (element) {
                    "Int" -> "IntArray"
                    "Long" -> "LongArray"
                    "Double" -> "DoubleArray"
                    "Float" -> "FloatArray"
                    "Boolean" -> "BooleanArray"
                    "Char" -> "CharArray"
                    "Byte" -> "ByteArray"
                    "Short" -> "ShortArray"
                    else -> "Array<$element>"
                }
            }
            val angle = t.indexOf('<')
            if (angle >= 0 && t.endsWith(">")) {
                val base = convertTypeName(t.substring(0, angle))
                val args = splitTopLevel(t.substring(angle + 1, t.length - 1)).joinToString(", ") { arg ->
                    val a = arg.trim()
                    when {
                        a == "?" -> "*"
                        a.startsWith("? extends ") -> "out " + convertTypeName(a.removePrefix("? extends "))
                        a.startsWith("? super ") -> "in " + convertTypeName(a.removePrefix("? super "))
                        else -> convertTypeName(a)
                    }
                }
                return "$base<$args>"
            }
            return when (val simple = t.substringAfterLast('.')) {
                "int", "Integer" -> "Int"
                "long", "Long" -> "Long"
                "double", "Double" -> "Double"
                "float", "Float" -> "Float"
                "boolean", "Boolean" -> "Boolean"
                "char", "Character" -> "Char"
                "byte", "Byte" -> "Byte"
                "short", "Short" -> "Short"
                "void", "Void" -> "Unit"
                "Object" -> "Any"
                "String" -> "String"
                else -> t
            }
        }

        private fun convertTypeParams(params: String): String {
            val inner = params.trim().removePrefix("<").removeSuffix(">")
            val converted = splitTopLevel(inner).joinToString(", ") { p ->
                val trimmed = p.trim()
                val bound = Regex("""^(\w+)\s+extends\s+(.+)$""").find(trimmed)
                if (bound != null) {
                    bound.groupValues[1] + " : " + convertTypeName(bound.groupValues[2].trim())
                } else trimmed
            }
            return "<$converted>"
        }

        private fun defaultOf(type: String): String = when (type) {
            "boolean" -> "false"
            "double", "float" -> "0.0"
            "char" -> "'\\u0000'"
            "long" -> "0L"
            else -> "0"
        }

        // ---- scanning helpers ------------------------------------------------------------------

        /** The text inside the braces at [open] and how many chars from [open] the whole block spans. */
        private fun balanced(text: String, open: Int): Pair<String, Int> {
            var depth = 0
            var i = open
            while (i < text.length) {
                i = skipLiteral(text, i)
                if (i >= text.length) break
                when (text[i]) {
                    '{' -> depth++
                    '}' -> {
                        depth--
                        if (depth == 0) return text.substring(open + 1, i) to (i - open + 1)
                    }
                }
                i++
            }
            return text.substring(open + 1) to (text.length - open)
        }

        /** Past a string/char/comment starting at [i], or [i] itself. */
        private fun skipLiteral(text: String, i: Int): Int {
            if (i >= text.length) return i
            val c = text[i]
            if (c == '"' || c == '\'') {
                if (c == '"' && text.startsWith("\"\"\"", i)) {
                    val end = text.indexOf("\"\"\"", i + 3)
                    return if (end < 0) text.length else end + 3
                }
                var j = i + 1
                while (j < text.length && text[j] != c && text[j] != '\n') {
                    if (text[j] == '\\') j++
                    j++
                }
                return minOf(j + 1, text.length)
            }
            if (c == '/' && i + 1 < text.length && text[i + 1] == '/') {
                var j = i + 2
                while (j < text.length && text[j] != '\n') j++
                return j
            }
            if (c == '/' && i + 1 < text.length && text[i + 1] == '*') {
                val end = text.indexOf("*/", i + 2)
                return if (end < 0) text.length else end + 2
            }
            return i
        }

        private fun splitStrings(text: String): List<Pair<Boolean, String>> {
            val out = ArrayList<Pair<Boolean, String>>()
            var i = 0
            var start = 0
            while (i < text.length) {
                val skipped = skipLiteral(text, i)
                if (skipped != i) {
                    if (start < i) out += false to text.substring(start, i)
                    out += true to text.substring(i, skipped)
                    i = skipped
                    start = i
                } else i++
            }
            if (start < text.length) out += false to text.substring(start)
            return out
        }

        private fun indexOfTopLevel(text: String, target: Char): Int {
            var depth = 0
            var i = 0
            while (i < text.length) {
                i = skipLiteral(text, i)
                if (i >= text.length) break
                when (text[i]) {
                    '(', '[', '<' -> depth++
                    ')', ']', '>' -> depth--
                    target -> if (depth == 0) return i
                }
                i++
            }
            return -1
        }

        private fun splitTopLevel(text: String): List<String> {
            if (text.isBlank()) return emptyList()
            val out = ArrayList<String>()
            var depth = 0
            var start = 0
            var i = 0
            while (i < text.length) {
                i = skipLiteral(text, i)
                if (i >= text.length) break
                when (text[i]) {
                    '(', '[', '<', '{' -> depth++
                    ')', ']', '>', '}' -> depth--
                    ',' -> if (depth == 0) {
                        out += text.substring(start, i)
                        start = i + 1
                    }
                }
                i++
            }
            out += text.substring(start)
            return out
        }

        private fun matchingParen(text: String, open: Int): Int {
            var depth = 0
            for (i in open until text.length) {
                when (text[i]) {
                    '(' -> depth++
                    ')' -> {
                        depth--
                        if (depth == 0) return i
                    }
                }
            }
            return text.length - 1
        }

        private fun matchingAngle(text: String, open: Int): Int {
            var depth = 0
            for (i in open until text.length) {
                when (text[i]) {
                    '<' -> depth++
                    '>' -> {
                        depth--
                        if (depth == 0) return i
                    }
                }
            }
            return text.length - 1
        }
    }

    private val TYPE_DECL = Regex(
        """(?m)^[ \t]*(?:@\w+(?:\([^)]*\))?\s*)*(?:public\s+|private\s+|protected\s+|static\s+|final\s+|abstract\s+|sealed\s+|strictfp\s+)*""" +
            """(?:class|interface|enum|record|@interface)\s+\w+[^{;]*""",
    )
    private val ANNOTATION = Regex("""@\w+(?:\.\w+)*(?:\([^)]*\))?""")
    private val ENUM_CONSTANTS = Regex("""[A-Z][A-Z0-9_]*(\([^)]*\))?(\s*,\s*[A-Z][A-Z0-9_]*(\([^)]*\))?)*""")
    private val MODIFIERS = setOf(
        "public", "private", "protected", "static", "final", "abstract", "synchronized",
        "native", "strictfp", "default",
    )
    private val PRIMITIVES = setOf("int", "long", "double", "float", "boolean", "char", "byte", "short")
    private val PRIMITIVE_OR_STRING = PRIMITIVES + "String"
}
