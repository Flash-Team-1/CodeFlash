package dev.ide.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.ide.ui.backend.IdeBackend
import dev.ide.ui.backend.UiTeam
import dev.ide.ui.backend.UiTeamActivity
import dev.ide.ui.backend.UiTeamDiscussionMessage
import dev.ide.ui.backend.UiTeamInvite
import dev.ide.ui.backend.UiTeamMember
import dev.ide.ui.backend.UiTeamProject
import dev.ide.ui.backend.UiTeamStats
import dev.ide.ui.components.Chip
import dev.ide.ui.components.CodeSample
import dev.ide.ui.components.PillChip
import dev.ide.ui.dialog.AlertDialog
import dev.ide.ui.markdown.Markdown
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
import dev.ide.ui.platform.PlatformBackHandler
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
                notice?.let { text ->
                    Text(
                        text,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                    )
                }
                when {
                    flag?.allowed != true -> Text(
                        stringResource(Res.string.team_unavailable),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(20.dp),
                    )
                    openTeamId != null -> TeamDetail(
                        backend = backend,
                        team = teams.firstOrNull { it.id == openTeamId },
                        onOpenProjectRoot = onOpenProjectRoot,
                        onNotice = { notice = it },
                        onChanged = { epoch++ },
                    )
                    else -> LazyColumn(
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (invites.isNotEmpty()) {
                            item(key = "invites-title") { SectionTitle(stringResource(Res.string.team_invites)) }
                            items(invites, key = { it.inviteId }) { invite ->
                                TeamCard {
                                    Text(
                                        stringResource(
                                            Res.string.team_invite_from,
                                            invite.teamName, roleLabel(invite.role),
                                        ),
                                        style = MaterialTheme.typography.titleSmall,
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(onClick = {
                                            act { backend.team.respondInvite(invite.inviteId, true) }
                                        }) { Text(stringResource(Res.string.team_accept)) }
                                        OutlinedButton(onClick = {
                                            act { backend.team.respondInvite(invite.inviteId, false) }
                                        }) { Text(stringResource(Res.string.team_decline)) }
                                    }
                                }
                            }
                        }
                        item(key = "teams-title") {
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                SectionTitle(stringResource(Res.string.team_my_teams))
                                Button(onClick = { creating = true }) {
                                    Text(stringResource(Res.string.team_create))
                                }
                            }
                        }
                        if (teams.isEmpty()) {
                            item(key = "empty") {
                                Text(
                                    stringResource(Res.string.team_empty),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        items(teams, key = { it.id }) { team ->
                            TeamCard(onClick = { openTeamId = team.id }) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    TeamAvatar(team.name, team.photoUrl)
                                    Spacer(Modifier.width(12.dp))
                                    Column {
                                        Text(team.name, style = MaterialTheme.typography.titleSmall)
                                        Text(
                                            stringResource(Res.string.team_members_count, team.memberCount) +
                                                " · " + roleLabel(team.myRole),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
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

@Composable
private fun TeamDetail(
    backend: IdeBackend,
    team: UiTeam?,
    onOpenProjectRoot: (String) -> Unit,
    onNotice: (String?) -> Unit,
    onChanged: () -> Unit,
) {
    if (team == null) return
    val scope = rememberCoroutineScope()
    @Suppress("DEPRECATION") val clipboard = LocalClipboardManager.current
    var epoch by remember(team.id) { mutableStateOf(0) }
    var members by remember(team.id) { mutableStateOf<List<UiTeamMember>>(emptyList()) }
    var projects by remember(team.id) { mutableStateOf<List<UiTeamProject>>(emptyList()) }
    var activity by remember(team.id) { mutableStateOf<List<UiTeamActivity>>(emptyList()) }
    var stats by remember(team.id) { mutableStateOf<UiTeamStats?>(null) }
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
    }

    fun act(action: suspend () -> String?) {
        scope.launch {
            onNotice(runCatching { action() }.getOrElse { it.message })
            epoch++
            onChanged()
        }
    }

    LazyColumn(
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "head") {
            TeamCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TeamAvatar(team.name, team.photoUrl)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(team.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(
                            roleLabel(team.myRole),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (canManage) {
                        TextButton(onClick = { editing = true }) {
                            Text(stringResource(Res.string.team_edit_team))
                        }
                    }
                }
                stats?.let { s ->
                    Spacer(Modifier.height(8.dp))
                    Text(stringResource(Res.string.team_stats), style = MaterialTheme.typography.titleSmall)
                    Text(
                        stringResource(
                            Res.string.team_stats_line,
                            s.members, s.projects, s.files, s.ops, s.openComments,
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        item(key = "projects-title") { SectionTitle(stringResource(Res.string.team_projects)) }
        if (canEdit) {
            item(key = "share") {
                OutlinedButton(onClick = { act { backend.team.shareCurrentProject(team.id) } }) {
                    Text(stringResource(Res.string.team_share_current))
                }
            }
        }
        items(projects, key = { it.projectId }) { project ->
            TeamCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(project.name, style = MaterialTheme.typography.titleSmall)
                        Text(
                            "${project.fileCount}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Button(onClick = {
                        scope.launch {
                            val outcome = backend.team.openProject(project.projectId)
                            val root = outcome.value
                            if (root != null) onOpenProjectRoot(root) else onNotice(outcome.error)
                        }
                    }) { Text(stringResource(Res.string.team_open_project)) }
                }
            }
        }

        item(key = "discussion-title") {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SectionTitle(stringResource(Res.string.team_discussion_title))
                if (discussionUnread > 0) Chip("$discussionUnread")
            }
        }
        val pinnedMessages = messages.filter { it.pinned && !it.deleted }
        if (pinnedMessages.isNotEmpty()) {
            item(key = "discussion-pinned") {
                TeamCard {
                    Chip(stringResource(Res.string.team_discussion_pinned))
                    pinnedMessages.forEach { pinned ->
                        Text(
                            "${pinned.authorLabel}: ${pinned.body}",
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth()
                                .clickable { highlightId = pinned.id }
                                .padding(vertical = 2.dp),
                        )
                    }
                }
            }
        }
        if (messages.isEmpty()) {
            item(key = "discussion-empty") {
                Text(
                    stringResource(Res.string.team_discussion_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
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
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (date != null && date != prevDate) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                        Chip(date)
                    }
                }
                if (firstUnread) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier.weight(1f).height(1.dp)
                                .background(MaterialTheme.colorScheme.primary),
                        )
                        Text(
                            stringResource(Res.string.team_discussion_unread),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Box(
                            Modifier.weight(1f).height(1.dp)
                                .background(MaterialTheme.colorScheme.primary),
                        )
                    }
                }
                DiscussionMessageCard(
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
                Text(
                    stringResource(
                        Res.string.team_discussion_typing,
                        typingLabels.joinToString(", "),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        item(key = "discussion-composer") {
            TeamCard {
                val replying = replyTo
                if (replying != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            stringResource(
                                Res.string.team_discussion_replying_to, replying.authorLabel,
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { replyTo = null }) {
                            Text(stringResource(Res.string.team_cancel))
                        }
                    }
                }
                if (editingMessage != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            stringResource(Res.string.team_discussion_editing),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = {
                            editingMessage = null
                            composer = ""
                        }) { Text(stringResource(Res.string.team_cancel)) }
                    }
                }
                OutlinedTextField(
                    value = composer,
                    onValueChange = { composer = it },
                    label = { Text(stringResource(Res.string.team_discussion_hint)) },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    stringResource(Res.string.team_discussion_markdown_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (composerPreview && composer.isNotBlank()) {
                    TeamMarkdownBody(composer)
                }
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PillChip(
                        label = stringResource(Res.string.team_discussion_preview),
                        selected = composerPreview,
                        onClick = { composerPreview = !composerPreview },
                    )
                    Spacer(Modifier.weight(1f))
                    Button(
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
                    ) {
                        Text(
                            stringResource(
                                if (editingMessage != null) {
                                    Res.string.team_save
                                } else {
                                    Res.string.team_discussion_send
                                },
                            ),
                        )
                    }
                }
            }
        }

        item(key = "members-title") { SectionTitle(stringResource(Res.string.team_members)) }
        items(members, key = { it.userId }) { member ->
            TeamCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    MemberAvatar(member)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(member.displayLabel, style = MaterialTheme.typography.titleSmall)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Chip(roleLabel(member.role))
                            member.label?.takeIf { it.isNotBlank() }?.let { Chip(it) }
                            if (member.verified) Chip(stringResource(Res.string.team_verified_badge))
                            if (member.status == "suspended") {
                                Chip(stringResource(Res.string.team_suspended_badge))
                            }
                        }
                    }
                }
                if (canManage) {
                    TextButton(onClick = { labelTarget = member }) {
                        Text(stringResource(Res.string.team_label_set))
                    }
                }
                if (canManage && member.role != "owner") {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf("admin", "editor", "viewer").forEach { role ->
                            PillChip(
                                label = roleLabel(role),
                                selected = member.role == role,
                                onClick = {
                                    act { backend.team.setMember(team.id, member.userId, "role", role) }
                                },
                            )
                        }
                        if (member.status == "suspended") {
                            TextButton(onClick = {
                                act { backend.team.setMember(team.id, member.userId, "unsuspend", null) }
                            }) { Text(stringResource(Res.string.team_unsuspend)) }
                        } else {
                            TextButton(onClick = {
                                act { backend.team.setMember(team.id, member.userId, "suspend", null) }
                            }) { Text(stringResource(Res.string.team_suspend)) }
                        }
                        TextButton(onClick = {
                            act { backend.team.setMember(team.id, member.userId, "kick", null) }
                        }) { Text(stringResource(Res.string.team_kick)) }
                        if (team.myRole == "owner") {
                            TextButton(onClick = {
                                act { backend.team.setMember(team.id, member.userId, "transfer", null) }
                            }) { Text(stringResource(Res.string.team_transfer)) }
                        }
                    }
                }
            }
        }

        if (canManage) {
            item(key = "invite") {
                TeamCard {
                    Text(stringResource(Res.string.team_invite_username), style = MaterialTheme.typography.titleSmall)
                    OutlinedTextField(
                        value = inviteUsername,
                        onValueChange = { inviteUsername = it },
                        label = { Text(stringResource(Res.string.team_username)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(stringResource(Res.string.team_invite_role), style = MaterialTheme.typography.bodyMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf("admin", "editor", "viewer").forEach { role ->
                            PillChip(
                                label = roleLabel(role),
                                selected = inviteRole == role,
                                onClick = { inviteRole = role },
                            )
                        }
                    }
                    Button(
                        enabled = inviteUsername.isNotBlank(),
                        onClick = {
                            val username = inviteUsername.trim()
                            inviteUsername = ""
                            act { backend.team.inviteByUsername(team.id, username, inviteRole) }
                        },
                    ) { Text(stringResource(Res.string.team_invite_username)) }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = maxUses,
                            onValueChange = { maxUses = it.filter { ch -> ch.isDigit() }.take(3) },
                            label = { Text(stringResource(Res.string.team_max_uses)) },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = expiresHours,
                            onValueChange = { expiresHours = it.filter { ch -> ch.isDigit() }.take(4) },
                            label = { Text(stringResource(Res.string.team_expires_hours)) },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    OutlinedButton(onClick = {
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
                    }) { Text(stringResource(Res.string.team_invite_link)) }
                    inviteLink?.let { link ->
                        Text(
                            stringResource(Res.string.team_invite_link_copied),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(link, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }

        item(key = "activity-title") { SectionTitle(stringResource(Res.string.team_activity)) }
        items(activity, key = { it.id }) { entry ->
            TeamCard {
                Text(
                    "${entry.actorLabel} · ${entry.kind}",
                    style = MaterialTheme.typography.bodyMedium,
                )
                entry.createdAt?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        if (team.myRole != "owner") {
            item(key = "leave") {
                OutlinedButton(onClick = { act { backend.team.leaveTeam(team.id) } }) {
                    Text(stringResource(Res.string.team_leave))
                }
            }
        }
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
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(Res.string.team_name)) },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = photo,
                    onValueChange = { photo = it },
                    label = { Text(stringResource(Res.string.team_photo_url)) },
                    singleLine = true,
                )
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = { onSave(name.trim(), photo.trim()) }) {
                Text(stringResource(Res.string.team_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(Res.string.team_cancel)) }
        },
    )
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
}

@Composable
private fun TeamCard(onClick: (() -> Unit)? = null, content: @Composable () -> Unit) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            content()
        }
    }
}

@Composable
internal fun TeamAvatar(name: String, photoUrl: String?) {
    // Photo URL is stored server-side; the tile draws initials (the same
    // treatment as plugin tiles) so no image fetch is needed to tell teams apart.
    Box(
        Modifier.size(44.dp).clip(CircleShape)
            .background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            name.trim().take(1).uppercase().ifEmpty { "?" },
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
        )
    }
}

@Composable
internal fun MemberAvatar(member: UiTeamMember) {
    Box(
        Modifier.size(40.dp).clip(CircleShape).background(parseTeamColor(member.color)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            member.displayLabel.removePrefix("@").take(1).uppercase().ifEmpty { "?" },
            style = MaterialTheme.typography.titleSmall,
            color = Color.White,
        )
    }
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
 * with a copy button.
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
                    1 -> MaterialTheme.typography.titleMedium
                    2 -> MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                    else -> MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold)
                }
            },
            codeBlock = { code, lang ->
                Column {
                    CodeSample(code, lang)
                    TextButton(onClick = {
                        clipboard.setText(AnnotatedString(code))
                        copiedCode = code
                    }) {
                        Text(
                            stringResource(
                                if (copiedCode == code) {
                                    Res.string.team_code_copied
                                } else {
                                    Res.string.team_copy_code
                                },
                            ),
                        )
                    }
                }
            },
        )
    }
}

@Composable
private fun DiscussionAvatar(message: UiTeamDiscussionMessage) {
    // Initials tile (same treatment as member avatars); a verified author
    // gets a primary ring around the photo tile.
    Box(
        Modifier.size(40.dp)
            .then(
                if (message.verified) {
                    Modifier.border(2.dp, MaterialTheme.colorScheme.primary, CircleShape)
                } else {
                    Modifier
                },
            )
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            message.authorLabel.removePrefix("@").take(1).uppercase().ifEmpty { "?" },
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
        )
    }
}

@Composable
private fun DiscussionMessageCard(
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
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = if (highlighted) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                DiscussionAvatar(message)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(message.authorLabel, style = MaterialTheme.typography.titleSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Chip(roleLabel(message.role))
                        message.label?.takeIf { it.isNotBlank() }?.let { Chip(it) }
                        if (message.verified) Chip(stringResource(Res.string.team_verified_badge))
                        if (message.pinned) Chip(stringResource(Res.string.team_discussion_pinned))
                    }
                }
                message.createdAt?.let { createdAt ->
                    Text(
                        if (createdAt.length >= 16) createdAt.substring(11, 16) else createdAt,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            val replyToId = message.replyTo
            if (replyToId != null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                        .clickable { onQuoteClick(replyToId) },
                ) {
                    Column(
                        Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        message.replyAuthorLabel?.let { author ->
                            Text(
                                author,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        message.replyBody?.let { quoted ->
                            Text(
                                quoted,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
            if (message.deleted) {
                Text(
                    stringResource(Res.string.team_discussion_deleted),
                    style = MaterialTheme.typography.bodyMedium,
                    fontStyle = FontStyle.Italic,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                TeamMarkdownBody(message.body)
                if (message.edited) {
                    Text(
                        stringResource(Res.string.team_discussion_edited),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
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
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (!message.deleted) {
                    TextButton(onClick = onReply) {
                        Text(stringResource(Res.string.team_discussion_reply))
                    }
                }
                if (message.mine && !message.deleted) {
                    TextButton(onClick = onEdit) {
                        Text(stringResource(Res.string.team_discussion_edit))
                    }
                }
                if ((message.mine || canManage) && !message.deleted) {
                    TextButton(onClick = onDelete) {
                        Text(stringResource(Res.string.team_discussion_delete))
                    }
                }
                if (canManage) {
                    TextButton(onClick = onPin) {
                        Text(
                            stringResource(
                                if (message.pinned) {
                                    Res.string.team_discussion_unpin
                                } else {
                                    Res.string.team_discussion_pin
                                },
                            ),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MemberLabelDialog(
    member: UiTeamMember,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var label by remember(member.userId) { mutableStateOf(member.label.orEmpty()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.team_label_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(member.displayLabel, style = MaterialTheme.typography.titleSmall)
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text(stringResource(Res.string.team_label_hint)) },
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
            TextButton(onClick = { onSave(label) }) {
                Text(stringResource(Res.string.team_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(Res.string.team_cancel)) }
        },
    )
}
