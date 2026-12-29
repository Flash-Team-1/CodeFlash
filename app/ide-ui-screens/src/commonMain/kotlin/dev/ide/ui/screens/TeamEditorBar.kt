package dev.ide.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.ide.ui.backend.IdeBackend
import dev.ide.ui.backend.UiTeamComment
import dev.ide.ui.backend.UiTeamSessionState
import dev.ide.ui.components.Chip
import dev.ide.ui.dialog.AlertDialog
import dev.ide.ui.generated.resources.Res
import dev.ide.ui.generated.resources.team_add_comment
import dev.ide.ui.generated.resources.team_cancel
import dev.ide.ui.generated.resources.team_comment_hint
import dev.ide.ui.generated.resources.team_comments
import dev.ide.ui.generated.resources.team_connected
import dev.ide.ui.generated.resources.team_disconnected
import dev.ide.ui.generated.resources.team_follow
import dev.ide.ui.generated.resources.team_offline_pending
import dev.ide.ui.generated.resources.team_presence_following
import dev.ide.ui.generated.resources.team_reopen
import dev.ide.ui.generated.resources.team_resolve
import dev.ide.ui.generated.resources.team_resolved
import dev.ide.ui.generated.resources.team_unfollow
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/**
 * The team presence bar over the editor while a shared project is open:
 * teammate avatars/names (tap to follow), connection + offline-queue state,
 * and the line-comments entry. Drawn only during an active team session.
 */
@Composable
internal fun TeamEditorBar(
    backend: IdeBackend,
    session: UiTeamSessionState,
    activePath: String?,
    caretLine: Int,
    modifier: Modifier = Modifier,
) {
    if (!session.active) return
    var commentsOpen by remember { mutableStateOf(false) }
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            session.presence.forEach { person ->
                val following = session.followingUserId == person.userId
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable {
                            backend.team.follow(if (following) null else person.userId)
                        }
                        .padding(end = 6.dp),
                ) {
                    Box(
                        Modifier.size(26.dp).clip(CircleShape)
                            .background(parseTeamColor(person.color)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            person.label.removePrefix("@").take(1).uppercase(),
                            color = Color.White,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                    Text(
                        if (following) {
                            stringResource(Res.string.team_presence_following, person.label)
                        } else {
                            person.label
                        },
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }
            Spacer(Modifier.weight(1f))
            when {
                session.pendingOffline -> Chip(stringResource(Res.string.team_offline_pending))
                session.connected -> Chip(stringResource(Res.string.team_connected))
                else -> Chip(stringResource(Res.string.team_disconnected))
            }
            if (session.followingUserId != null) {
                TextButton(onClick = { backend.team.follow(null) }) {
                    Text(stringResource(Res.string.team_unfollow))
                }
            }
            TextButton(onClick = { commentsOpen = true }) {
                Text(stringResource(Res.string.team_comments))
            }
        }
    }
    if (commentsOpen && activePath != null) {
        TeamCommentsDialog(
            backend = backend,
            path = activePath,
            caretLine = caretLine,
            onDismiss = { commentsOpen = false },
        )
    }
}

/** Line comments for the open file: read, add at the caret line (mentions notify), resolve/reopen. */
@Composable
private fun TeamCommentsDialog(
    backend: IdeBackend,
    path: String,
    caretLine: Int,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var epoch by remember { mutableStateOf(0) }
    var comments by remember { mutableStateOf<List<UiTeamComment>>(emptyList()) }
    var draft by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(path, epoch) {
        comments = backend.team.comments(path).value.orEmpty()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.team_comments)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                error?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                LazyColumn(Modifier.heightIn(max = 320.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(comments, key = { it.commentId }) { comment ->
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    "${comment.authorLabel} · ${comment.path}:${comment.line}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f),
                                )
                                if (comment.resolved) {
                                    Chip(stringResource(Res.string.team_resolved))
                                    TextButton(onClick = {
                                        scope.launch {
                                            error = backend.team.resolveComment(comment.commentId, false)
                                            epoch++
                                        }
                                    }) { Text(stringResource(Res.string.team_reopen)) }
                                } else {
                                    TextButton(onClick = {
                                        scope.launch {
                                            error = backend.team.resolveComment(comment.commentId, true)
                                            epoch++
                                        }
                                    }) { Text(stringResource(Res.string.team_resolve)) }
                                }
                            }
                            // Markdown + fenced code (syntax-highlighted, copyable),
                            // same renderer as the team discussion.
                            TeamMarkdownBody(comment.body)
                        }
                    }
                }
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    label = { Text(stringResource(Res.string.team_comment_hint, caretLine)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedButton(
                    enabled = draft.isNotBlank(),
                    onClick = {
                        val body = draft.trim()
                        draft = ""
                        scope.launch {
                            error = backend.team.addComment(path, caretLine, body)
                            epoch++
                        }
                    },
                ) { Text(stringResource(Res.string.team_add_comment)) }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(Res.string.team_cancel)) }
        },
    )
}
