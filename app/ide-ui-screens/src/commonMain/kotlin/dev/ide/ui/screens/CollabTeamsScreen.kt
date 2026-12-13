package dev.ide.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.ide.ui.backend.IdeBackend
import dev.ide.ui.backend.UiCollabActivity
import dev.ide.ui.backend.UiCollabInvite
import dev.ide.ui.backend.UiCollabMember
import dev.ide.ui.backend.UiCollabProject
import dev.ide.ui.backend.UiCollabTeam
import dev.ide.ui.components.LinearProgressIndicator
import dev.ide.ui.generated.resources.Res
import dev.ide.ui.generated.resources.*
import dev.ide.ui.icons.CaSymbols
import dev.ide.ui.pluralStringResource
import dev.ide.ui.theme.Symbol
import kotlin.time.Clock
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/**
 * Real-time collaborative teams: pending invites, my teams, creating a team, and the selected
 * team's members, invite form, shared projects and activity feed.
 *
 * Roles are enforced by the server; this screen only hides what the caller's role cannot do
 * (owner/admin manage members and invite, editors and up share projects, viewers look). Every
 * mutation returns a null error on success, and every list carries its own loading, empty and
 * error-with-retry state so one failing call never blanks the rest of the page.
 */
@Composable
fun CollabTeamsScreen(
    backend: IdeBackend,
    onBack: () -> Unit,
    onOpenProject: (UiCollabProject) -> Unit = {},
) {
    val c = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val available = backend.store.collabAvailable()

    var epoch by remember { mutableStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var teams by remember { mutableStateOf<List<UiCollabTeam>>(emptyList()) }
    var teamsFailed by remember { mutableStateOf(false) }
    var invites by remember { mutableStateOf<List<UiCollabInvite>>(emptyList()) }
    var invitesFailed by remember { mutableStateOf(false) }
    var myHandle by remember { mutableStateOf<String?>(null) }
    var topBanner by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    var inviteBusyId by remember { mutableStateOf<String?>(null) }
    var selectedTeamId by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingSelectSlug by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(backend, epoch) {
        if (!available) {
            loading = false
            return@LaunchedEffect
        }
        loading = true
        val teamsResult = runCatching { backend.store.myCollabTeams() }
        teams = teamsResult.getOrDefault(emptyList())
        teamsFailed = teamsResult.isFailure
        val invitesResult = runCatching { backend.store.myCollabInvites() }
        invites = invitesResult.getOrDefault(emptyList()).filter { it.status == "pending" }
        invitesFailed = invitesResult.isFailure
        myHandle = runCatching { backend.store.myProfile() }.getOrNull()?.handle
        loading = false
    }

    // Keep a team selected whenever there is one: the just-created team first, then the
    // previous selection if it still exists, then the first team.
    LaunchedEffect(teams, loading) {
        if (loading || teamsFailed) return@LaunchedEffect
        val pending = pendingSelectSlug
        val pendingTeam = pending?.let { slug -> teams.firstOrNull { it.slug == slug } }
        when {
            pendingTeam != null -> {
                selectedTeamId = pendingTeam.id
                pendingSelectSlug = null
            }
            teams.none { it.id == selectedTeamId } -> selectedTeamId = teams.firstOrNull()?.id
        }
    }

    val selectedTeam = teams.firstOrNull { it.id == selectedTeamId }
    val failedMessage = stringResource(Res.string.collab_action_failed)
    // Parameterized banners are composed here and filled in when the call returns.
    val acceptedTemplate = stringResource(Res.string.collab_invite_accepted, "%1\$s")
    val declinedMessage = stringResource(Res.string.collab_invite_declined)
    val leftTemplate = stringResource(Res.string.collab_left, "%1\$s")

    Surface(Modifier.fillMaxSize(), color = c.background) {
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            DetailTopBar(title = stringResource(Res.string.collab_title), isSaved = false, onBack = onBack)
            LazyColumn(
                Modifier.widthIn(max = 720.dp).fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                item("hero") {
                    CollabHero(
                        teamCount = if (loading || teamsFailed) null else teams.size,
                        inviteCount = if (loading || invitesFailed) null else invites.size,
                        onRefresh = { epoch++ },
                    )
                }
                if (!available) {
                    item("unavailable") {
                        PremiumBanner(stringResource(Res.string.collab_unavailable), isError = true)
                    }
                    return@LazyColumn
                }
                topBanner?.let { (text, isError) ->
                    item("top-banner") { PremiumBanner(text, isError) }
                }
                if (loading && teams.isEmpty() && invites.isEmpty()) {
                    item("loading") {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            LinearProgressIndicator(Modifier.fillMaxWidth())
                            Text(
                                stringResource(Res.string.collab_loading),
                                style = MaterialTheme.typography.bodyMedium,
                                color = c.onSurfaceVariant,
                            )
                        }
                    }
                }
                item("invites") {
                    CollabInvitesSection(
                        invites = invites,
                        failed = invitesFailed,
                        loading = loading,
                        busyId = inviteBusyId,
                        onRetry = { epoch++ },
                        onRespond = { invite, accept ->
                            if (inviteBusyId != null) return@CollabInvitesSection
                            inviteBusyId = invite.id
                            topBanner = null
                            scope.launch {
                                val failure = runCatching {
                                    backend.store.respondCollabInvite(invite.id, accept)
                                }.getOrElse { it.message ?: failedMessage }
                                inviteBusyId = null
                                if (failure == null) {
                                    invites = invites.filterNot { it.id == invite.id }
                                    topBanner = (if (accept) {
                                        acceptedTemplate.replace("%1\$s", invite.teamName)
                                    } else {
                                        declinedMessage
                                    }) to false
                                    epoch++
                                } else {
                                    topBanner = failure to true
                                }
                            }
                        }
                    )
                }
                item("teams") {
                    CollabTeamsSection(
                        teams = teams,
                        failed = teamsFailed,
                        loading = loading,
                        selectedTeamId = selectedTeamId,
                        onRetry = { epoch++ },
                        onSelect = { selectedTeamId = it.id },
                    )
                }
                item("create") {
                    CollabCreateTeamSection(
                        backend = backend,
                        onCreated = { slug ->
                            pendingSelectSlug = slug
                            epoch++
                        },
                        onBanner = { topBanner = it },
                    )
                }
                if (selectedTeam != null) {
                    item("detail-${selectedTeam.id}") {
                        CollabTeamDetail(
                            backend = backend,
                            team = selectedTeam,
                            myHandle = myHandle,
                            onOpenProject = onOpenProject,
                            onTeamChanged = { epoch++ },
                            onLeft = { teamName ->
                                selectedTeamId = null
                                topBanner = leftTemplate.replace("%1\$s", teamName) to false
                                epoch++
                            },
                        )
                    }
                }
            }
        }
    }
}

// ---- hero ----

@Composable
private fun CollabHero(teamCount: Int?, inviteCount: Int?, onRefresh: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Box(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(32.dp))
            .background(Brush.linearGradient(listOf(c.primaryContainer, c.tertiaryContainer))),
    ) {
        // Watermark people glyphs at the one sanctioned 0.13 step, like the profile banner.
        // The bundled subset has no "groups" glyph; hub + person carry the team meaning.
        Symbol(
            CaSymbols.hub, contentDescription = null, size = 168.dp,
            tint = c.onPrimaryContainer.copy(alpha = 0.13f), filled = true,
            modifier = Modifier.align(Alignment.TopEnd).offset(x = 34.dp, y = (-30).dp).rotate(-12f),
        )
        Symbol(
            CaSymbols.person, contentDescription = null, size = 64.dp,
            tint = c.onPrimaryContainer.copy(alpha = 0.13f), filled = true,
            modifier = Modifier.align(Alignment.BottomEnd).offset(x = (-116).dp, y = 14.dp).rotate(10f),
        )
        Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(
                    Modifier.size(56.dp).clip(CircleShape)
                        .background(c.onPrimaryContainer.copy(alpha = 0.13f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Symbol(
                        CaSymbols.hub,
                        contentDescription = stringResource(Res.string.collab_title),
                        size = 32.dp, tint = c.onPrimaryContainer, filled = true,
                    )
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(Res.string.collab_title),
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                        color = c.onPrimaryContainer,
                    )
                    Text(
                        stringResource(Res.string.collab_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = c.onPrimaryContainer.copy(alpha = 0.85f),
                    )
                }
                Box(
                    Modifier.size(48.dp).clip(CircleShape)
                        .background(c.onPrimaryContainer.copy(alpha = 0.13f))
.clickable(onClick = onRefresh),
                    contentAlignment = Alignment.Center,
                ) {
                    Symbol(
                        CaSymbols.sync,
                        contentDescription = stringResource(Res.string.collab_refresh),
                        size = 22.dp, tint = c.onPrimaryContainer,
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CollabHeroChip(CaSymbols.bolt, stringResource(Res.string.collab_hero_live))
                if (teamCount != null) {
                    CollabHeroChip(CaSymbols.hub, stringResource(Res.string.collab_teams_count, teamCount))
                }
                if (inviteCount != null && inviteCount > 0) {
                    CollabHeroChip(CaSymbols.inbox, stringResource(Res.string.collab_invites_count, inviteCount))
                }
            }
        }
    }
}

@Composable
private fun CollabHeroChip(glyph: Char, text: String) {
    val c = MaterialTheme.colorScheme
    Surface(shape = CircleShape, color = c.onPrimaryContainer.copy(alpha = 0.13f)) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Symbol(glyph, contentDescription = null, size = 16.dp, tint = c.onPrimaryContainer, filled = true)
            Text(
                text,
                style = MaterialTheme.typography.labelLarge,
                color = c.onPrimaryContainer,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

// ---- shared bits ----

@Composable
internal fun collabRoleLabel(role: String): String = stringResource(
    when (role) {
        "owner" -> Res.string.collab_role_owner
        "admin" -> Res.string.collab_role_admin
        "editor" -> Res.string.collab_role_editor
        else -> Res.string.collab_role_viewer
    },
)

/** The role as a pill; managing roles get the primary container, the rest stay quiet. */
@Composable
private fun CollabRolePill(role: String) {
    val c = MaterialTheme.colorScheme
    val managing = role == "owner" || role == "admin"
    Surface(
        shape = CircleShape,
        color = if (managing) c.primaryContainer else c.surfaceContainerHighest,
    ) {
        Row(
            Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Symbol(
                when (role) {
                    "owner" -> CaSymbols.workspacePremium
                    "admin" -> CaSymbols.verified
                    "editor" -> CaSymbols.edit
                    else -> CaSymbols.visibility
                },
                contentDescription = null, size = 14.dp,
                tint = if (managing) c.onPrimaryContainer else c.onSurfaceVariant,
                filled = managing,
            )
            Text(
                collabRoleLabel(role),
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = if (managing) c.onPrimaryContainer else c.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

/** Loading / error-with-retry / empty for one section, in that order. True when it drew. */
@Composable
private fun CollabSectionState(
    loading: Boolean,
    failed: Boolean,
    empty: Boolean,
    errorText: String,
    emptyText: String,
    onRetry: () -> Unit,
): Boolean {
    val c = MaterialTheme.colorScheme
    return when {
        loading -> {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(
                    stringResource(Res.string.collab_loading),
                    style = MaterialTheme.typography.bodyMedium,
                    color = c.onSurfaceVariant,
                )
            }
            true
        }
        failed -> {
            PremiumBanner(errorText, isError = true)
            OutlinedButton(onClick = onRetry, modifier = Modifier.heightIn(min = 48.dp)) {
                Symbol(CaSymbols.sync, contentDescription = null, size = 18.dp)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(Res.string.collab_retry))
            }
            true
        }
        empty -> {
            PremiumEmpty(emptyText)
            true
        }
        else -> false
    }
}

// ---- invites ----

@Composable
private fun CollabInvitesSection(
    invites: List<UiCollabInvite>,
    failed: Boolean,
    loading: Boolean,
    busyId: String?,
    onRetry: () -> Unit,
    onRespond: (UiCollabInvite, Boolean) -> Unit,
) {
    val c = MaterialTheme.colorScheme
    PremiumSection(
        glyph = CaSymbols.inbox,
        title = stringResource(Res.string.collab_invites_title),
        subtitle = stringResource(Res.string.collab_invites_subtitle),
    ) {
        if (CollabSectionState(
                loading = loading && invites.isEmpty(),
                failed = failed,
                empty = invites.isEmpty(),
                errorText = stringResource(Res.string.collab_invites_error),
                emptyText = stringResource(Res.string.collab_invites_empty),
                onRetry = onRetry,
            )
        ) return@PremiumSection
        invites.forEach { invite ->
            val busy = busyId == invite.id
            Surface(shape = RoundedCornerShape(22.dp), color = c.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        CollabTeamMark(name = invite.teamName, size = 48)
                        Column(Modifier.weight(1f)) {
                            Text(
                                invite.teamName.ifBlank { stringResource(Res.string.collab_teams_title) },
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = c.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                stringResource(Res.string.collab_invite_join_as, collabRoleLabel(invite.role)),
                                style = MaterialTheme.typography.bodyMedium,
                                color = c.onSurfaceVariant,
                            )
                        }
                        CollabRolePill(invite.role)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            enabled = busyId == null,
                            onClick = { onRespond(invite, true) },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                            shape = RoundedCornerShape(16.dp),
                        ) {
                            Symbol(CaSymbols.check, contentDescription = null, size = 18.dp)
                            Spacer(Modifier.width(6.dp))
                            Text(
                                stringResource(
                                    if (busy) Res.string.collab_invite_accepting else Res.string.collab_invite_accept,
                                ),
                            )
                        }
                        OutlinedButton(
                            enabled = busyId == null,
                            onClick = { onRespond(invite, false) },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                            shape = RoundedCornerShape(16.dp),
                        ) {
                            Text(
                                stringResource(
                                    if (busy) Res.string.collab_invite_declining else Res.string.collab_invite_decline,
                                ),
                            )
                        }
                    }
                }
            }
        }
    }
}

// ---- my teams ----

@Composable
private fun CollabTeamsSection(
    teams: List<UiCollabTeam>,
    failed: Boolean,
    loading: Boolean,
    selectedTeamId: String?,
    onRetry: () -> Unit,
    onSelect: (UiCollabTeam) -> Unit,
) {
    val c = MaterialTheme.colorScheme
    PremiumSection(
        glyph = CaSymbols.hub,
        title = stringResource(Res.string.collab_teams_title),
        subtitle = stringResource(Res.string.collab_teams_subtitle),
    ) {
        if (CollabSectionState(
                loading = loading && teams.isEmpty(),
                failed = failed,
                empty = teams.isEmpty(),
                errorText = stringResource(Res.string.collab_load_error),
                emptyText = stringResource(Res.string.collab_teams_empty),
                onRetry = onRetry,
            )
        ) return@PremiumSection
        teams.forEach { team ->
            val selected = team.id == selectedTeamId
            Surface(
                onClick = { onSelect(team) },
                shape = RoundedCornerShape(22.dp),
                color = if (selected) c.primaryContainer else c.surfaceContainer,
                modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp)
                    .then(
                        if (selected) Modifier.border(2.dp, c.primary, RoundedCornerShape(22.dp))
                        else Modifier,
                    ),
            ) {
                Row(
                    Modifier.padding(start = 14.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    CollabAvatarStack(team = team)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                team.name,
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = if (selected) c.onPrimaryContainer else c.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            if (selected) {
                                Surface(shape = CircleShape, color = c.primary) {
                                    Row(
                                        Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                                    ) {
                                        Symbol(CaSymbols.check, contentDescription = null, size = 12.dp, tint = c.onPrimary)
                                        Text(
                                            stringResource(Res.string.collab_team_selected),
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                            color = c.onPrimary,
                                        )
                                    }
                                }
                            }
                        }
                        Text(
                            stringResource(Res.string.collab_team_slug, team.slug) + " · " +
                                pluralStringResource(Res.plurals.collab_member_count, team.memberCount, team.memberCount),
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (selected) c.onPrimaryContainer.copy(alpha = 0.85f) else c.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    CollabRolePill(team.myRole)
                    Symbol(
                        CaSymbols.chevronRight,
                        contentDescription = stringResource(Res.string.collab_team_view, team.name),
                        size = 22.dp,
                        tint = if (selected) c.onPrimaryContainer else c.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** A team's initial in a tinted rounded square, coloured from its slug like profile banners. */
@Composable
private fun CollabTeamMark(name: String, size: Int) {
    val c = MaterialTheme.colorScheme
    val pairs = listOf(
        c.primaryContainer to c.onPrimaryContainer,
        c.tertiaryContainer to c.onTertiaryContainer,
        c.secondaryContainer to c.onSecondaryContainer,
    )
    val (container, content) = pairs[name.hashCode().mod(pairs.size)]
    Box(
        Modifier.size(size.dp).clip(RoundedCornerShape((size / 3).dp)).background(container),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            initialsOf(name),
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = content,
        )
    }
}

/**
 * Avatar-stack-ish mark for a team row: the team's initials overlapped by two member circles.
 * Member pictures for every team would cost a call per row, so the stack stays symbolic and the
 * exact count rides in the row's supporting text.
 */
@Composable
private fun CollabAvatarStack(team: UiCollabTeam) {
    val c = MaterialTheme.colorScheme
    Box(Modifier.width(76.dp).height(48.dp)) {
        CollabTeamMark(name = team.name, size = 48)
        Box(
            Modifier.align(Alignment.CenterStart).offset(x = 34.dp).size(34.dp)
                .clip(CircleShape).background(c.tertiaryContainer)
                .border(2.dp, c.surfaceContainerLow, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Symbol(CaSymbols.person, contentDescription = null, size = 18.dp, tint = c.onTertiaryContainer, filled = true)
        }
        if (team.memberCount > 2) {
            Box(
                Modifier.align(Alignment.CenterStart).offset(x = 56.dp).size(26.dp)
                    .clip(CircleShape).background(c.secondaryContainer)
                    .border(2.dp, c.surfaceContainerLow, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "+${team.memberCount - 2}",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = c.onSecondaryContainer,
                    maxLines = 1,
                )
            }
        }
    }
}

// ---- create team ----

private val CollabSlugRegex = Regex("^[a-z0-9][a-z0-9-]{1,63}$")
private val CollabHandleRegex = Regex("^[A-Za-z0-9_.-]{2,32}$")

internal fun isValidCollabSlug(value: String): Boolean = CollabSlugRegex.matches(value.trim())

/** "Flash Builders!" reads as "flash-builders" — the slug follows the name until edited. */
internal fun collabSlugFromName(name: String): String =
    name.lowercase()
        .map { if (it in 'a'..'z' || it in '0'..'9') it else '-' }
        .joinToString("")
        .replace(Regex("-+"), "-")
        .trim('-')
        .take(64)
        .trim('-')

@Composable
private fun CollabCreateTeamSection(
    backend: IdeBackend,
    onCreated: (String) -> Unit,
    onBanner: (Pair<String, Boolean>) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var name by rememberSaveable { mutableStateOf("") }
    var slug by rememberSaveable { mutableStateOf("") }
    var slugEdited by rememberSaveable { mutableStateOf(false) }
    var attempted by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val createdMessage = stringResource(Res.string.collab_created)
    val failedMessage = stringResource(Res.string.collab_action_failed)

    val nameError = if (name.trim().length < 2) stringResource(Res.string.collab_create_name_error) else null
    val slugError = if (!isValidCollabSlug(slug)) stringResource(Res.string.collab_slug_error) else null

    PremiumSection(
        glyph = CaSymbols.add,
        title = stringResource(Res.string.collab_create_title),
        subtitle = stringResource(Res.string.collab_create_subtitle),
    ) {
        OutlinedTextField(
            value = name,
            onValueChange = {
                name = it
                if (!slugEdited) slug = collabSlugFromName(it)
            },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(Res.string.collab_create_name)) },
            placeholder = { Text(stringResource(Res.string.collab_create_name_hint)) },
            supportingText = nameError?.takeIf { attempted }?.let { error -> { Text(error) } },
            isError = attempted && nameError != null,
            singleLine = true,
            enabled = !busy,
        )
        OutlinedTextField(
            value = slug,
            onValueChange = {
                slugEdited = true
                slug = it.trim().lowercase()
            },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(Res.string.collab_create_slug)) },
            placeholder = { Text(stringResource(Res.string.collab_create_slug_hint)) },
            prefix = { Text("@") },
            supportingText = {
                Text(
                    if ((attempted || slug.isNotEmpty()) && slugError != null) slugError
                    else stringResource(Res.string.collab_create_slug_help),
                )
            },
            isError = (attempted || slug.isNotEmpty()) && slugError != null,
            singleLine = true,
            enabled = !busy,
        )
        Button(
            enabled = !busy,
            onClick = {
                attempted = true
                if (nameError != null || slugError != null) return@Button
                busy = true
                val teamName = name.trim()
                val teamSlug = slug.trim()
                scope.launch {
                    val failure = runCatching { backend.store.createCollabTeam(teamName, teamSlug) }
                        .getOrElse { it.message ?: failedMessage }
                    busy = false
                    if (failure == null) {
                        name = ""
                        slug = ""
                        slugEdited = false
                        attempted = false
                        onBanner(createdMessage to false)
                        onCreated(teamSlug)
                    } else {
                        onBanner(failure to true)
                    }
                }
            },
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            shape = RoundedCornerShape(18.dp),
        ) {
            Symbol(CaSymbols.add, contentDescription = null, size = 19.dp)
            Spacer(Modifier.width(6.dp))
            Text(stringResource(if (busy) Res.string.collab_creating else Res.string.collab_create_button))
        }
    }
}

// ---- selected team detail ----

@Composable
private fun CollabTeamDetail(
    backend: IdeBackend,
    team: UiCollabTeam,
    myHandle: String?,
    onOpenProject: (UiCollabProject) -> Unit,
    onTeamChanged: () -> Unit,
    onLeft: (String) -> Unit,
) {
    val c = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var detailEpoch by remember { mutableStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var members by remember { mutableStateOf<List<UiCollabMember>>(emptyList()) }
    var membersFailed by remember { mutableStateOf(false) }
    var projects by remember { mutableStateOf<List<UiCollabProject>>(emptyList()) }
    var projectsFailed by remember { mutableStateOf(false) }
    var activity by remember { mutableStateOf<List<UiCollabActivity>>(emptyList()) }
    var activityFailed by remember { mutableStateOf(false) }
    var banner by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    var memberBusyId by remember { mutableStateOf<String?>(null) }
    var removeTarget by remember { mutableStateOf<UiCollabMember?>(null) }
    var confirmLeave by remember { mutableStateOf(false) }
    var leaving by remember { mutableStateOf(false) }

    val failedMessage = stringResource(Res.string.collab_action_failed)
    val removedTemplate = stringResource(Res.string.collab_member_removed, "%1\$s")
    val roleUpdatedTemplate = stringResource(Res.string.collab_member_role_updated, "%1\$s", "%2\$s")
    val roleLabels = mapOf(
        "admin" to collabRoleLabel("admin"),
        "editor" to collabRoleLabel("editor"),
        "viewer" to collabRoleLabel("viewer"),
    )

    LaunchedEffect(backend, team.id, detailEpoch) {
        loading = true
        val membersResult = runCatching { backend.store.collabTeamMembers(team.id) }
        members = membersResult.getOrDefault(emptyList())
        membersFailed = membersResult.isFailure
        val projectsResult = runCatching { backend.store.collabTeamProjects(team.id) }
        projects = projectsResult.getOrDefault(emptyList())
        projectsFailed = projectsResult.isFailure
        val activityResult = runCatching { backend.store.collabActivity(team.id, null) }
        activity = activityResult.getOrDefault(emptyList())
        activityFailed = activityResult.isFailure
        loading = false
    }

    val canManage = team.myRole == "owner" || team.myRole == "admin"
    val canEdit = team.myRole != "viewer"

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        // Detail header: the selected team in the hero's gradient identity.
        Box(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp))
                .background(Brush.linearGradient(listOf(c.tertiaryContainer, c.primaryContainer))),
        ) {
            Symbol(
                CaSymbols.hub, contentDescription = null, size = 128.dp,
                tint = c.onTertiaryContainer.copy(alpha = 0.13f), filled = true,
                modifier = Modifier.align(Alignment.TopEnd).offset(x = 26.dp, y = (-24).dp).rotate(-12f),
            )
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    CollabTeamMark(name = team.name, size = 52)
                    Column(Modifier.weight(1f)) {
                        Text(
                            team.name,
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = c.onTertiaryContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            stringResource(Res.string.collab_team_slug, team.slug) + " · " +
                                pluralStringResource(
                                    Res.plurals.collab_member_count, team.memberCount, team.memberCount,
                                ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = c.onTertiaryContainer.copy(alpha = 0.85f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    CollabRolePill(team.myRole)
                }
                if (team.myRole == "owner") {
                    Text(
                        stringResource(Res.string.collab_owner_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = c.onTertiaryContainer.copy(alpha = 0.85f),
                    )
                } else {
                    OutlinedButton(
                        enabled = !leaving,
                        onClick = { confirmLeave = true },
                        modifier = Modifier.heightIn(min = 48.dp),
                        shape = RoundedCornerShape(16.dp),
                    ) {
                        Symbol(CaSymbols.arrowForward, contentDescription = null, size = 18.dp, tint = c.error)
                        Spacer(Modifier.width(6.dp))
                        Text(
                            stringResource(if (leaving) Res.string.collab_leaving else Res.string.collab_leave_team),
                            color = c.error,
                        )
                    }
                }
            }
        }

        banner?.let { (text, isError) -> PremiumBanner(text, isError) }

        // Members
        PremiumSection(
            glyph = CaSymbols.person,
            title = stringResource(Res.string.collab_members_title),
            subtitle = stringResource(Res.string.collab_members_subtitle),
        ) {
            if (!CollabSectionState(
                    loading = loading && members.isEmpty(),
                    failed = membersFailed,
                    empty = members.isEmpty(),
                    errorText = stringResource(Res.string.collab_members_error),
                    emptyText = stringResource(Res.string.collab_members_empty),
                    onRetry = { detailEpoch++ },
                )
            ) {
                members.forEach { member ->
                    CollabMemberRow(
                        backend = backend,
                        member = member,
                        isSelf = myHandle != null && member.handle?.equals(myHandle, ignoreCase = true) == true,
                        canManage = canManage && member.role != "owner" &&
                            !(myHandle != null && member.handle?.equals(myHandle, ignoreCase = true) == true),
                        busy = memberBusyId == member.userId,
                        onChangeRole = { role ->
                            if (memberBusyId != null) return@CollabMemberRow
                            memberBusyId = member.userId
                            banner = null
                            scope.launch {
                                val failure = runCatching {
                                    backend.store.setCollabMemberRole(team.id, member.userId, role)
                                }.getOrElse { it.message ?: failedMessage }
                                memberBusyId = null
                                if (failure == null) {
                                    banner = roleUpdatedTemplate
                                        .replace("%1\$s", member.label)
                                        .replace("%2\$s", roleLabels[role] ?: role) to false
                                    detailEpoch++
                                    onTeamChanged()
                                } else {
                                    banner = failure to true
                                }
                            }
                        },
                        onRemove = { removeTarget = member },
                    )
                }
            }
        }

        // Invite (managers only; the server re-checks)
        if (canManage) {
            CollabInviteSection(
                backend = backend,
                teamId = team.id,
                onInvited = {
                    banner = it to false
                    detailEpoch++
                },
                onBanner = { banner = it },
            )
        }

        // Shared projects + share form
        PremiumSection(
            glyph = CaSymbols.folderOpen,
            title = stringResource(Res.string.collab_projects_title),
            subtitle = stringResource(Res.string.collab_projects_subtitle),
        ) {
            if (!CollabSectionState(
                    loading = loading && projects.isEmpty(),
                    failed = projectsFailed,
                    empty = projects.isEmpty(),
                    errorText = stringResource(Res.string.collab_projects_error),
                    emptyText = stringResource(Res.string.collab_projects_empty),
                    onRetry = { detailEpoch++ },
                )
            ) {
                projects.forEach { project ->
                    Surface(
                        onClick = { onOpenProject(project) },
                        shape = RoundedCornerShape(20.dp),
                        color = c.surfaceContainer,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp),
                    ) {
                        Row(
                            Modifier.padding(start = 14.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Box(
                                Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(c.secondaryContainer),
                                contentAlignment = Alignment.Center,
                            ) {
                                Symbol(
                                    CaSymbols.folderOpen, contentDescription = null, size = 22.dp,
                                    tint = c.onSecondaryContainer, filled = true,
                                )
                            }
                            Column(Modifier.weight(1f)) {
                                Text(
                                    project.name,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = c.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                project.slug?.takeIf { it.isNotBlank() }?.let { slug ->
                                    Text(
                                        stringResource(Res.string.collab_team_slug, slug),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = c.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            Symbol(
                                CaSymbols.bolt, contentDescription = null, size = 18.dp,
                                tint = c.primary, filled = true,
                            )
                            Symbol(
                                CaSymbols.chevronRight,
                                contentDescription = stringResource(Res.string.collab_project_open, project.name),
                                size = 22.dp, tint = c.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            if (canEdit) {
                HorizontalDivider(color = c.outlineVariant)
                CollabShareProjectForm(
                    backend = backend,
                    teamId = team.id,
                    onShared = {
                        banner = it to false
                        detailEpoch++
                    },
                    onBanner = { banner = it },
                )
            }
        }

        // Activity
        PremiumSection(
            glyph = CaSymbols.schedule,
            title = stringResource(Res.string.collab_activity_title),
            subtitle = stringResource(Res.string.collab_activity_subtitle),
        ) {
            if (!CollabSectionState(
                    loading = loading && activity.isEmpty(),
                    failed = activityFailed,
                    empty = activity.isEmpty(),
                    errorText = stringResource(Res.string.collab_activity_error),
                    emptyText = stringResource(Res.string.collab_activity_empty),
                    onRetry = { detailEpoch++ },
                )
            ) {
                activity.forEach { entry ->
                    CollabActivityRow(backend = backend, entry = entry)
                }
            }
        }
    }

    removeTarget?.let { member ->
        PremiumConfirmDialog(
            title = stringResource(Res.string.collab_member_remove_title, member.label),
            body = stringResource(Res.string.collab_member_remove_body, member.label),
            confirmLabel = stringResource(Res.string.collab_member_remove_confirm),
            busy = memberBusyId == member.userId,
            onDismiss = { removeTarget = null },
            onConfirm = {
                if (memberBusyId != null) return@PremiumConfirmDialog
                memberBusyId = member.userId
                banner = null
                scope.launch {
                    val failure = runCatching { backend.store.removeCollabMember(team.id, member.userId) }
                        .getOrElse { it.message ?: failedMessage }
                    memberBusyId = null
                    removeTarget = null
                    if (failure == null) {
                        banner = removedTemplate.replace("%1\$s", member.label) to false
                        detailEpoch++
                        onTeamChanged()
                    } else {
                        banner = failure to true
                    }
                }
            },
        )
    }

    if (confirmLeave) {
        PremiumConfirmDialog(
            title = stringResource(Res.string.collab_leave_title, team.name),
            body = stringResource(Res.string.collab_leave_body),
            confirmLabel = stringResource(Res.string.collab_leave_confirm),
            busy = leaving,
            onDismiss = { confirmLeave = false },
            onConfirm = {
                if (leaving) return@PremiumConfirmDialog
                leaving = true
                banner = null
                scope.launch {
                    val failure = runCatching { backend.store.leaveCollabTeam(team.id) }
                        .getOrElse { it.message ?: failedMessage }
                    leaving = false
                    confirmLeave = false
                    if (failure == null) {
                        onLeft(team.name)
                    } else {
                        banner = failure to true
                    }
                }
            },
        )
    }
}

@Composable
private fun CollabMemberRow(
    backend: IdeBackend,
    member: UiCollabMember,
    isSelf: Boolean,
    canManage: Boolean,
    busy: Boolean,
    onChangeRole: (String) -> Unit,
    onRemove: () -> Unit,
) {
    val c = MaterialTheme.colorScheme
    var menuOpen by remember { mutableStateOf(false) }
    Surface(shape = RoundedCornerShape(20.dp), color = c.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Row(
            Modifier.padding(start = 12.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ProfileAvatar(backend = backend, name = member.label, avatarUrl = member.avatarUrl, size = 48.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(
                        member.displayName?.takeIf { it.isNotBlank() } ?: member.label,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = c.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (member.verified) {
                        Symbol(
                            CaSymbols.verified,
                            contentDescription = stringResource(Res.string.collab_verified),
                            size = 18.dp, tint = c.primary, filled = true,
                        )
                    }
                    if (isSelf) {
                        Surface(shape = CircleShape, color = c.secondaryContainer) {
                            Text(
                                stringResource(Res.string.collab_you),
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = c.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
                member.handle?.takeIf { it.isNotBlank() }?.let { handle ->
                    Text(
                        stringResource(Res.string.collab_team_slug, handle),
                        style = MaterialTheme.typography.bodySmall,
                        color = c.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (busy) {
                    Text(
                        stringResource(Res.string.collab_member_busy),
                        style = MaterialTheme.typography.bodySmall,
                        color = c.primary,
                    )
                }
            }
            CollabRolePill(member.role)
            if (canManage) {
                Box {
                    Box(
                        Modifier.size(48.dp).clip(CircleShape)
                            .clickable(enabled = !busy) { menuOpen = true },
                        contentAlignment = Alignment.Center,
                    ) {
                        Symbol(
                            CaSymbols.moreVert,
                            contentDescription = stringResource(Res.string.collab_member_actions, member.label),
                            size = 22.dp, tint = c.onSurfaceVariant,
                        )
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    stringResource(Res.string.collab_member_change_role),
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                )
                            },
                            enabled = false,
                            onClick = {},
                        )
                        listOf("admin", "editor", "viewer").forEach { role ->
                            DropdownMenuItem(
                                text = { Text(collabRoleLabel(role)) },
                                leadingIcon = {
                                    Symbol(
                                        if (member.role == role) CaSymbols.check else CaSymbols.person,
                                        contentDescription = null, size = 18.dp,
                                        tint = if (member.role == role) c.primary else c.onSurfaceVariant,
                                    )
                                },
                                enabled = !busy && member.role != role,
                                onClick = {
                                    menuOpen = false
                                    onChangeRole(role)
                                },
                            )
                        }
                        HorizontalDivider()
                        DropdownMenuItem(
                            text = {
                                Text(
                                    stringResource(Res.string.collab_member_remove),
                                    color = c.error,
                                )
                            },
                            leadingIcon = {
                                Symbol(CaSymbols.delete, contentDescription = null, size = 18.dp, tint = c.error)
                            },
                            enabled = !busy,
                            onClick = {
                                menuOpen = false
                                onRemove()
                            },
                        )
                    }
                }
            }
        }
    }
}

// ---- invite by handle ----

@Composable
private fun CollabInviteSection(
    backend: IdeBackend,
    teamId: String,
    onInvited: (String) -> Unit,
    onBanner: (Pair<String, Boolean>) -> Unit,
) {
    val c = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var handle by rememberSaveable(teamId) { mutableStateOf("") }
    var role by rememberSaveable(teamId) { mutableStateOf("editor") }
    var attempted by rememberSaveable(teamId) { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val sentTemplate = stringResource(Res.string.collab_invite_sent, "%1\$s")
    val failedMessage = stringResource(Res.string.collab_action_failed)

    val cleanHandle = handle.trim().removePrefix("@")
    val handleError = if (!CollabHandleRegex.matches(cleanHandle)) {
        stringResource(Res.string.collab_invite_handle_error)
    } else {
        null
    }

    PremiumSection(
        glyph = CaSymbols.add,
        title = stringResource(Res.string.collab_invite_title),
        subtitle = stringResource(Res.string.collab_invite_subtitle),
    ) {
        OutlinedTextField(
            value = handle,
            onValueChange = { handle = it.trim() },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(Res.string.collab_invite_handle)) },
            placeholder = { Text(stringResource(Res.string.collab_invite_handle_hint)) },
            supportingText = {
                Text(
                    if ((attempted || handle.isNotEmpty()) && handleError != null) handleError
                    else stringResource(Res.string.collab_invite_handle_help),
                )
            },
            isError = (attempted || handle.isNotEmpty()) && handleError != null,
            singleLine = true,
            enabled = !busy,
        )
        Text(
            stringResource(Res.string.collab_invite_role),
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            color = c.onSurface,
        )
        PremiumChoiceChips(
            options = listOf(
                "editor" to stringResource(Res.string.collab_role_editor),
                "viewer" to stringResource(Res.string.collab_role_viewer),
                "admin" to stringResource(Res.string.collab_role_admin),
            ),
            selected = role,
            enabled = !busy,
            onSelect = { role = it },
        )
        Button(
            enabled = !busy,
            onClick = {
                attempted = true
                if (handleError != null) return@Button
                busy = true
                val inviteHandle = cleanHandle
                val inviteRole = role
                scope.launch {
                    val failure = runCatching {
                        backend.store.inviteCollabMember(teamId, inviteHandle, inviteRole)
                    }.getOrElse { it.message ?: failedMessage }
                    busy = false
                    if (failure == null) {
                        handle = ""
                        attempted = false
                        onInvited(sentTemplate.replace("%1\$s", inviteHandle))
                    } else {
                        onBanner(failure to true)
                    }
                }
            },
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            shape = RoundedCornerShape(18.dp),
        ) {
            Symbol(CaSymbols.add, contentDescription = null, size = 19.dp)
            Spacer(Modifier.width(6.dp))
            Text(stringResource(if (busy) Res.string.collab_inviting else Res.string.collab_invite_button))
        }
    }
}

// ---- share project form ----

@Composable
private fun CollabShareProjectForm(
    backend: IdeBackend,
    teamId: String,
    onShared: (String) -> Unit,
    onBanner: (Pair<String, Boolean>) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var name by rememberSaveable(teamId) { mutableStateOf("") }
    var slug by rememberSaveable(teamId) { mutableStateOf("") }
    var attempted by rememberSaveable(teamId) { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val sharedTemplate = stringResource(Res.string.collab_shared, "%1\$s")
    val failedMessage = stringResource(Res.string.collab_action_failed)

    val nameError = if (name.trim().length < 2) stringResource(Res.string.collab_share_name_error) else null
    val slugError = if (slug.isNotBlank() && !isValidCollabSlug(slug)) {
        stringResource(Res.string.collab_slug_error)
    } else {
        null
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(Res.string.collab_share_name)) },
            placeholder = { Text(stringResource(Res.string.collab_share_name_hint)) },
            supportingText = nameError?.takeIf { attempted }?.let { error -> { Text(error) } },
            isError = attempted && nameError != null,
            singleLine = true,
            enabled = !busy,
        )
        OutlinedTextField(
            value = slug,
            onValueChange = { slug = it.trim().lowercase() },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(Res.string.collab_share_slug)) },
            placeholder = { Text(stringResource(Res.string.collab_share_slug_hint)) },
            supportingText = {
                Text(
                    if ((attempted || slug.isNotEmpty()) && slugError != null) slugError
                    else stringResource(Res.string.collab_share_slug_help),
                )
            },
            isError = (attempted || slug.isNotEmpty()) && slugError != null,
            singleLine = true,
            enabled = !busy,
        )
        Button(
            enabled = !busy,
            onClick = {
                attempted = true
                if (nameError != null || slugError != null) return@Button
                busy = true
                val projectName = name.trim()
                val projectSlug = slug.trim().takeIf { it.isNotEmpty() }
                scope.launch {
                    val failure = runCatching {
                        backend.store.shareCollabProject(teamId, projectName, projectSlug)
                    }.getOrElse { it.message ?: failedMessage }
                    busy = false
                    if (failure == null) {
                        name = ""
                        slug = ""
                        attempted = false
                        onShared(sharedTemplate.replace("%1\$s", projectName))
                    } else {
                        onBanner(failure to true)
                    }
                }
            },
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            shape = RoundedCornerShape(18.dp),
        ) {
            Symbol(CaSymbols.share, contentDescription = null, size = 19.dp)
            Spacer(Modifier.width(6.dp))
            Text(stringResource(if (busy) Res.string.collab_sharing else Res.string.collab_share_button))
        }
    }
}

// ---- activity ----

@Composable
private fun CollabActivityRow(backend: IdeBackend, entry: UiCollabActivity) {
    val c = MaterialTheme.colorScheme
    val actor = entry.actorLabel.ifBlank { entry.actorId.take(8) }
    Row(
        Modifier.fillMaxWidth().padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ProfileAvatar(backend = backend, name = actor, avatarUrl = entry.actorAvatarUrl, size = 42.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(
                    actor,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = c.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (entry.actorVerified) {
                    Symbol(
                        CaSymbols.verified,
                        contentDescription = stringResource(Res.string.collab_verified),
                        size = 16.dp, tint = c.primary, filled = true,
                    )
                }
                Text(
                    collabActivityLabel(entry.action),
                    style = MaterialTheme.typography.bodyMedium,
                    color = c.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            entry.filePath?.takeIf { it.isNotBlank() }?.let { path ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Symbol(CaSymbols.codeBlocks, contentDescription = null, size = 14.dp, tint = c.primary)
                    Text(
                        path,
                        style = MaterialTheme.typography.bodySmall,
                        color = c.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            entry.detail?.takeIf { it.isNotBlank() }?.let { detail ->
                Text(
                    detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = c.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            collabRelativeTime(entry.createdAt)?.let { whenText ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Symbol(CaSymbols.schedule, contentDescription = null, size = 13.dp, tint = c.onSurfaceVariant)
                    Text(
                        whenText,
                        style = MaterialTheme.typography.labelMedium,
                        color = c.onSurfaceVariant,
                    )
                }
            }
        }
        Symbol(
            collabActivityGlyph(entry.action),
            contentDescription = null, size = 20.dp,
            tint = c.onSurfaceVariant.copy(alpha = 0.7f),
        )
    }
}

/** Wire action values as a localized verb phrase; unknown values read human, never raw. */
@Composable
internal fun collabActivityLabel(action: String): String = stringResource(
    when (action) {
        "team_created" -> Res.string.collab_activity_team_created
        "member_invited" -> Res.string.collab_activity_member_invited
        "member_joined" -> Res.string.collab_activity_member_joined
        "member_left" -> Res.string.collab_activity_member_left
        "member_removed" -> Res.string.collab_activity_member_removed
        "member_role_changed" -> Res.string.collab_activity_member_role_changed
        "project_shared" -> Res.string.collab_activity_project_shared
        "file_created" -> Res.string.collab_activity_file_created
        "file_renamed" -> Res.string.collab_activity_file_renamed
        "file_deleted" -> Res.string.collab_activity_file_deleted
        "file_saved" -> Res.string.collab_activity_file_saved
        else -> Res.string.collab_activity_unknown
    },
)

private fun collabActivityGlyph(action: String): Char = when (action) {
    "team_created" -> CaSymbols.hub
    "member_invited" -> CaSymbols.inbox
    "member_joined" -> CaSymbols.person
    "member_left" -> CaSymbols.arrowForward
    "member_removed" -> CaSymbols.delete
    "member_role_changed" -> CaSymbols.tune
    "project_shared" -> CaSymbols.folderOpen
    "file_created" -> CaSymbols.add
    "file_renamed" -> CaSymbols.edit
    "file_deleted" -> CaSymbols.delete
    "file_saved" -> CaSymbols.checkCircle
    else -> CaSymbols.schedule
}

/** "5 minutes ago" for an ISO timestamp, falling back to its date, then to nothing. */
@Composable
private fun collabRelativeTime(createdAt: String?): String? {
    val millis = isoMillis(createdAt) ?: return createdAt?.take(10)?.takeIf { it.isNotBlank() }
    val diff = (Clock.System.now().toEpochMilliseconds() - millis).coerceAtLeast(0L)
    val minutes = (diff / 60_000L).toInt()
    val hours = (diff / 3_600_000L).toInt()
    val days = (diff / 86_400_000L).toInt()
    val weeks = (diff / 604_800_000L).toInt()
    return when {
        minutes < 1 -> stringResource(Res.string.project_age_just_now)
        hours < 1 -> pluralStringResource(Res.plurals.project_age_minutes, minutes, minutes)
        days < 1 -> pluralStringResource(Res.plurals.project_age_hours, hours, hours)
        weeks < 1 -> pluralStringResource(Res.plurals.project_age_days, days, days)
        else -> pluralStringResource(Res.plurals.project_age_weeks, weeks, weeks)
    }
}
