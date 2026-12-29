package dev.ide.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.ide.ui.backend.IdeBackend
import dev.ide.ui.backend.ProjectInfo
import dev.ide.ui.backend.UiTeam
import dev.ide.ui.backend.UiTeamMember
import dev.ide.ui.backend.UiTeamProject
import dev.ide.ui.backend.UiTeamShareProgress
import dev.ide.ui.components.Eyebrow
import dev.ide.ui.components.PillChip
import dev.ide.ui.dialog.AlertDialog
import dev.ide.ui.generated.resources.Res
import dev.ide.ui.generated.resources.retry
import dev.ide.ui.generated.resources.team_cancel
import dev.ide.ui.generated.resources.team_close
import dev.ide.ui.generated.resources.team_created_on
import dev.ide.ui.generated.resources.team_default_role
import dev.ide.ui.generated.resources.team_default_role_note
import dev.ide.ui.generated.resources.team_empty
import dev.ide.ui.generated.resources.team_members_count
import dev.ide.ui.generated.resources.team_pending_invites
import dev.ide.ui.generated.resources.team_perm_admin
import dev.ide.ui.generated.resources.team_perm_editor
import dev.ide.ui.generated.resources.team_perm_owner
import dev.ide.ui.generated.resources.team_perm_viewer
import dev.ide.ui.generated.resources.team_presence_online_count
import dev.ide.ui.generated.resources.team_projects_count
import dev.ide.ui.generated.resources.team_share_already
import dev.ide.ui.generated.resources.team_share_collecting
import dev.ide.ui.generated.resources.team_share_default_role_saved
import dev.ide.ui.generated.resources.team_share_invite_expiry
import dev.ide.ui.generated.resources.team_share_loading
import dev.ide.ui.generated.resources.team_share_more_members
import dev.ide.ui.generated.resources.team_share_open_team
import dev.ide.ui.generated.resources.team_share_permissions
import dev.ide.ui.generated.resources.team_share_progress_files
import dev.ide.ui.generated.resources.team_share_project
import dev.ide.ui.generated.resources.team_share_subtitle
import dev.ide.ui.generated.resources.team_share_success_body
import dev.ide.ui.generated.resources.team_share_success_title
import dev.ide.ui.generated.resources.team_share_to
import dev.ide.ui.generated.resources.team_share_viewer_note
import dev.ide.ui.generated.resources.team_share_your_role
import dev.ide.ui.generated.resources.team_sharing
import dev.ide.ui.icons.CaSymbols
import dev.ide.ui.theme.Symbol
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import org.jetbrains.compose.resources.stringResource

/**
 * Share a project with a team — the whole team, at a glance, before anything
 * is sent: photo, description, member avatars with live presence, role mix,
 * project/pending-invite counts, who-can-do-what, and (for owner/admin) the
 * default role new invitees join with, saved to the server on the spot.
 * Sharing itself reports real file-by-file progress and lands on a success
 * state; re-sharing updates the team's existing copy instead of duplicating.
 * Every number here is server data (team_my_teams / members / projects);
 * roles and the feature flag stay server-enforced — this dialog only shows
 * and asks.
 */
@Composable
fun TeamShareDialog(
    backend: IdeBackend,
    project: ProjectInfo,
    onDismiss: () -> Unit,
    onShared: () -> Unit,
    scope: CoroutineScope,
) {
    val c = MaterialTheme.colorScheme
    var teams by remember { mutableStateOf<List<UiTeam>>(emptyList()) }
    var membersByTeam by remember { mutableStateOf<Map<String, List<UiTeamMember>>>(emptyMap()) }
    var projectsByTeam by remember { mutableStateOf<Map<String, List<UiTeamProject>>>(emptyMap()) }
    var selectedId by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var reloadTick by remember { mutableStateOf(0) }
    var sharing by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf<UiTeamShareProgress?>(null) }
    var sharedTeam by remember { mutableStateOf<UiTeam?>(null) }
    var sharedWasUpdate by remember { mutableStateOf(false) }
    var roleSaved by remember { mutableStateOf(false) }

    val session by backend.team.session.collectAsState()
    val selected = teams.firstOrNull { it.id == selectedId } ?: teams.firstOrNull()

    LaunchedEffect(reloadTick) {
        loading = true
        val outcome = backend.team.teams()
        val loaded = outcome.value.orEmpty()
        teams = loaded
        error = outcome.error
        if (selectedId == null || loaded.none { it.id == selectedId }) {
            selectedId = loaded.firstOrNull { it.canShare }?.id ?: loaded.firstOrNull()?.id
        }
        loading = false
        // Member avatars + already-shared check for every card, in parallel;
        // a slow team never blocks the others from rendering.
        if (loaded.isNotEmpty()) {
            supervisorScope {
                val memberJobs = loaded.map { team ->
                    async { team.id to backend.team.members(team.id).value.orEmpty() }
                }
                val projectJobs = loaded.map { team ->
                    async { team.id to backend.team.projects(team.id).value.orEmpty() }
                }
                membersByTeam = memberJobs.awaitAll().toMap()
                projectsByTeam = projectJobs.awaitAll().toMap()
            }
        }
    }

    fun share() {
        val team = selected ?: return
        if (sharing || !team.canShare) return
        sharing = true
        error = null
        sharedWasUpdate = projectsByTeam[team.id].orEmpty().any {
            it.localRef == project.rootPath.substringAfterLast('/') ||
                it.name.equals(project.name, ignoreCase = true)
        }
        progress = UiTeamShareProgress("collecting")
        scope.launch {
            val failure = backend.team.shareProjectAt(project.rootPath, project.name, team.id) {
                progress = it
            }
            sharing = false
            if (failure == null) {
                sharedTeam = team
            } else {
                error = failure
                progress = null
            }
        }
    }

    fun saveDefaultRole(team: UiTeam, role: String) {
        if (role == team.defaultRole) return
        roleSaved = false
        teams = teams.map { if (it.id == team.id) it.copy(defaultRole = role) else it }
        scope.launch {
            val failure = backend.team.updateTeam(
                team.id, team.name, team.photoUrl, team.description ?: "", role,
            )
            if (failure == null) {
                roleSaved = true
            } else {
                error = failure
                teams = teams.map {
                    if (it.id == team.id) it.copy(defaultRole = team.defaultRole) else it
                }
            }
        }
    }

    AlertDialog(
        onDismissRequest = { if (!sharing) onDismiss() },
        shape = RoundedCornerShape(28.dp),
        containerColor = c.surfaceContainer,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    Modifier.size(46.dp).clip(RoundedCornerShape(15.dp))
                        .background(Brush.linearGradient(listOf(c.primary, c.secondary, c.tertiary))),
                    contentAlignment = Alignment.Center,
                ) {
                    Symbol(
                        CaSymbols.share, contentDescription = null, size = 24.dp,
                        tint = c.onPrimary, filled = true,
                    )
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        stringResource(Res.string.team_share_project),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = c.onSurface,
                    )
                    Text(
                        project.name,
                        style = MaterialTheme.typography.bodyMedium,
                        color = c.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        },
        text = {
            Column(
                Modifier.heightIn(max = 560.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val done = sharedTeam
                if (done != null) {
                    ShareSuccess(team = done, projectName = project.name, wasUpdate = sharedWasUpdate)
                } else {
                    Text(
                        stringResource(Res.string.team_share_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = c.onSurfaceVariant,
                    )
                    error?.let { TeamNoticeBanner(it) }
                    when {
                        loading -> Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            TeamLoading()
                            Text(
                                stringResource(Res.string.team_share_loading),
                                style = MaterialTheme.typography.bodyMedium,
                                color = c.onSurfaceVariant,
                            )
                        }
                        teams.isEmpty() -> TeamEmptyState(
                            glyph = CaSymbols.forum,
                            title = stringResource(Res.string.team_empty),
                        )
                        else -> teams.forEach { team ->
                            val liveIds = if (session.active && session.teamId == team.id) {
                                session.presence.map { it.userId }.toSet()
                            } else {
                                emptySet()
                            }
                            TeamShareCard(
                                backend = backend,
                                team = team,
                                members = membersByTeam[team.id].orEmpty(),
                                alreadyShared = projectsByTeam[team.id].orEmpty().any {
                                    it.localRef == project.rootPath.substringAfterLast('/') ||
                                        it.name.equals(project.name, ignoreCase = true)
                                },
                                onlineIds = liveIds,
                                selected = team.id == selected?.id,
                                enabled = !sharing,
                                roleSaved = roleSaved && team.id == selected?.id,
                                onSelect = { selectedId = team.id; roleSaved = false },
                                onDefaultRole = { role -> saveDefaultRole(team, role) },
                            )
                        }
                    }
                    if (sharing) {
                        ShareProgress(progress)
                    }
                }
            }
        },
        confirmButton = {
            val done = sharedTeam
            when {
                done != null -> TeamPill(
                    label = stringResource(Res.string.team_share_open_team),
                    glyph = CaSymbols.forum,
                    height = 48.dp,
                    onClick = onShared,
                )
                teams.isNotEmpty() && selected != null -> TeamPill(
                    label = if (sharing) {
                        stringResource(Res.string.team_sharing)
                    } else {
                        stringResource(Res.string.team_share_to, selected.name)
                    },
                    glyph = CaSymbols.share,
                    height = 48.dp,
                    enabled = !sharing && selected.canShare,
                    onClick = ::share,
                )
                error != null && !loading -> TeamPill(
                    label = stringResource(Res.string.retry),
                    glyph = CaSymbols.sync,
                    height = 48.dp,
                    onClick = { reloadTick++ },
                )
            }
        },
        dismissButton = {
            TeamGhostPill(
                label = stringResource(
                    if (sharedTeam != null) Res.string.team_close else Res.string.team_cancel,
                ),
                onClick = { if (!sharing) onDismiss() },
            )
        },
    )
}

/** One team as a rich card; the selected one expands with permissions + defaults. */
@Composable
private fun TeamShareCard(
    backend: IdeBackend,
    team: UiTeam,
    members: List<UiTeamMember>,
    alreadyShared: Boolean,
    onlineIds: Set<String>,
    selected: Boolean,
    enabled: Boolean,
    roleSaved: Boolean,
    onSelect: () -> Unit,
    onDefaultRole: (String) -> Unit,
) {
    val c = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(24.dp)
    val online = maxOf(team.onlineCount, onlineIds.size)
    Box(
        Modifier.fillMaxWidth().clip(shape)
            .background(if (selected) c.surfaceContainerHigh else c.surfaceContainerLow)
            .then(
                if (selected) {
                    Modifier.border(
                        2.dp,
                        Brush.horizontalGradient(listOf(c.primary, c.secondary, c.tertiary)),
                        shape,
                    )
                } else {
                    Modifier.border(1.dp, c.outlineVariant, shape)
                },
            )
            .clickable(enabled = enabled) { onSelect() }
            .padding(16.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ProfileAvatar(
                    backend = backend, name = team.name,
                    avatarUrl = team.photoUrl, size = 54.dp,
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        team.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = c.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    team.description?.takeIf { it.isNotBlank() }?.let { description ->
                        Text(
                            description,
                            style = MaterialTheme.typography.bodySmall,
                            color = c.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (selected) {
                    Box(
                        Modifier.size(28.dp).clip(CircleShape)
                            .background(Brush.linearGradient(listOf(c.primary, c.secondary))),
                        contentAlignment = Alignment.Center,
                    ) {
                        Symbol(
                            CaSymbols.check, contentDescription = null, size = 17.dp,
                            tint = c.onPrimary, filled = true,
                        )
                    }
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                RoleChip(team.myRole)
                TeamChip(
                    stringResource(Res.string.team_members_count, team.memberCount),
                    glyph = CaSymbols.person,
                )
                if (team.projectCount > 0) {
                    TeamChip(
                        stringResource(Res.string.team_projects_count, team.projectCount),
                        glyph = CaSymbols.folder,
                    )
                }
                if (online > 0) {
                    TeamChip(
                        stringResource(Res.string.team_presence_online_count, online),
                        container = c.tertiaryContainer,
                        content = c.onTertiaryContainer,
                        glyph = CaSymbols.bolt,
                    )
                }
                if (team.canManage && team.pendingInvites > 0) {
                    TeamChip(
                        stringResource(Res.string.team_pending_invites, team.pendingInvites),
                        container = c.secondaryContainer,
                        content = c.onSecondaryContainer,
                        glyph = CaSymbols.schedule,
                    )
                }
                team.createdAt?.take(10)?.let { created ->
                    TeamChip(
                        stringResource(Res.string.team_created_on, created),
                        glyph = CaSymbols.schedule,
                    )
                }
            }

            if (members.isNotEmpty()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box {
                        members.take(5).forEachIndexed { index, member ->
                            Box(Modifier.offset(x = (index * 24).dp)) {
                                MemberAvatar(backend, member, size = 32.dp)
                                if (member.userId in onlineIds) {
                                    Box(
                                        Modifier.align(Alignment.BottomEnd).size(10.dp)
                                            .clip(CircleShape).background(c.tertiary)
                                            .border(2.dp, c.surfaceContainerHigh, CircleShape),
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.width((minOf(members.size, 5) * 24 + 8).dp).height(32.dp))
                    }
                    val shown = minOf(members.size, 5)
                    if (members.size > shown) {
                        TeamChip(
                            stringResource(Res.string.team_share_more_members, members.size - shown),
                        )
                    }
                    val roleMix = listOf("owner", "admin", "editor", "viewer")
                        .mapNotNull { role ->
                            val count = members.count { it.role == role }
                            if (count == 0) null else "$count ${roleLabel(role)}"
                        }
                        .joinToString(" · ")
                    Text(
                        roleMix,
                        style = MaterialTheme.typography.bodySmall,
                        color = c.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            if (alreadyShared) {
                TeamChip(
                    stringResource(Res.string.team_share_already),
                    container = c.primaryContainer,
                    content = c.onPrimaryContainer,
                    glyph = CaSymbols.sync,
                )
            }

            if (selected) {
                Box(
                    Modifier.fillMaxWidth().height(3.dp).clip(CircleShape)
                        .background(
                            Brush.horizontalGradient(listOf(c.primary, c.secondary, c.tertiary)),
                        ),
                )
                Text(
                    stringResource(Res.string.team_share_your_role, roleLabel(team.myRole)),
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Bold,
                    color = c.onSurface,
                )
                if (!team.canShare) {
                    Text(
                        stringResource(Res.string.team_share_viewer_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = c.error,
                    )
                }
                Eyebrow(stringResource(Res.string.team_share_permissions))
                PermissionRow("owner", CaSymbols.workspacePremium, Res.string.team_perm_owner)
                PermissionRow("admin", CaSymbols.star, Res.string.team_perm_admin)
                PermissionRow("editor", CaSymbols.edit, Res.string.team_perm_editor)
                PermissionRow("viewer", CaSymbols.visibility, Res.string.team_perm_viewer)

                Eyebrow(stringResource(Res.string.team_default_role))
                if (team.canManage) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf("admin", "editor", "viewer").forEach { role ->
                            PillChip(
                                label = roleLabel(role),
                                selected = team.defaultRole == role,
                                onClick = { if (enabled) onDefaultRole(role) },
                            )
                        }
                        if (roleSaved) {
                            TeamChip(
                                stringResource(Res.string.team_share_default_role_saved),
                                container = c.tertiaryContainer,
                                content = c.onTertiaryContainer,
                                glyph = CaSymbols.checkCircle,
                            )
                        }
                    }
                } else {
                    RoleChip(team.defaultRole)
                }
                Text(
                    stringResource(Res.string.team_default_role_note) + " " +
                        stringResource(Res.string.team_share_invite_expiry),
                    style = MaterialTheme.typography.bodySmall,
                    color = c.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun PermissionRow(role: String, glyph: Char, textRes: org.jetbrains.compose.resources.StringResource) {
    val c = MaterialTheme.colorScheme
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            Modifier.size(30.dp).clip(RoundedCornerShape(10.dp))
                .background(c.surfaceContainerHighest),
            contentAlignment = Alignment.Center,
        ) {
            Symbol(glyph, contentDescription = null, size = 17.dp, tint = c.primary, filled = true)
        }
        Text(
            roleLabel(role),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = c.onSurface,
            modifier = Modifier.width(64.dp),
            maxLines = 1,
        )
        Text(
            stringResource(textRes),
            style = MaterialTheme.typography.bodySmall,
            color = c.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
    }
}

/** Real upload progress: collecting, then files done / total with a gradient bar. */
@Composable
private fun ShareProgress(progress: UiTeamShareProgress?) {
    val c = MaterialTheme.colorScheme
    val fraction by animateFloatAsState(
        targetValue = progress?.fraction ?: 0f,
        animationSpec = tween(350),
        label = "shareProgress",
    )
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
            .background(
                Brush.linearGradient(
                    listOf(c.primaryContainer, c.secondaryContainer, c.tertiaryContainer),
                ),
            )
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Symbol(
                CaSymbols.upload, contentDescription = null, size = 21.dp,
                tint = c.onPrimaryContainer, filled = true,
            )
            Text(
                when {
                    progress == null || progress.phase == "collecting" ->
                        stringResource(Res.string.team_share_collecting)
                    else -> stringResource(
                        Res.string.team_share_progress_files,
                        progress.filesDone, progress.totalFiles,
                    )
                },
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold,
                color = c.onPrimaryContainer,
                modifier = Modifier.weight(1f),
            )
            if (progress != null && progress.totalFiles > 0) {
                Text(
                    "${(fraction * 100).toInt()}%",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = c.onPrimaryContainer,
                )
            }
        }
        if (progress != null && progress.totalFiles > 0) {
            LinearProgressIndicator(
                progress = { fraction },
                modifier = Modifier.fillMaxWidth().height(8.dp).clip(CircleShape),
                color = c.primary,
                trackColor = c.onPrimaryContainer.copy(alpha = 0.18f),
            )
        } else {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().height(8.dp).clip(CircleShape),
                color = c.primary,
                trackColor = c.onPrimaryContainer.copy(alpha = 0.18f),
            )
        }
    }
}

@Composable
private fun ShareSuccess(team: UiTeam, projectName: String, wasUpdate: Boolean) {
    val c = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxWidth().padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier.size(76.dp).clip(CircleShape)
                .background(Brush.linearGradient(listOf(c.primary, c.secondary, c.tertiary))),
            contentAlignment = Alignment.Center,
        ) {
            Symbol(
                CaSymbols.check, contentDescription = null, size = 42.dp,
                tint = c.onPrimary, filled = true,
            )
        }
        Text(
            stringResource(Res.string.team_share_success_title, team.name),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = c.onSurface,
            textAlign = TextAlign.Center,
        )
        Text(
            stringResource(Res.string.team_share_success_body, projectName),
            style = MaterialTheme.typography.bodyMedium,
            color = c.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            TeamChip(
                stringResource(Res.string.team_members_count, team.memberCount),
                glyph = CaSymbols.person,
            )
            TeamChip(
                stringResource(Res.string.team_projects_count, team.projectCount + if (wasUpdate) 0 else 1),
                glyph = CaSymbols.folder,
            )
            if (team.onlineCount > 0) {
                TeamChip(
                    stringResource(Res.string.team_presence_online_count, team.onlineCount),
                    container = c.tertiaryContainer,
                    content = c.onTertiaryContainer,
                    glyph = CaSymbols.bolt,
                )
            }
        }
    }
}
