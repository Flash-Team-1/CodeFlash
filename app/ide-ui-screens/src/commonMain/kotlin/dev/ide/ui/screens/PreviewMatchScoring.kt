package dev.ide.ui.screens

import kotlin.math.max
import kotlin.math.min

/**
 * How close a player's screen is to the target, as a percentage.
 *
 * The comparison is structural, over the Compose source both sides render
 * from: which composables are called and how often, the visible texts, the
 * colours, the sizes, and the modifier chains that arrange them. That is the
 * same information the live preview draws from, it is deterministic, and it
 * can be computed on every keystroke without capturing pixels from a
 * composition the host owns. It is not a pixel diff: two layouts that draw
 * alike from different structure score by their structure, which is also what
 * a player can actually act on while racing.
 *
 * Each feature family contributes its weighted share of the score by
 * multiset coverage (having three of the target's four `Text`s earns three
 * quarters of that family's composable share), with a small penalty for
 * piling on elements the target does not have, so spraying the screen cannot
 * buy a match. Identical source scores 100; reaching the 95 line takes
 * essentially the whole target, which is the point of the line.
 */
object PreviewMatchScoring {

    /** The match percentage of [playerCode] against [targetCode], 0..100. */
    fun matchPercent(playerCode: String, targetCode: String): Double {
        if (normalize(playerCode) == normalize(targetCode)) return 100.0
        val player = features(playerCode)
        val target = features(targetCode)
        if (target.isEmpty()) return 0.0

        var earned = 0.0
        var possible = 0.0
        for ((family, weight) in WEIGHTS) {
            val want = target[family].orEmpty()
            if (want.isEmpty()) continue
            val have = player[family].orEmpty()
            possible += weight
            earned += weight * coverage(have, want)
        }
        if (possible == 0.0) return 0.0
        var score = earned / possible * 100.0

        // Excess elements the target never asked for: a gentle drag, capped,
        // so a faithful screen with one extra divider is not punished like a
        // screen built by spraying composables at the canvas.
        val excess = excessRatio(player, target)
        score -= min(8.0, excess * 10.0)
        return score.coerceIn(0.0, 99.0)
    }

    /** Fraction of [want]'s multiset that [have] covers, 0..1. */
    private fun coverage(have: Map<String, Int>, want: Map<String, Int>): Double {
        val total = want.values.sum()
        if (total == 0) return 1.0
        var covered = 0
        for ((token, count) in want) covered += min(count, have[token] ?: 0)
        return covered.toDouble() / total
    }

    /** Player tokens beyond the target's, as a share of the target's size. */
    private fun excessRatio(
        player: Map<String, Map<String, Int>>,
        target: Map<String, Map<String, Int>>,
    ): Double {
        var excess = 0
        var total = 0
        for ((family, _) in WEIGHTS) {
            val want = target[family].orEmpty()
            val have = player[family].orEmpty()
            total += want.values.sum()
            for ((token, count) in have) excess += max(0, count - (want[token] ?: 0))
        }
        return if (total == 0) 0.0 else excess.toDouble() / total
    }

    private fun normalize(code: String): String =
        code.lines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("import ") }
            .joinToString("\n")

    /**
     * The scored features of a snippet, by family. Imports are excluded: they
     * are scaffolding both sides start from, not the screen being rebuilt.
     */
    private fun features(code: String): Map<String, Map<String, Int>> {
        val body = code.lines().filterNot { it.trimStart().startsWith("import ") }.joinToString("\n")
        val texts = STRING_LITERAL.findAll(body).map { it.groupValues[1].trim().lowercase() }
            .filter { it.isNotEmpty() }.toList()
        // String contents are scored as text; blank them out so a word inside a
        // label is not also counted as a composable call.
        val blanked = STRING_LITERAL.replace(body, "\"\"")
        return mapOf(
            FAMILY_COMPOSABLES to multiset(
                COMPOSABLE_CALL.findAll(blanked).map { it.groupValues[1] }
                    .filter { it !in SCAFFOLDING }.toList(),
            ),
            FAMILY_TEXTS to multiset(texts),
            FAMILY_COLORS to multiset(
                COLOR_HEX.findAll(blanked).map { it.groupValues[1].uppercase() }.toList() +
                    NAMED_COLOR.findAll(blanked).map { it.groupValues[1] }.toList(),
            ),
            FAMILY_SIZES to multiset(
                SIZE_LITERAL.findAll(blanked).map { it.groupValues[1] + it.groupValues[2] }.toList(),
            ),
            FAMILY_MODIFIERS to multiset(
                MODIFIER_CALL.findAll(blanked).map { it.groupValues[1] }.toList(),
            ),
            FAMILY_ARRANGEMENT to multiset(
                ARRANGEMENT_TOKEN.findAll(blanked).map { it.groupValues[1] }.toList(),
            ),
        )
    }

    private fun multiset(tokens: List<String>): Map<String, Int> =
        tokens.groupingBy { it }.eachCount()

    private const val FAMILY_COMPOSABLES = "composables"
    private const val FAMILY_TEXTS = "texts"
    private const val FAMILY_COLORS = "colors"
    private const val FAMILY_SIZES = "sizes"
    private const val FAMILY_MODIFIERS = "modifiers"
    private const val FAMILY_ARRANGEMENT = "arrangement"

    private val WEIGHTS = listOf(
        FAMILY_COMPOSABLES to 30.0,
        FAMILY_TEXTS to 25.0,
        FAMILY_COLORS to 15.0,
        FAMILY_MODIFIERS to 15.0,
        FAMILY_SIZES to 10.0,
        FAMILY_ARRANGEMENT to 5.0,
    )

    /** Calls both sides share by construction; they say nothing about the screen. */
    private val SCAFFOLDING = setOf("MaterialTheme", "Preview", "Composable", "MatchScreen", "TargetScreen")

    private val STRING_LITERAL = Regex("\"((?:[^\"\\\\]|\\\\.)*)\"")
    private val COMPOSABLE_CALL = Regex("""\b([A-Z][A-Za-z0-9_]*)\s*\(""")
    private val COLOR_HEX = Regex("""0[xX]([0-9A-Fa-f]{6,8})\b""")
    private val NAMED_COLOR = Regex("""\bColor\.([A-Z][A-Za-z]*)\b""")
    private val SIZE_LITERAL = Regex("""\b(\d+(?:\.\d+)?)\.(dp|sp)\b""")
    private val MODIFIER_CALL = Regex(
        """\.(padding|fillMaxSize|fillMaxWidth|fillMaxHeight|size|width|height|background|clip|border|weight|align|offset|alpha|clickable)\s*\(""",
    )
    private val ARRANGEMENT_TOKEN = Regex(
        """\b(Arrangement\.[A-Za-z]+|Alignment\.[A-Za-z]+|FontWeight\.[A-Za-z]+|TextAlign\.[A-Za-z]+|RoundedCornerShape|CircleShape)\b""",
    )
}

/** The rating band a rating sits in; the server names the same bands. */
fun previewMatchRank(rating: Int): String = when {
    rating >= 2200 -> "legend"
    rating >= 1900 -> "master"
    rating >= 1650 -> "diamond"
    rating >= 1450 -> "platinum"
    rating >= 1300 -> "gold"
    rating >= 1150 -> "silver"
    else -> "bronze"
}
