package dev.ide.ui.screens

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Preview Match's catalogue and scoring, the two halves a race is decided by
 * on the device: 25 original targets across three difficulties, and a match
 * percentage that starts near zero, climbs as the screen is rebuilt, and only
 * crosses the 95 line when essentially the whole target is there.
 */
class PreviewMatchScoringTest {

    @Test
    fun `twenty five targets split nine eight eight with unique ids`() {
        assertEquals(25, PreviewMatchTargets.all.size)
        assertEquals(25, PreviewMatchTargets.all.map { it.id }.toSet().size)
        assertEquals(9, PreviewMatchTargets.ofDifficulty(1).size)
        assertEquals(8, PreviewMatchTargets.ofDifficulty(2).size)
        assertEquals(8, PreviewMatchTargets.ofDifficulty(3).size)
        for (target in PreviewMatchTargets.all) {
            assertTrue(target.solutionCode.contains("@Preview"), target.id)
            assertTrue(target.starterCode.contains("MatchScreen"), target.id)
        }
    }

    @Test
    fun `the starter canvas scores near zero against every target`() {
        for (target in PreviewMatchTargets.all) {
            val pct = PreviewMatchScoring.matchPercent(target.starterCode, target.solutionCode)
            assertTrue(pct < 15.0, "${target.id} starter scored $pct")
        }
    }

    @Test
    fun `identical code is a perfect match`() {
        for (target in PreviewMatchTargets.all) {
            assertEquals(
                100.0,
                PreviewMatchScoring.matchPercent(target.solutionCode, target.solutionCode),
                target.id,
            )
        }
    }

    @Test
    fun `half the target scores about half and stays below the line`() {
        for (target in PreviewMatchTargets.all) {
            val lines = target.solutionCode.lines()
            val half = lines.take(lines.size / 2).joinToString("\n")
            val pct = PreviewMatchScoring.matchPercent(half, target.solutionCode)
            assertTrue(pct in 30.0..85.0, "${target.id} half scored $pct")
        }
    }

    @Test
    fun `spraying extra elements cannot buy a match`() {
        val target = PreviewMatchTargets.byId("pm-profile-card")!!
        val sprayed = target.starterCode + "\n" + (1..40).joinToString("\n") {
            "Text(\"extra $it\", color = Color(0xFF000000), fontSize = 99.sp)"
        }
        val pct = PreviewMatchScoring.matchPercent(sprayed, target.solutionCode)
        assertTrue(pct < 50.0, "sprayed starter scored $pct")
    }

    @Test
    fun `rank bands match the server names`() {
        assertEquals("bronze", previewMatchRank(1200 - 100))
        assertEquals("silver", previewMatchRank(1200))
        assertEquals("gold", previewMatchRank(1350))
        assertEquals("platinum", previewMatchRank(1500))
        assertEquals("diamond", previewMatchRank(1700))
        assertEquals("master", previewMatchRank(2000))
        assertEquals("legend", previewMatchRank(2400))
    }
}
