package dev.ide.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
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
import dev.ide.ui.backend.FileActions
import dev.ide.ui.backend.IdeBackend
import dev.ide.ui.backend.UiTeam
import dev.ide.ui.backend.UiTeamAttachment
import dev.ide.ui.backend.UiTeamActivity
import dev.ide.ui.backend.UiTeamDiscussionMessage
import dev.ide.ui.backend.UiTeamInvite
import dev.ide.ui.backend.UiTeamMember
import dev.ide.ui.backend.UiTeamMessageEdit
import dev.ide.ui.backend.UiTeamProject
import dev.ide.ui.backend.UiTeamReadReceipt
import dev.ide.ui.backend.pathLeafName
import dev.ide.ui.backend.UiTeamStats
import dev.ide.ui.components.CircularProgressIndicator
import dev.ide.ui.components.CodeSample
import dev.ide.ui.components.Eyebrow
import dev.ide.ui.components.PillChip
import dev.ide.ui.components.PrimaryActionButton
import dev.ide.ui.components.pressScale
import dev.ide.ui.dialog.AlertDialog
import dev.ide.ui.editor.preview.decodeImageBytesSampled
import dev.ide.ui.generated.resources.Res
import dev.ide.ui.generated.resources.team_accept
import dev.ide.ui.generated.resources.team_activity
import dev.ide.ui.generated.resources.team_cancel
import dev.ide.ui.generated.resources.team_disconnected
import dev.ide.ui.generated.resources.team_connected
import dev.ide.ui.generated.resources.team_stat_open_comments
import dev.ide.ui.generated.resources.team_stat_files
import dev.ide.ui.generated.resources.team_stat_edits
import dev.ide.ui.generated.resources.team_projects_count
import dev.ide.ui.generated.resources.team_presence_online_count
import dev.ide.ui.generated.resources.team_presence_online
import dev.ide.ui.generated.resources.team_presence_in_project
import dev.ide.ui.generated.resources.team_member_messages
import dev.ide.ui.generated.resources.team_member_last_active
import dev.ide.ui.generated.resources.team_files_count
import dev.ide.ui.generated.resources.team_close
import dev.ide.ui.generated.resources.team_chat_unread_count
import dev.ide.ui.generated.resources.team_chat_results
import dev.ide.ui.generated.resources.team_chat_no_results
import dev.ide.ui.generated.resources.team_chat_filter_mine
import dev.ide.ui.generated.resources.team_chat_filter_links
import dev.ide.ui.generated.resources.team_chat_filter_code
import dev.ide.ui.generated.resources.team_chat_filter_all
import dev.ide.ui.generated.resources.team_chat_clear_filters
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
import dev.ide.ui.generated.resources.team_attach_file
import dev.ide.ui.generated.resources.team_attachment_delete
import dev.ide.ui.generated.resources.team_attachment_delete_confirm
import dev.ide.ui.generated.resources.team_attachment_discard
import dev.ide.ui.generated.resources.team_attachment_download
import dev.ide.ui.generated.resources.team_attachment_downloaded
import dev.ide.ui.generated.resources.team_attachment_download_failed
import dev.ide.ui.generated.resources.team_attachment_downloading
import dev.ide.ui.generated.resources.team_attachment_failed
import dev.ide.ui.generated.resources.team_attachment_image
import dev.ide.ui.generated.resources.team_attachment_limit
import dev.ide.ui.generated.resources.team_attachment_locate_failed
import dev.ide.ui.generated.resources.team_attachment_open
import dev.ide.ui.generated.resources.team_attachment_open_failed
import dev.ide.ui.generated.resources.team_attachment_remove
import dev.ide.ui.generated.resources.team_attachment_retry
import dev.ide.ui.generated.resources.team_attachment_sending
import dev.ide.ui.generated.resources.team_attachment_unreadable
import dev.ide.ui.generated.resources.team_attachment_uploading
import dev.ide.ui.generated.resources.team_chat_searching
import dev.ide.ui.generated.resources.team_edit_history
import dev.ide.ui.generated.resources.team_edit_history_empty
import dev.ide.ui.generated.resources.team_edit_history_failed
import dev.ide.ui.generated.resources.team_edit_history_previous
import dev.ide.ui.generated.resources.team_seen_by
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
import dev.ide.ui.backend.UiTeamShareProgress
import dev.ide.ui.generated.resources.team_activity_attachment
import dev.ide.ui.generated.resources.team_activity_attachment_delete
import dev.ide.ui.generated.resources.team_activity_comment
import dev.ide.ui.generated.resources.team_activity_comment_plain
import dev.ide.ui.generated.resources.team_activity_discussion
import dev.ide.ui.generated.resources.team_activity_discussion_delete
import dev.ide.ui.generated.resources.team_activity_file_create
import dev.ide.ui.generated.resources.team_activity_file_create_plain
import dev.ide.ui.generated.resources.team_activity_file_delete
import dev.ide.ui.generated.resources.team_activity_file_delete_plain
import dev.ide.ui.generated.resources.team_activity_file_rename
import dev.ide.ui.generated.resources.team_activity_file_rename_plain
import dev.ide.ui.generated.resources.team_activity_generic
import dev.ide.ui.generated.resources.team_activity_invite_link
import dev.ide.ui.generated.resources.team_activity_invite_link_plain
import dev.ide.ui.generated.resources.team_activity_invited
import dev.ide.ui.generated.resources.team_activity_invited_plain
import dev.ide.ui.generated.resources.team_activity_member_joined
import dev.ide.ui.generated.resources.team_activity_member_kick
import dev.ide.ui.generated.resources.team_activity_member_label
import dev.ide.ui.generated.resources.team_activity_member_left
import dev.ide.ui.generated.resources.team_activity_member_role
import dev.ide.ui.generated.resources.team_activity_member_suspend
import dev.ide.ui.generated.resources.team_activity_member_transfer
import dev.ide.ui.generated.resources.team_activity_member_unsuspend
import dev.ide.ui.generated.resources.team_activity_project_shared
import dev.ide.ui.generated.resources.team_activity_project_shared_plain
import dev.ide.ui.generated.resources.team_activity_team_created
import dev.ide.ui.generated.resources.team_activity_team_updated
import dev.ide.ui.generated.resources.team_created_on
import dev.ide.ui.generated.resources.team_default_role
import dev.ide.ui.generated.resources.team_default_role_note
import dev.ide.ui.generated.resources.team_description_hint
import dev.ide.ui.generated.resources.team_pending_invites
import dev.ide.ui.generated.resources.team_share_collecting
import dev.ide.ui.generated.resources.team_share_progress_files
import dev.ide.ui.icons.CaSymbols
import dev.ide.ui.markdown.Markdown
import dev.ide.ui.platform.PlatformBackHandler
import dev.ide.ui.theme.Symbol
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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
    /** Host file picker / share / export bridge for discussion attachments. */
    fileActions: FileActions = FileActions.None,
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
                        fileActions = fileActions,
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
                            TeamCard(onClick = { openTeamId = team.id }, accent = team.myRole == "owner") {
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
                                            if (team.projectCount > 0) {
                                                TeamChip(
                                                    stringResource(
                                                        Res.string.team_projects_count,
                                                        team.projectCount,
                                                    ),
                                                    container = MaterialTheme.colorScheme
                                                        .primaryContainer,
                                                    content = MaterialTheme.colorScheme
                                                        .onPrimaryContainer,
                                                    glyph = CaSymbols.folder,
                                                )
                                            }
                                        }
                                    }
                                    Box(
                                        Modifier.size(34.dp).clip(CircleShape)
                                            .background(
                                                MaterialTheme.colorScheme.surfaceContainerHigh,
                                            )
                                            .border(
                                                1.dp,
                                                MaterialTheme.colorScheme.outlineVariant,
                                                CircleShape,
                                            ),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Symbol(
                                            CaSymbols.chevronRight,
                                            contentDescription = null,
                                            size = 20.dp,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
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
            initialDescription = "",
            initialDefaultRole = "editor",
            onDismiss = { creating = false },
            onSave = { name, photo, description, defaultRole ->
                creating = false
                act {
                    backend.team.createTeam(
                        name, photo.ifBlank { null },
                        description.ifBlank { null },
                        defaultRole.takeIf { it != "editor" },
                    ).error
                }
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
            .background(
                Brush.linearGradient(
                    listOf(c.secondaryContainer, c.primaryContainer, c.tertiaryContainer),
                ),
            )
            .border(1.dp, c.outlineVariant, RoundedCornerShape(26.dp))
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
            TeamGradientHairline()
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
    fileActions: FileActions = FileActions.None,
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
    var inviteRole by remember(team.id, team.defaultRole) { mutableStateOf(team.defaultRole) }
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
    var receipts by remember(team.id) { mutableStateOf<List<UiTeamReadReceipt>>(emptyList()) }
    var pendingAttachments by remember(team.id) {
        mutableStateOf<List<TeamPendingAttachment>>(emptyList())
    }
    var sending by remember(team.id) { mutableStateOf(false) }
    var uploadingProgress by remember(team.id) {
        mutableStateOf<Triple<Int, Int, String>?>(null)
    }
    var uploadError by remember(team.id) { mutableStateOf<String?>(null) }
    var retryOutcome by remember(team.id) { mutableStateOf<TeamSendOutcome?>(null) }
    var labelTarget by remember(team.id) { mutableStateOf<UiTeamMember?>(null) }
    var profileTarget by remember(team.id) { mutableStateOf<UiTeamMember?>(null) }
    // Live co-editing presence for THIS team only (empty when no session).
    val teamSession by backend.team.session.collectAsState()
    val presenceHere = if (teamSession.active && teamSession.teamId == team.id) {
        teamSession.presence
    } else {
        emptyList()
    }
    val onlineIds = presenceHere.map { it.userId }.toSet()

    suspend fun refreshDiscussion() {
        backend.team.discussion(team.id).value?.let { state ->
            messages = mergeTeamAttachments(backend, team.id, state.messages)
        }
        backend.team.discussionReadReceipts(team.id).value?.let { receipts = it }
        discussionLoaded = true
    }

    // Load once (capturing lastReadAt for the unread separator), mark read,
    // then poll messages + typing while the detail is open. The separator's
    // lastReadAt is deliberately not refreshed by the poll.
    LaunchedEffect(team.id) {
        backend.team.discussion(team.id).value?.let { state ->
            messages = mergeTeamAttachments(backend, team.id, state.messages)
            discussionLastReadAt = state.lastReadAt
            discussionUnread = state.unread
        }
        backend.team.discussionReadReceipts(team.id).value?.let { receipts = it }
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

    val attachmentUnreadableText = stringResource(Res.string.team_attachment_unreadable)
    val attachmentLimitText = stringResource(
        Res.string.team_attachment_limit, TEAM_MAX_ATTACHMENTS,
    )
    val attachmentLocateFailedText = stringResource(
        Res.string.team_attachment_locate_failed,
    )

    fun attachPicked() {
        if (pendingAttachments.size >= TEAM_MAX_ATTACHMENTS) {
            onNotice(attachmentLimitText)
            return
        }
        pickTeamAttachment(
            backend, fileActions, scope,
            onPicked = { pendingAttachments = pendingAttachments + it },
            onUnreadable = { onNotice(attachmentUnreadableText) },
        )
    }

    fun finishSend(outcome: TeamSendOutcome) {
        sending = false
        uploadingProgress = null
        if (outcome.error == null) {
            pendingAttachments = emptyList()
            uploadError = null
            retryOutcome = null
        } else {
            pendingAttachments = outcome.remaining
            uploadError = outcome.error
            retryOutcome = outcome
        }
    }

    fun sendComposer() {
        if (sending) return
        val body = composer.trim()
        val editingId = editingMessage?.id
        val replyId = replyTo?.id
        val pending = pendingAttachments
        val beforeIds = messages.map { it.id }.toSet()
        composer = ""
        replyTo = null
        editingMessage = null
        composerPreview = false
        sending = true
        uploadError = null
        scope.launch {
            finishSend(
                sendTeamDiscussion(
                    backend, team.id, body, replyId, editingId, pending, beforeIds,
                    attachmentLocateFailedText,
                ) { index, total, name -> uploadingProgress = Triple(index, total, name) },
            )
            refreshDiscussion()
        }
    }

    fun retryUpload() {
        val outcome = retryOutcome ?: return
        if (sending) return
        sending = true
        uploadError = null
        scope.launch {
            val messageId = outcome.retryMessageId ?: outcome.retryBody?.let { body ->
                locateTeamMessage(backend, team.id, body, outcome.retryBeforeIds)
            }
            finishSend(
                if (messageId == null) {
                    outcome.copy(error = attachmentLocateFailedText)
                } else {
                    uploadTeamPending(
                        backend, team.id, messageId, pendingAttachments,
                    ) { index, total, name ->
                        uploadingProgress = Triple(index, total, name)
                    }
                },
            )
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
            fileActions = fileActions,
            team = team,
            canManage = canManage,
            onBack = { chatOpen = false },
            onNotice = onNotice,
            initialMembers = members,
            projects = projects,
            onOpenProjectRoot = onOpenProjectRoot,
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
                var shareProgress by remember { mutableStateOf<UiTeamShareProgress?>(null) }
                val sharedText = stringResource(Res.string.team_shared)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    TeamPill(
                        label = when {
                            !sharing -> stringResource(Res.string.team_share_current)
                            shareProgress == null || shareProgress?.phase == "collecting" ->
                                stringResource(Res.string.team_share_collecting)
                            else -> stringResource(
                                Res.string.team_share_progress_files,
                                shareProgress?.filesDone ?: 0, shareProgress?.totalFiles ?: 0,
                            )
                        },
                        glyph = CaSymbols.share,
                        fill = MaterialTheme.colorScheme.secondary,
                        content = MaterialTheme.colorScheme.onSecondary,
                        onClick = {
                            if (!sharing) {
                                sharing = true
                                act {
                                    val error = backend.team.shareCurrentProject(team.id) {
                                        shareProgress = it
                                    }
                                    sharing = false
                                    shareProgress = null
                                    error ?: sharedText
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    val progress = shareProgress
                    if (sharing && progress != null && progress.totalFiles > 0) {
                        androidx.compose.material3.LinearProgressIndicator(
                            progress = { progress.fraction },
                            modifier = Modifier.fillMaxWidth().height(6.dp)
                                .clip(CircleShape),
                            color = MaterialTheme.colorScheme.secondary,
                            trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        )
                    }
                }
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
                            .background(
                                Brush.linearGradient(
                                    listOf(
                                        MaterialTheme.colorScheme.primary,
                                        MaterialTheme.colorScheme.secondary,
                                    ),
                                ),
                            )
                            .border(
                                1.dp,
                                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f),
                                RoundedCornerShape(18.dp),
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Symbol(
                            CaSymbols.folder, contentDescription = null, size = 27.dp,
                            tint = MaterialTheme.colorScheme.onPrimary, filled = true,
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
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            TeamChip(
                                stringResource(Res.string.team_files_count, project.fileCount),
                                glyph = CaSymbols.codeBlocks,
                            )
                            val inProject = presenceHere.count {
                                teamSession.projectId == project.projectId
                            }
                            if (inProject > 0) {
                                TeamChip(
                                    stringResource(
                                        Res.string.team_presence_online_count, inProject,
                                    ),
                                    container = MaterialTheme.colorScheme.tertiaryContainer,
                                    content = MaterialTheme.colorScheme.onTertiaryContainer,
                                    glyph = CaSymbols.checkCircle,
                                )
                            }
                        }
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
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TeamPill(
                    label = stringResource(Res.string.team_open_chat),
                    glyph = CaSymbols.forum,
                    onClick = { chatOpen = true },
                    modifier = Modifier.fillMaxWidth(),
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    TeamChip(
                        stringResource(Res.string.team_chat_private),
                        container = MaterialTheme.colorScheme.secondaryContainer,
                        content = MaterialTheme.colorScheme.onSecondaryContainer,
                        glyph = CaSymbols.visibility,
                    )
                    if (discussionUnread > 0) {
                        TeamChip(
                            stringResource(Res.string.team_chat_unread_count, discussionUnread),
                            container = MaterialTheme.colorScheme.primaryContainer,
                            content = MaterialTheme.colorScheme.onPrimaryContainer,
                            glyph = CaSymbols.forum,
                        )
                    }
                    if (onlineIds.isNotEmpty()) {
                        TeamChip(
                            stringResource(
                                Res.string.team_presence_online_count, onlineIds.size,
                            ),
                            container = MaterialTheme.colorScheme.tertiaryContainer,
                            content = MaterialTheme.colorScheme.onTertiaryContainer,
                            glyph = CaSymbols.checkCircle,
                        )
                    }
                }
            }
        }
        val pinnedMessages = messages.filter { it.pinned && !it.deleted }
        if (pinnedMessages.isNotEmpty()) {
            item(key = "discussion-pinned") {
                val c = MaterialTheme.colorScheme
                Box(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(c.tertiaryContainer, c.primaryContainer),
                            ),
                        )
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
                    TeamDateDivider(date)
                }
                if (firstUnread) {
                    TeamUnreadDivider()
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
                    authorOnline = message.author in onlineIds,
                    fileActions = fileActions,
                    onNotice = onNotice,
                    onAttachmentDeleted = { discussionAct { null } },
                    seenBy = if (message.id == messages.lastOrNull {
                            it.mine && !it.deleted
                        }?.id
                    ) {
                        teamSeenBy(message, receipts)
                    } else {
                        emptyList()
                    },
                    onAuthorClick = {
                        profileTarget = members.firstOrNull { it.userId == message.author }
                            ?: UiTeamMember(
                                userId = message.author,
                                role = message.role,
                                color = "#7C4DFF",
                                handle = message.handle,
                                displayName = message.authorLabel,
                                avatarUrl = message.avatarUrl,
                                verified = message.verified,
                                label = message.label,
                            )
                    },
                )
            }
        }
        if (typingLabels.isNotEmpty()) {
            item(key = "discussion-typing") {
                TeamTypingBubble(typingLabels)
            }
        }
        item(key = "discussion-composer") {
            TeamCard(accent = true) {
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
                if (pendingAttachments.isNotEmpty()) {
                    TeamPendingAttachments(pendingAttachments) { file ->
                        pendingAttachments = pendingAttachments - file
                    }
                }
                TeamUploadState(
                    uploadingLabel = uploadingProgress?.let { (index, total, name) ->
                        stringResource(
                            Res.string.team_attachment_uploading, name, index, total,
                        )
                    } ?: if (sending) {
                        stringResource(Res.string.team_attachment_sending)
                    } else {
                        null
                    },
                    error = uploadError,
                    onRetry = if (retryOutcome != null) ({ retryUpload() }) else null,
                    onDiscard = {
                        pendingAttachments = emptyList()
                        uploadError = null
                        retryOutcome = null
                    },
                )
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
                    if (fileActions.canPickFile) {
                        TeamAttachButton(enabled = !sending) { attachPicked() }
                    }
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
                        enabled = !sending &&
                            (composer.isNotBlank() || pendingAttachments.isNotEmpty()),
                        onClick = { sendComposer() },
                    )
                }
            }
        }

        item(key = "members-title") {
            SectionTitle(stringResource(Res.string.team_members), members.size)
        }
        items(members, key = { it.userId }) { member ->
            TeamCard(accent = member.role == "owner") {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
                        .clickable { profileTarget = member },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    MemberAvatarWithPresence(
                        backend, member, online = member.userId in onlineIds,
                    )
                    Column(
                        Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                        ) {
                            Box(
                                Modifier.size(9.dp).clip(CircleShape)
                                    .background(parseTeamColor(member.color)),
                            )
                            Text(
                                member.displayLabel,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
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
                            if (member.userId in onlineIds) {
                                TeamChip(
                                    stringResource(Res.string.team_presence_online),
                                    container = MaterialTheme.colorScheme.tertiaryContainer,
                                    content = MaterialTheme.colorScheme.onTertiaryContainer,
                                    glyph = CaSymbols.checkCircle,
                                )
                            }
                        }
                    }
                    Symbol(
                        CaSymbols.chevronRight, contentDescription = null, size = 20.dp,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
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
        if (activity.isNotEmpty()) {
            item(key = "activity-timeline") {
                TeamCard {
                    Box {
                        // The timeline rail behind the entry discs.
                        Box(
                            Modifier.padding(start = 18.dp).width(2.dp).matchParentSize()
                                .background(
                                    Brush.verticalGradient(
                                        listOf(
                                            MaterialTheme.colorScheme.primary.copy(alpha = 0.55f),
                                            MaterialTheme.colorScheme.secondary.copy(alpha = 0.55f),
                                            MaterialTheme.colorScheme.tertiary.copy(alpha = 0.55f),
                                        ),
                                    ),
                                ),
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            activity.forEachIndexed { index, entry ->
                                val c = MaterialTheme.colorScheme
                                val (disc, onDisc) = when (index % 3) {
                                    0 -> c.primaryContainer to c.onPrimaryContainer
                                    1 -> c.secondaryContainer to c.onSecondaryContainer
                                    else -> c.tertiaryContainer to c.onTertiaryContainer
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    if (entry.avatarUrl != null) {
                                        ProfileAvatar(
                                            backend = backend,
                                            name = entry.actorLabel.removePrefix("@"),
                                            avatarUrl = entry.avatarUrl,
                                            size = 38.dp,
                                        )
                                    } else {
                                        Box(
                                            Modifier.size(38.dp).clip(CircleShape)
                                                .background(disc)
                                                .border(1.dp, c.outlineVariant, CircleShape),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Symbol(
                                                teamActivityGlyph(entry.kind),
                                                contentDescription = null, size = 20.dp,
                                                tint = onDisc, filled = true,
                                            )
                                        }
                                    }
                                    Column(
                                        Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Text(
                                            entry.actorLabel,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = c.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            teamActivitySentence(entry),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = c.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        entry.createdAt?.let { createdAt ->
                                            TeamChip(
                                                createdAt.take(16).replace('T', ' '),
                                                glyph = CaSymbols.schedule,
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
            initialDescription = team.description.orEmpty(),
            initialDefaultRole = team.defaultRole,
            onDismiss = { editing = false },
            onSave = { name, photo, description, defaultRole ->
                editing = false
                act {
                    backend.team.updateTeam(
                        team.id, name, photo.ifBlank { null },
                        description.takeIf { it != team.description.orEmpty() },
                        defaultRole.takeIf { it != team.defaultRole },
                    )
                }
            },
        )
    }

    profileTarget?.let { member ->
        val lastMessageAt = messages.lastOrNull { it.author == member.userId }?.createdAt
        val lastActivityAt = activity.firstOrNull {
            it.actorLabel == member.displayLabel ||
                (member.handle != null && it.actorLabel == "@" + member.handle)
        }?.createdAt
        MemberProfileSheet(
            backend = backend,
            member = member,
            online = member.userId in onlineIds,
            presencePath = presenceHere.firstOrNull { it.userId == member.userId }?.path,
            lastActiveAt = (lastMessageAt ?: lastActivityAt)
                ?.take(16)?.replace('T', ' '),
            messageCount = messages.count { it.author == member.userId },
            onDismiss = { profileTarget = null },
            onSetLabel = if (canManage) {
                {
                    profileTarget = null
                    labelTarget = member
                }
            } else {
                null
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
            .background(
                Brush.linearGradient(
                    listOf(c.primaryContainer, c.secondaryContainer, c.tertiaryContainer),
                ),
            )
            .border(1.dp, c.outlineVariant, RoundedCornerShape(28.dp))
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
                    team.description?.takeIf { it.isNotBlank() }?.let { description ->
                        Text(
                            description,
                            style = MaterialTheme.typography.bodyMedium,
                            color = c.onPrimaryContainer.copy(alpha = 0.85f),
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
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
                        if (team.projectCount > 0) {
                            TeamChip(
                                stringResource(Res.string.team_projects_count, team.projectCount),
                                container = c.onPrimaryContainer.copy(alpha = 0.14f),
                                content = c.onPrimaryContainer,
                                glyph = CaSymbols.folder,
                            )
                        }
                        if (team.onlineCount > 0) {
                            TeamChip(
                                stringResource(
                                    Res.string.team_presence_online_count, team.onlineCount,
                                ),
                                container = c.tertiaryContainer,
                                content = c.onTertiaryContainer,
                                glyph = CaSymbols.bolt,
                            )
                        }
                        if (canManage && team.pendingInvites > 0) {
                            TeamChip(
                                stringResource(
                                    Res.string.team_pending_invites, team.pendingInvites,
                                ),
                                container = c.onPrimaryContainer.copy(alpha = 0.14f),
                                content = c.onPrimaryContainer,
                                glyph = CaSymbols.schedule,
                            )
                        }
                        team.createdAt?.take(10)?.let { created ->
                            TeamChip(
                                stringResource(Res.string.team_created_on, created),
                                container = c.onPrimaryContainer.copy(alpha = 0.14f),
                                content = c.onPrimaryContainer,
                                glyph = CaSymbols.schedule,
                            )
                        }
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
            TeamGradientHairline()
            stats?.let { s ->
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Eyebrow(
                        stringResource(Res.string.team_stats),
                        color = c.onPrimaryContainer.copy(alpha = 0.75f),
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        TeamStatTile(CaSymbols.person, s.members, stringResource(Res.string.team_members))
                        TeamStatTile(CaSymbols.folder, s.projects, stringResource(Res.string.team_projects))
                        TeamStatTile(CaSymbols.codeBlocks, s.files, stringResource(Res.string.team_stat_files))
                        TeamStatTile(CaSymbols.edit, s.ops, stringResource(Res.string.team_stat_edits))
                        TeamStatTile(
                            CaSymbols.forum, s.openComments,
                            stringResource(Res.string.team_stat_open_comments),
                        )
                    }
                    Text(
                        stringResource(
                            Res.string.team_stats_line,
                            s.members, s.projects, s.files, s.ops, s.openComments,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = c.onPrimaryContainer.copy(alpha = 0.75f),
                    )
                }
            }
        }
    }
}

/** One owner statistic as a glassy tile on the hero gradient. */
@Composable
private fun TeamStatTile(glyph: Char, value: Int, label: String) {
    val c = MaterialTheme.colorScheme
    Column(
        Modifier.clip(RoundedCornerShape(18.dp))
            .background(c.onPrimaryContainer.copy(alpha = 0.10f))
            .border(1.dp, c.onPrimaryContainer.copy(alpha = 0.16f), RoundedCornerShape(18.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Symbol(glyph, contentDescription = null, size = 17.dp, tint = c.onPrimaryContainer, filled = true)
            Text(
                value.toString(),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = c.onPrimaryContainer,
            )
        }
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = c.onPrimaryContainer.copy(alpha = 0.8f),
            maxLines = 1,
        )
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
    initialDescription: String,
    initialDefaultRole: String,
    onDismiss: () -> Unit,
    onSave: (String, String, String, String) -> Unit,
) {
    var name by remember { mutableStateOf(initialName) }
    var photo by remember { mutableStateOf(initialPhoto) }
    var description by remember { mutableStateOf(initialDescription) }
    var defaultRole by remember { mutableStateOf(initialDefaultRole) }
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
                TeamField(
                    value = description,
                    onValueChange = { description = it.take(280) },
                    label = stringResource(Res.string.team_description_hint),
                    modifier = Modifier.fillMaxWidth(),
                )
                Eyebrow(stringResource(Res.string.team_default_role))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf("admin", "editor", "viewer").forEach { role ->
                        PillChip(
                            label = roleLabel(role),
                            selected = defaultRole == role,
                            onClick = { defaultRole = role },
                        )
                    }
                }
                Text(
                    stringResource(Res.string.team_default_role_note),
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
                enabled = name.isNotBlank(),
                onClick = { onSave(name.trim(), photo.trim(), description.trim(), defaultRole) },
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
        Box(
            Modifier.size(width = 4.dp, height = 18.dp).clip(CircleShape)
                .background(Brush.verticalGradient(listOf(c.primary, c.secondary, c.tertiary))),
        )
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
    /** A CodeFlash gradient hairline along the top edge (hero / mine / pinned). */
    accent: Boolean = false,
    content: @Composable () -> Unit,
) {
    val c = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    // A non-clickable card is a plain Surface: the clickable overload with
    // enabled = false would dim its content and announce it as disabled.
    if (onClick == null) {
        Surface(shape = shape, color = container, border = border, modifier = Modifier.fillMaxWidth()) {
            Box {
                // Glassy tonal sheen: a whisper of light at the top fading
                // into the card, the same in light and dark themes.
                Box(
                    Modifier.matchParentSize().background(
                        Brush.verticalGradient(
                            listOf(c.onSurface.copy(alpha = 0.035f), Color.Transparent),
                        ),
                    ),
                )
                Column(Modifier.padding(contentPadding), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    content()
                }
                if (accent) {
                    Box(
                        Modifier.fillMaxWidth().height(3.dp).background(
                            Brush.horizontalGradient(listOf(c.primary, c.secondary, c.tertiary)),
                        ),
                    )
                }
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
            Box {
                // Glassy tonal sheen: a whisper of light at the top fading
                // into the card, the same in light and dark themes.
                Box(
                    Modifier.matchParentSize().background(
                        Brush.verticalGradient(
                            listOf(c.onSurface.copy(alpha = 0.035f), Color.Transparent),
                        ),
                    ),
                )
                Column(Modifier.padding(contentPadding), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    content()
                }
                if (accent) {
                    Box(
                        Modifier.fillMaxWidth().height(3.dp).background(
                            Brush.horizontalGradient(listOf(c.primary, c.secondary, c.tertiary)),
                        ),
                    )
                }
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
    Surface(
        shape = CircleShape, color = container, contentColor = content,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
    ) {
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
            .background(Brush.linearGradient(listOf(c.primary, c.secondary, c.tertiary)))
            .border(1.dp, c.onSurface.copy(alpha = 0.14f), RoundedCornerShape(size * 0.34f)),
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

/** The CodeFlash signature line: teal → purple → lime, at hairline weight. */
@Composable
private fun TeamGradientHairline(modifier: Modifier = Modifier) {
    val c = MaterialTheme.colorScheme
    Box(
        modifier.fillMaxWidth().height(3.dp).clip(CircleShape)
            .background(Brush.horizontalGradient(listOf(c.primary, c.secondary, c.tertiary))),
    )
}

/** Presence dot with a page-coloured ring so it reads on any avatar. */
@Composable
private fun PresenceDot(online: Boolean, modifier: Modifier = Modifier) {
    val c = MaterialTheme.colorScheme
    Box(
        modifier.size(13.dp).clip(CircleShape)
            .background(if (online) c.tertiary else c.outline)
            .border(2.dp, c.background, CircleShape),
    )
}

/** Member avatar (verified ring inside [MemberAvatar]) plus a presence dot. */
@Composable
private fun MemberAvatarWithPresence(
    backend: IdeBackend,
    member: UiTeamMember,
    online: Boolean,
    size: Dp = 48.dp,
    onClick: (() -> Unit)? = null,
) {
    Box(
        Modifier.then(
            if (onClick != null) Modifier.clip(CircleShape).clickable { onClick() } else Modifier,
        ),
    ) {
        MemberAvatar(backend, member, size = size)
        PresenceDot(online, Modifier.align(Alignment.BottomEnd))
    }
}

/** Date grouping: gradient rules into a tonal date pill. */
@Composable
private fun TeamDateDivider(date: String) {
    val c = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            Modifier.weight(1f).height(1.dp)
                .background(Brush.horizontalGradient(listOf(Color.Transparent, c.outlineVariant))),
        )
        TeamChip(date, glyph = CaSymbols.schedule)
        Box(
            Modifier.weight(1f).height(1.dp)
                .background(Brush.horizontalGradient(listOf(c.outlineVariant, Color.Transparent))),
        )
    }
}

/** The unread boundary: teal rules into a filled pill, impossible to miss. */
@Composable
private fun TeamUnreadDivider() {
    val c = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.weight(1f).height(1.dp)
                .background(Brush.horizontalGradient(listOf(Color.Transparent, c.primary))),
        )
        Surface(shape = CircleShape, color = c.primary) {
            Text(
                stringResource(Res.string.team_discussion_unread),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = c.onPrimary,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            )
        }
        Box(
            Modifier.weight(1f).height(1.dp)
                .background(Brush.horizontalGradient(listOf(c.primary, Color.Transparent))),
        )
    }
}

/** Typing presence as a small glassy bubble with the three dots. */
@Composable
private fun TeamTypingBubble(labels: List<String>) {
    val c = MaterialTheme.colorScheme
    Row(
        Modifier.clip(CircleShape).background(c.surfaceContainerHigh)
            .border(1.dp, c.outlineVariant, CircleShape)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            Box(Modifier.size(6.dp).clip(CircleShape).background(c.primary))
            Box(Modifier.size(6.dp).clip(CircleShape).background(c.secondary))
            Box(Modifier.size(6.dp).clip(CircleShape).background(c.tertiary))
        }
        Text(
            stringResource(Res.string.team_discussion_typing, labels.joinToString(", ")),
            style = MaterialTheme.typography.bodySmall,
            fontStyle = FontStyle.Italic,
            color = c.onSurfaceVariant,
        )
    }
}

/** Chat search filters over the messages already loaded — no extra fetch. */
private enum class TeamChatFilter { ALL, PINNED, CODE, LINKS, MINE }

private fun UiTeamDiscussionMessage.matchesFilter(filter: TeamChatFilter): Boolean = when (filter) {
    TeamChatFilter.ALL -> true
    TeamChatFilter.PINNED -> pinned && !deleted
    TeamChatFilter.CODE -> !deleted && body.contains("```")
    TeamChatFilter.LINKS -> !deleted && (
        body.contains("http://", ignoreCase = true) ||
            body.contains("https://", ignoreCase = true) ||
            body.contains("www.", ignoreCase = true)
        )
    TeamChatFilter.MINE -> mine
}

/**
 * Activity kind + server detail → a human sentence ("shared X with the
 * team", "invited @name as Editor"), so the feed reads like a story of the
 * team instead of raw event kinds. Unknown kinds fall back gracefully.
 */
@Composable
private fun teamActivitySentence(entry: UiTeamActivity): String {
    val leaf = entry.detailPath?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
    return when (entry.kind) {
        "team_created" -> stringResource(Res.string.team_activity_team_created)
        "team_updated" -> stringResource(Res.string.team_activity_team_updated)
        "invited" -> {
            val username = entry.detailUsername
            val role = entry.detailRole
            if (username != null && role != null) {
                stringResource(Res.string.team_activity_invited, username, roleLabel(role))
            } else {
                stringResource(Res.string.team_activity_invited_plain)
            }
        }
        "invite_link_created" -> entry.detailRole?.let { role ->
            stringResource(Res.string.team_activity_invite_link, roleLabel(role))
        } ?: stringResource(Res.string.team_activity_invite_link_plain)
        "member_joined" -> stringResource(Res.string.team_activity_member_joined)
        "member_left" -> stringResource(Res.string.team_activity_member_left)
        "member_role" -> stringResource(Res.string.team_activity_member_role)
        "member_kick" -> stringResource(Res.string.team_activity_member_kick)
        "member_suspend" -> stringResource(Res.string.team_activity_member_suspend)
        "member_unsuspend" -> stringResource(Res.string.team_activity_member_unsuspend)
        "member_transfer" -> stringResource(Res.string.team_activity_member_transfer)
        "member_label" -> stringResource(Res.string.team_activity_member_label)
        "project_shared" -> entry.detailName?.takeIf { it.isNotBlank() }?.let { name ->
            stringResource(Res.string.team_activity_project_shared, name)
        } ?: stringResource(Res.string.team_activity_project_shared_plain)
        "file_create" -> leaf?.let {
            stringResource(Res.string.team_activity_file_create, it)
        } ?: stringResource(Res.string.team_activity_file_create_plain)
        "file_delete" -> leaf?.let {
            stringResource(Res.string.team_activity_file_delete, it)
        } ?: stringResource(Res.string.team_activity_file_delete_plain)
        "file_rename" -> leaf?.let {
            stringResource(Res.string.team_activity_file_rename, it)
        } ?: stringResource(Res.string.team_activity_file_rename_plain)
        "comment_added" -> leaf?.let {
            stringResource(Res.string.team_activity_comment, it)
        } ?: stringResource(Res.string.team_activity_comment_plain)
        "discussion_post" -> stringResource(Res.string.team_activity_discussion)
        "discussion_delete" -> stringResource(Res.string.team_activity_discussion_delete)
        "discussion_attachment" -> stringResource(Res.string.team_activity_attachment)
        "discussion_attachment_delete" ->
            stringResource(Res.string.team_activity_attachment_delete)
        else -> stringResource(Res.string.team_activity_generic)
    }
}

/** Activity kind → glyph, by the words the server already sends. */
private fun teamActivityGlyph(kind: String): Char {
    val k = kind.lowercase()
    return when {
        "suspend" in k || "kick" in k || "remove" in k -> CaSymbols.block
        "role" in k || "transfer" in k || "owner" in k -> CaSymbols.workspacePremium
        "invite" in k || "join" in k || "member" in k -> CaSymbols.person
        "comment" in k || "message" in k || "discussion" in k || "chat" in k -> CaSymbols.forum
        "project" in k || "share" in k -> CaSymbols.folder
        "file" in k || "edit" in k || "op" in k || "code" in k -> CaSymbols.codeBlocks
        "pin" in k -> CaSymbols.bookmark
        else -> CaSymbols.bolt
    }
}

/**
 * A member's profile as a bottom sheet: photo with the verified ring,
 * presence, role/label/verified/suspended chips, where they are working
 * and when they were last active — only from data already on screen.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MemberProfileSheet(
    backend: IdeBackend,
    member: UiTeamMember,
    online: Boolean,
    presencePath: String?,
    lastActiveAt: String?,
    messageCount: Int?,
    onDismiss: () -> Unit,
    onSetLabel: (() -> Unit)? = null,
) {
    val c = MaterialTheme.colorScheme
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = c.surfaceContainer,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(c.primaryContainer, c.secondaryContainer, c.tertiaryContainer),
                        ),
                    )
                    .border(1.dp, c.outlineVariant, RoundedCornerShape(24.dp))
                    .padding(18.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    MemberAvatarWithPresence(backend, member, online, size = 64.dp)
                    Column(
                        Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                        ) {
                            Box(
                                Modifier.size(9.dp).clip(CircleShape)
                                    .background(parseTeamColor(member.color)),
                            )
                            Text(
                                member.displayLabel,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = c.onPrimaryContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (member.handle != null && member.displayName != null) {
                            Text(
                                "@" + member.handle,
                                style = MaterialTheme.typography.bodyMedium,
                                color = c.onPrimaryContainer.copy(alpha = 0.8f),
                            )
                        }
                        Text(
                            when {
                                presencePath != null ->
                                    stringResource(Res.string.team_presence_in_project, presencePath)
                                online -> stringResource(Res.string.team_presence_online)
                                lastActiveAt != null ->
                                    stringResource(Res.string.team_member_last_active, lastActiveAt)
                                else -> roleLabel(member.role)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            color = c.onPrimaryContainer.copy(alpha = 0.85f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                RoleChip(member.role)
                member.label?.takeIf { it.isNotBlank() }?.let { label ->
                    TeamChip(
                        label,
                        container = c.secondaryContainer,
                        content = c.onSecondaryContainer,
                    )
                }
                if (member.verified) {
                    TeamChip(
                        stringResource(Res.string.team_verified_badge),
                        container = c.primaryContainer,
                        content = c.onPrimaryContainer,
                        glyph = CaSymbols.verified,
                    )
                }
                if (member.status == "suspended") {
                    TeamChip(
                        stringResource(Res.string.team_suspended_badge),
                        container = c.errorContainer,
                        content = c.onErrorContainer,
                        glyph = CaSymbols.block,
                    )
                }
                if (online) {
                    TeamChip(
                        stringResource(Res.string.team_presence_online),
                        container = c.tertiaryContainer,
                        content = c.onTertiaryContainer,
                        glyph = CaSymbols.checkCircle,
                    )
                }
            }
            if (messageCount != null && messageCount > 0) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Symbol(
                        CaSymbols.forum, contentDescription = null, size = 18.dp,
                        tint = c.primary, filled = true,
                    )
                    Text(
                        stringResource(Res.string.team_member_messages, messageCount),
                        style = MaterialTheme.typography.bodyMedium,
                        color = c.onSurfaceVariant,
                    )
                }
            }
            if (lastActiveAt != null && (online || presencePath != null)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Symbol(
                        CaSymbols.schedule, contentDescription = null, size = 18.dp,
                        tint = c.secondary, filled = true,
                    )
                    Text(
                        stringResource(Res.string.team_member_last_active, lastActiveAt),
                        style = MaterialTheme.typography.bodyMedium,
                        color = c.onSurfaceVariant,
                    )
                }
            }
            TeamGradientHairline()
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (onSetLabel != null) {
                    TeamPill(
                        label = stringResource(Res.string.team_label_set),
                        glyph = CaSymbols.edit,
                        height = 48.dp,
                        onClick = onSetLabel,
                        modifier = Modifier.weight(1f),
                    )
                }
                TeamGhostPill(
                    label = stringResource(Res.string.team_close),
                    height = 48.dp,
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/**
 * One discussion message as a chat bubble: mine sits at the reading end on
 * the teal container with its tail corner clipped, everyone else's at the
 * start on slate — mirrored automatically under RTL, since every corner
 * and inset here is start/end. A highlighted (jumped-to) message gains a
 * primary ring so the eye lands on it.
 */
// ---------------------------------------------------------------------------
// Discussion attachments, read receipts and edit history — shared by the
// embedded discussion and the full team chat, in the same luxury vocabulary:
// slate cards, teal/purple/lime gradient accents, tonal pills, original
// sizes. Bytes are private; images render from a short-lived signed URL
// through the app's existing image cache, files open/download through the
// host FileActions bridge.
// ---------------------------------------------------------------------------

/** One picked file waiting in the composer; bytes are read at pick time. */
private class TeamPendingAttachment(
    val fileName: String,
    val contentType: String,
    val bytes: ByteArray,
) {
    val isImage: Boolean get() = contentType.startsWith("image/")
}

/** Server cap per message (the upload API enforces it again). */
private const val TEAM_MAX_ATTACHMENTS = 10

private fun teamContentType(fileName: String): String =
    when (fileName.substringAfterLast('.', "").lowercase()) {
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        "gif" -> "image/gif"
        "webp" -> "image/webp"
        "bmp" -> "image/bmp"
        "svg" -> "image/svg+xml"
        "pdf" -> "application/pdf"
        "txt", "md", "log" -> "text/plain"
        "json" -> "application/json"
        "xml" -> "application/xml"
        "zip" -> "application/zip"
        "apk" -> "application/vnd.android.package-archive"
        "mp3" -> "audio/mpeg"
        "wav" -> "audio/wav"
        "mp4" -> "video/mp4"
        "kt", "kts" -> "text/x-kotlin"
        "java" -> "text/x-java-source"
        else -> "application/octet-stream"
    }

private fun formatTeamBytes(size: Long): String = when {
    size < 1024 -> "$size B"
    size < 1024 * 1024 -> "${(size * 10 / 1024) / 10.0} KB"
    else -> "${(size * 10 / (1024 * 1024)) / 10.0} MB"
}

/**
 * Pick one file with the host picker and read its bytes through the existing
 * backend file API ([dev.ide.ui.backend.ProjectService.imageBytes] reads any
 * picked file up to its 8 MiB preview cap). Unreadable/oversized files are
 * reported, never silently dropped.
 */
private fun pickTeamAttachment(
    backend: IdeBackend,
    fileActions: FileActions,
    scope: CoroutineScope,
    onPicked: (TeamPendingAttachment) -> Unit,
    onUnreadable: () -> Unit,
) {
    fileActions.pickFile(emptyList()) { path ->
        if (path == null) return@pickFile
        scope.launch {
            val bytes = runCatching { backend.projects.imageBytes(path) }.getOrNull()
            if (bytes == null || bytes.isEmpty()) {
                onUnreadable()
            } else {
                val name = pathLeafName(path).ifBlank { "file" }
                onPicked(TeamPendingAttachment(name, teamContentType(name), bytes))
            }
        }
    }
}

/** Outcome of a send that may carry attachments; leftovers stay retryable. */
private data class TeamSendOutcome(
    val error: String?,
    val remaining: List<TeamPendingAttachment> = emptyList(),
    /** Message the remaining files belong to (retry uploads, never re-posts). */
    val retryMessageId: String? = null,
    /** Posted body, so a retry can re-locate the message if its id was lost. */
    val retryBody: String? = null,
    val retryBeforeIds: Set<String> = emptySet(),
)

private suspend fun uploadTeamPending(
    backend: IdeBackend,
    teamId: String,
    messageId: String,
    pending: List<TeamPendingAttachment>,
    onProgress: (Int, Int, String) -> Unit,
): TeamSendOutcome {
    pending.forEachIndexed { index, file ->
        onProgress(index + 1, pending.size, file.fileName)
        val outcome = runCatching {
            backend.team.uploadDiscussionAttachment(
                teamId, messageId, file.fileName, file.contentType, file.bytes,
            )
        }.getOrElse { return TeamSendOutcome(it.message, pending.drop(index), messageId) }
        if (outcome.error != null) {
            return TeamSendOutcome(outcome.error, pending.drop(index), messageId)
        }
    }
    return TeamSendOutcome(null)
}

/** Find the message I just posted: postDiscussion returns only an error, so
 * the new message is located in a fresh page (new id, my body, latest). */
private suspend fun locateTeamMessage(
    backend: IdeBackend,
    teamId: String,
    body: String,
    beforeIds: Set<String>,
): String? {
    val fresh = backend.team.discussion(teamId).value?.messages.orEmpty()
    return fresh.lastOrNull { it.mine && it.id !in beforeIds && it.body == body }?.id
        ?: fresh.lastOrNull { it.mine && it.body == body }?.id
}

/**
 * Post (or edit) then upload attachments onto that message. A blank caption
 * with attachments posts the file name(s) as the body, as the server
 * requires one. Editing attaches onto the edited message itself.
 */
private suspend fun sendTeamDiscussion(
    backend: IdeBackend,
    teamId: String,
    body: String,
    replyId: String?,
    editingId: String?,
    pending: List<TeamPendingAttachment>,
    beforeIds: Set<String>,
    locateFailed: String,
    onProgress: (Int, Int, String) -> Unit,
): TeamSendOutcome {
    if (editingId != null) {
        if (body.isNotBlank()) {
            val error = runCatching { backend.team.editDiscussion(editingId, body) }
                .getOrElse { it.message }
            if (error != null) return TeamSendOutcome(error, pending, editingId)
        }
        if (pending.isEmpty()) return TeamSendOutcome(null)
        return uploadTeamPending(backend, teamId, editingId, pending, onProgress)
    }
    val effectiveBody = body.ifBlank { pending.joinToString(", ") { it.fileName } }
    val error = runCatching { backend.team.postDiscussion(teamId, effectiveBody, replyId) }
        .getOrElse { it.message }
    if (error != null) return TeamSendOutcome(error, pending)
    if (pending.isEmpty()) return TeamSendOutcome(null)
    val messageId = locateTeamMessage(backend, teamId, effectiveBody, beforeIds)
        ?: return TeamSendOutcome(
            locateFailed, pending, retryBody = effectiveBody, retryBeforeIds = beforeIds,
        )
    return uploadTeamPending(backend, teamId, messageId, pending, onProgress)
}

/** Merge server attachments into messages that arrived without them. */
private suspend fun mergeTeamAttachments(
    backend: IdeBackend,
    teamId: String,
    messages: List<UiTeamDiscussionMessage>,
): List<UiTeamDiscussionMessage> {
    if (messages.all { it.attachments.isNotEmpty() || it.deleted }) return messages
    val fetched = backend.team.discussionAttachments(teamId).value ?: return messages
    if (fetched.isEmpty()) return messages
    val byMessage = fetched.groupBy { it.messageId }
    return messages.map { message ->
        if (message.attachments.isEmpty()) {
            message.copy(attachments = byMessage[message.id].orEmpty())
        } else {
            message
        }
    }
}

/** Who has read [message]: active members whose marker is at/after it. */
private fun teamSeenBy(
    message: UiTeamDiscussionMessage,
    receipts: List<UiTeamReadReceipt>,
): List<UiTeamReadReceipt> {
    val createdAt = message.createdAt ?: return emptyList()
    return receipts.filter { receipt ->
        !receipt.mine && receipt.lastReadAt?.let { it >= createdAt } == true
    }
}

/** The round attach button, the composer's original 42 dp circle. */
@Composable
private fun TeamAttachButton(enabled: Boolean, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Box(
        Modifier.size(42.dp).clip(CircleShape)
            .background(if (enabled) c.secondaryContainer else c.surfaceContainerHigh)
            .border(1.dp, c.outlineVariant, CircleShape)
            .then(if (enabled) Modifier.clickable { onClick() } else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Symbol(
            CaSymbols.upload,
            contentDescription = stringResource(Res.string.team_attach_file),
            size = 22.dp,
            tint = if (enabled) c.onSecondaryContainer else c.onSurfaceVariant,
            filled = true,
        )
    }
}

/** Pending attachment chips (image thumb or file disc, name, size, remove). */
@Composable
private fun TeamPendingAttachments(
    pending: List<TeamPendingAttachment>,
    onRemove: (TeamPendingAttachment) -> Unit,
) {
    val c = MaterialTheme.colorScheme
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        pending.forEach { file ->
            Row(
                Modifier.clip(RoundedCornerShape(18.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(c.secondaryContainer, c.primaryContainer),
                        ),
                    )
                    .border(1.dp, c.outlineVariant, RoundedCornerShape(18.dp))
                    .padding(start = 6.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (file.isImage) {
                    val bitmap by produceState<ImageBitmap?>(null, file) {
                        value = withContext(Dispatchers.Default) {
                            decodeImageBytesSampled(file.bytes, 256, 256)
                        }
                    }
                    val bmp = bitmap
                    if (bmp != null) {
                        Image(
                            bmp,
                            contentDescription = stringResource(
                                Res.string.team_attachment_image, file.fileName,
                            ),
                            modifier = Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)),
                            contentScale = ContentScale.Crop,
                        )
                    } else {
                        TeamAttachmentGlyph(file.contentType)
                    }
                } else {
                    TeamAttachmentGlyph(file.contentType)
                }
                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(
                        file.fileName,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = c.onSecondaryContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 180.dp),
                    )
                    Text(
                        formatTeamBytes(file.bytes.size.toLong()),
                        style = MaterialTheme.typography.bodySmall,
                        color = c.onSecondaryContainer.copy(alpha = 0.75f),
                    )
                }
                Box(
                    Modifier.size(30.dp).clip(CircleShape)
                        .background(c.surfaceContainerHigh.copy(alpha = 0.7f))
                        .clickable { onRemove(file) },
                    contentAlignment = Alignment.Center,
                ) {
                    Symbol(
                        CaSymbols.close,
                        contentDescription = stringResource(Res.string.team_attachment_remove),
                        size = 17.dp, tint = c.onSurfaceVariant, filled = true,
                    )
                }
            }
        }
    }
}

@Composable
private fun TeamAttachmentGlyph(contentType: String) {
    val c = MaterialTheme.colorScheme
    val (glyph, container, content) = when {
        contentType.startsWith("image/") ->
            Triple(CaSymbols.visibility, c.primaryContainer, c.onPrimaryContainer)
        contentType.startsWith("audio/") || contentType.startsWith("video/") ->
            Triple(CaSymbols.playArrow, c.secondaryContainer, c.onSecondaryContainer)
        contentType == "application/zip" ||
            contentType == "application/vnd.android.package-archive" ->
            Triple(CaSymbols.folder, c.tertiaryContainer, c.onTertiaryContainer)
        contentType.startsWith("text/") || contentType == "application/json" ->
            Triple(CaSymbols.codeBlocks, c.primaryContainer, c.onPrimaryContainer)
        else -> Triple(CaSymbols.notes, c.surfaceContainerHigh, c.onSurfaceVariant)
    }
    Box(
        Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(container)
            .border(1.dp, c.outlineVariant, RoundedCornerShape(12.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Symbol(glyph, contentDescription = null, size = 20.dp, tint = content, filled = true)
    }
}

/** Upload progress / error state under the composer, with retry + discard. */
@Composable
private fun TeamUploadState(
    uploadingLabel: String?,
    error: String?,
    onRetry: (() -> Unit)?,
    onDiscard: () -> Unit,
) {
    val c = MaterialTheme.colorScheme
    if (uploadingLabel != null) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
                .background(c.primaryContainer.copy(alpha = 0.55f))
                .border(1.dp, c.outlineVariant, RoundedCornerShape(18.dp))
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
            Text(
                uploadingLabel,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = c.onPrimaryContainer,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
    if (error != null) {
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
                .background(c.errorContainer)
                .border(1.dp, c.outlineVariant, RoundedCornerShape(18.dp))
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Symbol(
                    CaSymbols.error, contentDescription = null, size = 19.dp,
                    tint = c.onErrorContainer, filled = true,
                )
                Text(
                    stringResource(Res.string.team_attachment_failed, error),
                    style = MaterialTheme.typography.bodyMedium,
                    color = c.onErrorContainer,
                    modifier = Modifier.weight(1f),
                )
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (onRetry != null) {
                    TeamTonalPill(
                        label = stringResource(Res.string.team_attachment_retry),
                        glyph = CaSymbols.sync,
                        container = c.surfaceContainerHigh,
                        content = c.onSurface,
                        onClick = onRetry,
                    )
                }
                TeamTonalPill(
                    label = stringResource(Res.string.team_attachment_discard),
                    glyph = CaSymbols.close,
                    container = c.surfaceContainerHigh,
                    content = c.onSurfaceVariant,
                    onClick = onDiscard,
                )
            }
        }
    }
}

/**
 * One attachment inside a message: images render from a signed URL through
 * the existing store image cache ([ShotImage]); other files are a luxury
 * file card with name/size and Open / Download / Delete actions.
 */
@Composable
private fun TeamAttachmentCard(
    backend: IdeBackend,
    fileActions: FileActions,
    attachment: UiTeamAttachment,
    canDelete: Boolean,
    onDeleted: () -> Unit,
    onNotice: (String?) -> Unit,
) {
    val c = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var busy by remember(attachment.id) { mutableStateOf<String?>(null) }
    var confirmingDelete by remember(attachment.id) { mutableStateOf(false) }
    val openFailed = stringResource(Res.string.team_attachment_open_failed)
    val downloadFailed = stringResource(Res.string.team_attachment_download_failed)
    val downloadedText = stringResource(
        Res.string.team_attachment_downloaded, attachment.fileName,
    )

    suspend fun signedUrl(): String? =
        backend.team.discussionAttachmentSignedUrl(attachment.storagePath).value

    fun open() {
        if (busy != null) return
        busy = "open"
        scope.launch {
            val url = signedUrl()
            busy = null
            if (url != null && fileActions.canOpenUrl) {
                fileActions.openUrl(url)
            } else {
                onNotice(openFailed)
            }
        }
    }

    fun download() {
        if (busy != null) return
        busy = "download"
        scope.launch {
            val url = signedUrl()
            var done = false
            if (url != null && fileActions.canDownloadFile) {
                val path = runCatching {
                    fileActions.downloadFile(url, attachment.fileName) { }
                }.getOrNull()
                if (path != null) {
                    when {
                        fileActions.canExport -> fileActions.exportFile(path)
                        fileActions.canShare -> fileActions.share(path)
                    }
                    done = true
                }
            } else if (url != null && fileActions.canOpenUrl) {
                // No in-app download bridge: the signed URL itself downloads.
                fileActions.openUrl(url)
                done = true
            }
            busy = null
            onNotice(if (done) downloadedText else downloadFailed)
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (attachment.isImage) {
            TeamAttachmentImage(backend, attachment, onClick = { open() })
        }
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
                .background(c.surfaceContainerHigh)
                .border(1.dp, c.outlineVariant, RoundedCornerShape(18.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            TeamAttachmentGlyph(attachment.contentType)
            Column(
                Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                Text(
                    attachment.fileName,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    color = c.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    formatTeamBytes(attachment.sizeBytes) + " · " + attachment.contentType,
                    style = MaterialTheme.typography.bodySmall,
                    color = c.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (busy != null) {
                CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
            }
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TeamTonalPill(
                label = stringResource(Res.string.team_attachment_open),
                glyph = CaSymbols.openInFull,
                container = c.primaryContainer,
                content = c.onPrimaryContainer,
                onClick = { open() },
            )
            TeamTonalPill(
                label = stringResource(
                    if (busy == "download") {
                        Res.string.team_attachment_downloading
                    } else {
                        Res.string.team_attachment_download
                    },
                ),
                glyph = CaSymbols.download,
                container = c.secondaryContainer,
                content = c.onSecondaryContainer,
                onClick = { download() },
            )
            if (canDelete) {
                TeamTonalPill(
                    label = stringResource(Res.string.team_attachment_delete),
                    glyph = CaSymbols.delete,
                    container = c.errorContainer,
                    content = c.onErrorContainer,
                    onClick = { confirmingDelete = true },
                )
            }
        }
    }

    if (confirmingDelete) {
        AlertDialog(
            onDismissRequest = { confirmingDelete = false },
            shape = RoundedCornerShape(28.dp),
            containerColor = c.surfaceContainer,
            title = {
                Text(
                    stringResource(Res.string.team_attachment_delete),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = c.onSurface,
                )
            },
            text = {
                Text(
                    stringResource(
                        Res.string.team_attachment_delete_confirm, attachment.fileName,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = c.onSurfaceVariant,
                )
            },
            confirmButton = {
                TeamPill(
                    label = stringResource(Res.string.team_discussion_delete),
                    glyph = CaSymbols.delete,
                    height = 48.dp,
                    fill = c.error,
                    content = c.onError,
                    onClick = {
                        confirmingDelete = false
                        scope.launch {
                            onNotice(
                                runCatching {
                                    backend.team.deleteDiscussionAttachment(attachment)
                                }.getOrElse { it.message },
                            )
                            onDeleted()
                        }
                    },
                )
            },
            dismissButton = {
                TeamGhostPill(
                    label = stringResource(Res.string.team_cancel),
                    onClick = { confirmingDelete = false },
                )
            },
        )
    }
}

/**
 * Image attachment preview: signed URL → the app's cached image file →
 * [ShotImage] (the ProfileAvatar pattern). If that cache refuses the image
 * (its avatar size cap), the private bytes are downloaded and decoded
 * sampled instead, so large images still render.
 */
@Composable
private fun TeamAttachmentImage(
    backend: IdeBackend,
    attachment: UiTeamAttachment,
    onClick: () -> Unit,
) {
    val c = MaterialTheme.colorScheme
    var cachedPath by remember(attachment.id) { mutableStateOf<String?>(null) }
    var bitmap by remember(attachment.id) { mutableStateOf<ImageBitmap?>(null) }
    var failed by remember(attachment.id) { mutableStateOf(false) }
    LaunchedEffect(attachment.id) {
        val url = backend.team.discussionAttachmentSignedUrl(attachment.storagePath).value
        val path = url?.let {
            runCatching { backend.store.avatarFile(it) }.getOrNull()
        }
        if (path != null) {
            cachedPath = path
            return@LaunchedEffect
        }
        val bytes = backend.team.downloadDiscussionAttachment(attachment.storagePath).value
        val decoded = bytes?.let {
            withContext(Dispatchers.Default) { decodeImageBytesSampled(it, 1024, 1024) }
        }
        if (decoded != null) bitmap = decoded else failed = true
    }
    val shape = RoundedCornerShape(18.dp)
    Box(
        Modifier.fillMaxWidth().heightIn(min = 120.dp, max = 260.dp).clip(shape)
            .background(
                Brush.linearGradient(listOf(c.primaryContainer, c.secondaryContainer)),
            )
            .border(1.dp, c.outlineVariant, shape)
            .clickable { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        val path = cachedPath
        val bmp = bitmap
        when {
            path != null -> ShotImage(
                backend, path, ContentScale.Crop,
                Modifier.fillMaxWidth().height(220.dp),
            )
            bmp != null -> Image(
                bmp,
                contentDescription = stringResource(
                    Res.string.team_attachment_image, attachment.fileName,
                ),
                modifier = Modifier.fillMaxWidth().height(220.dp),
                contentScale = ContentScale.Crop,
            )
            failed -> Symbol(
                CaSymbols.visibility,
                contentDescription = stringResource(
                    Res.string.team_attachment_image, attachment.fileName,
                ),
                size = 34.dp, tint = c.onPrimaryContainer, filled = true,
            )
            else -> CircularProgressIndicator(
                strokeWidth = 3.dp, modifier = Modifier.size(30.dp),
            )
        }
    }
}

/** Seen-by row under my latest message: overlapping avatars + names. */
@Composable
private fun TeamSeenByRow(backend: IdeBackend, seenBy: List<UiTeamReadReceipt>) {
    val c = MaterialTheme.colorScheme
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Symbol(
            CaSymbols.visibility, contentDescription = null, size = 16.dp,
            tint = c.primary, filled = true,
        )
        Row(horizontalArrangement = Arrangement.spacedBy((-7).dp)) {
            seenBy.take(5).forEach { receipt ->
                ProfileAvatar(
                    backend = backend,
                    name = receipt.authorLabel.removePrefix("@"),
                    avatarUrl = receipt.avatarUrl,
                    size = 26.dp,
                    verified = receipt.verified,
                )
            }
        }
        val names = seenBy.take(3).joinToString(", ") { it.authorLabel } +
            if (seenBy.size > 3) " +${seenBy.size - 3}" else ""
        Text(
            stringResource(Res.string.team_seen_by, names),
            style = MaterialTheme.typography.bodySmall,
            color = c.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Previous bodies of an edited message (author/admin; server re-checks). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TeamEditHistorySheet(
    backend: IdeBackend,
    message: UiTeamDiscussionMessage,
    onDismiss: () -> Unit,
) {
    val c = MaterialTheme.colorScheme
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var edits by remember(message.id) { mutableStateOf<List<UiTeamMessageEdit>?>(null) }
    var failed by remember(message.id) { mutableStateOf(false) }
    LaunchedEffect(message.id) {
        val outcome = backend.team.discussionEditHistory(message.id)
        if (outcome.value != null) edits = outcome.value else failed = true
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = c.surfaceContainer,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    Modifier.size(44.dp).clip(RoundedCornerShape(15.dp))
                        .background(
                            Brush.linearGradient(listOf(c.primary, c.secondary, c.tertiary)),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Symbol(
                        CaSymbols.schedule, contentDescription = null, size = 23.dp,
                        tint = c.onPrimary, filled = true,
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        stringResource(Res.string.team_edit_history),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = c.onSurface,
                    )
                    Text(
                        message.authorLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = c.onSurfaceVariant,
                    )
                }
            }
            TeamGradientHairline()
            val loaded = edits
            when {
                failed -> TeamEmptyState(
                    glyph = CaSymbols.error,
                    title = stringResource(Res.string.team_edit_history),
                    body = stringResource(Res.string.team_edit_history_failed),
                )
                loaded == null -> TeamLoading()
                loaded.isEmpty() -> TeamEmptyState(
                    glyph = CaSymbols.schedule,
                    title = stringResource(Res.string.team_edit_history),
                    body = stringResource(Res.string.team_edit_history_empty),
                )
                else -> loaded.forEach { edit ->
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
                            .background(c.surfaceContainerHigh)
                            .border(1.dp, c.outlineVariant, RoundedCornerShape(20.dp))
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            TeamChip(
                                stringResource(Res.string.team_edit_history_previous),
                                container = c.secondaryContainer,
                                content = c.onSecondaryContainer,
                                glyph = CaSymbols.edit,
                            )
                            edit.editedAt?.let { editedAt ->
                                TeamChip(
                                    editedAt.take(16).replace('T', ' '),
                                    glyph = CaSymbols.schedule,
                                )
                            }
                        }
                        TeamMarkdownBody(edit.previousBody)
                    }
                }
            }
        }
    }
}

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
    authorOnline: Boolean = false,
    onAuthorClick: (() -> Unit)? = null,
    fileActions: FileActions = FileActions.None,
    onNotice: (String?) -> Unit = {},
    onAttachmentDeleted: () -> Unit = {},
    /** Readers of this message; only passed for my latest message. */
    seenBy: List<UiTeamReadReceipt> = emptyList(),
) {
    var showEditHistory by remember(message.id) { mutableStateOf(false) }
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
            accent = message.mine || highlighted || message.pinned,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Real photo where there is one; a verified author gets the
                // theme-primary ring, as everywhere else in the app. Tapping
                // the author opens their member profile sheet.
                Box(
                    Modifier.then(
                        if (onAuthorClick != null) {
                            Modifier.clip(CircleShape).clickable { onAuthorClick() }
                        } else {
                            Modifier
                        },
                    ),
                ) {
                    ProfileAvatar(
                        backend = backend,
                        name = message.authorLabel.removePrefix("@"),
                        avatarUrl = message.avatarUrl,
                        size = 44.dp,
                        verified = message.verified,
                    )
                    PresenceDot(authorOnline, Modifier.align(Alignment.BottomEnd))
                }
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
                        modifier = if (onAuthorClick != null) {
                            Modifier.clip(RoundedCornerShape(8.dp))
                                .clickable { onAuthorClick() }
                        } else {
                            Modifier
                        },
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
            if (!message.deleted && message.attachments.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    message.attachments.forEach { attachment ->
                        TeamAttachmentCard(
                            backend = backend,
                            fileActions = fileActions,
                            attachment = attachment,
                            canDelete = message.mine || canManage,
                            onDeleted = onAttachmentDeleted,
                            onNotice = onNotice,
                        )
                    }
                }
            }
            if (message.mine && seenBy.isNotEmpty()) {
                TeamSeenByRow(backend, seenBy)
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
                if (message.edited && (message.mine || canManage)) {
                    TeamTonalPill(
                        label = stringResource(Res.string.team_edit_history),
                        glyph = CaSymbols.schedule,
                        container = c.secondaryContainer,
                        content = c.onSecondaryContainer,
                        onClick = { showEditHistory = true },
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
    if (showEditHistory) {
        TeamEditHistorySheet(
            backend = backend,
            message = message,
            onDismiss = { showEditHistory = false },
        )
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
    fileActions: FileActions = FileActions.None,
    team: UiTeam,
    canManage: Boolean,
    onBack: () -> Unit,
    onNotice: (String?) -> Unit,
    initialMembers: List<UiTeamMember> = emptyList(),
    projects: List<UiTeamProject> = emptyList(),
    onOpenProjectRoot: (String) -> Unit = {},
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
    var filter by remember(team.id) { mutableStateOf(TeamChatFilter.ALL) }
    var highlightedId by remember(team.id) { mutableStateOf<String?>(null) }
    var pendingJumpId by remember(team.id) { mutableStateOf<String?>(null) }
    var profileTarget by remember(team.id) { mutableStateOf<UiTeamMember?>(null) }
    var receipts by remember(team.id) { mutableStateOf<List<UiTeamReadReceipt>>(emptyList()) }
    var pendingAttachments by remember(team.id) {
        mutableStateOf<List<TeamPendingAttachment>>(emptyList())
    }
    var sending by remember(team.id) { mutableStateOf(false) }
    var uploadingProgress by remember(team.id) {
        mutableStateOf<Triple<Int, Int, String>?>(null)
    }
    var uploadError by remember(team.id) { mutableStateOf<String?>(null) }
    var retryOutcome by remember(team.id) { mutableStateOf<TeamSendOutcome?>(null) }
    var serverResults by remember(team.id) {
        mutableStateOf<List<UiTeamDiscussionMessage>?>(null)
    }
    var searching by remember(team.id) { mutableStateOf(false) }
    val teamSession by backend.team.session.collectAsState()
    val presenceHere = if (teamSession.active && teamSession.teamId == team.id) {
        teamSession.presence
    } else {
        emptyList()
    }
    val onlineIds = presenceHere.map { it.userId }.toSet()
    val listState = rememberLazyListState()

    suspend fun refresh() {
        backend.team.discussion(team.id).value?.let { state ->
            if (lastReadAt == null) { lastReadAt = state.lastReadAt; unread = state.unread }
            messages = mergeTeamAttachments(backend, team.id, state.messages)
        }
        backend.team.discussionReadReceipts(team.id).value?.let { receipts = it }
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

    val attachmentUnreadableText = stringResource(Res.string.team_attachment_unreadable)
    val attachmentLimitText = stringResource(
        Res.string.team_attachment_limit, TEAM_MAX_ATTACHMENTS,
    )
    val attachmentLocateFailedText = stringResource(
        Res.string.team_attachment_locate_failed,
    )

    fun attachPicked() {
        if (pendingAttachments.size >= TEAM_MAX_ATTACHMENTS) {
            onNotice(attachmentLimitText)
            return
        }
        pickTeamAttachment(
            backend, fileActions, scope,
            onPicked = { pendingAttachments = pendingAttachments + it },
            onUnreadable = { onNotice(attachmentUnreadableText) },
        )
    }

    fun finishSend(outcome: TeamSendOutcome) {
        sending = false
        uploadingProgress = null
        if (outcome.error == null) {
            pendingAttachments = emptyList()
            uploadError = null
            retryOutcome = null
        } else {
            pendingAttachments = outcome.remaining
            uploadError = outcome.error
            retryOutcome = outcome
        }
    }

    fun sendComposer() {
        if (sending) return
        val body = composer.trim()
        val editingId = editing?.id
        val replyId = replyTo?.id
        val pending = pendingAttachments
        val beforeIds = messages.map { it.id }.toSet()
        composer = ""; replyTo = null; editing = null
        sending = true
        uploadError = null
        scope.launch {
            finishSend(
                sendTeamDiscussion(
                    backend, team.id, body, replyId, editingId, pending, beforeIds,
                    attachmentLocateFailedText,
                ) { index, total, name -> uploadingProgress = Triple(index, total, name) },
            )
            refresh()
        }
    }

    fun retryUpload() {
        val outcome = retryOutcome ?: return
        if (sending) return
        sending = true
        uploadError = null
        scope.launch {
            val messageId = outcome.retryMessageId ?: outcome.retryBody?.let { body ->
                locateTeamMessage(backend, team.id, body, outcome.retryBeforeIds)
            }
            finishSend(
                if (messageId == null) {
                    outcome.copy(error = attachmentLocateFailedText)
                } else {
                    uploadTeamPending(
                        backend, team.id, messageId, pendingAttachments,
                    ) { index, total, name ->
                        uploadingProgress = Triple(index, total, name)
                    }
                },
            )
            refresh()
        }
    }

    // Server search for the query / pinned / code filters (debounced);
    // links and mine stay local over the result. A server failure falls
    // back to filtering the loaded messages, exactly as before.
    val serverSearchActive = search.isNotBlank() ||
        filter == TeamChatFilter.PINNED || filter == TeamChatFilter.CODE
    LaunchedEffect(search, filter, team.id, messages.lastOrNull()?.id) {
        if (!serverSearchActive) {
            serverResults = null
            searching = false
            return@LaunchedEffect
        }
        delay(350)
        searching = true
        val outcome = backend.team.searchDiscussion(
            teamId = team.id,
            query = search.trim().ifBlank { null },
            pinnedOnly = filter == TeamChatFilter.PINNED,
            hasCode = filter == TeamChatFilter.CODE,
            limit = 100,
        )
        searching = false
        // Newest first from the server; the chat reads chronologically.
        serverResults = outcome.value?.reversed()
    }
    val visible = (serverResults ?: messages).filter { message ->
        message.matchesFilter(filter) && (
            serverResults != null || search.isBlank() ||
                message.body.contains(search, ignoreCase = true) ||
                message.authorLabel.contains(search, ignoreCase = true)
            )
    }
    fun jumpTo(messageId: String) {
        highlightedId = messageId
        val index = visible.indexOfFirst { it.id == messageId }
        if (index >= 0) {
            scope.launch { listState.animateScrollToItem(index) }
        } else {
            // Filtered out of view: clear search/filter, then jump once the
            // full list is back (see the pending-jump effect below).
            search = ""
            filter = TeamChatFilter.ALL
            pendingJumpId = messageId
        }
    }
    LaunchedEffect(visible, pendingJumpId) {
        val target = pendingJumpId ?: return@LaunchedEffect
        val index = visible.indexOfFirst { it.id == target }
        if (index >= 0) {
            pendingJumpId = null
            listState.animateScrollToItem(index)
        }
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
        // Glassy header: tonal gradient, gradient hairline, presence strip.
        Column(
            Modifier.fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        listOf(c.surfaceContainerLow, c.primaryContainer.copy(alpha = 0.45f)),
                    ),
                ),
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    Modifier.size(38.dp).clip(CircleShape)
                        .background(c.surfaceContainerHigh)
                        .border(1.dp, c.outlineVariant, CircleShape)
                        .clickable { onBack() },
                    contentAlignment = Alignment.Center,
                ) {
                    Symbol(
                        CaSymbols.arrowBack,
                        contentDescription = stringResource(Res.string.team_cancel),
                        size = 22.dp, tint = c.onSurface,
                    )
                }
                TeamAvatar(team.name, team.photoUrl, size = 44.dp)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        team.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold, color = c.onSurface,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        stringResource(Res.string.team_chat_private) + " · " +
                            stringResource(Res.string.team_members_count, members.size) +
                            if (onlineIds.isNotEmpty()) {
                                " · " + stringResource(
                                    Res.string.team_presence_online_count, onlineIds.size,
                                )
                            } else {
                                ""
                            },
                        style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                if (unread > 0) {
                    TeamChip(
                        stringResource(Res.string.team_chat_unread_count, unread),
                        container = c.primaryContainer,
                        content = c.onPrimaryContainer,
                        glyph = CaSymbols.forum,
                    )
                }
            }
            if (members.isNotEmpty()) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    members.take(6).forEach { member ->
                        MemberAvatarWithPresence(
                            backend, member,
                            online = member.userId in onlineIds,
                            size = 34.dp,
                            onClick = { profileTarget = member },
                        )
                    }
                    if (members.size > 6) {
                        TeamChip("+" + (members.size - 6))
                    }
                    Spacer(Modifier.weight(1f))
                    if (typingLabels.isNotEmpty()) {
                        TeamChip(
                            stringResource(
                                Res.string.team_discussion_typing,
                                typingLabels.joinToString(", "),
                            ),
                            container = c.secondaryContainer,
                            content = c.onSecondaryContainer,
                            glyph = CaSymbols.edit,
                        )
                    }
                }
            }
            TeamGradientHairline()
        }
        if (projects.isNotEmpty()) {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                projects.forEach { project ->
                    val inProject = if (teamSession.projectId == project.projectId) {
                        presenceHere
                    } else {
                        emptyList()
                    }
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
                            .background(c.surfaceContainer)
                            .border(1.dp, c.outlineVariant, RoundedCornerShape(18.dp))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Symbol(
                            CaSymbols.folder, contentDescription = null, size = 22.dp,
                            tint = c.primary, filled = true,
                        )
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                project.name,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold, color = c.onSurface,
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                stringResource(Res.string.team_files_count, project.fileCount) +
                                    if (inProject.isNotEmpty()) {
                                        " · " + stringResource(
                                            Res.string.team_presence_online_count,
                                            inProject.size,
                                        ) + " · " + stringResource(
                                            if (teamSession.connected) {
                                                Res.string.team_connected
                                            } else {
                                                Res.string.team_disconnected
                                            },
                                        )
                                    } else {
                                        ""
                                    },
                                style = MaterialTheme.typography.bodySmall,
                                color = c.onSurfaceVariant,
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                        }
                        inProject.take(3).forEach { person ->
                            Box {
                                ProfileAvatar(
                                    backend = backend,
                                    name = person.label.removePrefix("@"),
                                    avatarUrl = person.avatarUrl,
                                    size = 28.dp,
                                )
                                PresenceDot(true, Modifier.align(Alignment.BottomEnd))
                            }
                        }
                        TeamTonalPill(
                            label = stringResource(Res.string.team_open_project),
                            glyph = CaSymbols.chevronRight,
                            container = c.primaryContainer,
                            content = c.onPrimaryContainer,
                            onClick = {
                                scope.launch {
                                    val outcome = backend.team.openProject(project.projectId)
                                    val root = outcome.value
                                    if (root != null) {
                                        onOpenProjectRoot(root)
                                    } else {
                                        onNotice(outcome.error)
                                    }
                                }
                            },
                        )
                    }
                }
            }
        }
        Box(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            TeamField(
                value = search,
                onValueChange = { search = it },
                label = stringResource(Res.string.team_chat_search),
                minLines = 1,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        FlowRow(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PillChip(
                label = stringResource(Res.string.team_chat_filter_all),
                selected = filter == TeamChatFilter.ALL,
                onClick = { filter = TeamChatFilter.ALL },
            )
            PillChip(
                label = stringResource(Res.string.team_discussion_pinned),
                selected = filter == TeamChatFilter.PINNED,
                onClick = { filter = TeamChatFilter.PINNED },
                leadingGlyph = CaSymbols.bookmark,
            )
            PillChip(
                label = stringResource(Res.string.team_chat_filter_code),
                selected = filter == TeamChatFilter.CODE,
                onClick = { filter = TeamChatFilter.CODE },
                leadingGlyph = CaSymbols.codeBlocks,
            )
            PillChip(
                label = stringResource(Res.string.team_chat_filter_links),
                selected = filter == TeamChatFilter.LINKS,
                onClick = { filter = TeamChatFilter.LINKS },
                leadingGlyph = CaSymbols.link,
            )
            PillChip(
                label = stringResource(Res.string.team_chat_filter_mine),
                selected = filter == TeamChatFilter.MINE,
                onClick = { filter = TeamChatFilter.MINE },
                leadingGlyph = CaSymbols.person,
            )
            if (searching) {
                TeamChip(
                    stringResource(Res.string.team_chat_searching),
                    container = c.secondaryContainer,
                    content = c.onSecondaryContainer,
                    glyph = CaSymbols.search,
                )
            }
            if (search.isNotBlank() || filter != TeamChatFilter.ALL) {
                TeamChip(
                    stringResource(Res.string.team_chat_results, visible.size),
                    container = c.primaryContainer,
                    content = c.onPrimaryContainer,
                    glyph = CaSymbols.search,
                )
                PillChip(
                    label = stringResource(Res.string.team_chat_clear_filters),
                    selected = false,
                    onClick = {
                        search = ""
                        filter = TeamChatFilter.ALL
                    },
                    leadingGlyph = CaSymbols.close,
                )
            }
        }
        if (pinned.isNotEmpty()) {
            val latest = pinned.last()
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Brush.linearGradient(listOf(c.tertiaryContainer, c.primaryContainer)))
                    .border(1.dp, c.outlineVariant, RoundedCornerShape(16.dp))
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
                        glyph = if (messages.isEmpty()) CaSymbols.forum else CaSymbols.searchOff,
                        title = team.name,
                        body = stringResource(
                            if (messages.isEmpty()) {
                                Res.string.team_discussion_empty
                            } else {
                                Res.string.team_chat_no_results
                            },
                        ),
                    )
                }
            }
            itemsIndexed(visible, key = { _, m -> m.id }) { index, message ->
                val day = (message.createdAt ?: "").take(10)
                if (day.isNotEmpty() &&
                    (index == 0 || (visible[index - 1].createdAt ?: "").take(10) != day)
                ) {
                    TeamDateDivider(day)
                }
                val readMark = lastReadAt ?: ""
                val firstUnread = unread > 0 && readMark.isNotEmpty() &&
                    (message.createdAt ?: "") > readMark &&
                    (index == 0 || (visible[index - 1].createdAt ?: "") <= readMark)
                if (firstUnread) {
                    TeamUnreadDivider()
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
                    authorOnline = message.author in onlineIds,
                    fileActions = fileActions,
                    onNotice = onNotice,
                    onAttachmentDeleted = { act { null } },
                    seenBy = if (message.id == messages.lastOrNull {
                            it.mine && !it.deleted
                        }?.id
                    ) {
                        teamSeenBy(message, receipts)
                    } else {
                        emptyList()
                    },
                    onAuthorClick = {
                        profileTarget = members.firstOrNull { it.userId == message.author }
                            ?: UiTeamMember(
                                userId = message.author,
                                role = message.role,
                                color = "#7C4DFF",
                                handle = message.handle,
                                displayName = message.authorLabel,
                                avatarUrl = message.avatarUrl,
                                verified = message.verified,
                                label = message.label,
                            )
                    },
                )
            }
            if (typingLabels.isNotEmpty()) {
                item(key = "chat-typing") {
                    TeamTypingBubble(typingLabels)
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
            Modifier.fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        listOf(c.surfaceContainerLow, c.secondaryContainer.copy(alpha = 0.35f)),
                    ),
                )
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TeamGradientHairline()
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
            if (pendingAttachments.isNotEmpty()) {
                TeamPendingAttachments(pendingAttachments) { file ->
                    pendingAttachments = pendingAttachments - file
                }
            }
            TeamUploadState(
                uploadingLabel = uploadingProgress?.let { (index, total, name) ->
                    stringResource(
                        Res.string.team_attachment_uploading, name, index, total,
                    )
                } ?: if (sending) {
                    stringResource(Res.string.team_attachment_sending)
                } else {
                    null
                },
                error = uploadError,
                onRetry = if (retryOutcome != null) ({ retryUpload() }) else null,
                onDiscard = {
                    pendingAttachments = emptyList()
                    uploadError = null
                    retryOutcome = null
                },
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (fileActions.canPickFile) {
                    TeamAttachButton(enabled = !sending) { attachPicked() }
                }
                Box(
                    Modifier.size(42.dp).clip(CircleShape)
                        .background(c.surfaceContainerHigh)
                        .border(1.dp, c.outlineVariant, CircleShape)
                        .clickable {
                            composer += if (composer.isBlank()) {
                                "```kotlin\n\n```"
                            } else {
                                "\n```kotlin\n\n```"
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Symbol(
                        CaSymbols.codeBlocks,
                        contentDescription = stringResource(
                            Res.string.team_discussion_markdown_hint,
                        ),
                        size = 22.dp, tint = c.primary,
                    )
                }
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
                    enabled = !sending &&
                        (composer.isNotBlank() || pendingAttachments.isNotEmpty()),
                    onClick = { sendComposer() },
                )
            }
        }
    }

    profileTarget?.let { member ->
        MemberProfileSheet(
            backend = backend,
            member = member,
            online = member.userId in onlineIds,
            presencePath = presenceHere.firstOrNull { it.userId == member.userId }?.path,
            lastActiveAt = messages.lastOrNull { it.author == member.userId }
                ?.createdAt?.take(16)?.replace('T', ' '),
            messageCount = messages.count { it.author == member.userId },
            onDismiss = { profileTarget = null },
        )
    }
}
