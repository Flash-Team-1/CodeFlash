package dev.ide.ui.screens

import dev.ide.ui.itemsKeyed
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.dp
import dev.ide.ui.IdeUiState
import dev.ide.ui.OpenFile
import dev.ide.ui.backend.UiHistoryVersion
import dev.ide.ui.editor.core.LineChange
import dev.ide.ui.editor.core.lineChanges
import dev.ide.ui.generated.resources.Res
import dev.ide.ui.generated.resources.history_back
import dev.ide.ui.generated.resources.history_empty
import dev.ide.ui.generated.resources.history_restore
import dev.ide.ui.generated.resources.history_same
import dev.ide.ui.generated.resources.history_title
import dev.ide.ui.generated.resources.history_you
import dev.ide.ui.generated.resources.team_history_author
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import dev.ide.ui.generated.resources.notif_days
import dev.ide.ui.generated.resources.notif_hours
import dev.ide.ui.generated.resources.notif_just_now
import dev.ide.ui.generated.resources.notif_minutes
import dev.ide.ui.theme.Ide
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Clock

/**
 * Local history for the active file: every version of it, newest first — local versions (recorded
 * automatically on each settled edit, saved or not) merged in time order with the team's shared versions
 * (who authored each, from the server), the same edit kept once. Picking one shows what changed between it
 * and the buffer now (lines the version had in red, lines the buffer has now in green), and Restore puts
 * that version back as one undoable edit (a team version restores as a new shared edit op).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LocalHistorySheet(state: IdeUiState, file: OpenFile, onDismiss: () -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var versions by remember(file.path) { mutableStateOf<List<UiHistoryVersion>?>(null) }
    var teamVersions by remember(file.path) {
        mutableStateOf<List<dev.ide.ui.backend.UiTeamHistoryEntry>>(emptyList())
    }
    var picked by remember(file.path) { mutableStateOf<UiHistoryVersion?>(null) }
    var pickedTeam by remember(file.path) {
        mutableStateOf<dev.ide.ui.backend.UiTeamHistoryEntry?>(null)
    }
    var pickedText by remember(file.path) { mutableStateOf<String?>(null) }
    // Load, then keep refreshing while the sheet is open: the edit the user just typed may still be
    // debouncing locally or submitting to the team when the sheet opens, and its version must appear here
    // without closing and reopening. Opening also flushes both debounces, so it lands at once. This loop
    // is the fix for "I typed //Naruto and Local History says Nothing saved yet": the local list was empty
    // (nothing had been SAVED), which hid the team versions behind the empty message, and neither list
    // ever refreshed.
    LaunchedEffect(file.path) {
        state.backend.team.flushPendingEdits()
        while (true) {
            versions = state.backend.editor.localHistory(file.path)
            if (state.backend.team.session.value.active) {
                state.backend.team.history(file.path).value?.let { teamVersions = it }
            }
            delay(2_000)
        }
    }
    // One effect for both pick kinds: two effects writing pickedText raced, and picking a team version
    // could be blanked by the local effect re-running with picked == null.
    LaunchedEffect(picked, pickedTeam) {
        pickedText = when {
            pickedTeam != null -> state.backend.team.historyText(pickedTeam!!.id).value
            picked != null -> state.backend.editor.localHistoryText(file.path, picked!!.id)
            else -> null
        }
    }
    // Merged, deduplicated, newest first. A local version and a team version are the same edit when the
    // team entry is mine (or carries my label), the size matches exactly, and they landed within a few
    // minutes of each other (local debounce + submit vs the server clock) — the team entry wins, it is
    // the one every member sees. A teammate's version is never deduplicated against a local one.
    val merged = remember(versions, teamVersions) {
        val local = versions.orEmpty().filter { v ->
            teamVersions.none { t ->
                (t.mine || (v.authorLabel != null && t.authorLabel == v.authorLabel)) &&
                    t.sizeChars.toLong() == v.sizeChars &&
                    t.createdAtMs != null &&
                    kotlin.math.abs(t.createdAtMs - v.timeMs) <= 180_000
            }
        }
        val entries = mutableListOf<HistoryEntry>()
        teamVersions.forEach { entries += HistoryEntry.Team(it) }
        local.forEach { entries += HistoryEntry.Local(it) }
        entries.sortedByDescending { it.timeMs }
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
            Row(
                Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(Res.string.history_title), style = MaterialTheme.typography.headlineSmall)
                    Text(file.name, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                val p = picked
                val pt = pickedTeam
                if (pt != null) {
                    TextButton(onClick = { pickedTeam = null; pickedText = null }) {
                        Text(stringResource(Res.string.history_back))
                    }
                    TextButton(onClick = {
                        kotlinx.coroutines.MainScope().launch {
                            state.backend.team.historyRestore(pt.id)
                        }
                        onDismiss()
                    }) { Text(stringResource(Res.string.history_restore)) }
                } else if (p != null) {
                    TextButton(onClick = { picked = null }) { Text(stringResource(Res.string.history_back)) }
                    val text = pickedText
                    TextButton(
                        enabled = text != null,
                        onClick = {
                            val s = file.session
                            if (text != null) s.replaceRange(0, s.doc.length, text, TextRange(s.selection.start.coerceAtMost(text.length)))
                            onDismiss()
                        },
                    ) { Text(stringResource(Res.string.history_restore)) }
                }
            }
            HorizontalDivider()
            if (pickedTeam != null || picked != null) {
                val old = pickedText
                if (old != null) VersionDiff(old, file.session.doc.text)
            } else if (versions == null && teamVersions.isEmpty()) {
                // Still loading the first read.
            } else if (merged.isEmpty()) {
                Text(
                    stringResource(Res.string.history_empty),
                    Modifier.padding(24.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                LazyColumn(Modifier.heightIn(max = 520.dp)) {
                    itemsKeyed(merged, key = { it.key }) { entry ->
                        when (entry) {
                            is HistoryEntry.Team -> HistoryRow(
                                state = state,
                                authorLabel = stringResource(Res.string.team_history_author, entry.version.authorLabel),
                                avatarName = entry.version.authorLabel,
                                avatarUrl = entry.version.avatarUrl,
                                role = entry.version.authorRole,
                                timeMs = entry.version.createdAtMs,
                                timeFallback = entry.version.createdAt,
                                fileName = file.name,
                                sizeChars = entry.version.sizeChars.toLong(),
                                onClick = { pickedTeam = entry.version },
                            )
                            is HistoryEntry.Local -> HistoryRow(
                                state = state,
                                authorLabel = entry.version.authorLabel
                                    ?.let { stringResource(Res.string.team_history_author, it) }
                                    ?: stringResource(Res.string.history_you),
                                avatarName = entry.version.authorLabel ?: stringResource(Res.string.history_you),
                                avatarUrl = entry.version.authorAvatarUrl,
                                role = entry.version.authorRole,
                                timeMs = entry.version.timeMs,
                                timeFallback = null,
                                fileName = entry.version.relPath?.substringAfterLast('/') ?: file.name,
                                sizeChars = entry.version.sizeChars,
                                onClick = { picked = entry.version },
                            )
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    }
                }
            }
        }
    }
}

/** One row of the merged history: a shared team version or a version kept on this device. */
private sealed interface HistoryEntry {
    val key: String
    val timeMs: Long

    data class Team(val version: dev.ide.ui.backend.UiTeamHistoryEntry) : HistoryEntry {
        override val key: String get() = "team-${version.id}"
        override val timeMs: Long get() = version.createdAtMs ?: 0L
    }

    data class Local(val version: UiHistoryVersion) : HistoryEntry {
        override val key: String get() = "local-${version.id}"
        override val timeMs: Long get() = version.timeMs
    }
}

/** An attributed version row, in the sheet's original size: avatar, author, role · time · file, size. */
@Composable
private fun HistoryRow(
    state: IdeUiState,
    authorLabel: String,
    avatarName: String,
    avatarUrl: String?,
    role: String?,
    timeMs: Long?,
    timeFallback: String?,
    fileName: String,
    sizeChars: Long,
    onClick: () -> Unit,
) {
    Column(
        Modifier.fillMaxWidth().clickable(onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ProfileAvatar(
                backend = state.backend,
                name = avatarName.removePrefix("@"),
                avatarUrl = avatarUrl,
                size = 28.dp,
            )
            Spacer(Modifier.size(10.dp))
            Column(Modifier.weight(1f)) {
                Text(authorLabel, style = MaterialTheme.typography.bodyLarge)
                val parts = buildList {
                    if (role != null) add(roleLabel(role))
                    if (timeMs != null) add(ago(timeMs)) else timeFallback?.let { add(it) }
                    add(fileName)
                }
                Text(
                    parts.joinToString(" · "),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                "${(sizeChars + 512) / 1024} KB".takeIf { sizeChars >= 1024 } ?: "$sizeChars B",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** The stretches that differ between [version] and [now], each with a line of context either side. */
@Composable
private fun VersionDiff(version: String, now: String) {
    var changes by remember(version, now) { mutableStateOf<List<LineChange>?>(null) }
    LaunchedEffect(version, now) { changes = withContext(Dispatchers.Default) { lineChanges(version, now) } }
    val list = changes ?: return
    if (list.isEmpty()) {
        Text(stringResource(Res.string.history_same), Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    val oldLines = remember(version) { version.split('\n') }
    val newLines = remember(now) { now.split('\n') }
    val removed = Ide.colors.gitDeleted.copy(alpha = 0.16f)
    val added = Ide.colors.gitAdded.copy(alpha = 0.16f)
    // Inside a sideways scroll a row cannot fill the width, so each is given the sheet's width as its minimum:
    // the red and green bands then run edge to edge however short their line.
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val rowMin = maxWidth
        Column(
            Modifier.fillMaxWidth().heightIn(max = 560.dp).verticalScroll(rememberScrollState()).horizontalScroll(rememberScrollState())
                .padding(vertical = 8.dp),
        ) {
            for (c in list) {
                val context = (c.oldStart - 1).takeIf { it >= 0 }
                if (context != null) DiffLine(" ", oldLines[context], null, rowMin)
                for (i in c.oldStart until c.oldEnd) DiffLine("-", oldLines[i], removed, rowMin)
                for (i in c.newStart until c.newEnd) DiffLine("+", newLines[i], added, rowMin)
                Text("⋯", Modifier.padding(horizontal = 16.dp, vertical = 2.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun DiffLine(sign: String, text: String, background: androidx.compose.ui.graphics.Color?, minWidth: androidx.compose.ui.unit.Dp) {
    Row(
        Modifier.widthIn(min = minWidth).then(if (background != null) Modifier.background(background) else Modifier).padding(horizontal = 16.dp, vertical = 1.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(sign, style = Ide.type.codeSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text, style = Ide.type.codeSmall, color = MaterialTheme.colorScheme.onSurface, softWrap = false)
    }
}

@Composable
private fun ago(timeMs: Long): String {
    val minutes = ((Clock.System.now().toEpochMilliseconds() - timeMs).coerceAtLeast(0)) / 60_000
    return when {
        minutes < 1 -> stringResource(Res.string.notif_just_now)
        minutes < 60 -> stringResource(Res.string.notif_minutes, minutes.toInt())
        minutes < 60 * 24 -> stringResource(Res.string.notif_hours, (minutes / 60).toInt())
        else -> stringResource(Res.string.notif_days, (minutes / (60 * 24)).toInt())
    }
}
