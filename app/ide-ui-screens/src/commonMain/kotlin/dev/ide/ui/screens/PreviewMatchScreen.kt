package dev.ide.ui.screens

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.ide.ui.ComposePreviewHost
import dev.ide.ui.LtrContent
import dev.ide.ui.backend.EditorService
import dev.ide.ui.backend.IdeBackend
import dev.ide.ui.backend.UiCompletionResult
import dev.ide.ui.backend.UiDiagnostic
import dev.ide.ui.backend.UiPreviewMatch
import dev.ide.ui.backend.UiPreviewMatchOutcome
import dev.ide.ui.backend.UiPreviewMatchProfile
import dev.ide.ui.backend.UiPreviewMatchSample
import dev.ide.ui.components.CircularProgressIndicator
import dev.ide.ui.editor.CodeEditor
import dev.ide.ui.editor.CodeLanguage
import dev.ide.ui.editor.core.EditorSession
import dev.ide.ui.generated.resources.Res
import dev.ide.ui.generated.resources.back
import dev.ide.ui.generated.resources.pm_back_lobby
import dev.ide.ui.generated.resources.pm_best
import dev.ide.ui.generated.resources.pm_cancel
import dev.ide.ui.generated.resources.pm_code_hint
import dev.ide.ui.generated.resources.pm_compare_overlay
import dev.ide.ui.generated.resources.pm_compare_side
import dev.ide.ui.generated.resources.pm_compare_tint
import dev.ide.ui.generated.resources.pm_difficulty
import dev.ide.ui.generated.resources.pm_diff_easy
import dev.ide.ui.generated.resources.pm_diff_hard
import dev.ide.ui.generated.resources.pm_diff_medium
import dev.ide.ui.generated.resources.pm_draw
import dev.ide.ui.generated.resources.pm_enter_friend_code
import dev.ide.ui.generated.resources.pm_find_match
import dev.ide.ui.generated.resources.pm_ghost_opponent
import dev.ide.ui.generated.resources.pm_hero_title
import dev.ide.ui.generated.resources.pm_hold_compare
import dev.ide.ui.generated.resources.pm_home_body
import dev.ide.ui.generated.resources.pm_how_round
import dev.ide.ui.generated.resources.pm_invite_code
import dev.ide.ui.generated.resources.pm_leave
import dev.ide.ui.generated.resources.pm_match_pct
import dev.ide.ui.generated.resources.pm_new_badge
import dev.ide.ui.generated.resources.pm_not_now
import dev.ide.ui.generated.resources.pm_offline_body
import dev.ide.ui.generated.resources.pm_offline_title
import dev.ide.ui.generated.resources.pm_opponent
import dev.ide.ui.generated.resources.pm_pct
import dev.ide.ui.generated.resources.pm_play
import dev.ide.ui.generated.resources.pm_play_again
import dev.ide.ui.generated.resources.pm_played
import dev.ide.ui.generated.resources.pm_play_friend
import dev.ide.ui.generated.resources.pm_play_friend_body
import dev.ide.ui.generated.resources.pm_play_ranked_body
import dev.ide.ui.generated.resources.pm_rank_bronze
import dev.ide.ui.generated.resources.pm_rank_diamond
import dev.ide.ui.generated.resources.pm_rank_gold
import dev.ide.ui.generated.resources.pm_rank_legend
import dev.ide.ui.generated.resources.pm_rank_master
import dev.ide.ui.generated.resources.pm_rank_platinum
import dev.ide.ui.generated.resources.pm_rank_silver
import dev.ide.ui.generated.resources.pm_rating_change
import dev.ide.ui.generated.resources.pm_rating_label
import dev.ide.ui.generated.resources.pm_rematch
import dev.ide.ui.generated.resources.pm_result_abandoned
import dev.ide.ui.generated.resources.pm_result_left
import dev.ide.ui.generated.resources.pm_result_reached
import dev.ide.ui.generated.resources.pm_result_time_up
import dev.ide.ui.generated.resources.pm_round
import dev.ide.ui.generated.resources.pm_searching
import dev.ide.ui.generated.resources.pm_searching_body
import dev.ide.ui.generated.resources.pm_searching_ghost
import dev.ide.ui.generated.resources.pm_share_code_body
import dev.ide.ui.generated.resources.pm_sign_in
import dev.ide.ui.generated.resources.pm_sign_in_body
import dev.ide.ui.generated.resources.pm_sign_in_title
import dev.ide.ui.generated.resources.pm_solo
import dev.ide.ui.generated.resources.pm_solo_body
import dev.ide.ui.generated.resources.pm_solo_done
import dev.ide.ui.generated.resources.pm_solo_done_body
import dev.ide.ui.generated.resources.pm_step_build
import dev.ide.ui.generated.resources.pm_step_build_body
import dev.ide.ui.generated.resources.pm_step_match
import dev.ide.ui.generated.resources.pm_step_match_body
import dev.ide.ui.generated.resources.pm_step_study
import dev.ide.ui.generated.resources.pm_step_study_body
import dev.ide.ui.generated.resources.pm_subtitle
import dev.ide.ui.generated.resources.pm_target
import dev.ide.ui.generated.resources.pm_title
import dev.ide.ui.generated.resources.pm_to_next_rank
import dev.ide.ui.generated.resources.pm_top_rank
import dev.ide.ui.generated.resources.pm_try_another
import dev.ide.ui.generated.resources.pm_vs
import dev.ide.ui.generated.resources.pm_waiting_friend
import dev.ide.ui.generated.resources.pm_waiting_seconds
import dev.ide.ui.generated.resources.pm_win_rate
import dev.ide.ui.generated.resources.pm_won_count
import dev.ide.ui.generated.resources.pm_you
import dev.ide.ui.generated.resources.pm_you_lose
import dev.ide.ui.generated.resources.pm_you_win
import dev.ide.ui.generated.resources.pm_your_code
import dev.ide.ui.generated.resources.pm_yours
import dev.ide.ui.icons.CaSymbols
import dev.ide.ui.platform.nowMillis
import dev.ide.ui.theme.Symbol
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/**
 * Preview Match: two players race to rebuild the same Compose screen, first
 * to a 95% match wins.
 *
 * The design is the original's, surface for surface: the teal-gradient hero
 * with the two tilted phone mockups and the VS disc, the slate rating card
 * with its teal ring and stat chips, the three "how a round goes" step
 * cards, the big teal Find-a-match pill, and the gradient Play-a-friend
 * card with overlapping avatars, the purple invite pill and the six code
 * boxes. Every colour is a theme role (primary is the aurora teal,
 * secondaryContainer the purple, tertiary the gold) so the screen follows
 * the chosen accent and light/dark instead of pinning the winter navy;
 * only the artwork inside the white mockups and the lime NEW/Play accents
 * are fixed, as they are in the original. Cards sit at 24–28 dp, actions
 * are full pills, and the page gutter is the home list's 20 dp.
 *
 * The renders are the existing Compose preview engine through [host]
 * (`LessonPreview`, the self-contained-snippet path), and the match
 * percentage is [PreviewMatchScoring] over the code being edited. Ranked,
 * friend and ghost races are the server's (023_preview_match.sql); solo
 * practice never leaves the device, which is also the honest fallback when
 * the server half cannot be reached or is not applied yet: the lobby says
 * so and solo still works.
 */
@Composable
fun PreviewMatchScreen(
    backend: IdeBackend,
    host: ComposePreviewHost?,
    signedIn: Boolean,
    onSignIn: () -> Unit,
    onExit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var phase by remember { mutableStateOf<PreviewMatchPhase>(PreviewMatchPhase.Lobby) }
    val scope = rememberCoroutineScope()

    // Warm the Compose scratch once, so the first race does not spend its
    // opening seconds resolving androidx.compose instead of rendering.
    LaunchedEffect(Unit) {
        runCatching { backend.learn.prepare("kotlin-compose") }
    }

    when (val p = phase) {
        PreviewMatchPhase.Lobby -> PreviewMatchLobby(
            backend = backend,
            signedIn = signedIn,
            onSignIn = onSignIn,
            onExit = onExit,
            onSearching = { phase = PreviewMatchPhase.Searching },
            onWaitingFriend = { code, match -> phase = PreviewMatchPhase.WaitingFriend(code, match) },
            onRace = { match -> phase = PreviewMatchPhase.Race(match, soloTarget = null) },
            onSolo = { difficulty ->
                phase = PreviewMatchPhase.Race(null, soloTarget = PreviewMatchTargets.pick(difficulty))
            },
            modifier = modifier,
        )

        PreviewMatchPhase.Searching -> PreviewMatchSearching(
            backend = backend,
            onMatched = { match -> phase = PreviewMatchPhase.Race(match, soloTarget = null) },
            onCancel = {
                scope.launch { runCatching { backend.challenges.previewMatchCancelQueue() } }
                phase = PreviewMatchPhase.Lobby
            },
            modifier = modifier,
        )

        is PreviewMatchPhase.WaitingFriend -> PreviewMatchWaitingFriend(
            backend = backend,
            code = p.code,
            match = p.match,
            onStarted = { match -> phase = PreviewMatchPhase.Race(match, soloTarget = null) },
            onCancel = {
                scope.launch { runCatching { backend.challenges.previewMatchLeave(p.match.id) } }
                phase = PreviewMatchPhase.Lobby
            },
            modifier = modifier,
        )

        is PreviewMatchPhase.Race -> PreviewMatchRace(
            backend = backend,
            host = host,
            match = p.match,
            soloTarget = p.soloTarget,
            onResult = { result -> phase = PreviewMatchPhase.Result(result) },
            onLeave = { matchId ->
                if (matchId != null) {
                    scope.launch { runCatching { backend.challenges.previewMatchLeave(matchId) } }
                }
                phase = PreviewMatchPhase.Lobby
            },
            modifier = modifier,
        )

        is PreviewMatchPhase.Result -> PreviewMatchResult(
            backend = backend,
            result = p.result,
            onRace = { match -> phase = PreviewMatchPhase.Race(match, soloTarget = null) },
            onSearching = { phase = PreviewMatchPhase.Searching },
            onSolo = { difficulty, exclude ->
                phase = PreviewMatchPhase.Race(
                    null,
                    soloTarget = PreviewMatchTargets.pick(difficulty, exclude),
                )
            },
            onLobby = { phase = PreviewMatchPhase.Lobby },
            modifier = modifier,
        )
    }
}

private sealed interface PreviewMatchPhase {
    data object Lobby : PreviewMatchPhase
    data object Searching : PreviewMatchPhase
    data class WaitingFriend(val code: String, val match: UiPreviewMatch) : PreviewMatchPhase
    data class Race(val match: UiPreviewMatch?, val soloTarget: PreviewMatchTarget?) : PreviewMatchPhase
    data class Result(val result: PreviewMatchResultState) : PreviewMatchPhase
}

/** What a finished round reports: the server match, or the solo clock. */
private data class PreviewMatchResultState(
    val match: UiPreviewMatch?,
    val soloTarget: PreviewMatchTarget?,
    val soloWon: Boolean = false,
    val soloElapsedMs: Long = 0,
    val soloBestPct: Double = 0.0,
)

// ---- The original's fixed artwork accents ----------------------------------
// The lime of the NEW badge and Play pill, and the blue inside the white
// phone mockups. Everything else on these surfaces is a theme role.

private val PmLime = Color(0xFFD9F24F)
private val PmOnLime = Color(0xFF22300A)
private val PmMockupBlue = Color(0xFF3D4ED8)
private val PmMockupInk = Color(0xFF191B22)
private val PmMockupPanel = Color(0xFFE3E6F2)
private val PmCardShape = RoundedCornerShape(28.dp)
private val PmStepShape = RoundedCornerShape(24.dp)

/**
 * One of the original's white phone mockups: blue avatar disc and ink title
 * bar, then — as the screen gets built — the grey panel and the blue pill
 * bar fading in with [fill]. The target is always complete; "you" fills as
 * the hero's percentage climbs.
 */
@Composable
private fun PhoneMockup(
    fill: Float,
    width: Dp,
    rotation: Float,
    modifier: Modifier = Modifier,
) {
    val shown = fill.coerceIn(0f, 1f)
    Column(
        modifier
            .width(width)
            .aspectRatio(0.64f)
            .graphicsLayer { rotationZ = rotation }
            .clip(RoundedCornerShape(width * 0.14f))
            .background(Color.White)
            .padding(width * 0.13f),
        verticalArrangement = Arrangement.spacedBy(width * 0.09f),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(width * 0.09f),
        ) {
            Box(Modifier.size(width * 0.27f).clip(CircleShape).background(PmMockupBlue))
            Column(verticalArrangement = Arrangement.spacedBy(width * 0.05f)) {
                Box(
                    Modifier.width(width * 0.38f).height(width * 0.07f)
                        .clip(RoundedCornerShape(999.dp)).background(PmMockupInk),
                )
                Box(
                    Modifier.width(width * 0.26f).height(width * 0.06f)
                        .clip(RoundedCornerShape(999.dp))
                        .background(PmMockupPanel.copy(alpha = shown)),
                )
            }
        }
        Box(
            Modifier.fillMaxWidth().height(width * 0.42f)
                .clip(RoundedCornerShape(width * 0.09f))
                .background(PmMockupPanel.copy(alpha = shown)),
        )
        Box(
            Modifier.fillMaxWidth().height(width * 0.17f)
                .clip(RoundedCornerShape(999.dp))
                .background(PmMockupBlue.copy(alpha = shown)),
        )
    }
}

/** A label with its percentage pill — "You 37%" in teal, "Target 100%" in gold. */
@Composable
private fun PercentLabel(label: String, pct: Int, container: Color, content: Color) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.5.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Box(
            Modifier.clip(RoundedCornerShape(999.dp)).background(container)
                .padding(horizontal = 10.dp, vertical = 3.dp),
        ) {
            Text(
                stringResource(Res.string.pm_pct, pct),
                style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.5.sp),
                fontWeight = FontWeight.Bold,
                color = content,
            )
        }
    }
}

/**
 * The hero: headline over the two tilted mockups with the VS disc between
 * them. Your percentage climbs and falls on the original's loop, and your
 * mockup fills with it. In RTL the pair mirrors (you at the start edge)
 * and the tilts flip so both phones still lean outward.
 */
@Composable
private fun PreviewMatchHero(modifier: Modifier = Modifier) {
    val c = MaterialTheme.colorScheme
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val transition = rememberInfiniteTransition(label = "pmHero")
    val youPct by transition.animateFloat(
        initialValue = 18f,
        targetValue = 96f,
        animationSpec = infiniteRepeatable(
            animation = tween(2800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "pmHeroPct",
    )
    Column(
        modifier.fillMaxWidth().clip(PmCardShape)
            .background(
                Brush.verticalGradient(
                    listOf(lerp(c.surfaceContainer, c.primary, 0.32f), c.surfaceContainerLow),
                ),
            )
            .padding(horizontal = 18.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(
            stringResource(Res.string.pm_hero_title),
            style = MaterialTheme.typography.headlineLarge.copy(fontSize = 26.sp, lineHeight = 31.sp),
            fontWeight = FontWeight.Bold,
            color = c.onSurface,
            textAlign = TextAlign.Center,
        )
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val phoneWidth = ((maxWidth - 46.dp) / 2 - 12.dp).coerceIn(64.dp, 96.dp)
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
            Column(
                Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                PhoneMockup(fill = youPct / 100f, width = phoneWidth, rotation = if (rtl) 3f else -3f)
                PercentLabel(
                    stringResource(Res.string.pm_you), youPct.toInt(),
                    c.primaryContainer, c.primary,
                )
            }
            Box(
                Modifier.size(44.dp).clip(CircleShape).background(c.primary),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    stringResource(Res.string.pm_vs),
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 15.sp),
                    fontWeight = FontWeight.Bold,
                    color = c.onPrimary,
                )
            }
            Column(
                Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                PhoneMockup(fill = 1f, width = phoneWidth, rotation = if (rtl) -3f else 3f)
                PercentLabel(
                    stringResource(Res.string.pm_target), 100,
                    c.tertiaryContainer, c.tertiary,
                )
            }
            }
        }
    }
}

/** The full-width pill action of the original — 64 dp, glyph plus bold label. */
@Composable
private fun BigPillButton(
    label: String,
    container: Color,
    content: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    glyph: Char? = null,
    enabled: Boolean = true,
    busy: Boolean = false,
    height: Dp = 54.dp,
) {
    Row(
        modifier.fillMaxWidth().height(height)
            .clip(RoundedCornerShape(999.dp))
            .background(container.copy(alpha = if (enabled) 1f else 0.45f))
            .clickable(enabled = enabled && !busy) { onClick() }
            .padding(horizontal = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (busy) {
            CircularProgressIndicator(
                strokeWidth = 3.dp,
                color = content,
                modifier = Modifier.size(24.dp),
            )
        } else if (glyph != null) {
            Symbol(glyph, contentDescription = null, size = 22.dp, tint = content, filled = true)
            Spacer(Modifier.width(10.dp))
        }
        if (!busy) {
            Text(
                label,
                style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp),
                fontWeight = FontWeight.Bold,
                color = content,
            )
        }
    }
}

/** A quiet slate pill — Cancel, Back to lobby, Leave. */
@Composable
private fun QuietPillButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val c = MaterialTheme.colorScheme
    Box(
        modifier.fillMaxWidth().height(50.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(c.surfaceContainerHigh.copy(alpha = if (enabled) 1f else 0.45f))
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = c.onSurface,
        )
    }
}

/** An error in the original's card language instead of loose red text. */
@Composable
private fun ErrorCard(message: String, modifier: Modifier = Modifier) {
    val c = MaterialTheme.colorScheme
    Row(
        modifier.fillMaxWidth().clip(PmStepShape).background(c.errorContainer).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Symbol(CaSymbols.warning, contentDescription = null, size = 24.dp, tint = c.onErrorContainer, filled = true)
        Text(
            message,
            style = MaterialTheme.typography.bodyMedium,
            color = c.onErrorContainer,
            modifier = Modifier.weight(1f),
        )
    }
}

/**
 * The entry card, shared by Home and the Daily tab so both doors look alike:
 * the original's purple-to-teal gradient with its faint grid, the tilted
 * mockup pair joined by the lime disc, the lime NEW badge, and the lime
 * Play pill beside Not now. [onDismiss] is Home's "Not now"; the Daily
 * tab's permanent door passes none and shows no dismissal.
 */
@Composable
fun PreviewMatchEntryCard(
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
    onDismiss: (() -> Unit)? = null,
) {
    val c = MaterialTheme.colorScheme
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val gradient = listOf(
        lerp(c.secondaryContainer, c.secondary, 0.18f),
        lerp(c.surfaceContainer, c.primary, 0.30f),
    )
    Box(
        modifier.fillMaxWidth().clip(PmCardShape)
            .background(Brush.horizontalGradient(if (rtl) gradient.reversed() else gradient))
            .clickable { onOpen() },
    ) {
        // The faint blueprint grid the original lays over the gradient.
        Canvas(Modifier.matchParentSize()) {
            val step = 26.dp.toPx()
            val line = Color.White.copy(alpha = 0.055f)
            var x = step
            while (x < size.width) {
                drawLine(line, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
                x += step
            }
            var y = step
            while (y < size.height) {
                drawLine(line, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
                y += step
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(Modifier.width(92.dp).height(84.dp), contentAlignment = Alignment.Center) {
                PhoneMockup(
                    fill = 1f, width = 46.dp, rotation = if (rtl) 6f else -6f,
                    modifier = Modifier.align(Alignment.CenterStart),
                )
                PhoneMockup(
                    fill = 1f, width = 46.dp, rotation = if (rtl) -6f else 6f,
                    modifier = Modifier.align(Alignment.CenterEnd),
                )
                Box(
                    Modifier.size(22.dp).clip(CircleShape).background(PmLime)
                        .border(3.dp, lerp(c.secondaryContainer, c.primary, 0.35f), CircleShape),
                )
            }
            Column(
                Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        Modifier.clip(RoundedCornerShape(999.dp)).background(PmLime)
                            .padding(horizontal = 10.dp, vertical = 3.dp),
                    ) {
                        Text(
                            stringResource(Res.string.pm_new_badge),
                            style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp),
                            fontWeight = FontWeight.Bold,
                            color = PmOnLime,
                        )
                    }
                    Text(
                        stringResource(Res.string.pm_title),
                        style = MaterialTheme.typography.titleLarge.copy(fontSize = 19.sp, lineHeight = 23.sp),
                        fontWeight = FontWeight.Bold,
                        color = c.onSurface,
                    )
                }
                Text(
                    stringResource(Res.string.pm_home_body),
                    style = MaterialTheme.typography.bodyLarge.copy(fontSize = 13.5.sp, lineHeight = 18.sp),
                    color = c.onSurface.copy(alpha = 0.82f),
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        Modifier.clip(RoundedCornerShape(999.dp)).background(PmLime)
                            .clickable { onOpen() }
                            .padding(horizontal = 26.dp, vertical = 9.dp),
                    ) {
                        Text(
                            stringResource(Res.string.pm_play),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = PmOnLime,
                        )
                    }
                    if (onDismiss != null) {
                        Box(
                            Modifier.clip(RoundedCornerShape(999.dp))
                                .clickable { onDismiss() }
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                        ) {
                            Text(
                                stringResource(Res.string.pm_not_now),
                                style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp),
                                fontWeight = FontWeight.Bold,
                                color = c.onSurface,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** The back arrow and title the original puts over every Preview Match surface. */
@Composable
private fun PreviewMatchHeader(title: String, onBack: (() -> Unit)?) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (onBack != null) {
            Symbol(
                CaSymbols.arrowBack,
                contentDescription = stringResource(Res.string.back),
                size = 24.dp,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.clip(CircleShape).clickable { onBack() }.padding(4.dp),
            )
        }
        Text(
            title,
            style = MaterialTheme.typography.headlineSmall.copy(fontSize = 20.sp, lineHeight = 25.sp),
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

/** One stat chip of the rating card; the win rate takes the teal fill. */
@Composable
private fun StatChip(label: String, highlighted: Boolean = false) {
    val c = MaterialTheme.colorScheme
    Box(
        Modifier.clip(RoundedCornerShape(999.dp))
            .background(if (highlighted) c.primaryContainer else c.surfaceContainerHighest)
            .padding(horizontal = 10.dp, vertical = 5.dp),
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge.copy(fontSize = 12.5.sp),
            fontWeight = if (highlighted) FontWeight.Bold else FontWeight.Medium,
            color = if (highlighted) c.primary else c.onSurfaceVariant,
        )
    }
}

/**
 * The slate rating card: the teal ring around the rating (its sweep is the
 * way through the current rank band), the star and rank name, what the next
 * rank takes, and the played / won / win-rate chips.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RatingCard(profile: UiPreviewMatchProfile, modifier: Modifier = Modifier) {
    val c = MaterialTheme.colorScheme
    val played = if (profile.matches > 0) profile.matches
    else profile.wins + profile.losses + profile.draws
    val winRate = if (played > 0) profile.wins * 100 / played else 0
    val band = rankBand(profile.rating)
    val fraction by animateFloatAsState(
        targetValue = band.fraction,
        animationSpec = tween(700, easing = FastOutSlowInEasing),
        label = "pmRatingRing",
    )
    Row(
        modifier.fillMaxWidth().clip(PmCardShape).background(c.surfaceContainerHigh).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(Modifier.size(84.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val stroke = 8.dp.toPx()
                val inset = stroke / 2
                val arcSize = Size(size.width - stroke, size.height - stroke)
                val topLeft = Offset(inset, inset)
                drawArc(
                    color = c.surfaceVariant,
                    startAngle = -90f, sweepAngle = 360f, useCenter = false,
                    topLeft = topLeft, size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                )
                drawArc(
                    color = c.primary,
                    startAngle = -90f, sweepAngle = 360f * fraction.coerceIn(0f, 1f),
                    useCenter = false,
                    topLeft = topLeft, size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                )
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    profile.rating.toString(),
                    style = MaterialTheme.typography.headlineMedium.copy(fontSize = 24.sp, lineHeight = 28.sp),
                    fontWeight = FontWeight.Bold,
                    color = c.onSurface,
                )
                Text(
                    stringResource(Res.string.pm_rating_label),
                    style = MaterialTheme.typography.bodySmall,
                    color = c.outline,
                )
            }
        }
        Column(
            Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Symbol(CaSymbols.star, contentDescription = null, size = 22.dp, tint = c.primary, filled = true)
                Text(
                    rankLabel(profile.rank),
                    style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp, lineHeight = 24.sp),
                    fontWeight = FontWeight.Bold,
                    color = c.onSurface,
                )
            }
            Text(
                if (band.nextRank == null) stringResource(Res.string.pm_top_rank)
                else stringResource(
                    Res.string.pm_to_next_rank,
                    band.pointsToNext,
                    rankLabel(band.nextRank),
                ),
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, lineHeight = 17.sp),
                color = c.onSurfaceVariant,
            )
            Spacer(Modifier.height(2.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                StatChip(stringResource(Res.string.pm_played, played))
                StatChip(stringResource(Res.string.pm_won_count, profile.wins))
                StatChip(stringResource(Res.string.pm_win_rate, winRate), highlighted = true)
            }
        }
    }
}

/**
 * Where the rating card would sit when there is no rating to show: signed
 * out, server unreachable, or still loading. Same slate card, honest words,
 * and the sign-in pill where signing in is the way through.
 */
@Composable
private fun LobbyNoticeCard(
    glyph: Char,
    title: String,
    body: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    loading: Boolean = false,
) {
    val c = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxWidth().clip(PmCardShape).background(c.surfaceContainerHigh).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (loading) {
                CircularProgressIndicator(strokeWidth = 3.dp, modifier = Modifier.size(26.dp))
            } else {
                Symbol(glyph, contentDescription = null, size = 28.dp, tint = c.primary, filled = true)
            }
            Text(
                title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = c.onSurface,
            )
        }
        Text(body, style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
        if (actionLabel != null && onAction != null) {
            BigPillButton(
                label = actionLabel,
                container = c.primary,
                content = c.onPrimary,
                onClick = onAction,
                height = 50.dp,
            )
        }
    }
}

/** "How a round goes" — the original's three numbered step cards. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HowRoundGoes() {
    val c = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            stringResource(Res.string.pm_how_round),
            style = MaterialTheme.typography.titleMedium.copy(fontSize = 15.sp),
            fontWeight = FontWeight.Medium,
            color = c.onSurfaceVariant,
        )
        Row(
            Modifier.height(IntrinsicSize.Max),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            StepCard(
                number = 1, glyph = CaSymbols.visibility,
                title = stringResource(Res.string.pm_step_study),
                body = stringResource(Res.string.pm_step_study_body),
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
            StepCard(
                number = 2, glyph = CaSymbols.edit,
                title = stringResource(Res.string.pm_step_build),
                body = stringResource(Res.string.pm_step_build_body),
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
            StepCard(
                number = 3, glyph = CaSymbols.checkCircle,
                title = stringResource(Res.string.pm_step_match),
                body = stringResource(Res.string.pm_step_match_body),
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
        }
    }
}

@Composable
private fun StepCard(number: Int, glyph: Char, title: String, body: String, modifier: Modifier = Modifier) {
    val c = MaterialTheme.colorScheme
    Column(
        modifier.clip(PmStepShape).background(c.surfaceContainerLow).padding(13.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                Modifier.size(26.dp).clip(CircleShape).background(c.primary),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    number.toString(),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = c.onPrimary,
                )
            }
            Symbol(glyph, contentDescription = null, size = 19.dp, tint = c.onSurfaceVariant)
        }
        Text(
            title,
            style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp, lineHeight = 21.sp),
            fontWeight = FontWeight.Bold,
            color = c.onSurface,
        )
        Text(body, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.5.sp, lineHeight = 17.sp), color = c.onSurfaceVariant)
    }
}

/**
 * The six friend-code boxes. The code itself is Latin/digits, so the row is
 * pinned LTR inside an RTL page; the invisible field over the boxes takes
 * the taps and the keyboard, the boxes show the characters, and the next
 * empty box carries the teal edge. A full code joins on its own, as in the
 * original — there is no separate Join button to hunt for.
 */
@Composable
private fun CodeBoxes(
    code: String,
    onCodeChange: (String) -> Unit,
    enabled: Boolean,
) {
    val c = MaterialTheme.colorScheme
    val hint = stringResource(Res.string.pm_code_hint)
    LtrContent {
        Box(Modifier.fillMaxWidth()) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                for (i in 0 until 6) {
                    val filled = i < code.length
                    val next = i == code.length && enabled
                    Box(
                        Modifier.weight(1f).aspectRatio(0.82f)
                            .clip(RoundedCornerShape(16.dp))
                            .background(c.surfaceContainerHigh)
                            .border(
                                width = if (next) 2.dp else 1.dp,
                                color = if (next) c.primary else c.outlineVariant,
                                shape = RoundedCornerShape(16.dp),
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (filled) {
                            Text(
                                code[i].toString(),
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                                color = c.onSurface,
                            )
                        }
                    }
                }
            }
            BasicTextField(
                value = code,
                onValueChange = { raw ->
                    onCodeChange(raw.uppercase().filter { it.isLetterOrDigit() }.take(6))
                },
                enabled = enabled,
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Characters,
                    autoCorrectEnabled = false,
                    imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(onDone = {}),
                cursorBrush = SolidColor(Color.Transparent),
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = Color.Transparent),
                modifier = Modifier.matchParentSize().alpha(0f)
                    .semantics { contentDescription = hint },
            )
        }
    }
}

/** The six boxes as a display, for the code you share with a friend. */
@Composable
private fun CodeDisplay(code: String) {
    val c = MaterialTheme.colorScheme
    LtrContent {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            for (i in 0 until 6) {
                Box(
                    Modifier.weight(1f).aspectRatio(0.82f)
                        .clip(RoundedCornerShape(16.dp))
                        .background(c.surfaceContainerHigh)
                        .border(1.dp, c.outlineVariant, RoundedCornerShape(16.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        code.getOrNull(i)?.toString() ?: "",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        color = c.onSurface,
                    )
                }
            }
        }
    }
}

/** The overlapping teal-and-gold avatars of the Play-a-friend card. */
@Composable
private fun FriendAvatars() {
    val c = MaterialTheme.colorScheme
    Box(Modifier.width(76.dp).height(44.dp)) {
        Box(
            Modifier.size(44.dp).align(Alignment.CenterStart).clip(CircleShape).background(c.primary),
            contentAlignment = Alignment.Center,
        ) {
            Symbol(CaSymbols.person, contentDescription = null, size = 25.dp, tint = c.onPrimary, filled = true)
        }
        Box(
            Modifier.size(44.dp).align(Alignment.CenterEnd).clip(CircleShape).background(c.tertiary)
                .border(3.dp, c.surfaceContainer, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Symbol(CaSymbols.person, contentDescription = null, size = 25.dp, tint = c.onTertiary, filled = true)
        }
    }
}

/** The gradient Play-a-friend card: invite pill, divider, code boxes. */
@Composable
private fun PlayFriendCard(
    joinCode: String,
    onJoinCodeChange: (String) -> Unit,
    busy: Boolean,
    inviteBusy: Boolean,
    onInvite: () -> Unit,
) {
    val c = MaterialTheme.colorScheme
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val gradient = listOf(
        lerp(c.surfaceContainerHigh, c.tertiary, 0.22f),
        c.surfaceContainer,
        lerp(c.surfaceContainer, c.primary, 0.16f),
    )
    Column(
        Modifier.fillMaxWidth().clip(PmCardShape)
            .background(Brush.horizontalGradient(if (rtl) gradient.reversed() else gradient))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            FriendAvatars()
            Column(
                Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    stringResource(Res.string.pm_play_friend),
                    style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp, lineHeight = 24.sp),
                    fontWeight = FontWeight.Bold,
                    color = c.onSurface,
                )
                Text(
                    stringResource(Res.string.pm_play_friend_body),
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, lineHeight = 17.sp),
                    color = c.onSurfaceVariant,
                )
            }
        }
        BigPillButton(
            label = stringResource(Res.string.pm_invite_code),
            container = lerp(c.secondaryContainer, c.secondary, 0.35f),
            content = c.onSecondaryContainer,
            onClick = onInvite,
            glyph = CaSymbols.link,
            enabled = !busy,
            busy = inviteBusy,
            height = 52.dp,
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(Modifier.weight(1f).height(1.dp).background(c.outlineVariant))
            Text(
                stringResource(Res.string.pm_enter_friend_code),
                style = MaterialTheme.typography.bodyMedium,
                color = c.onSurfaceVariant,
            )
            Box(Modifier.weight(1f).height(1.dp).background(c.outlineVariant))
        }
        CodeBoxes(code = joinCode, onCodeChange = onJoinCodeChange, enabled = !busy)
    }
}

/** Solo practice, in the home cards' language: tile, title, body, chevron. */
@Composable
private fun SoloCard(onSolo: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().clip(PmStepShape).background(c.surfaceContainerLow)
            .border(1.dp, c.primary.copy(alpha = 0.35f), PmStepShape)
            .clickable { onSolo() }
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            Modifier.size(46.dp).clip(RoundedCornerShape(14.dp)).background(c.primary),
            contentAlignment = Alignment.Center,
        ) {
            Symbol(CaSymbols.bolt, contentDescription = null, size = 24.dp, tint = c.onPrimary, filled = true)
        }
        Column(
            Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                stringResource(Res.string.pm_solo),
                style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp),
                fontWeight = FontWeight.Bold,
                color = c.onSurface,
            )
            Text(
                stringResource(Res.string.pm_solo_body),
                style = MaterialTheme.typography.bodyMedium,
                color = c.onSurfaceVariant,
            )
        }
        Symbol(CaSymbols.chevronRight, contentDescription = null, size = 22.dp, tint = c.onSurfaceVariant)
    }
}

@Composable
private fun PreviewMatchLobby(
    backend: IdeBackend,
    signedIn: Boolean,
    onSignIn: () -> Unit,
    onExit: () -> Unit,
    onSearching: () -> Unit,
    onWaitingFriend: (String, UiPreviewMatch) -> Unit,
    onRace: (UiPreviewMatch) -> Unit,
    onSolo: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var difficulty by remember { mutableStateOf(1) }
    var profile by remember { mutableStateOf<UiPreviewMatchProfile?>(null) }
    var offline by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var busyAction by remember { mutableStateOf<String?>(null) }
    var joinCode by remember { mutableStateOf("") }
    // The code last auto-joined, so a refused code is not resubmitted on
    // every recomposition; editing it below six characters re-arms joining.
    var submittedCode by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(signedIn) {
        if (!signedIn) return@LaunchedEffect
        val outcome = runCatching { backend.challenges.previewMatchMe() }
            .getOrDefault(UiPreviewMatchOutcome(offline = true))
        profile = outcome.profile
        offline = outcome.offline
        if (!outcome.ok && !outcome.offline) error = outcome.error
    }

    fun act(
        action: String,
        call: suspend () -> UiPreviewMatchOutcome,
        then: (UiPreviewMatchOutcome) -> Unit,
    ) {
        if (busy) return
        busy = true
        busyAction = action
        error = null
        scope.launch {
            val outcome = runCatching { call() }.getOrDefault(UiPreviewMatchOutcome(offline = true))
            busy = false
            busyAction = null
            offline = outcome.offline
            if (outcome.ok) then(outcome) else error = outcome.error
        }
    }

    fun joinFriend(code: String) {
        if (!signedIn) {
            onSignIn()
            return
        }
        act("join", { backend.challenges.previewMatchJoinFriend(code) }) { o -> o.match?.let(onRace) }
    }

    Column(
        modifier.fillMaxSize().background(c.background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        PreviewMatchHeader(stringResource(Res.string.pm_title), onBack = onExit)

        PreviewMatchHero()

        when {
            profile != null -> RatingCard(profile!!)
            !signedIn -> LobbyNoticeCard(
                glyph = CaSymbols.person,
                title = stringResource(Res.string.pm_sign_in_title),
                body = stringResource(Res.string.pm_sign_in_body),
                actionLabel = stringResource(Res.string.pm_sign_in),
                onAction = onSignIn,
            )
            offline -> LobbyNoticeCard(
                glyph = CaSymbols.warning,
                title = stringResource(Res.string.pm_offline_title),
                body = stringResource(Res.string.pm_offline_body),
            )
            else -> LobbyNoticeCard(
                glyph = CaSymbols.star,
                title = stringResource(Res.string.pm_rating_label),
                body = stringResource(Res.string.pm_subtitle),
                loading = true,
            )
        }

        HowRoundGoes()

        // Difficulty keeps its place as a segmented pill directly over the
        // action it feeds, the way the original keeps controls with their
        // button rather than in a card of their own.
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                stringResource(Res.string.pm_difficulty),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Medium,
                color = c.onSurfaceVariant,
            )
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(999.dp))
                    .background(c.surfaceContainerLow).padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                for (d in 1..3) {
                    val selected = difficulty == d
                    Box(
                        Modifier.weight(1f).height(44.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (selected) c.primary else Color.Transparent)
                            .clickable { difficulty = d },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            difficultyLabel(d),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = if (selected) c.onPrimary else c.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        BigPillButton(
            label = stringResource(Res.string.pm_find_match),
            container = c.primary,
            content = c.onPrimary,
            onClick = {
                if (!signedIn) onSignIn() else act(
                    "find",
                    { backend.challenges.previewMatchEnqueue(difficulty) },
                ) { o ->
                    val m = o.match; if (m != null) onRace(m) else onSearching()
                }
            },
            glyph = CaSymbols.bolt,
            enabled = !busy,
            busy = busyAction == "find",
        )
        Text(
            stringResource(Res.string.pm_play_ranked_body),
            style = MaterialTheme.typography.bodySmall,
            color = c.outline,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )

        PlayFriendCard(
            joinCode = joinCode,
            onJoinCodeChange = { code ->
                joinCode = code
                if (code.length < 6) {
                    submittedCode = null
                } else if (code != submittedCode) {
                    submittedCode = code
                    joinFriend(code)
                }
            },
            busy = busy,
            inviteBusy = busyAction == "invite",
            onInvite = {
                if (!signedIn) onSignIn() else act(
                    "invite",
                    { backend.challenges.previewMatchCreateFriend() },
                ) { o ->
                    val code = o.code
                    val match = o.match
                    if (code != null && match != null) onWaitingFriend(code, match)
                }
            },
        )

        SoloCard(onSolo = { onSolo(difficulty) })

        error?.let { ErrorCard(it) }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun PreviewMatchSearching(
    backend: IdeBackend,
    onMatched: (UiPreviewMatch) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = MaterialTheme.colorScheme
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    var waited by remember { mutableStateOf(0) }
    var ghostAvailable by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        while (isActive) {
            val outcome = runCatching { backend.challenges.previewMatchPoll() }
                .getOrDefault(UiPreviewMatchOutcome(offline = true))
            outcome.match?.let {
                onMatched(it)
                return@LaunchedEffect
            }
            waited = outcome.waitedSeconds
            ghostAvailable = outcome.ghostAvailable
            delay(1500)
        }
    }
    Column(
        modifier.fillMaxSize().background(c.background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        PreviewMatchHeader(stringResource(Res.string.pm_title), onBack = onCancel)
        Column(
            Modifier.fillMaxWidth().clip(PmCardShape)
                .background(
                    Brush.verticalGradient(
                        listOf(lerp(c.surfaceContainer, c.primary, 0.32f), c.surfaceContainerLow),
                    ),
                )
                .padding(horizontal = 20.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                PhoneMockup(fill = 0.45f, width = 76.dp, rotation = if (rtl) 3f else -3f)
                Box(
                    Modifier.size(44.dp).clip(CircleShape).background(c.primary),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        stringResource(Res.string.pm_vs),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = c.onPrimary,
                    )
                }
                PhoneMockup(fill = 1f, width = 84.dp, rotation = if (rtl) -3f else 3f)
            }
            CircularProgressIndicator(strokeWidth = 4.dp, modifier = Modifier.size(40.dp))
            Text(
                stringResource(Res.string.pm_searching),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = c.onSurface,
                textAlign = TextAlign.Center,
            )
            Text(
                if (waited >= 8 && ghostAvailable) {
                    stringResource(Res.string.pm_searching_ghost)
                } else {
                    stringResource(Res.string.pm_searching_body)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = c.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            if (waited > 0) {
                StatChip(stringResource(Res.string.pm_waiting_seconds, waited), highlighted = true)
            }
        }
        QuietPillButton(stringResource(Res.string.pm_cancel), onClick = onCancel)
    }
}

@Composable
private fun PreviewMatchWaitingFriend(
    backend: IdeBackend,
    code: String,
    match: UiPreviewMatch,
    onStarted: (UiPreviewMatch) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = MaterialTheme.colorScheme
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    LaunchedEffect(match.id) {
        while (isActive) {
            val outcome = runCatching { backend.challenges.previewMatchState(match.id) }
                .getOrDefault(UiPreviewMatchOutcome(offline = true))
            val current = outcome.match
            if (current != null && current.status == "active") {
                onStarted(current)
                return@LaunchedEffect
            }
            delay(1500)
        }
    }
    val gradient = listOf(
        lerp(c.surfaceContainerHigh, c.tertiary, 0.22f),
        c.surfaceContainer,
        lerp(c.surfaceContainer, c.primary, 0.16f),
    )
    Column(
        modifier.fillMaxSize().background(c.background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        PreviewMatchHeader(stringResource(Res.string.pm_title), onBack = onCancel)
        Column(
            Modifier.fillMaxWidth().clip(PmCardShape)
                .background(Brush.horizontalGradient(if (rtl) gradient.reversed() else gradient))
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                FriendAvatars()
                Column(
                    Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        stringResource(Res.string.pm_play_friend),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = c.onSurface,
                    )
                    Text(
                        stringResource(Res.string.pm_share_code_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = c.onSurfaceVariant,
                    )
                }
            }
            Text(
                stringResource(Res.string.pm_your_code),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Medium,
                color = c.onSurfaceVariant,
            )
            CodeDisplay(code)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                CircularProgressIndicator(strokeWidth = 3.dp, modifier = Modifier.size(22.dp))
                Text(
                    stringResource(Res.string.pm_waiting_friend),
                    style = MaterialTheme.typography.bodyLarge,
                    color = c.onSurface,
                )
            }
        }
        QuietPillButton(stringResource(Res.string.pm_cancel), onClick = onCancel)
    }
}

private enum class CompareMode { SideBySide, Tint, Overlay }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PreviewMatchRace(
    backend: IdeBackend,
    host: ComposePreviewHost?,
    match: UiPreviewMatch?,
    soloTarget: PreviewMatchTarget?,
    onResult: (PreviewMatchResultState) -> Unit,
    onLeave: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val target = soloTarget ?: match?.let { PreviewMatchTargets.byId(it.targetId) }
    if (target == null) {
        // The server named a target this build does not ship (a newer catalogue
        // than the app). Say so plainly and leave cleanly rather than racing
        // against a blank.
        val c = MaterialTheme.colorScheme
        Column(
            modifier.fillMaxSize().background(c.background)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            PreviewMatchHeader(stringResource(Res.string.pm_title), onBack = { onLeave(match?.id) })
            LobbyNoticeCard(
                glyph = CaSymbols.warning,
                title = stringResource(Res.string.pm_offline_title),
                body = stringResource(Res.string.pm_offline_body),
            )
            BigPillButton(
                label = stringResource(Res.string.pm_back_lobby),
                container = c.primary,
                content = c.onPrimary,
                onClick = { onLeave(match?.id) },
            )
        }
        return
    }

    val scope = rememberCoroutineScope()
    val session = remember(target.id, match?.id, match?.round) {
        EditorSession(target.starterCode, CodeLanguage.Kotlin)
    }
    val editorBackend = remember(backend) { PreviewMatchEditorBackend(backend) }
    val startedAtMs = remember(target.id, match?.id, match?.round) { nowMillis() }
    val roundSeconds = when (target.difficulty) {
        1 -> 240
        2 -> 360
        else -> 480
    }
    var nowMs by remember { mutableStateOf(nowMillis()) }
    var matchPct by remember(target.id) { mutableStateOf(0.0) }
    var bestPct by remember(target.id) { mutableStateOf(0.0) }
    var opponentPct by remember(target.id) { mutableStateOf(0.0) }
    var liveMatch by remember(match?.id) { mutableStateOf(match) }
    var renderCode by remember(target.id) { mutableStateOf(target.starterCode) }
    var compareMode by remember { mutableStateOf(CompareMode.SideBySide) }
    var holding by remember { mutableStateOf(false) }
    var finished by remember(target.id, match?.id) { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val samples = remember(target.id, match?.id) { mutableListOf(UiPreviewMatchSample(0, 0.0)) }

    val elapsedMs = (nowMs - startedAtMs).coerceAtLeast(0)
    val remainingMs = (roundSeconds * 1000L - elapsedMs).coerceAtLeast(0)

    // The race clock.
    LaunchedEffect(target.id, match?.id) {
        while (isActive) {
            nowMs = nowMillis()
            delay(250)
        }
    }

    // Score and re-render on each settled edit; record the run's curve.
    LaunchedEffect(session.textRevision) {
        delay(200)
        val code = session.doc.text
        renderCode = code
        val pct = PreviewMatchScoring.matchPercent(code, target.solutionCode)
        matchPct = pct
        if (pct > bestPct) bestPct = pct
        val t = (nowMillis() - startedAtMs).coerceAtLeast(0)
        if (samples.isEmpty() || t - samples.last().tMs >= 1000) {
            samples += UiPreviewMatchSample(t, pct)
        }
        if (pct >= 95.0 && !finished) {
            finished = true
            val finalSamples = samples + UiPreviewMatchSample(t, pct)
            if (match == null) {
                onResult(
                    PreviewMatchResultState(
                        match = null, soloTarget = target, soloWon = true,
                        soloElapsedMs = t, soloBestPct = pct,
                    ),
                )
            } else {
                scope.launch {
                    val outcome = runCatching {
                        backend.challenges.previewMatchFinish(match.id, pct, finalSamples)
                    }.getOrDefault(UiPreviewMatchOutcome(offline = true))
                    val settled = outcome.match
                    if (settled != null && settled.status == "finished") {
                        onResult(PreviewMatchResultState(match = settled, soloTarget = null))
                    } else {
                        // Refused (too fast, or the server went away): the race
                        // is still the player's to finish, so reopen the line.
                        finished = false
                        error = outcome.error
                    }
                }
            }
        }
    }

    // Opponent progress: the ghost's recorded curve locally, a person's from
    // the server poll. Progress goes up on the same beat.
    LaunchedEffect(match?.id, target.id) {
        var lastSent = -1.0
        while (isActive && !finished) {
            val ghost = liveMatch?.ghost
            if (match == null) {
                opponentPct = 0.0
            } else if (ghost != null) {
                opponentPct = ghost.pctAt((nowMillis() - startedAtMs).coerceAtLeast(0))
                if (opponentPct >= 95.0 && !finished) {
                    // The recorded run reached the line first; the server
                    // settles it on the next state read.
                    val outcome = runCatching { backend.challenges.previewMatchState(match.id) }
                        .getOrDefault(UiPreviewMatchOutcome(offline = true))
                    outcome.match?.let { settled ->
                        liveMatch = settled
                        if (settled.status == "finished") {
                            finished = true
                            onResult(PreviewMatchResultState(match = settled, soloTarget = null))
                        }
                    }
                }
            }
            if (match != null) {
                if (kotlin.math.abs(matchPct - lastSent) >= 0.5) {
                    lastSent = matchPct
                    val outcome = runCatching {
                        backend.challenges.previewMatchProgress(match.id, matchPct)
                    }.getOrDefault(UiPreviewMatchOutcome(offline = true))
                    outcome.match?.let { current ->
                        liveMatch = current
                        if (current.ghost == null) opponentPct = current.opponentPct
                        if (current.status == "finished" && !finished) {
                            finished = true
                            onResult(PreviewMatchResultState(match = current, soloTarget = null))
                        }
                    }
                } else {
                    val outcome = runCatching { backend.challenges.previewMatchState(match.id) }
                        .getOrDefault(UiPreviewMatchOutcome(offline = true))
                    outcome.match?.let { current ->
                        liveMatch = current
                        if (current.ghost == null) opponentPct = current.opponentPct
                        if (current.status == "finished" && !finished) {
                            finished = true
                            onResult(PreviewMatchResultState(match = current, soloTarget = null))
                        }
                    }
                }
            }
            delay(1500)
        }
    }

    // The clock running out ends the round: solo on the spot, online through
    // the server's settle on the next state read.
    LaunchedEffect(remainingMs == 0L) {
        if (remainingMs > 0 || finished) return@LaunchedEffect
        if (match == null) {
            finished = true
            onResult(
                PreviewMatchResultState(
                    match = null, soloTarget = target, soloWon = false,
                    soloElapsedMs = roundSeconds * 1000L, soloBestPct = bestPct,
                ),
            )
        } else {
            val outcome = runCatching { backend.challenges.previewMatchState(match.id) }
                .getOrDefault(UiPreviewMatchOutcome(offline = true))
            outcome.match?.let { settled ->
                if (settled.status == "finished" && !finished) {
                    finished = true
                    onResult(PreviewMatchResultState(match = settled, soloTarget = null))
                }
            }
        }
    }

    val c = MaterialTheme.colorScheme
    Column(
        modifier.fillMaxSize().background(c.background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Symbol(
                CaSymbols.arrowBack,
                contentDescription = stringResource(Res.string.pm_leave),
                size = 26.dp,
                tint = c.onSurface,
                modifier = Modifier.clip(CircleShape).clickable { onLeave(match?.id) }.padding(4.dp),
            )
            Column(
                Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    stringResource(target.title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = c.onSurface,
                )
                Text(
                    when {
                        match == null -> stringResource(Res.string.pm_solo)
                        match.mode == "friend" -> stringResource(Res.string.pm_round, match.round)
                        match.mode == "ghost" -> stringResource(Res.string.pm_ghost_opponent)
                        else -> match.opponentHandle?.let { "@$it" }
                            ?: stringResource(Res.string.pm_opponent)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = c.onSurfaceVariant,
                )
            }
            // The clock as a pill, turning to the error colours under 30 s.
            Row(
                Modifier.clip(RoundedCornerShape(999.dp))
                    .background(if (remainingMs < 30_000) c.errorContainer else c.surfaceContainerHigh)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Symbol(
                    CaSymbols.schedule, contentDescription = null, size = 18.dp,
                    tint = if (remainingMs < 30_000) c.onErrorContainer else c.onSurfaceVariant,
                )
                LtrContent {
                    Text(
                        formatClock(remainingMs),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        color = if (remainingMs < 30_000) c.onErrorContainer else c.onSurface,
                    )
                }
            }
        }

        // The scoreboard: one slate card, you in teal, the opponent in gold,
        // each with the original's percentage pill over a thick pill track.
        Column(
            Modifier.fillMaxWidth().clip(PmStepShape).background(c.surfaceContainerHigh).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            ProgressRow(
                label = stringResource(Res.string.pm_you),
                pct = matchPct,
                bar = c.primary,
                pillContainer = c.primaryContainer,
                pillContent = c.primary,
            )
            if (match != null) {
                ProgressRow(
                    label = if (match.mode == "ghost") {
                        stringResource(Res.string.pm_ghost_opponent)
                    } else {
                        match.opponentHandle?.let { "@$it" } ?: stringResource(Res.string.pm_opponent)
                    },
                    pct = opponentPct,
                    bar = c.tertiary,
                    pillContainer = c.tertiaryContainer,
                    pillContent = c.tertiary,
                )
            }
        }

        // Hold to compare: the renders swap to the chosen comparison while the
        // button is held, and back to your screen alone when released.
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CompareChip(stringResource(Res.string.pm_compare_side), compareMode == CompareMode.SideBySide) {
                compareMode = CompareMode.SideBySide
            }
            CompareChip(stringResource(Res.string.pm_compare_tint), compareMode == CompareMode.Tint) {
                compareMode = CompareMode.Tint
            }
            CompareChip(stringResource(Res.string.pm_compare_overlay), compareMode == CompareMode.Overlay) {
                compareMode = CompareMode.Overlay
            }
            Box(
                Modifier.clip(RoundedCornerShape(999.dp))
                    .background(if (holding) c.primary else c.primaryContainer)
                    .pointerInput(Unit) {
                        detectTapGestures(onPress = {
                            holding = true
                            tryAwaitRelease()
                            holding = false
                        })
                    }
                    .padding(horizontal = 18.dp, vertical = 10.dp),
            ) {
                Text(
                    stringResource(Res.string.pm_hold_compare),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = if (holding) c.onPrimary else c.primary,
                )
            }
        }

        when {
            !holding -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                RenderPane(
                    label = stringResource(Res.string.pm_target),
                    pct = 100,
                    dot = c.tertiary,
                    code = target.solutionCode,
                    host = host,
                    modifier = Modifier.weight(1f),
                )
                RenderPane(
                    label = stringResource(Res.string.pm_yours),
                    pct = matchPct.toInt(),
                    dot = c.primary,
                    code = renderCode,
                    host = host,
                    modifier = Modifier.weight(1f),
                )
            }

            compareMode == CompareMode.SideBySide -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                RenderPane(
                    label = stringResource(Res.string.pm_target),
                    pct = 100,
                    dot = c.tertiary,
                    code = target.solutionCode,
                    host = host,
                    modifier = Modifier.weight(1f),
                    heightDp = 440,
                )
                RenderPane(
                    label = stringResource(Res.string.pm_yours),
                    pct = matchPct.toInt(),
                    dot = c.primary,
                    code = renderCode,
                    host = host,
                    modifier = Modifier.weight(1f),
                    heightDp = 440,
                )
            }

            compareMode == CompareMode.Tint -> Box(Modifier.fillMaxWidth()) {
                RenderPane(
                    label = stringResource(Res.string.pm_yours),
                    pct = matchPct.toInt(),
                    dot = c.primary,
                    code = renderCode,
                    host = host,
                    modifier = Modifier.fillMaxWidth(),
                    heightDp = 440,
                )
                Box(
                    Modifier.fillMaxWidth().padding(top = 34.dp).height(440.dp)
                        .background(c.primary.copy(alpha = 0.18f)),
                )
            }

            else -> Box(Modifier.fillMaxWidth()) {
                RenderPane(
                    label = stringResource(Res.string.pm_yours),
                    pct = matchPct.toInt(),
                    dot = c.primary,
                    code = renderCode,
                    host = host,
                    modifier = Modifier.fillMaxWidth(),
                    heightDp = 440,
                )
                Box(Modifier.fillMaxWidth().alpha(0.45f)) {
                    RenderPane(
                        label = stringResource(Res.string.pm_target),
                        pct = 100,
                        dot = c.tertiary,
                        code = target.solutionCode,
                        host = host,
                        modifier = Modifier.fillMaxWidth(),
                        heightDp = 440,
                    )
                }
            }
        }

        // The editor, code pinned LTR inside the RTL page, with its file
        // header and the live match pill.
        Column(
            Modifier.fillMaxWidth().clip(PmStepShape).background(c.surfaceContainerLow)
                .border(1.dp, c.outlineVariant, PmStepShape),
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Symbol(CaSymbols.codeBlocks, contentDescription = null, size = 22.dp, tint = c.primary)
                LtrContent {
                    Text(
                        "MatchScreen.kt",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        color = c.onSurface,
                    )
                }
                Spacer(Modifier.weight(1f))
                Box(
                    Modifier.clip(RoundedCornerShape(999.dp)).background(c.primaryContainer)
                        .padding(horizontal = 12.dp, vertical = 5.dp),
                ) {
                    Text(
                        stringResource(Res.string.pm_match_pct, matchPct.toInt()),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = c.primary,
                    )
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(c.outlineVariant))
            LtrContent {
                Box(Modifier.fillMaxWidth().height(300.dp)) {
                    CodeEditor(
                        path = "MatchScreen.kt",
                        session = session,
                        backend = editorBackend,
                        modifier = Modifier.fillMaxSize(),
                        completionAutoPopup = true,
                    )
                }
            }
        }

        error?.let { ErrorCard(it) }

        QuietPillButton(stringResource(Res.string.pm_leave), onClick = { onLeave(match?.id) })
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun ProgressRow(
    label: String,
    pct: Double,
    bar: Color,
    pillContainer: Color,
    pillContent: Color,
) {
    val c = MaterialTheme.colorScheme
    val fraction by animateFloatAsState(
        targetValue = (pct / 100.0).toFloat().coerceIn(0f, 1f),
        animationSpec = tween(450, easing = FastOutSlowInEasing),
        label = "pmProgress",
    )
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                label,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = c.onSurface,
            )
            Box(
                Modifier.clip(RoundedCornerShape(999.dp)).background(pillContainer)
                    .padding(horizontal = 12.dp, vertical = 4.dp),
            ) {
                Text(
                    stringResource(Res.string.pm_pct, pct.toInt()),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = pillContent,
                )
            }
        }
        Box(
            Modifier.fillMaxWidth().height(10.dp)
                .clip(RoundedCornerShape(999.dp)).background(c.surfaceVariant),
        ) {
            Box(
                Modifier.fillMaxWidth(fraction).height(10.dp)
                    .clip(RoundedCornerShape(999.dp)).background(bar),
            )
        }
    }
}

@Composable
private fun CompareChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Box(
        Modifier.clip(RoundedCornerShape(999.dp))
            .background(if (selected) c.primary else c.surfaceContainerHigh)
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = if (selected) c.onPrimary else c.onSurfaceVariant,
        )
    }
}

/** One live render, through the existing Compose preview engine. */
@Composable
private fun RenderPane(
    label: String,
    pct: Int,
    dot: Color,
    code: String,
    host: ComposePreviewHost?,
    modifier: Modifier = Modifier,
    heightDp: Int = 300,
) {
    val c = MaterialTheme.colorScheme
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(dot))
            Text(
                label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = c.onSurfaceVariant,
            )
            Text(
                stringResource(Res.string.pm_pct, pct),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = dot,
            )
        }
        Box(
            Modifier.fillMaxWidth().height(heightDp.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(Color.White)
                .border(1.dp, c.outlineVariant, RoundedCornerShape(24.dp)),
        ) {
            if (host == null) {
                // No preview engine on this host: the target's name is all that
                // can honestly be shown; scoring still runs on the code.
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(label, color = Color(0xFF6B7280), style = MaterialTheme.typography.bodyMedium)
                }
            } else {
                MaterialTheme(colorScheme = lightColorScheme()) {
                    CompositionLocalProvider(LocalContentColor provides Color(0xFF1C1B1F)) {
                        host.LessonPreview(
                            code = code,
                            dark = false,
                            onProblems = {},
                            onBusy = {},
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PreviewMatchResult(
    backend: IdeBackend,
    result: PreviewMatchResultState,
    onRace: (UiPreviewMatch) -> Unit,
    onSearching: () -> Unit,
    onSolo: (Int, String?) -> Unit,
    onLobby: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = MaterialTheme.colorScheme
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val match = result.match
    val won = if (match != null) match.winner == "you" else result.soloWon
    val draw = match?.winner == "draw"

    Column(
        modifier.fillMaxSize().background(c.background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        PreviewMatchHeader(stringResource(Res.string.pm_title), onBack = onLobby)

        Column(
            Modifier.fillMaxWidth().clip(PmCardShape)
                .background(
                    Brush.verticalGradient(
                        listOf(
                            lerp(c.surfaceContainer, if (won) c.primary else c.tertiary, 0.32f),
                            c.surfaceContainerLow,
                        ),
                    ),
                )
                .padding(horizontal = 20.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                PhoneMockup(
                    fill = if (won) 1f else 0.55f, width = 84.dp,
                    rotation = if (rtl) 3f else -3f,
                )
                Box(
                    Modifier.size(54.dp).clip(CircleShape)
                        .background(if (won) c.primary else c.tertiary),
                    contentAlignment = Alignment.Center,
                ) {
                    Symbol(
                        if (won) CaSymbols.workspacePremium else CaSymbols.bolt,
                        contentDescription = null,
                        size = 36.dp,
                        tint = if (won) c.onPrimary else c.onTertiary,
                        filled = true,
                    )
                }
                PhoneMockup(
                    fill = if (won) 0.55f else 1f, width = 84.dp,
                    rotation = if (rtl) -3f else 3f,
                )
            }
            Text(
                when {
                    match == null && result.soloWon -> stringResource(Res.string.pm_solo_done)
                    won -> stringResource(Res.string.pm_you_win)
                    draw -> stringResource(Res.string.pm_draw)
                    else -> stringResource(Res.string.pm_you_lose)
                },
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = c.onSurface,
                textAlign = TextAlign.Center,
            )
            Text(
                when {
                    match == null && result.soloWon ->
                        stringResource(Res.string.pm_solo_done_body, formatClock(result.soloElapsedMs))
                    match == null ->
                        stringResource(Res.string.pm_best, result.soloBestPct.toInt())
                    match.finishReason == "time_up" || match.finishReason == "draw" ->
                        stringResource(Res.string.pm_result_time_up)
                    match.finishReason == "left" -> stringResource(Res.string.pm_result_left)
                    match.finishReason == "abandoned" -> stringResource(Res.string.pm_result_abandoned)
                    else -> stringResource(Res.string.pm_result_reached)
                },
                style = MaterialTheme.typography.bodyLarge,
                color = c.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (match != null) {
                    StatChip(
                        "${stringResource(Res.string.pm_you)} " +
                            stringResource(Res.string.pm_pct, match.yourPct.toInt()),
                        highlighted = true,
                    )
                    StatChip(
                        "${stringResource(Res.string.pm_opponent)} " +
                            stringResource(Res.string.pm_pct, match.opponentPct.toInt()),
                    )
                } else {
                    StatChip(
                        stringResource(Res.string.pm_best, result.soloBestPct.toInt()),
                        highlighted = true,
                    )
                }
                match?.ratingDelta?.let { delta ->
                    Box(
                        Modifier.clip(RoundedCornerShape(999.dp))
                            .background(if (delta >= 0) c.primaryContainer else c.errorContainer)
                            .padding(horizontal = 14.dp, vertical = 7.dp),
                    ) {
                        Text(
                            stringResource(
                                Res.string.pm_rating_change,
                                if (delta >= 0) "+$delta" else delta.toString(),
                            ),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = if (delta >= 0) c.primary else c.onErrorContainer,
                        )
                    }
                }
            }
        }

        error?.let { ErrorCard(it) }

        when {
            match != null && match.mode == "friend" -> BigPillButton(
                label = stringResource(Res.string.pm_rematch),
                container = c.primary,
                content = c.onPrimary,
                glyph = CaSymbols.bolt,
                enabled = !busy,
                busy = busy,
                onClick = {
                    if (busy) return@BigPillButton
                    busy = true
                    scope.launch {
                        val outcome = runCatching {
                            backend.challenges.previewMatchRematch(match.id, match.round)
                        }.getOrDefault(UiPreviewMatchOutcome(offline = true))
                        busy = false
                        val next = outcome.match
                        if (outcome.ok && next != null) onRace(next) else error = outcome.error
                    }
                },
            )

            match != null && match.mode == "ghost" -> BigPillButton(
                label = stringResource(Res.string.pm_play_again),
                container = c.primary,
                content = c.onPrimary,
                glyph = CaSymbols.bolt,
                enabled = !busy,
                busy = busy,
                onClick = {
                    if (busy) return@BigPillButton
                    busy = true
                    scope.launch {
                        val outcome = runCatching {
                            backend.challenges.previewMatchStartGhost(match.difficulty)
                        }.getOrDefault(UiPreviewMatchOutcome(offline = true))
                        busy = false
                        val next = outcome.match
                        if (outcome.ok && next != null) onRace(next) else error = outcome.error
                    }
                },
            )

            match != null -> BigPillButton(
                label = stringResource(Res.string.pm_play_again),
                container = c.primary,
                content = c.onPrimary,
                glyph = CaSymbols.bolt,
                enabled = !busy,
                busy = busy,
                onClick = {
                    if (busy) return@BigPillButton
                    busy = true
                    scope.launch {
                        val outcome = runCatching {
                            backend.challenges.previewMatchEnqueue(match.difficulty)
                        }.getOrDefault(UiPreviewMatchOutcome(offline = true))
                        busy = false
                        val next = outcome.match
                        if (outcome.ok && next != null) onRace(next)
                        else if (outcome.ok) onSearching()
                        else error = outcome.error
                    }
                },
            )

            else -> BigPillButton(
                label = stringResource(Res.string.pm_try_another),
                container = c.primary,
                content = c.onPrimary,
                glyph = CaSymbols.bolt,
                onClick = { onSolo(result.soloTarget?.difficulty ?: 1, result.soloTarget?.id) },
            )
        }
        QuietPillButton(stringResource(Res.string.pm_back_lobby), onClick = onLobby)
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun rankLabel(rank: String): String = stringResource(
    when (rank) {
        "silver" -> Res.string.pm_rank_silver
        "gold" -> Res.string.pm_rank_gold
        "platinum" -> Res.string.pm_rank_platinum
        "diamond" -> Res.string.pm_rank_diamond
        "master" -> Res.string.pm_rank_master
        "legend" -> Res.string.pm_rank_legend
        else -> Res.string.pm_rank_bronze
    },
)

/** The rank bands of 023_preview_match.sql, for the ring and the next-rank line. */
private data class RankBand(
    val fraction: Float,
    val nextRank: String?,
    val pointsToNext: Int,
)

private fun rankBand(rating: Int): RankBand {
    val bands = listOf(
        100 to "bronze",
        1150 to "silver",
        1300 to "gold",
        1450 to "platinum",
        1650 to "diamond",
        1900 to "master",
        2200 to "legend",
    )
    val index = bands.indexOfLast { rating >= it.first }.coerceAtLeast(0)
    val next = bands.getOrNull(index + 1) ?: return RankBand(1f, null, 0)
    val floor = bands[index].first
    val fraction = (rating - floor).toFloat() / (next.first - floor).toFloat()
    return RankBand(fraction.coerceIn(0f, 1f), next.second, next.first - rating)
}

@Composable
private fun difficultyLabel(difficulty: Int): String = stringResource(
    when (difficulty) {
        2 -> Res.string.pm_diff_medium
        3 -> Res.string.pm_diff_hard
        else -> Res.string.pm_diff_easy
    },
)

private fun formatClock(ms: Long): String {
    val totalSeconds = (ms / 1000).coerceAtLeast(0)
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return "$minutes:${seconds.toString().padStart(2, '0')}"
}

/**
 * The race editor's language services, routed to the Compose scratch the
 * lesson previews use. Standalone rather than a delegate: with no project
 * open, the real editor's methods raise "No project is open", and a race is
 * entered from Home where that is the normal state.
 */
private class PreviewMatchEditorBackend(private val real: IdeBackend) : IdeBackend by real {
    override val editor: EditorService = object : EditorService {
        override fun updateDocument(path: String, text: String) {}
        override fun saveFile(path: String, text: String) {}
        override suspend fun complete(path: String, text: String, offset: Int): UiCompletionResult =
            real.learn.complete("kotlin-compose", text, offset)
        override suspend fun analyze(path: String, text: String): List<UiDiagnostic> = emptyList()
    }
}
