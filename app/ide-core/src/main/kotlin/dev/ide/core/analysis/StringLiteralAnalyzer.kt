package dev.ide.core.analysis

import dev.ide.analysis.AnalysisTarget
import dev.ide.analysis.AnalyzerId
import dev.ide.analysis.AnalyzerTier
import dev.ide.analysis.Codes
import dev.ide.analysis.DiagnosticSink
import dev.ide.analysis.FileAnalyzer
import dev.ide.lang.LanguageId
import dev.ide.lang.dom.NodeKind
import dev.ide.lang.dom.Severity
import dev.ide.lang.dom.TextRange
import java.util.regex.Pattern
import java.util.regex.PatternSyntaxException

/**
 * Inspection: a regular expression or a Room `@Query` SQL string that is already broken as typed —
 * an uncompilable pattern in `Regex("…")` / `Pattern.compile("…")` / `matches("…")`, or SQL in
 * `@Query("…")` with unbalanced parentheses/quotes or a missing clause (`INSERT` without `INTO`,
 * `DELETE` without `FROM`, `UPDATE` without `SET`). Caught while typing instead of at runtime (regex)
 * or at the KSP/Room compile step (SQL).
 *
 * SYNTAX tier and deliberately conservative: only a literal in a position that is unambiguously a
 * pattern or a query is judged, a literal with a string template (`$name`) is dynamic and skipped, and
 * SQL is checked for shape only — table/column names need the Room schema, which a syntax pass does
 * not have, so a well-formed query naming a wrong table is Room's error to report, not this one's.
 * Registered as a first-class analyzer, so it appears in Analysis settings with a toggle and severity.
 */
class StringLiteralAnalyzer : FileAnalyzer {
    override val id = AnalyzerId("stringLiteralChecks")
    override val displayName = "Invalid regex or Room query"
    override val languages = setOf(LanguageId("java"), LanguageId("kotlin"))
    override val defaultSeverity = Severity.ERROR
    override val tier = AnalyzerTier.SYNTAX
    override val interestedIn: Set<NodeKind>? = null // whole-file, invoked once

    override fun analyze(target: AnalysisTarget, sink: DiagnosticSink) {
        val path = target.file.path
        val isKotlin = when (path.substringAfterLast('.', "")) {
            "kt", "kts" -> true
            "java" -> false
            else -> return
        }
        val text = target.parsed.text().toString()
        for (finding in StringLiteralChecks.check(text, isKotlin)) {
            sink.report(finding.range, defaultSeverity, finding.message, finding.code)
        }
    }
}

/** The pure checker behind [StringLiteralAnalyzer], split out so it is unit-testable without an engine. */
internal object StringLiteralChecks {

    data class Finding(val range: TextRange, val message: String, val code: String)

    /** One string literal: its content [start]..[end] (inside the quotes), the decoded [value], and
     *  whether it carries a template/dynamic part that makes its real value unknowable here. */
    private data class Literal(val start: Int, val end: Int, val value: String, val dynamic: Boolean)

    // What may sit immediately before a pattern literal. Language-specific on purpose: Java's
    // String.split/matches/replaceAll take a regex, Kotlin's same-named calls take a literal string,
    // and flagging a Kotlin split("[") would be a false positive on valid code.
    private val KOTLIN_REGEX_CONTEXT = Regex(
        """(?:Regex|Pattern\.compile)\s*\(\s*$|regexp\s*=\s*$"""
    )
    private val JAVA_REGEX_CONTEXT = Regex(
        """(?:Pattern\.compile|matches|replaceFirst|replaceAll|split)\s*\(\s*$|regexp\s*=\s*$"""
    )

    private val TO_REGEX = Regex("""^"\s*\.toRegex\s*\(""")

    // Room's @Query, with or without the explicit `value =`.
    private val QUERY_CONTEXT = Regex("""@Query\s*\(\s*(?:value\s*=\s*)?$""")

    fun check(text: String, isKotlin: Boolean): List<Finding> {
        val out = ArrayList<Finding>()
        for (literal in literals(text, isKotlin)) {
            if (literal.dynamic) continue
            val before = text.substring(maxOf(0, literal.start - 80), literal.start).trimEnd()
            // The literal's opening quote sits just before its content; the context ends there.
            val context = before.removeSuffix("\"\"\"").removeSuffix("\"")
            when {
                QUERY_CONTEXT.containsMatchIn(context) ->
                    sqlProblem(literal.value)?.let {
                        out += Finding(TextRange(literal.start, literal.end), it, Codes.SQL_INVALID)
                    }
                (if (isKotlin) KOTLIN_REGEX_CONTEXT else JAVA_REGEX_CONTEXT).containsMatchIn(context) ||
                    // Kotlin's `"…".toRegex()` puts the pattern before the call, not inside it.
                    (isKotlin && text.substring(literal.end, minOf(text.length, literal.end + 16))
                        .startsWith("\"") && TO_REGEX.containsMatchIn(
                        text.substring(literal.end, minOf(text.length, literal.end + 16))
                    )) ->
                    regexProblem(literal.value)?.let {
                        out += Finding(TextRange(literal.start, literal.end), it, Codes.REGEX_INVALID)
                    }
            }
        }
        return out
    }

    /** Why [pattern] does not compile, or null when it does. */
    private fun regexProblem(pattern: String): String? = try {
        Pattern.compile(pattern)
        null
    } catch (e: PatternSyntaxException) {
        "Invalid regular expression: ${e.description}"
    } catch (_: Exception) {
        null // a checker failure must never become a diagnostic
    }

    /** Why [sql] is not a well-formed Room query, or null when its shape is fine. */
    private fun sqlProblem(sql: String): String? {
        val trimmed = sql.trim()
        if (trimmed.isEmpty()) return "Empty @Query SQL"
        // Balanced single quotes and parentheses, ignoring '' escapes and quoted text.
        var depth = 0
        var inQuote = false
        var i = 0
        while (i < trimmed.length) {
            val c = trimmed[i]
            when {
                inQuote && c == '\'' && trimmed.getOrNull(i + 1) == '\'' -> i++
                c == '\'' -> inQuote = !inQuote
                !inQuote && c == '(' -> depth++
                !inQuote && c == ')' -> {
                    depth--
                    if (depth < 0) return "Unbalanced ')' in @Query SQL"
                }
            }
            i++
        }
        if (inQuote) return "Unterminated string literal in @Query SQL"
        if (depth > 0) return "Unbalanced '(' in @Query SQL"
        val upper = trimmed.uppercase()
        val first = upper.takeWhile { it.isLetter() }
        fun hasWord(word: String) = Regex("""\b$word\b""").containsMatchIn(upper)
        return when (first) {
            "SELECT", "WITH" -> null // SELECT without FROM is valid SQLite (SELECT 1, SELECT :x)
            "INSERT", "REPLACE" ->
                if (hasWord("INTO")) null else "$first query is missing INTO"
            "UPDATE" ->
                if (hasWord("SET")) null else "UPDATE query is missing SET"
            "DELETE" ->
                if (hasWord("FROM")) null else "DELETE query is missing FROM"
            else -> "Unrecognized @Query SQL: expected SELECT, INSERT, UPDATE, DELETE, REPLACE or WITH"
        }
    }

    /**
     * Every string literal in [text], skipping comments and char literals. Kotlin raw strings
     * (`"""…"""`) keep their content verbatim; a `$` template (Kotlin) marks the literal dynamic.
     * Adjacent concatenated literals (`"a" + "b"`) are judged individually, which is conservative:
     * each part of a valid pattern usually compiles on its own, and one that does not is left alone
     * only when the context check does not fire on it.
     */
    private fun literals(text: String, isKotlin: Boolean): List<Literal> {
        val out = ArrayList<Literal>()
        var i = 0
        while (i < text.length) {
            val c = text[i]
            when {
                c == '/' && text.getOrNull(i + 1) == '/' -> {
                    val nl = text.indexOf('\n', i)
                    i = if (nl < 0) text.length else nl + 1
                }
                c == '/' && text.getOrNull(i + 1) == '*' -> {
                    val end = text.indexOf("*/", i + 2)
                    i = if (end < 0) text.length else end + 2
                }
                c == '\'' -> {
                    // A char literal ('x', '\n'); a lone apostrophe in a comment was skipped above.
                    var j = i + 1
                    while (j < text.length && text[j] != '\'' && text[j] != '\n') {
                        if (text[j] == '\\') j++
                        j++
                    }
                    i = if (j < text.length && text[j] == '\'') j + 1 else i + 1
                }
                c == '"' && text.startsWith("\"\"\"", i) -> {
                    val contentStart = i + 3
                    val end = text.indexOf("\"\"\"", contentStart)
                    if (end < 0) return out
                    val raw = text.substring(contentStart, end)
                    out += Literal(contentStart, end, raw, dynamic = isKotlin && '$' in raw)
                    i = end + 3
                }
                c == '"' -> {
                    val contentStart = i + 1
                    var j = contentStart
                    val value = StringBuilder()
                    var dynamic = false
                    var closed = false
                    while (j < text.length) {
                        val ch = text[j]
                        when {
                            ch == '\n' -> break
                            ch == '"' -> { closed = true; break }
                            ch == '\\' && j + 1 < text.length -> {
                                // A \uXXXX escape's real char is not decoded here; judging the
                                // undecoded text could flag a valid pattern, so go dynamic.
                                if (text[j + 1] == 'u') dynamic = true
                                value.append(unescape(text[j + 1]))
                                j += 2
                            }
                            ch == '$' && isKotlin -> { dynamic = true; value.append(ch); j++ }
                            else -> { value.append(ch); j++ }
                        }
                    }
                    if (closed) out += Literal(contentStart, j, value.toString(), dynamic)
                    i = if (closed) j + 1 else maxOf(j, i + 1)
                }
                else -> i++
            }
        }
        return out
    }

    private fun unescape(c: Char): Char = when (c) {
        'n' -> '\n'
        't' -> '\t'
        'r' -> '\r'
        'b' -> '\b'
        else -> c // \" \\ \$ and regex escapes (\d, \w, \.) keep the escaped char; Pattern sees \d via the pair below
    }
}
