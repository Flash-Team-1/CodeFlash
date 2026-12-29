package dev.ide.core

import dev.ide.analysis.Codes
import dev.ide.core.analysis.StringLiteralChecks
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class StringLiteralChecksTest {

    @Test
    fun invalidKotlinRegexIsFlaggedValidOnesAreNot() {
        val bad = StringLiteralChecks.check("""val r = Regex("[a-")""", isKotlin = true)
        assertEquals(1, bad.size)
        assertEquals(Codes.REGEX_INVALID, bad[0].code)
        assertTrue(StringLiteralChecks.check("""val r = Regex("\\d+")""", isKotlin = true).isEmpty())
        assertTrue(StringLiteralChecks.check("""val r = "[a-".toRegex()""", isKotlin = true).isEmpty().not())
        // A Kotlin split takes a literal, not a regex: "[" is a fine separator.
        assertTrue(StringLiteralChecks.check("""val p = s.split("[")""", isKotlin = true).isEmpty())
        // A template makes the pattern dynamic; never judged.
        assertTrue(StringLiteralChecks.check("""val r = Regex("$x[")""", isKotlin = true).isEmpty())
    }

    @Test
    fun invalidJavaPatternIsFlagged() {
        val bad = StringLiteralChecks.check("""Pattern p = Pattern.compile("(");""", isKotlin = false)
        assertEquals(1, bad.size)
        assertTrue(StringLiteralChecks.check("""boolean b = s.matches("\\d+");""", isKotlin = false).isEmpty())
    }

    @Test
    fun roomQueryShapeIsChecked() {
        assertTrue(
            StringLiteralChecks.check(
                """@Query("SELECT * FROM notes WHERE id = :id") fun byId(id: Long): Note?""",
                isKotlin = true,
            ).isEmpty(),
        )
        val missingFrom = StringLiteralChecks.check(
            """@Query("DELETE notes WHERE id = :id") fun delete(id: Long)""",
            isKotlin = true,
        )
        assertEquals(1, missingFrom.size)
        assertEquals(Codes.SQL_INVALID, missingFrom[0].code)
        assertEquals(
            1,
            StringLiteralChecks.check(
                """@Query("SELECT * FROM notes WHERE (id = :id") fun byId(id: Long): Note?""",
                isKotlin = true,
            ).size,
        )
        assertEquals(
            1,
            StringLiteralChecks.check("""@Query("UPDATE notes title = :t") fun rename(t: String)""", isKotlin = true).size,
        )
        // A plain string that merely looks like SQL is not a query.
        assertTrue(StringLiteralChecks.check("""val s = "DELETE notes" """, isKotlin = true).isEmpty())
    }
}
