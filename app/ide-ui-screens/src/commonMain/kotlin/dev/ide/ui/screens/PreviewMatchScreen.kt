package dev.ide.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.ide.ui.ComposePreviewHost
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
import dev.ide.ui.generated.resources.pm_create_code
import dev.ide.ui.generated.resources.pm_difficulty
import dev.ide.ui.generated.resources.pm_diff_easy
import dev.ide.ui.generated.resources.pm_diff_hard
import dev.ide.ui.generated.resources.pm_diff_medium
import dev.ide.ui.generated.resources.pm_draw
import dev.ide.ui.generated.resources.pm_ghost_opponent
import dev.ide.ui.generated.resources.pm_hold_compare
import dev.ide.ui.generated.resources.pm_home_body
import dev.ide.ui.generated.resources.pm_join
import dev.ide.ui.generated.resources.pm_leave
import dev.ide.ui.generated.resources.pm_match_pct
import dev.ide.ui.generated.resources.pm_offline_body
import dev.ide.ui.generated.resources.pm_offline_title
import dev.ide.ui.generated.resources.pm_opponent
import dev.ide.ui.generated.resources.pm_play
import dev.ide.ui.generated.resources.pm_play_again
import dev.ide.ui.generated.resources.pm_play_friend
import dev.ide.ui.generated.resources.pm_play_friend_body
import dev.ide.ui.generated.resources.pm_play_ranked
import dev.ide.ui.generated.resources.pm_play_ranked_body
import dev.ide.ui.generated.resources.pm_rank_bronze
import dev.ide.ui.generated.resources.pm_rank_diamond
import dev.ide.ui.generated.resources.pm_rank_gold
import dev.ide.ui.generated.resources.pm_rank_legend
import dev.ide.ui.generated.resources.pm_rank_master
import dev.ide.ui.generated.resources.pm_rank_platinum
import dev.ide.ui.generated.resources.pm_rank_silver
import dev.ide.ui.generated.resources.pm_rating
import dev.ide.ui.generated.resources.pm_rating_change
import dev.ide.ui.generated.resources.pm_record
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
import dev.ide.ui.generated.resources.pm_subtitle
import dev.ide.ui.generated.resources.pm_target
import dev.ide.ui.generated.resources.pm_title
import dev.ide.ui.generated.resources.pm_try_another
import dev.ide.ui.generated.resources.pm_waiting_friend
import dev.ide.ui.generated.resources.pm_you
import dev.ide.ui.generated.resources.pm_you_lose
import dev.ide.ui.generated.resources.pm_you_win
import dev.ide.ui.generated.resources.pm_your_code
import dev.ide.ui.generated.resources.pm_yours
import dev.ide.ui.icons.CaSymbols
import dev.ide.ui.platform.nowMillis
import dev.ide.ui.theme.Ca
import dev.ide.ui.theme.Symbol
import dev.ide.ui.theme.cardShape
import dev.ide.ui.theme.tonalPair
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/**
 * Preview Match: two players race to rebuild the same Compose screen, first
 * to a 95% match wins.
 *
 * The surfaces mirror the Challenges/Daily ones (tonal cards, the same header
 * and pill language), the renders are the existing Compose preview engine
 * through [host] (`LessonPreview`, the self-contained-snippet path), and the
 * match percentage is [PreviewMatchScoring] over the code being edited.
 * Ranked, friend and ghost races are the server's (023_preview_match.sql);
 * solo practice never leaves the device, which is also the honest fallback
 * when the server half cannot be reached or is not applied yet: the lobby
 * says so and solo still works.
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

/** The entry card, shared by Home and the Daily tab so both doors look alike. */
@Composable
fun PreviewMatchEntryCard(onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val pair = tonalPair(3)
    Row(
        modifier.fillMaxWidth().clip(cardShape(3)).background(pair.container)
            .clickable { onOpen() }.padding(20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            Modifier.size(48.dp).clip(CircleShape).background(pair.onContainer.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            Symbol(CaSymbols.bolt, contentDescription = null, size = 26.dp, tint = pair.onContainer, filled = true)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                stringResource(Res.string.pm_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = pair.onContainer,
            )
            Text(
                stringResource(Res.string.pm_home_body),
                style = MaterialTheme.typography.bodyMedium,
                color = pair.onContainer.copy(alpha = 0.75f),
            )
        }
        Text(
            stringResource(Res.string.pm_play),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = pair.onContainer,
        )
        Symbol(CaSymbols.chevronRight, contentDescription = null, size = 20.dp, tint = pair.onContainer)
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
    val scope = rememberCoroutineScope()
    var difficulty by remember { mutableStateOf(1) }
    var profile by remember { mutableStateOf<UiPreviewMatchProfile?>(null) }
    var offline by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var joinCode by remember { mutableStateOf("") }

    LaunchedEffect(signedIn) {
        if (!signedIn) return@LaunchedEffect
        val outcome = runCatching { backend.challenges.previewMatchMe() }
            .getOrDefault(UiPreviewMatchOutcome(offline = true))
        profile = outcome.profile
        offline = outcome.offline
        if (!outcome.ok && !outcome.offline) error = outcome.error
    }

    fun act(call: suspend () -> UiPreviewMatchOutcome, then: (UiPreviewMatchOutcome) -> Unit) {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            val outcome = runCatching { call() }.getOrDefault(UiPreviewMatchOutcome(offline = true))
            busy = false
            offline = outcome.offline
            if (outcome.ok) then(outcome) else error = outcome.error
        }
    }

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Symbol(
                CaSymbols.arrowBack,
                contentDescription = stringResource(Res.string.back),
                size = 24.dp,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.clickable { onExit() },
            )
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(Res.string.pm_title),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    stringResource(Res.string.pm_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.outline,
                )
            }
        }

        profile?.let { p ->
            val pair = tonalPair(0)
            Row(
                Modifier.fillMaxWidth().clip(cardShape(0)).background(pair.container).padding(18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Symbol(
                    CaSymbols.workspacePremium, contentDescription = null, size = 30.dp,
                    tint = pair.onContainer, filled = true,
                )
                Column(Modifier.weight(1f)) {
                    Text(
                        rankLabel(p.rank),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = pair.onContainer,
                    )
                    Text(
                        stringResource(Res.string.pm_record, p.wins, p.losses, p.draws),
                        style = MaterialTheme.typography.bodySmall,
                        color = pair.onContainer.copy(alpha = 0.75f),
                    )
                }
                Text(
                    stringResource(Res.string.pm_rating, p.rating),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = pair.onContainer,
                )
            }
        }

        if (!signedIn) {
            LobbyCard(1, stringResource(Res.string.pm_sign_in_title), stringResource(Res.string.pm_sign_in_body)) {
                Button(onClick = onSignIn) { Text(stringResource(Res.string.pm_sign_in)) }
            }
        } else if (offline) {
            LobbyCard(2, stringResource(Res.string.pm_offline_title), stringResource(Res.string.pm_offline_body)) {}
        }

        Text(
            stringResource(Res.string.pm_difficulty),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            for (d in 1..3) {
                val selected = difficulty == d
                val pair = tonalPair(d)
                Box(
                    Modifier.weight(1f).clip(RoundedCornerShape(Ca.radius.pill))
                        .background(if (selected) pair.container else MaterialTheme.colorScheme.surfaceVariant)
                        .border(
                            1.dp,
                            if (selected) pair.onContainer.copy(alpha = 0.4f) else Color.Transparent,
                            RoundedCornerShape(Ca.radius.pill),
                        )
                        .clickable { difficulty = d }
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        difficultyLabel(d),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = if (selected) pair.onContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        LobbyCard(3, stringResource(Res.string.pm_play_ranked), stringResource(Res.string.pm_play_ranked_body)) {
            Button(
                onClick = {
                    if (!signedIn) onSignIn() else act({ backend.challenges.previewMatchEnqueue(difficulty) }) { o ->
                        val m = o.match; if (m != null) onRace(m) else onSearching()
                    }
                },
                enabled = !busy,
            ) { Text(stringResource(Res.string.pm_play_ranked)) }
        }

        LobbyCard(4, stringResource(Res.string.pm_play_friend), stringResource(Res.string.pm_play_friend_body)) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(
                    onClick = {
                        if (!signedIn) onSignIn() else act({ backend.challenges.previewMatchCreateFriend() }) { o ->
                            val code = o.code
                            val match = o.match
                            if (code != null && match != null) onWaitingFriend(code, match)
                        }
                    },
                    enabled = !busy,
                ) { Text(stringResource(Res.string.pm_create_code)) }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedTextField(
                        value = joinCode,
                        onValueChange = { joinCode = it.uppercase().filter { c -> c.isLetterOrDigit() }.take(6) },
                        label = { Text(stringResource(Res.string.pm_code_hint)) },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    Button(
                        onClick = {
                            if (!signedIn) onSignIn() else act(
                                { backend.challenges.previewMatchJoinFriend(joinCode) },
                            ) { o -> o.match?.let(onRace) }
                        },
                        enabled = !busy && joinCode.length == 6,
                    ) { Text(stringResource(Res.string.pm_join)) }
                }
            }
        }

        LobbyCard(5, stringResource(Res.string.pm_solo), stringResource(Res.string.pm_solo_body)) {
            OutlinedButton(onClick = { onSolo(difficulty) }) {
                Text(stringResource(Res.string.pm_solo))
            }
        }

        error?.let {
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        }
        if (busy) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
            ) { CircularProgressIndicator(strokeWidth = 3.dp, modifier = Modifier.size(26.dp)) }
        }
    }
}

@Composable
private fun LobbyCard(
    tone: Int,
    title: String,
    body: String,
    content: @Composable () -> Unit,
) {
    val pair = tonalPair(tone)
    Column(
        Modifier.fillMaxWidth().clip(cardShape(tone)).background(pair.container).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = pair.onContainer,
        )
        Text(body, style = MaterialTheme.typography.bodyMedium, color = pair.onContainer.copy(alpha = 0.78f))
        content()
    }
}

@Composable
private fun PreviewMatchSearching(
    backend: IdeBackend,
    onMatched: (UiPreviewMatch) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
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
        modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        CircularProgressIndicator(strokeWidth = 4.dp, modifier = Modifier.size(44.dp))
        Spacer(Modifier.height(20.dp))
        Text(
            stringResource(Res.string.pm_searching),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            if (waited >= 8 && ghostAvailable) {
                stringResource(Res.string.pm_searching_ghost)
            } else {
                stringResource(Res.string.pm_searching_body)
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.outline,
        )
        Spacer(Modifier.height(24.dp))
        OutlinedButton(onClick = onCancel) { Text(stringResource(Res.string.pm_cancel)) }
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
    Column(
        modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            stringResource(Res.string.pm_your_code),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.outline,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            code,
            style = MaterialTheme.typography.displayMedium,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(12.dp))
        Text(
            stringResource(Res.string.pm_share_code_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.outline,
        )
        Spacer(Modifier.height(18.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            CircularProgressIndicator(strokeWidth = 3.dp, modifier = Modifier.size(20.dp))
            Text(stringResource(Res.string.pm_waiting_friend), color = MaterialTheme.colorScheme.onSurface)
        }
        Spacer(Modifier.height(24.dp))
        OutlinedButton(onClick = onCancel) { Text(stringResource(Res.string.pm_cancel)) }
    }
}

private enum class CompareMode { SideBySide, Tint, Overlay }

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
        Column(
            modifier.fillMaxSize().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                stringResource(Res.string.pm_offline_title),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(10.dp))
            Text(
                stringResource(Res.string.pm_offline_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.outline,
            )
            Spacer(Modifier.height(20.dp))
            Button(onClick = { onLeave(match?.id) }) { Text(stringResource(Res.string.pm_back_lobby)) }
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

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(target.title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    when {
                        match == null -> stringResource(Res.string.pm_solo)
                        match.mode == "friend" -> stringResource(Res.string.pm_round, match.round)
                        match.mode == "ghost" -> stringResource(Res.string.pm_ghost_opponent)
                        else -> match.opponentHandle?.let { "@$it" }
                            ?: stringResource(Res.string.pm_opponent)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.outline,
                )
            }
            Text(
                formatClock(remainingMs),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                color = if (remainingMs < 30_000) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.onSurface,
            )
        }

        ProgressRow(
            label = stringResource(Res.string.pm_you),
            pct = matchPct,
            tone = 0,
        )
        if (match != null) {
            ProgressRow(
                label = if (match.mode == "ghost") {
                    stringResource(Res.string.pm_ghost_opponent)
                } else {
                    match.opponentHandle?.let { "@$it" } ?: stringResource(Res.string.pm_opponent)
                },
                pct = opponentPct,
                tone = 2,
            )
        }

        // Hold to compare: the renders swap to the chosen comparison while the
        // button is held, and back to your screen alone when released.
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CompareChip(stringResource(Res.string.pm_compare_side), compareMode == CompareMode.SideBySide) {
                compareMode = CompareMode.SideBySide
            }
            CompareChip(stringResource(Res.string.pm_compare_tint), compareMode == CompareMode.Tint) {
                compareMode = CompareMode.Tint
            }
            CompareChip(stringResource(Res.string.pm_compare_overlay), compareMode == CompareMode.Overlay) {
                compareMode = CompareMode.Overlay
            }
            Spacer(Modifier.weight(1f))
            Box(
                Modifier.clip(RoundedCornerShape(Ca.radius.pill))
                    .background(tonalPair(3).container)
                    .pointerInput(Unit) {
                        detectTapGestures(onPress = {
                            holding = true
                            tryAwaitRelease()
                            holding = false
                        })
                    }
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            ) {
                Text(
                    stringResource(Res.string.pm_hold_compare),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = tonalPair(3).onContainer,
                )
            }
        }

        when {
            !holding -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                RenderPane(
                    label = stringResource(Res.string.pm_target),
                    code = target.solutionCode,
                    host = host,
                    modifier = Modifier.weight(1f),
                )
                RenderPane(
                    label = stringResource(Res.string.pm_yours),
                    code = renderCode,
                    host = host,
                    modifier = Modifier.weight(1f),
                )
            }

            compareMode == CompareMode.SideBySide -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                RenderPane(
                    label = stringResource(Res.string.pm_target),
                    code = target.solutionCode,
                    host = host,
                    modifier = Modifier.weight(1f),
                    heightDp = 440,
                )
                RenderPane(
                    label = stringResource(Res.string.pm_yours),
                    code = renderCode,
                    host = host,
                    modifier = Modifier.weight(1f),
                    heightDp = 440,
                )
            }

            compareMode == CompareMode.Tint -> Box(Modifier.fillMaxWidth()) {
                RenderPane(
                    label = stringResource(Res.string.pm_yours),
                    code = renderCode,
                    host = host,
                    modifier = Modifier.fillMaxWidth(),
                    heightDp = 440,
                )
                Box(
                    Modifier.fillMaxWidth().height(440.dp)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)),
                )
            }

            else -> Box(Modifier.fillMaxWidth()) {
                RenderPane(
                    label = stringResource(Res.string.pm_yours),
                    code = renderCode,
                    host = host,
                    modifier = Modifier.fillMaxWidth(),
                    heightDp = 440,
                )
                Box(Modifier.fillMaxWidth().alpha(0.45f)) {
                    RenderPane(
                        label = stringResource(Res.string.pm_target),
                        code = target.solutionCode,
                        host = host,
                        modifier = Modifier.fillMaxWidth(),
                        heightDp = 440,
                    )
                }
            }
        }

        Text(
            stringResource(Res.string.pm_match_pct, matchPct.toInt()),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
        )

        Box(
            Modifier.fillMaxWidth().height(300.dp).clip(RoundedCornerShape(Ca.radius.md))
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(Ca.radius.md)),
        ) {
            CodeEditor(
                path = "MatchScreen.kt",
                session = session,
                backend = editorBackend,
                modifier = Modifier.fillMaxSize(),
                completionAutoPopup = true,
            )
        }

        error?.let {
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        }

        OutlinedButton(onClick = { onLeave(match?.id) }) {
            Text(stringResource(Res.string.pm_leave))
        }
    }
}

@Composable
private fun ProgressRow(label: String, pct: Double, tone: Int) {
    val pair = tonalPair(tone)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
            Text(
                stringResource(Res.string.pm_match_pct, pct.toInt()),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = pair.onContainer,
            )
        }
        LinearProgressIndicator(
            progress = { (pct / 100.0).toFloat().coerceIn(0f, 1f) },
            color = pair.onContainer,
            trackColor = pair.container,
            modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(Ca.radius.pill)),
        )
    }
}

@Composable
private fun CompareChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val pair = tonalPair(1)
    Box(
        Modifier.clip(RoundedCornerShape(Ca.radius.pill))
            .background(if (selected) pair.container else MaterialTheme.colorScheme.surfaceVariant)
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = if (selected) pair.onContainer else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** One live render, through the existing Compose preview engine. */
@Composable
private fun RenderPane(
    label: String,
    code: String,
    host: ComposePreviewHost?,
    modifier: Modifier = Modifier,
    heightDp: Int = 300,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.outline,
        )
        Box(
            Modifier.fillMaxWidth().height(heightDp.dp).clip(RoundedCornerShape(Ca.radius.lg))
                .background(Color.White)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(Ca.radius.lg)),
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
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val match = result.match
    val won = if (match != null) match.winner == "you" else result.soloWon
    val draw = match?.winner == "draw"
    val pair = tonalPair(if (won) 1 else 2)

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Spacer(Modifier.height(24.dp))
        Box(
            Modifier.size(84.dp).clip(CircleShape).background(pair.container),
            contentAlignment = Alignment.Center,
        ) {
            Symbol(
                if (won) CaSymbols.workspacePremium else CaSymbols.bolt,
                contentDescription = null,
                size = 44.dp,
                tint = pair.onContainer,
                filled = true,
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
            color = MaterialTheme.colorScheme.onSurface,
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
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.outline,
        )
        match?.ratingDelta?.let { delta ->
            Text(
                stringResource(
                    Res.string.pm_rating_change,
                    if (delta >= 0) "+$delta" else delta.toString(),
                ),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = pair.onContainer,
            )
        }
        error?.let {
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        }
        Spacer(Modifier.height(10.dp))
        when {
            match != null && match.mode == "friend" -> Button(
                onClick = {
                    if (busy) return@Button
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
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(Res.string.pm_rematch)) }

            match != null && match.mode == "ghost" -> Button(
                onClick = {
                    if (busy) return@Button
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
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(Res.string.pm_play_again)) }

            match != null -> Button(
                onClick = {
                    if (busy) return@Button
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
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(Res.string.pm_play_again)) }

            else -> Button(
                onClick = { onSolo(result.soloTarget?.difficulty ?: 1, result.soloTarget?.id) },
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(Res.string.pm_try_another)) }
        }
        OutlinedButton(onClick = onLobby, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(Res.string.pm_back_lobby))
        }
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
