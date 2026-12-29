package dev.ide.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.ide.ui.backend.IdeBackend
import dev.ide.ui.backend.UiTeam
import dev.ide.ui.backend.UiTeamActivity
import dev.ide.ui.backend.UiTeamInvite
import dev.ide.ui.backend.UiTeamMember
import dev.ide.ui.backend.UiTeamProject
import dev.ide.ui.backend.UiTeamStats
import dev.ide.ui.components.Chip
import dev.ide.ui.components.PillChip
import dev.ide.ui.dialog.AlertDialog
import dev.ide.ui.generated.resources.Res
import dev.ide.ui.generated.resources.team_accept
import dev.ide.ui.generated.resources.team_activity
import dev.ide.ui.generated.resources.team_cancel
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

        item(key = "members-title") { SectionTitle(stringResource(Res.string.team_members)) }
        items(members, key = { it.userId }) { member ->
            TeamCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    MemberAvatar(member)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(member.label, style = MaterialTheme.typography.titleSmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Chip(roleLabel(member.role))
                            if (member.verified) Chip(stringResource(Res.string.team_verified_badge))
                            if (member.status == "suspended") {
                                Chip(stringResource(Res.string.team_suspended_badge))
                            }
                        }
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
            member.label.removePrefix("@").take(1).uppercase().ifEmpty { "?" },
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
