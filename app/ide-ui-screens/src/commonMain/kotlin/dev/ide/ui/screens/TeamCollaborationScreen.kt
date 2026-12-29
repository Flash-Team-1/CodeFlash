package dev.ide.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.ide.ui.LtrContent
import dev.ide.ui.backend.IdeBackend
import dev.ide.ui.backend.UiTeam
import dev.ide.ui.backend.UiTeamActivity
import dev.ide.ui.backend.UiTeamDiscussionMessage
import dev.ide.ui.backend.UiTeamInvite
import dev.ide.ui.backend.UiTeamMember
import dev.ide.ui.backend.UiTeamProject
import dev.ide.ui.backend.UiTeamStats
import dev.ide.ui.components.CircularProgressIndicator
import dev.ide.ui.components.CodeSample
import dev.ide.ui.components.Eyebrow
import dev.ide.ui.components.PillChip
import dev.ide.ui.components.PrimaryActionButton
import dev.ide.ui.components.pressScale
import dev.ide.ui.dialog.AlertDialog
import dev.ide.ui.generated.resources.Res
import dev.ide.ui.generated.resources.team_accept
import dev.ide.ui.generated.resources.team_activity
import dev.ide.ui.generated.resources.team_cancel
import dev.ide.ui.generated.resources.team_code_copied
import dev.ide.ui.generated.resources.team_copy_code
import dev.ide.ui.generated.resources.team_discussion_delete
import dev.ide.ui.generated.resources.team_discussion_deleted
import dev.ide.ui.generated.resources.team_discussion_edit
import dev.ide.ui.generated.resources.team_discussion_edited
import dev.ide.ui.generated.resources.team_discussion_editing
import dev.ide.ui.generated.resources.team_discussion_empty
import dev.ide.ui.generated.resources.team_discussion_hint
import dev.ide.ui.generated.resources.team_discussion_markdown_hint
import dev.ide.ui.generated.resources.team_discussion_pin
import dev.ide.ui.generated.resources.team_discussion_pinned
import dev.ide.ui.generated.resources.team_discussion_preview
import dev.ide.ui.generated.resources.team_discussion_reply
import dev.ide.ui.generated.resources.team_discussion_replying_to
import dev.ide.ui.generated.resources.team_discussion_send
import dev.ide.ui.generated.resources.team_discussion_title
import dev.ide.ui.generated.resources.team_discussion_typing
import dev.ide.ui.generated.resources.team_discussion_unpin
import dev.ide.ui.generated.resources.team_discussion_unread
import dev.ide.ui.generated.resources.team_label_clear_hint
import dev.ide.ui.generated.resources.team_label_hint
import dev.ide.ui.generated.resources.team_label_set
import dev.ide.ui.generated.resources.team_label_title
import dev.ide.ui.generated.resources.team_create
import dev.ide.ui.generated.resources.team_decline
import dev.ide.ui.generated.resources.team_edit_team
import dev.ide.ui.generated.resources.team_empty
import dev.ide.ui.generated.resources.team_expires_hours
import dev.ide.ui.generated.resources.team_invite_from
import dev.ide.ui.generated.resources.team_invite_link
import dev.ide.ui.generated.resources.team_invite_link_copied
import dev.ide.ui.generated.resources.team_invite_role
import dev.ide.ui.generated.resources.team_invite_username
import dev.ide.ui.generated.resources.team_invites
import dev.ide.ui.generated.resources.team_kick
import dev.ide.ui.generated.resources.team_leave
import dev.ide.ui.generated.resources.team_max_uses
import dev.ide.ui.generated.resources.team_members
import dev.ide.ui.generated.resources.team_members_count
import dev.ide.ui.generated.resources.team_my_teams
import dev.ide.ui.generated.resources.team_name
import dev.ide.ui.generated.resources.team_open_project
import dev.ide.ui.generated.resources.team_photo_url
import dev.ide.ui.generated.resources.team_projects
import dev.ide.ui.generated.resources.team_role_admin
import dev.ide.ui.generated.resources.team_role_editor
import dev.ide.ui.generated.resources.team_role_owner
import dev.ide.ui.generated.resources.team_role_viewer
import dev.ide.ui.generated.resources.team_save
import dev.ide.ui.generated.resources.team_share_current
import dev.ide.ui.generated.resources.team_chat_private
import dev.ide.ui.generated.resources.team_chat_search
import dev.ide.ui.generated.resources.team_open_chat
import dev.ide.ui.generated.resources.team_shared
import dev.ide.ui.generated.resources.team_sharing
import dev.ide.ui.generated.resources.team_stats
import dev.ide.ui.generated.resources.team_stats_line
import dev.ide.ui.generated.resources.team_suspend
import dev.ide.ui.generated.resources.team_suspended_badge
import dev.ide.ui.generated.resources.team_title
import dev.ide.ui.generated.resources.team_transfer
import dev.ide.ui.generated.resources.team_unavailable
import dev.ide.ui.generated.resources.team_unsuspend
import dev.ide.ui.generated.resources.team_username
import dev.ide.ui.generated.resources.team_verified_badge
import dev.ide.ui.icons.CaSymbols
import dev.ide.ui.markdown.Markdown
import dev.ide.ui.platform.PlatformBackHandler
import dev.ide.ui.theme.Symbol
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/**
 * Team collaboration home: my teams, pending invitations (accept/decline),
 * create a team, and per-team management — members and roles, invites by
 * username or expiring limited-use link, shared projects, activity, owner
 * statistics. Reached only while the server flag allows this account/edition;
 * the screen re-checks and explains itself when it does not, because a route
 * can be reached by name. Every action is re-authorized by the database.
 *
 * Drawn in the app's own design language (Home / Preview Match): slate
 * 26 dp cards with a hairline outline on the navy background, the teal
 * primary pill for the main action, the purple secondary pill beside it,
 * lime/gold tertiary accents, bold white titles over muted supporting
 * text, and tonal chips. Every colour is a theme role, so the same layout
 * is the light theme's version of itself rather than a dark-only paint job.
 */
@Composable
fun TeamCollaborationScreen(
    backend: IdeBackend,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    /** Opens a materialized shared project root in the editor. */
    onOpenProjectRoot: (String) -> Unit = {},
    /** Invite token from a deep link, pending acceptance. */
    inviteToken: String? = null,
    onInviteTokenHandled: () -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    val flag by backend.team.flag.collectAsState()
    var epoch by remember { mutableStateOf(0) }
    var teams by remember { mutableStateOf<List<UiTeam>>(emptyList()) }
    var invites by remember { mutableStateOf<List<UiTeamInvite>>(emptyList()) }
    var loaded by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<String?>(null) }
    var creating by remember { mutableStateOf(false) }
    var openTeamId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) { backend.team.refreshFlag() }
    LaunchedEffect(inviteToken) {
        val token = inviteToken ?: return@LaunchedEffect
        notice = backend.team.acceptInviteLink(token)
        onInviteTokenHandled()
        epoch++
    }
    LaunchedEffect(epoch, flag?.allowed) {
        if (flag?.allowed != true) return@LaunchedEffect
        teams = backend.team.teams().value.orEmpty()
        invites = backend.team.invites().value.orEmpty()
        loaded = true
    }

    fun act(action: suspend () -> String?) {
        scope.launch {
            notice = runCatching { action() }.getOrElse { it.message }
            epoch++
        }
    }

    PlatformBackHandler(enabled = openTeamId != null) { openTeamId = null }

    Surface(modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            DetailTopBar(
                title = stringResource(Res.string.team_title),
                isSaved = false,
                onBack = { if (openTeamId != null) openTeamId = null else onBack() },
            )
            Column(Modifier.widthIn(max = 720.dp).fillMaxSize()) {
                notice?.let { text -> Box(Modifier.padding(horizontal = 20.dp)) { TeamNoticeBanner(text) } }
                when {
                    // The flag has not answered yet: that is loading, not refusal.
                    flag == null -> TeamLoading()
                    flag?.allowed != true -> LazyColumn(
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
                    ) {
                        item(key = "unavailable") {
                            TeamEmptyState(
                                glyph = CaSymbols.block,
                                title = stringResource(Res.string.team_title),
                                body = stringResource(Res.string.team_unavailable),
                            )
                        }
                    }
                    openTeamId != null -> TeamDetail(
                        backend = backend,
                        team = teams.firstOrNull { it.id == openTeamId },
                        onOpenProjectRoot = onOpenProjectRoot,
                        onNotice = { notice = it },
                        onChanged = { epoch++ },
                    )
                    else -> LazyColumn(
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        // The Home door: one big teal action, exactly like "New project".
                        item(key = "create") {
                            PrimaryActionButton(
                                label = stringResource(Res.string.team_create),
                                glyph = CaSymbols.add,
                                onClick = { creating = true },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        if (invites.isNotEmpty()) {
                            item(key = "invites-title") {
                                SectionTitle(stringResource(Res.string.team_invites), invites.size)
                            }
                            items(invites, key = { it.inviteId }) { invite ->
                                InviteCard(
                                    invite = invite,
                                    onAccept = {
                                        act { backend.team.respondInvite(invite.inviteId, true) }
                                    },
                                    onDecline = {
                                        act { backend.team.respondInvite(invite.inviteId, false) }
                                    },
                                )
                            }
                        }
                        item(key = "teams-title") {
                            SectionTitle(stringResource(Res.string.team_my_teams), teams.size)
                        }
                        if (!loaded) {
                            item(key = "loading") { TeamLoading() }
                        } else if (teams.isEmpty()) {
                            item(key = "empty") {
                                TeamEmptyState(
                                    glyph = CaSymbols.hub,
                                    title = stringResource(Res.string.team_my_teams),
                                    body = stringResource(Res.string.team_empty),
                                )
                            }
                        }
                        items(teams, key = { it.id }) { team ->
                            TeamCard(onClick = { openTeamId = team.id }) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                                ) {
                                    TeamAvatar(team.name, team.photoUrl)
                                    Column(
                                        Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(5.dp),
                                    ) {
                                        Text(
                                            team.name,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            RoleChip(team.myRole)
                                            TeamChip(
                                                stringResource(
                                                    Res.string.team_members_count, team.memberCount,
                                                ),
                                                glyph = CaSymbols.person,
                                            )
                                        }
                                    }
                                    Symbol(
                                        CaSymbols.chevronRight,
                                        contentDescription = null,
                                        size = 22.dp,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                        item(key = "bottom-space") { Spacer(Modifier.height(12.dp)) }
                    }
                }
            }
        }
    }

    if (creating) {
        TeamNameDialog(
            title = stringResource(Res.string.team_create),
            initialName = "",
            initialPhoto = "",
            onDismiss = { creating = false },
            onSave = { name, photo ->
                creating = false
                act { backend.team.createTeam(name, photo.ifBlank { null }).error }
            },
        )
    }
}

/** A pending invitation: the purple gradient card, teal accept beside a ghost decline. */
@Composable
private fun InviteCard(invite: UiTeamInvite, onAccept: () -> Unit, onDecline: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Box(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp))
            .background(Brush.linearGradient(listOf(c.secondaryContainer, c.tertiaryContainer)))
            .padding(20.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    Modifier.size(48.dp).clip(CircleShape)
                        .background(c.onSecondaryContainer.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Symbol(
                        CaSymbols.forum, contentDescription = null, size = 25.dp,
                        tint = c.onSecondaryContainer, filled = true,
                    )
                }
                Text(
                    stringResource(
                        Res.string.team_invite_from, invite.teamName, roleLabel(invite.role),
                    ),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = c.onSecondaryContainer,
                    modifier = Modifier.weight(1f),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TeamPill(
                    label = stringResource(Res.string.team_accept),
                    glyph = CaSymbols.check,
                    onClick = onAccept,
                    modifier = Modifier.weight(1f),
                )
                TeamGhostPill(
                    label = stringResource(Res.string.team_decline),
                    onClick = onDecline,
                    content = c.onSecondaryContainer,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun TeamDetail(
    backend: IdeBackend,
    team: UiTeam?,
    onOpenProjectRoot: (String) -> Unit,
    onNotice: (String?) -> Unit,
    onChanged: () -> Unit,
) {
    if (team == null) {
        TeamLoading()
        return
    }
    val scope = rememberCoroutineScope()
    @Suppress("DEPRECATION") val clipboard = LocalClipboardManager.current
    var epoch by remember(team.id) { mutableStateOf(0) }
    var chatOpen by remember(team.id) { mutableStateOf(false) }
    var members by remember(team.id) { mutableStateOf<List<UiTeamMember>>(emptyList()) }
    var projects by remember(team.id) { mutableStateOf<List<UiTeamProject>>(emptyList()) }
    var activity by remember(team.id) { mutableStateOf<List<UiTeamActivity>>(emptyList()) }
    var stats by remember(team.id) { mutableStateOf<UiTeamStats?>(null) }
    var detailLoaded by remember(team.id) { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    var inviteUsername by remember { mutableStateOf("") }
    var inviteRole by remember { mutableStateOf("editor") }
    var maxUses by remember { mutableStateOf("1") }
    var expiresHours by remember { mutableStateOf("168") }
    var inviteLink by remember { mutableStateOf<String?>(null) }
    val canManage = team.myRole == "owner" || team.myRole == "admin"
    val canEdit = canManage || team.myRole == "editor"

    // Discussion state. Composer/reply/edit live apart from the polled list,
    // so the 4s refresh can never clobber a draft.
    var messages by remember(team.id) { mutableStateOf<List<UiTeamDiscussionMessage>>(emptyList()) }
    var discussionLoaded by remember(team.id) { mutableStateOf(false) }
    var discussionLastReadAt by remember(team.id) { mutableStateOf<String?>(null) }
    var discussionUnread by remember(team.id) { mutableStateOf(0) }
    var typingLabels by remember(team.id) { mutableStateOf<List<String>>(emptyList()) }
    var highlightId by remember(team.id) { mutableStateOf<String?>(null) }
    var composer by remember(team.id) { mutableStateOf("") }
    var replyTo by remember(team.id) { mutableStateOf<UiTeamDiscussionMessage?>(null) }
    var editingMessage by remember(team.id) { mutableStateOf<UiTeamDiscussionMessage?>(null) }
    var composerPreview by remember(team.id) { mutableStateOf(false) }
    var labelTarget by remember(team.id) { mutableStateOf<UiTeamMember?>(null) }

    suspend fun refreshDiscussion() {
        backend.team.discussion(team.id).value?.let { state -> messages = state.messages }
        discussionLoaded = true
    }

    // Load once (capturing lastReadAt for the unread separator), mark read,
    // then poll messages + typing while the detail is open. The separator's
    // lastReadAt is deliberately not refreshed by the poll.
    LaunchedEffect(team.id) {
        backend.team.discussion(team.id).value?.let { state ->
            messages = state.messages
            discussionLastReadAt = state.lastReadAt
            discussionUnread = state.unread
        }
        discussionLoaded = true
        backend.team.markDiscussionRead(team.id)
        while (true) {
            delay(4_000)
            refreshDiscussion()
            typingLabels = backend.team.discussionTyping(team.id, composer.isNotBlank()).value.orEmpty()
            backend.team.markDiscussionRead(team.id)
        }
    }

    fun discussionAct(action: suspend () -> String?) {
        scope.launch {
            onNotice(runCatching { action() }.getOrElse { it.message })
            refreshDiscussion()
        }
    }

    LaunchedEffect(team.id, epoch) {
        members = backend.team.members(team.id).value.orEmpty()
        projects = backend.team.projects(team.id).value.orEmpty()
        activity = backend.team.activity(team.id).value.orEmpty()
        stats = if (team.myRole == "owner") backend.team.stats(team.id).value else null
        detailLoaded = true
    }

    fun act(action: suspend () -> String?) {
        scope.launch {
            onNotice(runCatching { action() }.getOrElse { it.message })
            epoch++
            onChanged()
        }
    }

    PlatformBackHandler(enabled = chatOpen) { chatOpen = false }
    if (chatOpen) {
        TeamChatPage(
            backend = backend,
            team = team,
            canManage = canManage,
            onBack = { chatOpen = false },
            onNotice = onNotice,
        )
        return
    }

    LazyColumn(
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(key = "head") {
            TeamHero(
                team = team,
                stats = stats,
                canManage = canManage,
                onEdit = { editing = true },
            )
        }

        item(key = "projects-title") {
            SectionTitle(stringResource(Res.string.team_projects), projects.size)
        }
        if (canEdit) {
            item(key = "share") {
                var sharing by remember { mutableStateOf(false) }
                val sharedText = stringResource(Res.string.team_shared)
                TeamPill(
                    label = stringResource(
                        if (sharing) Res.string.team_sharing else Res.string.team_share_current,
                    ),
                    glyph = CaSymbols.share,
                    fill = MaterialTheme.colorScheme.secondary,
                    content = MaterialTheme.colorScheme.onSecondary,
                    onClick = {
                        if (!sharing) {
                            sharing = true
                            act {
                                val error = backend.team.shareCurrentProject(team.id)
                                sharing = false
                                error ?: sharedText
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        if (!detailLoaded) {
            item(key = "projects-loading") { TeamLoading() }
        }
        items(projects, key = { it.projectId }) { project ->
            TeamCard {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Box(
                        Modifier.size(52.dp).clip(RoundedCornerShape(18.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Symbol(
                            CaSymbols.folder, contentDescription = null, size = 27.dp,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer, filled = true,
                        )
                    }
                    Column(
                        Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Text(
                            project.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        TeamChip("${project.fileCount}", glyph = CaSymbols.codeBlocks)
                    }
                    TeamPill(
                        label = stringResource(Res.string.team_open_project),
                        glyph = CaSymbols.chevronRight,
                        height = 44.dp,
                        onClick = {
                            scope.launch {
                                val outcome = backend.team.openProject(project.projectId)
                                val root = outcome.value
                                if (root != null) onOpenProjectRoot(root) else onNotice(outcome.error)
                            }
                        },
                    )
                }
            }
        }

        item(key = "discussion-title") {
            SectionTitle(stringResource(Res.string.team_discussion_title), discussionUnread)
        }
        item(key = "open-chat") {
            TeamPill(
                label = stringResource(Res.string.team_open_chat),
                glyph = CaSymbols.forum,
                onClick = { chatOpen = true },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        val pinnedMessages = messages.filter { it.pinned && !it.deleted }
        if (pinnedMessages.isNotEmpty()) {
            item(key = "discussion-pinned") {
                val c = MaterialTheme.colorScheme
                Box(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp))
                        .background(c.tertiaryContainer)
                        .border(1.dp, c.outlineVariant, RoundedCornerShape(26.dp))
                        .padding(18.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Symbol(
                                CaSymbols.bookmark, contentDescription = null, size = 19.dp,
                                tint = c.onTertiaryContainer, filled = true,
                            )
                            Text(
                                stringResource(Res.string.team_discussion_pinned),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = c.onTertiaryContainer,
                            )
                        }
                        pinnedMessages.forEach { pinned ->
                            Text(
                                "${pinned.authorLabel}: ${pinned.body}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = c.onTertiaryContainer.copy(alpha = 0.85f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { highlightId = pinned.id }
                                    .padding(horizontal = 6.dp, vertical = 4.dp),
                            )
                        }
                    }
                }
            }
        }
        if (!discussionLoaded) {
            item(key = "discussion-loading") { TeamLoading() }
        } else if (messages.isEmpty()) {
            item(key = "discussion-empty") {
                TeamEmptyState(
                    glyph = CaSymbols.forum,
                    title = stringResource(Res.string.team_discussion_title),
                    body = stringResource(Res.string.team_discussion_empty),
                )
            }
        }
        itemsIndexed(messages, key = { _, message -> "msg-" + message.id }) { index, message ->
            val createdAt = message.createdAt
            val date = createdAt?.take(10)
            val prevCreatedAt = messages.getOrNull(index - 1)?.createdAt
            val prevDate = prevCreatedAt?.take(10)
            val lastReadAt = discussionLastReadAt
            val firstUnread = when {
                lastReadAt == null -> discussionUnread > 0 && index == 0
                createdAt == null -> false
                createdAt <= lastReadAt -> false
                else -> prevCreatedAt == null || prevCreatedAt <= lastReadAt
            }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (date != null && date != prevDate) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                        TeamChip(date)
                    }
                }
                if (firstUnread) {
                    val c = MaterialTheme.colorScheme
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.weight(1f).height(1.dp).background(c.primary.copy(alpha = 0.55f)))
                        Surface(shape = CircleShape, color = c.primary) {
                            Text(
                                stringResource(Res.string.team_discussion_unread),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = c.onPrimary,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                            )
                        }
                        Box(Modifier.weight(1f).height(1.dp).background(c.primary.copy(alpha = 0.55f)))
                    }
                }
                DiscussionMessageCard(
                    backend = backend,
                    message = message,
                    highlighted = highlightId == message.id,
                    canManage = canManage,
                    onQuoteClick = { quotedId -> highlightId = quotedId },
                    onReply = {
                        if (editingMessage != null) composer = ""
                        editingMessage = null
                        replyTo = message
                    },
                    onEdit = {
                        replyTo = null
                        editingMessage = message
                        composer = message.body
                        composerPreview = false
                    },
                    onDelete = { discussionAct { backend.team.deleteDiscussion(message.id) } },
                    onPin = {
                        discussionAct { backend.team.pinDiscussion(message.id, !message.pinned) }
                    },
                    onReact = { emoji ->
                        discussionAct { backend.team.reactDiscussion(message.id, emoji) }
                    },
                )
            }
        }
        if (typingLabels.isNotEmpty()) {
            item(key = "discussion-typing") {
                val c = MaterialTheme.colorScheme
                Row(
                    Modifier.clip(CircleShape).background(c.surfaceContainerHigh)
                        .border(1.dp, c.outlineVariant, CircleShape)
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        repeat(3) {
                            Box(Modifier.size(6.dp).clip(CircleShape).background(c.primary))
                        }
                    }
                    Text(
                        stringResource(
                            Res.string.team_discussion_typing,
                            typingLabels.joinToString(", "),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        fontStyle = FontStyle.Italic,
                        color = c.onSurfaceVariant,
                    )
                }
            }
        }
        item(key = "discussion-composer") {
            TeamCard {
                val replying = replyTo
                if (replying != null) {
                    ComposerContextBar(
                        glyph = CaSymbols.forum,
                        text = stringResource(
                            Res.string.team_discussion_replying_to, replying.authorLabel,
                        ),
                        onCancel = { replyTo = null },
                    )
                }
                if (editingMessage != null) {
                    ComposerContextBar(
                        glyph = CaSymbols.edit,
                        text = stringResource(Res.string.team_discussion_editing),
                        onCancel = {
                            editingMessage = null
                            composer = ""
                        },
                    )
                }
                TeamField(
                    value = composer,
                    onValueChange = { composer = it },
                    label = stringResource(Res.string.team_discussion_hint),
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Symbol(
                        CaSymbols.codeBlocks, contentDescription = null, size = 16.dp,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        stringResource(Res.string.team_discussion_markdown_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (composerPreview && composer.isNotBlank()) {
                    Box(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .border(
                                1.dp, MaterialTheme.colorScheme.outlineVariant,
                                RoundedCornerShape(18.dp),
                            )
                            .padding(14.dp),
                    ) {
                        TeamMarkdownBody(composer)
                    }
                }
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PillChip(
                        label = stringResource(Res.string.team_discussion_preview),
                        selected = composerPreview,
                        onClick = { composerPreview = !composerPreview },
                    )
                    Spacer(Modifier.weight(1f))
                    TeamPill(
                        label = stringResource(
                            if (editingMessage != null) {
                                Res.string.team_save
                            } else {
                                Res.string.team_discussion_send
                            },
                        ),
                        glyph = if (editingMessage != null) {
                            CaSymbols.check
                        } else {
                            CaSymbols.arrowForward
                        },
                        enabled = composer.isNotBlank(),
                        onClick = {
                            val body = composer.trim()
                            val editingId = editingMessage?.id
                            val replyId = replyTo?.id
                            composer = ""
                            replyTo = null
                            editingMessage = null
                            composerPreview = false
                            discussionAct {
                                if (editingId != null) {
                                    backend.team.editDiscussion(editingId, body)
                                } else {
                                    backend.team.postDiscussion(team.id, body, replyId)
                                }
                            }
                        },
                    )
                }
            }
        }

        item(key = "members-title") {
            SectionTitle(stringResource(Res.string.team_members), members.size)
        }
        items(members, key = { it.userId }) { member ->
            TeamCard {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    MemberAvatar(backend, member)
                    Column(
                        Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Text(
                            member.displayLabel,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            RoleChip(member.role)
                            member.label?.takeIf { it.isNotBlank() }?.let { label ->
                                TeamChip(
                                    label,
                                    container = MaterialTheme.colorScheme.secondaryContainer,
                                    content = MaterialTheme.colorScheme.onSecondaryContainer,
                                )
                            }
                            if (member.verified) {
                                TeamChip(
                                    stringResource(Res.string.team_verified_badge),
                                    container = MaterialTheme.colorScheme.primaryContainer,
                                    content = MaterialTheme.colorScheme.onPrimaryContainer,
                                    glyph = CaSymbols.verified,
                                )
                            }
                            if (member.status == "suspended") {
                                TeamChip(
                                    stringResource(Res.string.team_suspended_badge),
                                    container = MaterialTheme.colorScheme.errorContainer,
                                    content = MaterialTheme.colorScheme.onErrorContainer,
                                    glyph = CaSymbols.block,
                                )
                            }
                        }
                    }
                }
                if (canManage) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Eyebrow(stringResource(Res.string.team_invite_role))
                    if (member.role != "owner") {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            listOf("admin", "editor", "viewer").forEach { role ->
                                PillChip(
                                    label = roleLabel(role),
                                    selected = member.role == role,
                                    onClick = {
                                        act {
                                            backend.team.setMember(team.id, member.userId, "role", role)
                                        }
                                    },
                                )
                            }
                        }
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        TeamTonalPill(
                            label = stringResource(Res.string.team_label_set),
                            glyph = CaSymbols.edit,
                            container = MaterialTheme.colorScheme.secondaryContainer,
                            content = MaterialTheme.colorScheme.onSecondaryContainer,
                            onClick = { labelTarget = member },
                        )
                        if (member.role != "owner") {
                            if (member.status == "suspended") {
                                TeamTonalPill(
                                    label = stringResource(Res.string.team_unsuspend),
                                    glyph = CaSymbols.checkCircle,
                                    container = MaterialTheme.colorScheme.primaryContainer,
                                    content = MaterialTheme.colorScheme.onPrimaryContainer,
                                    onClick = {
                                        act {
                                            backend.team.setMember(
                                                team.id, member.userId, "unsuspend", null,
                                            )
                                        }
                                    },
                                )
                            } else {
                                TeamTonalPill(
                                    label = stringResource(Res.string.team_suspend),
                                    glyph = CaSymbols.block,
                                    container = MaterialTheme.colorScheme.errorContainer,
                                    content = MaterialTheme.colorScheme.onErrorContainer,
                                    onClick = {
                                        act {
                                            backend.team.setMember(
                                                team.id, member.userId, "suspend", null,
                                            )
                                        }
                                    },
                                )
                            }
                            TeamTonalPill(
                                label = stringResource(Res.string.team_kick),
                                glyph = CaSymbols.delete,
                                container = MaterialTheme.colorScheme.errorContainer,
                                content = MaterialTheme.colorScheme.onErrorContainer,
                                onClick = {
                                    act {
                                        backend.team.setMember(team.id, member.userId, "kick", null)
                                    }
                                },
                            )
                            if (team.myRole == "owner") {
                                TeamTonalPill(
                                    label = stringResource(Res.string.team_transfer),
                                    glyph = CaSymbols.workspacePremium,
                                    container = MaterialTheme.colorScheme.tertiaryContainer,
                                    content = MaterialTheme.colorScheme.onTertiaryContainer,
                                    onClick = {
                                        act {
                                            backend.team.setMember(
                                                team.id, member.userId, "transfer", null,
                                            )
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }

        if (canManage) {
            item(key = "invite") {
                TeamCard {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            Modifier.size(48.dp).clip(CircleShape)
                                .background(MaterialTheme.colorScheme.secondaryContainer),
                            contentAlignment = Alignment.Center,
                        ) {
                            Symbol(
                                CaSymbols.link, contentDescription = null, size = 25.dp,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                filled = true,
                            )
                        }
                        Text(
                            stringResource(Res.string.team_invite_username),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    TeamField(
                        value = inviteUsername,
                        onValueChange = { inviteUsername = it },
                        label = stringResource(Res.string.team_username),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Eyebrow(stringResource(Res.string.team_invite_role))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf("admin", "editor", "viewer").forEach { role ->
                            PillChip(
                                label = roleLabel(role),
                                selected = inviteRole == role,
                                onClick = { inviteRole = role },
                            )
                        }
                    }
                    TeamPill(
                        label = stringResource(Res.string.team_invite_username),
                        glyph = CaSymbols.add,
                        enabled = inviteUsername.isNotBlank(),
                        onClick = {
                            val username = inviteUsername.trim()
                            inviteUsername = ""
                            act { backend.team.inviteByUsername(team.id, username, inviteRole) }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        HorizontalDivider(
                            Modifier.weight(1f),
                            color = MaterialTheme.colorScheme.outlineVariant,
                        )
                        Text(
                            stringResource(Res.string.team_invite_link),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        HorizontalDivider(
                            Modifier.weight(1f),
                            color = MaterialTheme.colorScheme.outlineVariant,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        TeamField(
                            value = maxUses,
                            onValueChange = { maxUses = it.filter { ch -> ch.isDigit() }.take(3) },
                            label = stringResource(Res.string.team_max_uses),
                            singleLine = true,
                            numeric = true,
                            modifier = Modifier.weight(1f),
                        )
                        TeamField(
                            value = expiresHours,
                            onValueChange = {
                                expiresHours = it.filter { ch -> ch.isDigit() }.take(4)
                            },
                            label = stringResource(Res.string.team_expires_hours),
                            singleLine = true,
                            numeric = true,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    // The purple pill, as on Preview Match's "Invite with a code".
                    TeamPill(
                        label = stringResource(Res.string.team_invite_link),
                        glyph = CaSymbols.link,
                        fill = MaterialTheme.colorScheme.secondary,
                        content = MaterialTheme.colorScheme.onSecondary,
                        onClick = {
                            scope.launch {
                                val outcome = backend.team.inviteLink(
                                    team.id, inviteRole,
                                    maxUses.toIntOrNull() ?: 1,
                                    expiresHours.toIntOrNull() ?: 168,
                                )
                                inviteLink = outcome.value
                                outcome.value?.let { clipboard.setText(AnnotatedString(it)) }
                                onNotice(outcome.error)
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    inviteLink?.let { link ->
                        TeamChip(
                            stringResource(Res.string.team_invite_link_copied),
                            container = MaterialTheme.colorScheme.tertiaryContainer,
                            content = MaterialTheme.colorScheme.onTertiaryContainer,
                            glyph = CaSymbols.checkCircle,
                        )
                        // A URL is machine text: pinned LTR and selectable in
                        // every locale, like a code block.
                        LtrContent {
                            SelectionContainer {
                                Box(
                                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                        .border(
                                            1.dp, MaterialTheme.colorScheme.outlineVariant,
                                            RoundedCornerShape(16.dp),
                                        )
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                ) {
                                    Text(
                                        link,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        item(key = "activity-title") {
            SectionTitle(stringResource(Res.string.team_activity), activity.size)
        }
        items(activity, key = { it.id }) { entry ->
            TeamCard(contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        Modifier.size(38.dp).clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                        contentAlignment = Alignment.Center,
                    ) {
                        Symbol(
                            CaSymbols.schedule, contentDescription = null, size = 20.dp,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Column(
                        Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Text(
                            "${entry.actorLabel} · ${entry.kind}",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        entry.createdAt?.let { createdAt ->
                            Text(
                                createdAt.take(16).replace('T', ' '),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }

        if (team.myRole != "owner") {
            item(key = "leave") {
                TeamGhostPill(
                    label = stringResource(Res.string.team_leave),
                    glyph = CaSymbols.arrowBack,
                    content = MaterialTheme.colorScheme.error,
                    border = MaterialTheme.colorScheme.error.copy(alpha = 0.55f),
                    height = 52.dp,
                    onClick = { act { backend.team.leaveTeam(team.id) } },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        item(key = "bottom-space") { Spacer(Modifier.height(12.dp)) }
    }

    if (editing) {
        TeamNameDialog(
            title = stringResource(Res.string.team_edit_team),
            initialName = team.name,
            initialPhoto = team.photoUrl.orEmpty(),
            onDismiss = { editing = false },
            onSave = { name, photo ->
                editing = false
                act { backend.team.updateTeam(team.id, name, photo.ifBlank { null }) }
            },
        )
    }

    labelTarget?.let { member ->
        MemberLabelDialog(
            backend = backend,
            member = member,
            onDismiss = { labelTarget = null },
            onSave = { label ->
                labelTarget = null
                act {
                    backend.team.setMemberLabel(
                        team.id, member.userId, label.trim().ifBlank { null },
                    )
                }
            },
        )
    }
}

/** The team itself: the gradient hero card, like Preview Match's, with stats as tonal chips. */
@Composable
private fun TeamHero(
    team: UiTeam,
    stats: UiTeamStats?,
    canManage: Boolean,
    onEdit: () -> Unit,
) {
    val c = MaterialTheme.colorScheme
    Box(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp))
            .background(Brush.linearGradient(listOf(c.primaryContainer, c.tertiaryContainer)))
            .padding(20.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                TeamAvatar(team.name, team.photoUrl, size = 60.dp)
                Column(
                    Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        team.name,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = c.onPrimaryContainer,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        RoleChip(team.myRole)
                        TeamChip(
                            stringResource(Res.string.team_members_count, team.memberCount),
                            container = c.onPrimaryContainer.copy(alpha = 0.14f),
                            content = c.onPrimaryContainer,
                            glyph = CaSymbols.person,
                        )
                    }
                }
                if (canManage) {
                    TeamTonalPill(
                        label = stringResource(Res.string.team_edit_team),
                        glyph = CaSymbols.edit,
                        container = c.onPrimaryContainer.copy(alpha = 0.14f),
                        content = c.onPrimaryContainer,
                        onClick = onEdit,
                    )
                }
            }
            stats?.let { s ->
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Eyebrow(
                        stringResource(Res.string.team_stats),
                        color = c.onPrimaryContainer.copy(alpha = 0.75f),
                    )
                    Text(
                        stringResource(
                            Res.string.team_stats_line,
                            s.members, s.projects, s.files, s.ops, s.openComments,
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = c.onPrimaryContainer.copy(alpha = 0.85f),
                    )
                }
            }
        }
    }
}

/** The reply/edit strip above the composer: tonal inset, accent glyph, ghost cancel. */
@Composable
private fun ComposerContextBar(glyph: Char, text: String, onCancel: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .background(c.secondaryContainer)
            .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Symbol(glyph, contentDescription = null, size = 18.dp, tint = c.onSecondaryContainer)
        Text(
            text,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            color = c.onSecondaryContainer,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onCancel) {
            Text(
                stringResource(Res.string.team_cancel),
                color = c.onSecondaryContainer,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
private fun TeamNameDialog(
    title: String,
    initialName: String,
    initialPhoto: String,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit,
) {
    var name by remember { mutableStateOf(initialName) }
    var photo by remember { mutableStateOf(initialPhoto) }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        title = {
            Text(
                title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                TeamAvatar(name.ifBlank { "?" }, photo.ifBlank { null }, size = 60.dp)
                TeamField(
                    value = name,
                    onValueChange = { name = it },
                    label = stringResource(Res.string.team_name),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                TeamField(
                    value = photo,
                    onValueChange = { photo = it },
                    label = stringResource(Res.string.team_photo_url),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TeamPill(
                label = stringResource(Res.string.team_save),
                glyph = CaSymbols.check,
                height = 48.dp,
                enabled = name.isNotBlank(),
                onClick = { onSave(name.trim(), photo.trim()) },
            )
        },
        dismissButton = {
            TeamGhostPill(label = stringResource(Res.string.team_cancel), onClick = onDismiss)
        },
    )
}

@Composable
private fun MemberLabelDialog(
    backend: IdeBackend,
    member: UiTeamMember,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var label by remember(member.userId) { mutableStateOf(member.label.orEmpty()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        title = {
            Text(
                stringResource(Res.string.team_label_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    MemberAvatar(backend, member)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            member.displayLabel,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        RoleChip(member.role)
                    }
                }
                TeamField(
                    value = label,
                    onValueChange = { label = it },
                    label = stringResource(Res.string.team_label_hint),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    stringResource(Res.string.team_label_clear_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TeamPill(
                label = stringResource(Res.string.team_save),
                glyph = CaSymbols.check,
                height = 48.dp,
                onClick = { onSave(label) },
            )
        },
        dismissButton = {
            TeamGhostPill(label = stringResource(Res.string.team_cancel), onClick = onDismiss)
        },
    )
}

// ---------------------------------------------------------------------------
// Shared pieces, in the Home / Preview Match vocabulary. Internal so the
// editor presence bar and line comments draw from the same kit.
// ---------------------------------------------------------------------------

/** A section title with its count badge, like the profile sections. */
@Composable
private fun SectionTitle(text: String, count: Int = 0) {
    val c = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().padding(top = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = c.onSurface,
        )
        if (count > 0) {
            Surface(shape = CircleShape, color = c.secondaryContainer) {
                Text(
                    count.toString(),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = c.onSecondaryContainer,
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 2.dp),
                )
            }
        }
    }
}

/** The slate card: 26 dp radius, hairline outline, press-scale when it is a door. */
@Composable
internal fun TeamCard(
    onClick: (() -> Unit)? = null,
    container: Color = MaterialTheme.colorScheme.surfaceContainer,
    shape: Shape = RoundedCornerShape(26.dp),
    border: BorderStroke? = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    contentPadding: PaddingValues = PaddingValues(18.dp),
    content: @Composable () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    // A non-clickable card is a plain Surface: the clickable overload with
    // enabled = false would dim its content and announce it as disabled.
    if (onClick == null) {
        Surface(shape = shape, color = container, border = border, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(contentPadding), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                content()
            }
        }
    } else {
        Surface(
            shape = shape,
            color = container,
            border = border,
            onClick = onClick,
            interactionSource = interaction,
            modifier = Modifier.fillMaxWidth().pressScale(interaction, 0.98f),
        ) {
            Column(Modifier.padding(contentPadding), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                content()
            }
        }
    }
}

/** The filled pill: teal primary by default, purple secondary where the design pairs them. */
@Composable
internal fun TeamPill(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    glyph: Char? = null,
    fill: Color = MaterialTheme.colorScheme.primary,
    content: Color = MaterialTheme.colorScheme.onPrimary,
    height: Dp = 52.dp,
    enabled: Boolean = true,
) {
    val interaction = remember { MutableInteractionSource() }
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        colors = ButtonDefaults.buttonColors(
            containerColor = fill,
            contentColor = content,
            disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        ),
        contentPadding = PaddingValues(horizontal = 22.dp),
        interactionSource = interaction,
        modifier = modifier.height(height).pressScale(interaction, 0.97f),
    ) {
        if (glyph != null) {
            Symbol(glyph, contentDescription = null, size = 20.dp, tint = content, filled = true)
            Spacer(Modifier.width(8.dp))
        }
        Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
    }
}

/** The outlined pill beside a filled one (decline, cancel, leave). */
@Composable
internal fun TeamGhostPill(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    glyph: Char? = null,
    content: Color = MaterialTheme.colorScheme.onSurface,
    border: Color = MaterialTheme.colorScheme.outline,
    height: Dp = 52.dp,
) {
    val interaction = remember { MutableInteractionSource() }
    OutlinedButton(
        onClick = onClick,
        shape = CircleShape,
        border = BorderStroke(1.dp, border),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = content),
        contentPadding = PaddingValues(horizontal = 22.dp),
        interactionSource = interaction,
        modifier = modifier.height(height).pressScale(interaction, 0.97f),
    ) {
        if (glyph != null) {
            Symbol(glyph, contentDescription = null, size = 20.dp, tint = content)
            Spacer(Modifier.width(8.dp))
        }
        Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
    }
}

/** A small tonal action pill (member management, resolve, edit): 38 dp, container + its on-role. */
@Composable
internal fun TeamTonalPill(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    glyph: Char? = null,
    container: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    content: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    val interaction = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = container,
        contentColor = content,
        interactionSource = interaction,
        modifier = modifier.height(38.dp).pressScale(interaction, 0.96f),
    ) {
        Row(
            Modifier.padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (glyph != null) {
                Symbol(glyph, contentDescription = null, size = 17.dp, tint = content, filled = true)
            }
            Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
        }
    }
}

/** A tonal meta chip with an optional glyph — role, label, verified, count. */
@Composable
internal fun TeamChip(
    text: String,
    container: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    content: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    glyph: Char? = null,
) {
    Surface(shape = CircleShape, color = container, contentColor = content) {
        Row(
            Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            if (glyph != null) {
                Symbol(glyph, contentDescription = null, size = 15.dp, tint = content, filled = true)
            }
            Text(
                text,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

/**
 * A role as colour, the same everywhere it appears: owner gold/tertiary,
 * admin purple/secondary, editor teal/primary, viewer neutral slate.
 */
@Composable
internal fun RoleChip(role: String) {
    val c = MaterialTheme.colorScheme
    val (container, content, glyph) = when (role) {
        "owner" -> Triple(c.tertiaryContainer, c.onTertiaryContainer, CaSymbols.workspacePremium)
        "admin" -> Triple(c.secondaryContainer, c.onSecondaryContainer, CaSymbols.star)
        "editor" -> Triple(c.primaryContainer, c.onPrimaryContainer, CaSymbols.edit)
        else -> Triple(c.surfaceContainerHigh, c.onSurfaceVariant, CaSymbols.visibility)
    }
    TeamChip(roleLabel(role), container = container, content = content, glyph = glyph)
}

/** The app's text field: 18 dp radius on a raised slate fill, teal focus ring. */
@Composable
internal fun TeamField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    singleLine: Boolean = false,
    minLines: Int = 1,
    numeric: Boolean = false,
) {
    val c = MaterialTheme.colorScheme
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = singleLine,
        minLines = minLines,
        shape = RoundedCornerShape(18.dp),
        keyboardOptions = if (numeric) {
            KeyboardOptions(keyboardType = KeyboardType.Number)
        } else {
            KeyboardOptions.Default
        },
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = c.primary,
            unfocusedBorderColor = c.outlineVariant,
            focusedLabelColor = c.primary,
            unfocusedLabelColor = c.onSurfaceVariant,
            focusedContainerColor = c.surfaceContainerHigh,
            unfocusedContainerColor = c.surfaceContainerHigh,
            cursorColor = c.primary,
        ),
        modifier = modifier,
    )
}

/** An error/notice as a banner card, not loose red text. */
@Composable
internal fun TeamNoticeBanner(text: String) {
    val c = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().padding(vertical = 8.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(c.errorContainer)
            .border(1.dp, c.outlineVariant, RoundedCornerShape(20.dp))
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Symbol(
            CaSymbols.error, contentDescription = null, size = 21.dp,
            tint = c.onErrorContainer, filled = true,
        )
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = c.onErrorContainer,
            modifier = Modifier.weight(1f),
        )
    }
}

/** Empty / unavailable: tonal icon disc, bold title, muted body, centred in its card. */
@Composable
internal fun TeamEmptyState(glyph: Char, title: String, body: String? = null) {
    val c = MaterialTheme.colorScheme
    TeamCard {
        Column(
            Modifier.fillMaxWidth().padding(vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                Modifier.size(64.dp).clip(CircleShape).background(c.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Symbol(
                    glyph, contentDescription = null, size = 32.dp,
                    tint = c.onPrimaryContainer, filled = true,
                )
            }
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = c.onSurface,
                textAlign = TextAlign.Center,
            )
            if (body != null) {
                Text(
                    body,
                    style = MaterialTheme.typography.bodyMedium,
                    color = c.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.widthIn(max = 420.dp),
                )
            }
        }
    }
}

/** Loading: the app's progress ring, centred, with room to breathe. */
@Composable
internal fun TeamLoading() {
    Box(
        Modifier.fillMaxWidth().padding(vertical = 28.dp),
        contentAlignment = Alignment.Center,
    ) {
        CircularProgressIndicator(strokeWidth = 3.dp, modifier = Modifier.size(34.dp))
    }
}

@Composable
internal fun TeamAvatar(name: String, photoUrl: String?, size: Dp = 52.dp) {
    // Photo URL is stored server-side; the tile draws initials on the brand
    // gradient (the same treatment as plugin tiles) so no image fetch is
    // needed to tell teams apart.
    val c = MaterialTheme.colorScheme
    Box(
        Modifier.size(size).clip(RoundedCornerShape(size * 0.34f))
            .background(Brush.linearGradient(listOf(c.primary, c.secondary))),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            name.trim().take(1).uppercase().ifEmpty { "?" },
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = c.onPrimary,
        )
    }
}

/**
 * A member's real photo where there is one, initials where there is not —
 * the shared [ProfileAvatar], so a verified member's ring is the current
 * theme's primary colour, exactly as on profiles and comments elsewhere.
 */
@Composable
internal fun MemberAvatar(backend: IdeBackend, member: UiTeamMember, size: Dp = 48.dp) {
    ProfileAvatar(
        backend = backend,
        name = member.displayLabel.removePrefix("@"),
        avatarUrl = member.avatarUrl,
        size = size,
        verified = member.verified,
    )
}

internal fun parseTeamColor(hex: String): Color {
    val clean = hex.removePrefix("#")
    val value = clean.toLongOrNull(16) ?: return Color(0xFF7C4DFF)
    return if (clean.length == 6) Color(0xFF000000 or value) else Color(value)
}

@Composable
internal fun roleLabel(role: String): String = stringResource(
    when (role) {
        "owner" -> Res.string.team_role_owner
        "admin" -> Res.string.team_role_admin
        "editor" -> Res.string.team_role_editor
        else -> Res.string.team_role_viewer
    },
)

/**
 * Markdown body for discussion messages and line comments: the shared
 * renderer with a flattened heading scale (like the store listing prose),
 * selectable text, and fenced code as a syntax-highlighted [CodeSample]
 * (pinned LTR inside, whatever the locale) with a copy pill.
 */
@Composable
internal fun TeamMarkdownBody(text: String, modifier: Modifier = Modifier) {
    @Suppress("DEPRECATION") val clipboard = LocalClipboardManager.current
    var copiedCode by remember(text) { mutableStateOf<String?>(null) }
    SelectionContainer(modifier) {
        Markdown(
            text,
            paragraphStyle = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            headingStyle = { level ->
                when (level) {
                    1 -> MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                    2 -> MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                    else -> MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold)
                }
            },
            codeBlock = { code, lang ->
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    CodeSample(code, lang)
                    TeamTonalPill(
                        label = stringResource(
                            if (copiedCode == code) {
                                Res.string.team_code_copied
                            } else {
                                Res.string.team_copy_code
                            },
                        ),
                        glyph = if (copiedCode == code) CaSymbols.check else CaSymbols.notes,
                        onClick = {
                            clipboard.setText(AnnotatedString(code))
                            copiedCode = code
                        },
                    )
                }
            },
        )
    }
}

/**
 * One discussion message as a chat bubble: mine sits at the reading end on
 * the teal container with its tail corner clipped, everyone else's at the
 * start on slate — mirrored automatically under RTL, since every corner
 * and inset here is start/end. A highlighted (jumped-to) message gains a
 * primary ring so the eye lands on it.
 */
@Composable
private fun DiscussionMessageCard(
    backend: IdeBackend,
    message: UiTeamDiscussionMessage,
    highlighted: Boolean,
    canManage: Boolean,
    onQuoteClick: (String) -> Unit,
    onReply: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onPin: () -> Unit,
    onReact: (String) -> Unit,
) {
    val c = MaterialTheme.colorScheme
    val shape = if (message.mine) {
        RoundedCornerShape(topStart = 26.dp, topEnd = 8.dp, bottomEnd = 26.dp, bottomStart = 26.dp)
    } else {
        RoundedCornerShape(topStart = 8.dp, topEnd = 26.dp, bottomEnd = 26.dp, bottomStart = 26.dp)
    }
    Box(
        Modifier.fillMaxWidth()
            .padding(
                start = if (message.mine) 36.dp else 0.dp,
                end = if (message.mine) 0.dp else 36.dp,
            ),
    ) {
        TeamCard(
            container = when {
                highlighted -> c.primaryContainer
                message.mine -> c.primaryContainer.copy(alpha = 0.55f)
                else -> c.surfaceContainer
            },
            shape = shape,
            border = BorderStroke(
                if (highlighted) 2.dp else 1.dp,
                if (highlighted) c.primary else c.outlineVariant,
            ),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Real photo where there is one; a verified author gets the
                // theme-primary ring, as everywhere else in the app.
                ProfileAvatar(
                    backend = backend,
                    name = message.authorLabel.removePrefix("@"),
                    avatarUrl = message.avatarUrl,
                    size = 44.dp,
                    verified = message.verified,
                )
                Column(
                    Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        message.authorLabel,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = c.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        RoleChip(message.role)
                        message.label?.takeIf { it.isNotBlank() }?.let { label ->
                            TeamChip(
                                label,
                                container = c.secondaryContainer,
                                content = c.onSecondaryContainer,
                            )
                        }
                        if (message.verified) {
                            TeamChip(
                                stringResource(Res.string.team_verified_badge),
                                container = c.primaryContainer,
                                content = c.onPrimaryContainer,
                                glyph = CaSymbols.verified,
                            )
                        }
                        if (message.pinned) {
                            TeamChip(
                                stringResource(Res.string.team_discussion_pinned),
                                container = c.tertiaryContainer,
                                content = c.onTertiaryContainer,
                                glyph = CaSymbols.bookmark,
                            )
                        }
                    }
                }
                message.createdAt?.let { createdAt ->
                    Text(
                        if (createdAt.length >= 16) createdAt.substring(11, 16) else createdAt,
                        style = MaterialTheme.typography.bodySmall,
                        color = c.onSurfaceVariant,
                    )
                }
            }
            val replyToId = message.replyTo
            if (replyToId != null) {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                        .background(c.primary)
                        .clickable { onQuoteClick(replyToId) },
                ) {
                    // The accent bar on the reading edge, like a quoted
                    // reply: the primary behind, the quote inset over it.
                    Spacer(Modifier.width(4.dp))
                    Column(
                        Modifier.weight(1f)
                            .clip(RoundedCornerShape(topEnd = 16.dp, bottomEnd = 16.dp))
                            .background(c.surfaceContainerHigh)
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        message.replyAuthorLabel?.let { author ->
                            Text(
                                author,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = c.primary,
                            )
                        }
                        message.replyBody?.let { quoted ->
                            Text(
                                quoted,
                                style = MaterialTheme.typography.bodySmall,
                                color = c.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
            if (message.deleted) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Symbol(
                        CaSymbols.block, contentDescription = null, size = 17.dp,
                        tint = c.onSurfaceVariant,
                    )
                    Text(
                        stringResource(Res.string.team_discussion_deleted),
                        style = MaterialTheme.typography.bodyMedium,
                        fontStyle = FontStyle.Italic,
                        color = c.onSurfaceVariant,
                    )
                }
            } else {
                TeamMarkdownBody(message.body)
                if (message.edited) {
                    Text(
                        stringResource(Res.string.team_discussion_edited),
                        style = MaterialTheme.typography.bodySmall,
                        fontStyle = FontStyle.Italic,
                        color = c.onSurfaceVariant,
                    )
                }
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                message.reactions.forEach { reaction ->
                    PillChip(
                        label = "${reaction.emoji} ${reaction.count}",
                        selected = reaction.mine,
                        onClick = { onReact(reaction.emoji) },
                    )
                }
                listOf("❤️", "👍", "🎉", "👀")
                    .filter { emoji -> message.reactions.none { it.emoji == emoji } }
                    .forEach { emoji ->
                        PillChip(
                            label = emoji,
                            selected = false,
                            onClick = { onReact(emoji) },
                        )
                    }
            }
            HorizontalDivider(color = c.outlineVariant)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (!message.deleted) {
                    TeamTonalPill(
                        label = stringResource(Res.string.team_discussion_reply),
                        glyph = CaSymbols.forum,
                        onClick = onReply,
                    )
                }
                if (message.mine && !message.deleted) {
                    TeamTonalPill(
                        label = stringResource(Res.string.team_discussion_edit),
                        glyph = CaSymbols.edit,
                        onClick = onEdit,
                    )
                }
                if ((message.mine || canManage) && !message.deleted) {
                    TeamTonalPill(
                        label = stringResource(Res.string.team_discussion_delete),
                        glyph = CaSymbols.delete,
                        container = c.errorContainer,
                        content = c.onErrorContainer,
                        onClick = onDelete,
                    )
                }
                if (canManage) {
                    TeamTonalPill(
                        label = stringResource(
                            if (message.pinned) {
                                Res.string.team_discussion_unpin
                            } else {
                                Res.string.team_discussion_pin
                            },
                        ),
                        glyph = CaSymbols.bookmark,
                        container = if (message.pinned) {
                            c.tertiaryContainer
                        } else {
                            c.surfaceContainerHigh
                        },
                        content = if (message.pinned) {
                            c.onTertiaryContainer
                        } else {
                            c.onSurfaceVariant
                        },
                        onClick = onPin,
                    )
                }
            }
        }
    }
}

/**
 * Full-screen private chat for ONE team — never a general/global room.
 * Every read/write is scoped by team id and re-authorized server-side
 * (members only; outsiders and kicked/suspended members get refusals).
 * Bubbles, quoted replies with jump-to-original, mention autocomplete,
 * reactions, pinned bar with jump, edit/delete, typing, unread divider,
 * date separators, search, rich formatting and code blocks — the same
 * components and sizes as the embedded discussion, at chat-app scale.
 */
@Composable
private fun TeamChatPage(
    backend: IdeBackend,
    team: UiTeam,
    canManage: Boolean,
    onBack: () -> Unit,
    onNotice: (String?) -> Unit,
) {
    val c = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var messages by remember(team.id) { mutableStateOf<List<UiTeamDiscussionMessage>>(emptyList()) }
    var members by remember(team.id) { mutableStateOf<List<UiTeamMember>>(emptyList()) }
    var lastReadAt by remember(team.id) { mutableStateOf<String?>(null) }
    var unread by remember(team.id) { mutableStateOf(0) }
    var typingLabels by remember(team.id) { mutableStateOf<List<String>>(emptyList()) }
    var composer by remember(team.id) { mutableStateOf("") }
    var replyTo by remember(team.id) { mutableStateOf<UiTeamDiscussionMessage?>(null) }
    var editing by remember(team.id) { mutableStateOf<UiTeamDiscussionMessage?>(null) }
    var search by remember(team.id) { mutableStateOf("") }
    var highlightedId by remember(team.id) { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState()

    suspend fun refresh() {
        backend.team.discussion(team.id).value?.let { state ->
            if (lastReadAt == null) { lastReadAt = state.lastReadAt; unread = state.unread }
            messages = state.messages
        }
    }
    LaunchedEffect(team.id) {
        members = backend.team.members(team.id).value.orEmpty()
        refresh()
        backend.team.markDiscussionRead(team.id)
        while (true) {
            delay(2_000)
            refresh()
            typingLabels = backend.team.discussionTyping(team.id, composer.isNotBlank())
                .value.orEmpty()
            backend.team.markDiscussionRead(team.id)
        }
    }
    fun act(action: suspend () -> String?) {
        scope.launch {
            onNotice(runCatching { action() }.getOrElse { it.message })
            refresh()
        }
    }
    fun jumpTo(messageId: String) {
        val index = messages.indexOfFirst { it.id == messageId }
        if (index >= 0) {
            highlightedId = messageId
            scope.launch { listState.animateScrollToItem(index) }
        }
    }
    val visible = if (search.isBlank()) messages else messages.filter {
        it.body.contains(search, ignoreCase = true) ||
            it.authorLabel.contains(search, ignoreCase = true)
    }
    val pinned = messages.filter { it.pinned && !it.deleted }
    // Mention autocomplete: trailing @partial in the composer.
    val mentionQuery = composer.substringAfterLast('@', "")
        .takeIf { composer.contains('@') && !it.contains(' ') && !it.contains('\n') }
    val mentionMatches = if (mentionQuery == null) emptyList() else members.filter {
        (it.handle ?: "").contains(mentionQuery, ignoreCase = true) ||
            it.displayLabel.contains(mentionQuery, ignoreCase = true)
    }.take(5)

    Column(Modifier.fillMaxSize().background(c.background)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Symbol(
                CaSymbols.arrowBack,
                contentDescription = stringResource(Res.string.team_cancel),
                size = 24.dp, tint = c.onSurface,
                modifier = Modifier.clip(CircleShape).clickable { onBack() }.padding(6.dp),
            )
            TeamAvatar(team.name, team.photoUrl, size = 44.dp)
            Column(Modifier.weight(1f)) {
                Text(
                    team.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold, color = c.onSurface,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Text(
                    stringResource(Res.string.team_chat_private) + " · " +
                        stringResource(Res.string.team_members_count, members.size),
                    style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        HorizontalDivider(color = c.outlineVariant)
        Box(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            TeamField(
                value = search,
                onValueChange = { search = it },
                label = stringResource(Res.string.team_chat_search),
                minLines = 1,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (pinned.isNotEmpty()) {
            val latest = pinned.last()
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                    .clip(RoundedCornerShape(16.dp)).background(c.tertiaryContainer)
                    .clickable { jumpTo(latest.id) }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Symbol(
                    CaSymbols.bookmark, contentDescription = null, size = 18.dp,
                    tint = c.onTertiaryContainer, filled = true,
                )
                Text(
                    "${latest.authorLabel}: ${latest.body}",
                    style = MaterialTheme.typography.bodySmall, color = c.onTertiaryContainer,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                TeamChip(pinned.size.toString())
            }
            Spacer(Modifier.height(8.dp))
        }
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (visible.isEmpty()) {
                item(key = "chat-empty") {
                    TeamEmptyState(
                        glyph = CaSymbols.forum,
                        title = team.name,
                        body = stringResource(Res.string.team_discussion_empty),
                    )
                }
            }
            itemsIndexed(visible, key = { _, m -> m.id }) { index, message ->
                val day = (message.createdAt ?: "").take(10)
                if (day.isNotEmpty() &&
                    (index == 0 || (visible[index - 1].createdAt ?: "").take(10) != day)
                ) {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        TeamChip(day)
                    }
                }
                val readMark = lastReadAt ?: ""
                val firstUnread = unread > 0 && readMark.isNotEmpty() &&
                    (message.createdAt ?: "") > readMark &&
                    (index == 0 || (visible[index - 1].createdAt ?: "") <= readMark)
                if (firstUnread) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        HorizontalDivider(Modifier.weight(1f), color = c.primary)
                        Text(
                            stringResource(Res.string.team_discussion_unread),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold, color = c.primary,
                        )
                        HorizontalDivider(Modifier.weight(1f), color = c.primary)
                    }
                }
                DiscussionMessageCard(
                    backend = backend,
                    message = message,
                    highlighted = highlightedId == message.id,
                    canManage = canManage,
                    onQuoteClick = { jumpTo(it) },
                    onReply = { replyTo = message; editing = null },
                    onEdit = { editing = message; composer = message.body; replyTo = null },
                    onDelete = { act { backend.team.deleteDiscussion(message.id) } },
                    onPin = { act { backend.team.pinDiscussion(message.id, !message.pinned) } },
                    onReact = { emoji -> act { backend.team.reactDiscussion(message.id, emoji) } },
                )
            }
            if (typingLabels.isNotEmpty()) {
                item(key = "chat-typing") {
                    Text(
                        stringResource(
                            Res.string.team_discussion_typing, typingLabels.joinToString(", "),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        fontStyle = FontStyle.Italic, color = c.onSurfaceVariant,
                    )
                }
            }
        }
        if (mentionMatches.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                mentionMatches.forEach { member ->
                    val handle = member.handle ?: member.displayLabel
                    PillChip(
                        label = "@$handle",
                        selected = false,
                        onClick = {
                            composer = composer.substringBeforeLast('@') + "@$handle "
                        },
                    )
                }
            }
        }
        Column(
            Modifier.fillMaxWidth().background(c.surfaceContainerLow)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            replyTo?.let { replying ->
                ComposerContextBar(
                    glyph = CaSymbols.forum,
                    text = stringResource(
                        Res.string.team_discussion_replying_to, replying.authorLabel,
                    ),
                    onCancel = { replyTo = null },
                )
            }
            if (editing != null) {
                ComposerContextBar(
                    glyph = CaSymbols.edit,
                    text = stringResource(Res.string.team_discussion_editing),
                    onCancel = { editing = null; composer = "" },
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Symbol(
                    CaSymbols.codeBlocks,
                    contentDescription = stringResource(Res.string.team_discussion_markdown_hint),
                    size = 24.dp, tint = c.onSurfaceVariant,
                    modifier = Modifier.clip(CircleShape).clickable {
                        composer += if (composer.isBlank()) "```kotlin\n\n```" else "\n```kotlin\n\n```"
                    }.padding(6.dp),
                )
                Box(Modifier.weight(1f)) {
                    TeamField(
                        value = composer,
                        onValueChange = { composer = it },
                        label = stringResource(Res.string.team_discussion_hint),
                        minLines = 1,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                TeamPill(
                    label = stringResource(
                        if (editing != null) Res.string.team_save
                        else Res.string.team_discussion_send,
                    ),
                    glyph = if (editing != null) CaSymbols.check else CaSymbols.arrowForward,
                    height = 48.dp,
                    enabled = composer.isNotBlank(),
                    onClick = {
                        val body = composer.trim()
                        val editingId = editing?.id
                        val replyId = replyTo?.id
                        composer = ""; replyTo = null; editing = null
                        act {
                            if (editingId != null) backend.team.editDiscussion(editingId, body)
                            else backend.team.postDiscussion(team.id, body, replyId)
                        }
                    },
                )
            }
        }
    }
}

