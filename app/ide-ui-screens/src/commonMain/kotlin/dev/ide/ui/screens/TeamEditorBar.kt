package dev.ide.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.ide.ui.LtrContent
import dev.ide.ui.backend.IdeBackend
import dev.ide.ui.backend.UiTeamComment
import dev.ide.ui.backend.UiTeamSessionState
import dev.ide.ui.components.MonoChip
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
import dev.ide.ui.icons.CaSymbols
import dev.ide.ui.theme.Symbol
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/**
 * The team presence bar over the editor while a shared project is open:
 * teammate avatars/names (tap to follow), connection + offline-queue state,
 * and the line-comments entry. Drawn only during an active team session.
 *
 * A slate pill bar in the app's design language: each teammate is a chip
 * ringed in their cursor colour (the colour their caret wears in the
 * editor), the followed teammate fills teal, connection state is a dotted
 * tonal chip, and comments is the purple secondary pill.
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
    val c = MaterialTheme.colorScheme
    Surface(color = c.background, modifier = modifier.fillMaxWidth()) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(c.surfaceContainer)
                .border(1.dp, c.outlineVariant, RoundedCornerShape(24.dp))
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                session.presence.forEach { person ->
                    val following = session.followingUserId == person.userId
                    val cursorColor = parseTeamColor(person.color)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(
                                if (following) c.primaryContainer else c.surfaceContainerHigh,
                            )
                            .border(
                                1.dp,
                                if (following) c.primary else c.outlineVariant,
                                CircleShape,
                            )
                            .clickable {
                                backend.team.follow(if (following) null else person.userId)
                            }
                            .padding(start = 4.dp, end = 12.dp, top = 4.dp, bottom = 4.dp),
                    ) {
                        // The avatar wears the teammate's cursor colour as
                        // its ring, so bar and caret read as one person.
                        Box(
                            Modifier.size(30.dp)
                                .border(2.dp, cursorColor, CircleShape)
                                .clip(CircleShape)
                                .background(cursorColor),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                person.label.removePrefix("@").take(1).uppercase()
                                    .ifEmpty { "?" },
                                color = Color.White,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        Column {
                            Text(
                                if (following) {
                                    stringResource(
                                        Res.string.team_presence_following, person.label,
                                    )
                                } else {
                                    person.label
                                },
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (following) {
                                    c.onPrimaryContainer
                                } else {
                                    c.onSurface
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            person.path?.let { path ->
                                // A path is machine text: LTR in every locale.
                                LtrContent {
                                    Text(
                                        path,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = c.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                        if (following) {
                            Symbol(
                                CaSymbols.visibility, contentDescription = null, size = 17.dp,
                                tint = c.onPrimaryContainer, filled = true,
                            )
                        }
                    }
                }
                if (session.presence.isEmpty()) {
                    TeamChip(
                        stringResource(Res.string.team_follow),
                        glyph = CaSymbols.person,
                    )
                }
            }
            val (statusText, statusContainer, statusContent, dot) = when {
                session.pendingOffline -> StatusChip(
                    stringResource(Res.string.team_offline_pending),
                    c.tertiaryContainer, c.onTertiaryContainer, c.tertiary,
                )
                session.connected -> StatusChip(
                    stringResource(Res.string.team_connected),
                    c.primaryContainer, c.onPrimaryContainer, c.primary,
                )
                else -> StatusChip(
                    stringResource(Res.string.team_disconnected),
                    c.errorContainer, c.onErrorContainer, c.error,
                )
            }
            Surface(shape = CircleShape, color = statusContainer, contentColor = statusContent) {
                Row(
                    Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(dot))
                    Text(
                        statusText,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
            if (session.followingUserId != null) {
                TeamTonalPill(
                    label = stringResource(Res.string.team_unfollow),
                    glyph = CaSymbols.close,
                    onClick = { backend.team.follow(null) },
                )
            }
            TeamPill(
                label = stringResource(Res.string.team_comments),
                glyph = CaSymbols.forum,
                fill = c.secondary,
                content = c.onSecondary,
                height = 42.dp,
                onClick = { commentsOpen = true },
            )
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

private data class StatusChip(
    val text: String,
    val container: Color,
    val content: Color,
    val dot: Color,
)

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
    var loaded by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val c = MaterialTheme.colorScheme

    LaunchedEffect(path, epoch) {
        comments = backend.team.comments(path).value.orEmpty()
        loaded = true
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = c.surfaceContainer,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        Modifier.size(42.dp).clip(CircleShape).background(c.secondaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Symbol(
                            CaSymbols.forum, contentDescription = null, size = 22.dp,
                            tint = c.onSecondaryContainer, filled = true,
                        )
                    }
                    Text(
                        stringResource(Res.string.team_comments),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = c.onSurface,
                    )
                    if (comments.isNotEmpty()) {
                        Surface(shape = CircleShape, color = c.secondaryContainer) {
                            Text(
                                comments.size.toString(),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = c.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
                LtrContent {
                    MonoChip("$path:$caretLine", glyph = CaSymbols.codeBlocks)
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                error?.let { TeamNoticeBanner(it) }
                when {
                    !loaded -> TeamLoading()
                    comments.isEmpty() -> TeamEmptyState(
                        glyph = CaSymbols.forum,
                        title = stringResource(Res.string.team_comments),
                    )
                    else -> LazyColumn(
                        Modifier.heightIn(max = 340.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(comments, key = { it.commentId }) { comment ->
                            CommentCard(
                                backend = backend,
                                comment = comment,
                                onResolve = { resolved ->
                                    scope.launch {
                                        error = backend.team.resolveComment(
                                            comment.commentId, resolved,
                                        )
                                        epoch++
                                    }
                                },
                            )
                        }
                    }
                }
                HorizontalDivider(color = c.outlineVariant)
                TeamField(
                    value = draft,
                    onValueChange = { draft = it },
                    label = stringResource(Res.string.team_comment_hint, caretLine),
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                )
                TeamPill(
                    label = stringResource(Res.string.team_add_comment),
                    glyph = CaSymbols.add,
                    enabled = draft.isNotBlank(),
                    onClick = {
                        val body = draft.trim()
                        draft = ""
                        scope.launch {
                            error = backend.team.addComment(path, caretLine, body)
                            epoch++
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {},
        dismissButton = {
            TeamGhostPill(label = stringResource(Res.string.team_cancel), onClick = onDismiss)
        },
    )
}

/** One line comment: author, its `path:line` anchor as an LTR mono chip, markdown body. */
@Composable
private fun CommentCard(
    backend: IdeBackend,
    comment: UiTeamComment,
    onResolve: (Boolean) -> Unit,
) {
    val c = MaterialTheme.colorScheme
    TeamCard(
        container = if (comment.resolved) {
            c.surfaceContainerLow
        } else {
            c.surfaceContainerHigh
        },
        shape = RoundedCornerShape(22.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(11.dp),
        ) {
            ProfileAvatar(
                backend = backend,
                name = comment.authorLabel.removePrefix("@"),
                avatarUrl = comment.avatarUrl,
                size = 40.dp,
            )
            Column(
                Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    comment.authorLabel,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = c.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                LtrContent {
                    MonoChip("${comment.path}:${comment.line}", glyph = CaSymbols.codeBlocks)
                }
            }
            if (comment.resolved) {
                TeamChip(
                    stringResource(Res.string.team_resolved),
                    container = c.tertiaryContainer,
                    content = c.onTertiaryContainer,
                    glyph = CaSymbols.checkCircle,
                )
            }
        }
        // Markdown + fenced code (syntax-highlighted, copyable, code pinned
        // LTR), same renderer as the team discussion.
        TeamMarkdownBody(comment.body)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (comment.resolved) {
                TeamTonalPill(
                    label = stringResource(Res.string.team_reopen),
                    glyph = CaSymbols.sync,
                    container = c.secondaryContainer,
                    content = c.onSecondaryContainer,
                    onClick = { onResolve(false) },
                )
            } else {
                TeamTonalPill(
                    label = stringResource(Res.string.team_resolve),
                    glyph = CaSymbols.checkCircle,
                    container = c.primaryContainer,
                    content = c.onPrimaryContainer,
                    onClick = { onResolve(true) },
                )
            }
            comment.createdAt?.let { createdAt ->
                Spacer(Modifier.width(2.dp))
                Text(
                    createdAt.take(16).replace('T', ' '),
                    style = MaterialTheme.typography.bodySmall,
                    color = c.onSurfaceVariant,
                    modifier = Modifier.padding(top = 9.dp),
                )
            }
        }
    }
}
