package dev.ide.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import dev.ide.ui.components.CaDropdownMenu
import dev.ide.ui.components.CaMenuItem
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
import dev.ide.ui.theme.Ca
import dev.ide.ui.theme.Ide
import dev.ide.ui.theme.Symbol
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/**
 * Team presence inside the editor's own chrome — no bar of its own. It rides
 * in the breadcrumb row (and the tabs strip in zen mode, where that row is
 * gone) at that row's original 34dp height, just before the view-mode
 * switch: a small overlapping stack of teammate avatars ringed in their
 * cursor colour, a connection dot, and the comments icon beside it.
 * Tapping the stack opens the app's original dropdown menu with every
 * teammate (tap to follow/unfollow, their file as the supporting line),
 * the connection state, and the comments entry. Drawn only during an
 * active team session, so a solo editor is exactly the original.
 */
@Composable
internal fun TeamPresenceControl(
    backend: IdeBackend,
    session: UiTeamSessionState,
    activePath: String?,
    caretLine: Int,
    modifier: Modifier = Modifier,
) {
    if (!session.active) return
    var commentsOpen by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    val c = MaterialTheme.colorScheme
    val (statusText, statusDot) = when {
        session.pendingOffline -> stringResource(Res.string.team_offline_pending) to c.tertiary
        session.connected -> stringResource(Res.string.team_connected) to c.primary
        else -> stringResource(Res.string.team_disconnected) to c.error
    }
    Row(
        modifier.height(34.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Box {
            Row(
                Modifier.height(34.dp)
                    .clip(RoundedCornerShape(Ca.radius.xs))
                    .clickable(
                        onClickLabel = statusText,
                    ) { menuOpen = true }
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (session.presence.isEmpty()) {
                    Symbol(
                        CaSymbols.person, contentDescription = null, size = 17.dp,
                        tint = c.onSurfaceVariant,
                    )
                } else {
                    // Overlapping avatars, each ringed in the colour their
                    // caret wears in the editor, so stack and caret read as
                    // the same people. Past three, a "+n" disc stands in.
                    Row(horizontalArrangement = Arrangement.spacedBy((-6).dp)) {
                        session.presence.take(3).forEach { person ->
                            PresenceAvatar(person.label, parseTeamColor(person.color))
                        }
                        if (session.presence.size > 3) {
                            Box(
                                Modifier.size(22.dp)
                                    .border(1.5.dp, Ide.colors.editorBg, CircleShape)
                                    .clip(CircleShape)
                                    .background(c.surfaceContainerHighest),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    "+${session.presence.size - 3}",
                                    color = c.onSurfaceVariant,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }
                }
                Box(
                    Modifier.size(7.dp).clip(CircleShape).background(statusDot),
                )
                if (session.followingUserId != null) {
                    Symbol(
                        CaSymbols.visibility, contentDescription = null, size = 15.dp,
                        tint = c.primary, filled = true,
                    )
                }
            }
            CaDropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                CaMenuItem(
                    label = statusText,
                    onClick = {},
                    enabled = false,
                    leading = {
                        Box(
                            Modifier.size(24.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(Modifier.size(8.dp).clip(CircleShape).background(statusDot))
                        }
                    },
                )
                HorizontalDivider(
                    Modifier.padding(vertical = 4.dp), color = c.outlineVariant,
                )
                if (session.presence.isEmpty()) {
                    CaMenuItem(
                        label = stringResource(Res.string.team_follow),
                        onClick = {},
                        enabled = false,
                        leading = {
                            Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
                                Symbol(
                                    CaSymbols.person, contentDescription = null, size = 18.dp,
                                    tint = c.onSurfaceVariant,
                                )
                            }
                        },
                    )
                }
                session.presence.forEach { person ->
                    val following = session.followingUserId == person.userId
                    CaMenuItem(
                        label = if (following) {
                            stringResource(Res.string.team_presence_following, person.label)
                        } else {
                            person.label
                        },
                        // A path is machine text; the menu row keeps it as
                        // the quiet second line under the name.
                        supporting = person.path,
                        selected = following,
                        onClick = {
                            menuOpen = false
                            backend.team.follow(if (following) null else person.userId)
                        },
                        leading = {
                            PresenceAvatar(
                                person.label, parseTeamColor(person.color), size = 24.dp,
                            )
                        },
                        trailing = if (following) {
                            {
                                Symbol(
                                    CaSymbols.visibility, contentDescription = null,
                                    size = 18.dp, tint = c.primary, filled = true,
                                )
                            }
                        } else {
                            null
                        },
                    )
                }
                if (session.followingUserId != null) {
                    CaMenuItem(
                        label = stringResource(Res.string.team_unfollow),
                        onClick = {
                            menuOpen = false
                            backend.team.follow(null)
                        },
                        leading = {
                            Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
                                Symbol(
                                    CaSymbols.close, contentDescription = null, size = 18.dp,
                                    tint = c.onSurfaceVariant,
                                )
                            }
                        },
                    )
                }
                HorizontalDivider(
                    Modifier.padding(vertical = 4.dp), color = c.outlineVariant,
                )
                CaMenuItem(
                    label = stringResource(Res.string.team_comments),
                    onClick = {
                        menuOpen = false
                        commentsOpen = true
                    },
                    leading = {
                        Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
                            Symbol(
                                CaSymbols.forum, contentDescription = null, size = 18.dp,
                                tint = c.onSurfaceVariant, filled = true,
                            )
                        }
                    },
                )
            }
        }
        // Line comments for the open file, one tap from the breadcrumb row
        // at the same 34dp box the row's own nav arrows use.
        Box(
            Modifier.size(34.dp)
                .clip(RoundedCornerShape(Ca.radius.xs))
                .clickable(
                    onClickLabel = stringResource(Res.string.team_comments),
                ) { commentsOpen = true },
            contentAlignment = Alignment.Center,
        ) {
            Symbol(
                CaSymbols.forum,
                contentDescription = stringResource(Res.string.team_comments),
                size = 18.dp,
                tint = c.onSurfaceVariant,
                filled = true,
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

/** One teammate's initial disc in their cursor colour, ringed in the editor background so overlaps separate. */
@Composable
private fun PresenceAvatar(label: String, color: Color, size: androidx.compose.ui.unit.Dp = 22.dp) {
    Box(
        Modifier.size(size)
            .border(1.5.dp, Ide.colors.editorBg, CircleShape)
            .clip(CircleShape)
            .background(color),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label.removePrefix("@").take(1).uppercase().ifEmpty { "?" },
            color = Color.White,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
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
