package dev.ide.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.ide.ui.backend.IdeBackend
import dev.ide.ui.backend.UiGitHubConnection
import dev.ide.ui.backend.UiGitHubReleaseSnapshot
import dev.ide.ui.backend.UiGitHubRepository
import dev.ide.ui.backend.UiProjectOwnershipClaim
import dev.ide.ui.backend.UiPublisherAnalytics
import dev.ide.ui.backend.UiPublisherAnnouncement
import dev.ide.ui.backend.UiPublisherApiKey
import dev.ide.ui.backend.UiPublisherExclusivePost
import dev.ide.ui.backend.UiPublisherFeaturedItem
import dev.ide.ui.backend.UiPublisherTeam
import dev.ide.ui.backend.UiPublisherTeamAuditEntry
import dev.ide.ui.backend.UiPublisherTeamInvitation
import dev.ide.ui.backend.UiPublisherTeamMember
import dev.ide.ui.backend.UiVerifiedCollection
import dev.ide.ui.backend.UiVerifiedCollectionItem
import dev.ide.ui.components.LinearProgressIndicator
import dev.ide.ui.generated.resources.Res
import dev.ide.ui.generated.resources.*
import dev.ide.ui.icons.CaSymbols
import dev.ide.ui.theme.Symbol
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/**
 * Publisher Studio: the Verified+ toolkit as one scroll of titled sections — analytics,
 * API keys, featured content, announcements, exclusive posts, collections, teams, GitHub
 * sync and ownership claims.
 *
 * Each section loads and fails on its own, so one broken call never blanks the studio.
 * Destructive actions always confirm first, and every write disables its controls while
 * it is in flight. The server re-checks every entitlement; nothing here unlocks itself.
 */
@Composable
fun PublisherStudioScreen(backend: IdeBackend, onBack: () -> Unit) {
    val c = MaterialTheme.colorScheme
    var epoch by remember { mutableStateOf(0) }
    var banner by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    val onBanner: (String, Boolean) -> Unit = { text, isError -> banner = text to isError }

    Surface(Modifier.fillMaxSize(), color = c.background) {
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            DetailTopBar(title = stringResource(Res.string.premium_studio_title), isSaved = false, onBack = onBack)
            LazyColumn(
                Modifier.widthIn(max = 720.dp).fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                item("hero") { StudioHero() }
                if (!backend.store.verifiedPlusAvailable()) {
                    item("unavailable") {
                        PremiumBanner(stringResource(Res.string.premium_studio_unavailable), isError = true)
                    }
                }
                banner?.let { (text, isError) ->
                    item("banner") { PremiumBanner(text, isError) }
                }
                item("analytics") { StudioAnalytics(backend, epoch) }
                item("api-keys") { StudioApiKeys(backend, epoch, onBanner) }
                item("featured") { StudioFeatured(backend, epoch, onBanner) }
                item("announcements") { StudioAnnouncements(backend, epoch, onBanner) }
                item("posts") { StudioExclusivePosts(backend, epoch, onBanner) }
                item("collections") { StudioCollections(backend, epoch, onBanner) }
                item("teams") { StudioTeams(backend, epoch, onBanner) }
                item("github") { StudioGitHub(backend, epoch, onBanner) }
                item("claims") { StudioClaims(backend, epoch, onBanner) }
                item("refresh") {
                    OutlinedButton(
                        onClick = { epoch++; banner = null },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                        shape = RoundedCornerShape(18.dp),
                    ) {
                        Symbol(CaSymbols.sync, contentDescription = null, size = 19.dp)
                        Spacer(Modifier.size(8.dp))
                        Text(stringResource(Res.string.premium_studio_refresh))
                    }
                }
            }
        }
    }
}

@Composable
private fun StudioHero() {
    val c = MaterialTheme.colorScheme
    Box(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(32.dp))
            .background(Brush.linearGradient(listOf(c.tertiaryContainer, c.primaryContainer))),
    ) {
        Symbol(
            CaSymbols.tune, contentDescription = null, size = 150.dp,
            tint = c.onTertiaryContainer.copy(alpha = 0.13f), filled = true,
            modifier = Modifier.align(Alignment.TopEnd).offset(x = 30.dp, y = (-26).dp).rotate(10f),
        )
        Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Symbol(
                    CaSymbols.verified,
                    contentDescription = stringResource(Res.string.premium_badge_description),
                    size = 28.dp, tint = c.onTertiaryContainer, filled = true,
                )
                Text(
                    stringResource(Res.string.premium_studio_title),
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                    color = c.onTertiaryContainer,
                )
            }
            Text(
                stringResource(Res.string.premium_studio_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = c.onTertiaryContainer.copy(alpha = 0.85f),
            )
        }
    }
}

/** Loading / failure row shared by sections; retry reloads just that section. */
@Composable
private fun StudioLoadState(loading: Boolean, failed: Boolean, onRetry: () -> Unit) {
    val c = MaterialTheme.colorScheme
    if (loading) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            Text(
                stringResource(Res.string.premium_studio_loading),
                style = MaterialTheme.typography.bodySmall,
                color = c.onSurfaceVariant,
            )
        }
    } else if (failed) {
        PremiumBanner(stringResource(Res.string.premium_studio_load_error), isError = true)
        OutlinedButton(onClick = onRetry, modifier = Modifier.heightIn(min = 48.dp)) {
            Text(stringResource(Res.string.premium_retry))
        }
    }
}

/** One row in a section list: title, supporting line, trailing actions. */
@Composable
private fun StudioRow(
    title: String,
    supporting: String? = null,
    actions: @Composable () -> Unit = {},
) {
    val c = MaterialTheme.colorScheme
    Surface(shape = RoundedCornerShape(18.dp), color = c.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Row(
            Modifier.padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp)
                .heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleSmall,
                    color = c.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (supporting != null) {
                    Text(
                        supporting,
                        style = MaterialTheme.typography.bodySmall,
                        color = c.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            actions()
        }
    }
}

@Composable
private fun StudioFieldLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
        color = MaterialTheme.colorScheme.onSurface,
    )
}

// ---- analytics ----

@Composable
private fun StudioAnalytics(backend: IdeBackend, epoch: Int) {
    var analytics by remember { mutableStateOf<UiPublisherAnalytics?>(null) }
    var loading by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    var localEpoch by remember { mutableStateOf(0) }
    LaunchedEffect(backend, epoch, localEpoch) {
        loading = true
        failed = false
        val result = runCatching { backend.store.publisherAnalytics() }
        analytics = result.getOrNull()
        failed = result.isFailure
        loading = false
    }
    PremiumSection(
        glyph = CaSymbols.trendingUp,
        title = stringResource(Res.string.premium_studio_analytics),
        subtitle = stringResource(Res.string.premium_studio_analytics_body),
    ) {
        StudioLoadState(loading, failed) { localEpoch++ }
        val data = analytics
        if (!loading && !failed) {
            if (data == null || (data.profileViews == 0L && data.projectViews == 0L && data.downloads == 0L)) {
                PremiumEmpty(stringResource(Res.string.premium_studio_analytics_empty))
            } else {
                ProfileStats(
                    listOf(
                        ProfileStat(CaSymbols.visibility, compactCount(data.profileViews), stringResource(Res.string.premium_studio_profile_views)),
                        ProfileStat(CaSymbols.folderOpen, compactCount(data.projectViews), stringResource(Res.string.premium_studio_project_views)),
                        ProfileStat(CaSymbols.download, compactCount(data.downloads), stringResource(Res.string.premium_studio_downloads)),
                        ProfileStat(CaSymbols.person, compactCount(data.uniqueDownloads ?: 0L), stringResource(Res.string.premium_studio_unique_downloads)),
                    ),
                )
            }
        }
    }
}

// ---- API keys ----

private val ApiScopeOptions = listOf(
    "projects:read", "projects:write", "releases:read",
    "releases:write", "analytics:read", "profile:read",
)

@Composable
private fun StudioApiKeys(backend: IdeBackend, epoch: Int, onBanner: (String, Boolean) -> Unit) {
    val c = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    var keys by remember { mutableStateOf<List<UiPublisherApiKey>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    var localEpoch by remember { mutableStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf("") }
    var scopesText by rememberSaveable { mutableStateOf("projects:read") }
    val scopes = scopesText.split(',').filter { it.isNotBlank() }.toSet()
    var expiry by rememberSaveable { mutableStateOf("") }
    var attempted by rememberSaveable { mutableStateOf(false) }
    var secret by remember { mutableStateOf<String?>(null) }
    var pendingRevoke by remember { mutableStateOf<UiPublisherApiKey?>(null) }
    val createdMessage = stringResource(Res.string.premium_studio_api_created)
    val createFailedMessage = stringResource(Res.string.premium_studio_api_create_failed)
    val revokedMessage = stringResource(Res.string.premium_studio_api_revoked_done)
    val copiedMessage = stringResource(Res.string.premium_studio_copied)

    LaunchedEffect(backend, epoch, localEpoch) {
        loading = true
        failed = false
        val result = runCatching { backend.store.publisherApiKeys() }
        keys = result.getOrDefault(emptyList())
        failed = result.isFailure
        loading = false
    }

    val expiryValid = expiry.isBlank() ||
        Regex("""\d{4}-\d{2}-\d{2}""").matches(expiry.trim())

    PremiumSection(
        glyph = CaSymbols.terminal,
        title = stringResource(Res.string.premium_studio_api_title),
        subtitle = stringResource(Res.string.premium_studio_api_body),
    ) {
        StudioLoadState(loading, failed) { localEpoch++ }
        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(Res.string.premium_studio_api_name)) },
            placeholder = { Text(stringResource(Res.string.premium_studio_api_name_hint)) },
            supportingText = if (attempted && name.isBlank()) {
                { Text(stringResource(Res.string.premium_studio_required)) }
            } else {
                null
            },
            isError = attempted && name.isBlank(),
            singleLine = true,
            enabled = !busy,
        )
        StudioFieldLabel(stringResource(Res.string.premium_studio_api_scopes))
        // Scope names are API identifiers, shown verbatim like a developer console would.
        ApiScopeOptions.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { option ->
                    val selected = option in scopes
                    Surface(
                        onClick = {
                            if (!busy) scopesText = (if (selected) scopes - option else scopes + option).joinToString(",")
                        },
                        shape = CircleShape,
                        color = if (selected) c.primaryContainer else c.surfaceContainer,
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Row(
                            Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (selected) {
                                Symbol(CaSymbols.check, contentDescription = null, size = 15.dp, tint = c.onPrimaryContainer)
                            }
                            Text(
                                option,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (selected) c.onPrimaryContainer else c.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
        if (attempted && scopes.isEmpty()) {
            Text(
                stringResource(Res.string.premium_studio_api_scopes_help),
                style = MaterialTheme.typography.bodySmall,
                color = c.error,
            )
        }
        OutlinedTextField(
            value = expiry,
            onValueChange = { expiry = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(Res.string.premium_studio_api_expiry)) },
            placeholder = { Text(stringResource(Res.string.premium_studio_api_expiry_hint)) },
            supportingText = if (!expiryValid) {
                { Text(stringResource(Res.string.premium_studio_api_expiry_invalid)) }
            } else {
                null
            },
            isError = !expiryValid,
            singleLine = true,
            enabled = !busy,
        )
        Button(
            enabled = !busy,
            onClick = {
                attempted = true
                if (name.isBlank() || scopes.isEmpty() || !expiryValid) return@Button
                busy = true
                secret = null
                scope.launch {
                    val created = runCatching {
                        backend.store.createPublisherApiKey(
                            name.trim(), scopes.toList(), expiry.trim().takeIf { it.isNotEmpty() },
                        )
                    }.getOrNull()
                    busy = false
                    if (created == null) {
                        onBanner(createFailedMessage, true)
                    } else {
                        secret = created.secret
                        name = ""
                        attempted = false
                        onBanner(createdMessage, false)
                        localEpoch++
                    }
                }
            },
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            shape = RoundedCornerShape(18.dp),
        ) { Text(stringResource(Res.string.premium_studio_api_create)) }
        secret?.let { value ->
            Surface(shape = RoundedCornerShape(18.dp), color = c.errorContainer, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        stringResource(Res.string.premium_studio_api_secret),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = c.onErrorContainer,
                    )
                    SelectionContainer {
                        Text(
                            value,
                            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                            color = c.onErrorContainer,
                        )
                    }
                    Text(
                        stringResource(Res.string.premium_studio_api_secret_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = c.onErrorContainer.copy(alpha = 0.85f),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                clipboard.setText(AnnotatedString(value))
                                onBanner(copiedMessage, false)
                            },
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) { Text(stringResource(Res.string.premium_studio_copy)) }
                        OutlinedButton(
                            onClick = { secret = null },
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) { Text(stringResource(Res.string.premium_studio_hide)) }
                    }
                }
            }
        }
        if (!loading && keys.isEmpty()) {
            PremiumEmpty(stringResource(Res.string.premium_studio_api_empty))
        }
        keys.forEach { key ->
            val supporting = listOfNotNull(
                key.scopes.joinToString(),
                key.lastUsedAt?.take(10)?.let { stringResource(Res.string.premium_studio_api_last_used, it) },
                key.expiresAt?.take(10)?.let { stringResource(Res.string.premium_studio_api_expires, it) },
            ).joinToString(" · ")
            StudioRow(title = key.name, supporting = supporting) {
                if (key.revokedAt != null) {
                    Text(
                        stringResource(Res.string.premium_studio_api_revoked),
                        style = MaterialTheme.typography.labelLarge,
                        color = c.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )
                } else {
                    TextButton(enabled = !busy, onClick = { pendingRevoke = key }) {
                        Text(stringResource(Res.string.premium_studio_api_revoke), color = c.error)
                    }
                }
            }
        }
    }

    pendingRevoke?.let { key ->
        PremiumConfirmDialog(
            title = stringResource(Res.string.premium_studio_api_revoke_title),
            body = stringResource(Res.string.premium_studio_api_revoke_body, key.name),
            confirmLabel = stringResource(Res.string.premium_studio_api_revoke),
            busy = busy,
            onDismiss = { pendingRevoke = null },
            onConfirm = {
                busy = true
                scope.launch {
                    val failure = runCatching { backend.store.revokePublisherApiKey(key.id) }
                        .getOrElse { it.message ?: revokedMessage }
                    busy = false
                    pendingRevoke = null
                    onBanner(failure ?: revokedMessage, failure != null)
                    if (failure == null) localEpoch++
                }
            },
        )
    }
}

// ---- featured content ----

@Composable
private fun StudioFeatured(backend: IdeBackend, epoch: Int, onBanner: (String, Boolean) -> Unit) {
    val c = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var items by remember { mutableStateOf<List<UiPublisherFeaturedItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    var localEpoch by remember { mutableStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var itemType by rememberSaveable { mutableStateOf("project") }
    var itemId by rememberSaveable { mutableStateOf("") }
    var position by rememberSaveable { mutableStateOf("1") }
    var attempted by rememberSaveable { mutableStateOf(false) }
    var pendingRemove by remember { mutableStateOf<UiPublisherFeaturedItem?>(null) }
    val addedMessage = stringResource(Res.string.premium_studio_featured_added)
    val removedMessage = stringResource(Res.string.premium_studio_removed)

    LaunchedEffect(backend, epoch, localEpoch) {
        loading = true
        failed = false
        val result = runCatching { backend.store.publisherFeaturedItems() }
        items = result.getOrDefault(emptyList())
        failed = result.isFailure
        loading = false
    }
    val positionValue = position.toIntOrNull()
    val positionValid = positionValue != null && positionValue in 1..5

    PremiumSection(
        glyph = CaSymbols.star,
        title = stringResource(Res.string.premium_studio_featured_title),
        subtitle = stringResource(Res.string.premium_studio_featured_body),
    ) {
        StudioLoadState(loading, failed) { localEpoch++ }
        PremiumChoiceChips(
            options = listOf(
                "project" to stringResource(Res.string.premium_studio_featured_project),
                "post" to stringResource(Res.string.premium_studio_featured_post),
            ),
            selected = itemType,
            enabled = !busy,
            onSelect = { itemType = it },
        )
        OutlinedTextField(
            value = itemId,
            onValueChange = { itemId = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(Res.string.premium_studio_featured_id)) },
            supportingText = if (attempted && itemId.isBlank()) {
                { Text(stringResource(Res.string.premium_studio_required)) }
            } else {
                null
            },
            isError = attempted && itemId.isBlank(),
            singleLine = true,
            enabled = !busy,
        )
        OutlinedTextField(
            value = position,
            onValueChange = { position = it.filter(Char::isDigit).take(1) },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(Res.string.premium_studio_featured_position)) },
            supportingText = if (attempted && !positionValid) {
                { Text(stringResource(Res.string.premium_studio_featured_position_invalid)) }
            } else {
                null
            },
            isError = attempted && !positionValid,
            singleLine = true,
            enabled = !busy,
        )
        Button(
            enabled = !busy,
            onClick = {
                attempted = true
                if (itemId.isBlank() || !positionValid) return@Button
                busy = true
                scope.launch {
                    val failure = runCatching {
                        backend.store.addPublisherFeaturedItem(itemType, itemId.trim(), positionValue)
                    }.getOrElse { it.message ?: addedMessage }
                    busy = false
                    onBanner(failure ?: addedMessage, failure != null)
                    if (failure == null) {
                        itemId = ""
                        attempted = false
                        localEpoch++
                    }
                }
            },
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            shape = RoundedCornerShape(18.dp),
        ) { Text(stringResource(Res.string.premium_studio_featured_add)) }
        if (!loading && items.isEmpty()) {
            PremiumEmpty(stringResource(Res.string.premium_studio_featured_empty))
        }
        items.sortedBy { it.position }.forEach { item ->
            val typeLabel = stringResource(
                if (item.itemType == "post") Res.string.premium_studio_featured_post
                else Res.string.premium_studio_featured_project,
            )
            StudioRow(
                title = item.itemId,
                supporting = stringResource(Res.string.premium_studio_featured_item, typeLabel, item.position),
            ) {
                TextButton(enabled = !busy, onClick = { pendingRemove = item }) {
                    Text(stringResource(Res.string.premium_studio_remove), color = c.error)
                }
            }
        }
    }

    pendingRemove?.let { item ->
        PremiumConfirmDialog(
            title = stringResource(Res.string.premium_studio_featured_remove_title),
            body = stringResource(Res.string.premium_studio_featured_remove_body, item.itemId),
            confirmLabel = stringResource(Res.string.premium_studio_remove),
            busy = busy,
            onDismiss = { pendingRemove = null },
            onConfirm = {
                busy = true
                scope.launch {
                    val failure = runCatching { backend.store.removePublisherFeaturedItem(item.id) }
                        .getOrElse { it.message ?: removedMessage }
                    busy = false
                    pendingRemove = null
                    onBanner(failure ?: removedMessage, failure != null)
                    if (failure == null) localEpoch++
                }
            },
        )
    }
}

// ---- announcements ----

@Composable
private fun StudioAnnouncements(backend: IdeBackend, epoch: Int, onBanner: (String, Boolean) -> Unit) {
    val c = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var items by remember { mutableStateOf<List<UiPublisherAnnouncement>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    var localEpoch by remember { mutableStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    var title by rememberSaveable { mutableStateOf("") }
    var body by rememberSaveable { mutableStateOf("") }
    var link by rememberSaveable { mutableStateOf("") }
    var schedule by rememberSaveable { mutableStateOf("") }
    var attempted by rememberSaveable { mutableStateOf(false) }
    val savedMessage = stringResource(Res.string.premium_studio_ann_saved)
    val updatedMessage = stringResource(Res.string.premium_studio_ann_updated)

    LaunchedEffect(backend, epoch, localEpoch) {
        loading = true
        failed = false
        val result = runCatching { backend.store.publisherAnnouncements() }
        items = result.getOrDefault(emptyList())
        failed = result.isFailure
        loading = false
    }
    val linkValid = link.isBlank() || isValidWebUrl(link)

    PremiumSection(
        glyph = CaSymbols.forum,
        title = stringResource(Res.string.premium_studio_ann_title),
        subtitle = stringResource(Res.string.premium_studio_ann_body),
    ) {
        StudioLoadState(loading, failed) { localEpoch++ }
        if (editingId != null) {
            PremiumBanner(stringResource(Res.string.premium_studio_ann_editing, title), isError = false)
        }
        OutlinedTextField(
            value = title,
            onValueChange = { title = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(Res.string.premium_studio_ann_title_field)) },
            supportingText = if (attempted && title.isBlank()) {
                { Text(stringResource(Res.string.premium_studio_required)) }
            } else {
                null
            },
            isError = attempted && title.isBlank(),
            singleLine = true,
            enabled = !busy,
        )
        OutlinedTextField(
            value = body,
            onValueChange = { body = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(Res.string.premium_studio_ann_text)) },
            supportingText = if (attempted && body.isBlank()) {
                { Text(stringResource(Res.string.premium_studio_required)) }
            } else {
                null
            },
            isError = attempted && body.isBlank(),
            minLines = 2,
            maxLines = 5,
            enabled = !busy,
        )
        OutlinedTextField(
            value = link,
            onValueChange = { link = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(Res.string.premium_studio_ann_link)) },
            supportingText = if (!linkValid) {
                { Text(stringResource(Res.string.premium_studio_invalid_url)) }
            } else {
                null
            },
            isError = !linkValid,
            singleLine = true,
            enabled = !busy,
        )
        OutlinedTextField(
            value = schedule,
            onValueChange = { schedule = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(Res.string.premium_studio_ann_schedule)) },
            singleLine = true,
            enabled = !busy,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                enabled = !busy,
                onClick = {
                    attempted = true
                    if (title.isBlank() || body.isBlank() || !linkValid) return@Button
                    busy = true
                    val wasEditing = editingId != null
                    scope.launch {
                        val failure = runCatching {
                            backend.store.savePublisherAnnouncement(
                                editingId, title.trim(), body.trim(),
                                link.trim().takeIf { it.isNotEmpty() },
                                schedule.trim().takeIf { it.isNotEmpty() },
                            )
                        }.getOrElse { it.message ?: savedMessage }
                        busy = false
                        onBanner(failure ?: if (wasEditing) updatedMessage else savedMessage, failure != null)
                        if (failure == null) {
                            editingId = null
                            title = ""
                            body = ""
                            link = ""
                            schedule = ""
                            attempted = false
                            localEpoch++
                        }
                    }
                },
                modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                shape = RoundedCornerShape(18.dp),
            ) { Text(stringResource(Res.string.premium_studio_ann_save)) }
            if (editingId != null) {
                OutlinedButton(
                    enabled = !busy,
                    onClick = {
                        editingId = null
                        title = ""
                        body = ""
                        link = ""
                        schedule = ""
                        attempted = false
                    },
                    modifier = Modifier.heightIn(min = 52.dp),
                    shape = RoundedCornerShape(18.dp),
                ) { Text(stringResource(Res.string.premium_studio_ann_cancel_edit)) }
            }
        }
        if (!loading && items.isEmpty()) {
            PremiumEmpty(stringResource(Res.string.premium_studio_ann_empty))
        }
        items.forEach { item ->
            val active = item.publishedAt != null && item.disabledAt == null
            StudioRow(
                title = item.title,
                supporting = stringResource(
                    if (active) Res.string.premium_studio_ann_published else Res.string.premium_studio_ann_draft,
                ),
            ) {
                TextButton(
                    enabled = !busy,
                    onClick = {
                        editingId = item.id
                        title = item.title
                        body = item.body
                        link = item.linkUrl.orEmpty()
                        schedule = item.scheduledAt.orEmpty()
                        attempted = false
                    },
                ) { Text(stringResource(Res.string.premium_studio_edit)) }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Switch(
                        checked = active,
                        enabled = !busy,
                        onCheckedChange = { next ->
                            busy = true
                            scope.launch {
                                val failure = runCatching {
                                    backend.store.setPublisherAnnouncementActive(item.id, next)
                                }.getOrElse { it.message ?: updatedMessage }
                                busy = false
                                onBanner(failure ?: updatedMessage, failure != null)
                                if (failure == null) localEpoch++
                            }
                        },
                    )
                    Text(
                        stringResource(Res.string.premium_studio_ann_active),
                        style = MaterialTheme.typography.labelSmall,
                        color = c.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

// ---- exclusive posts ----

@Composable
private fun StudioExclusivePosts(backend: IdeBackend, epoch: Int, onBanner: (String, Boolean) -> Unit) {
    val c = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var items by remember { mutableStateOf<List<UiPublisherExclusivePost>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    var localEpoch by remember { mutableStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    var title by rememberSaveable { mutableStateOf("") }
    var body by rememberSaveable { mutableStateOf("") }
    // Wire value "entitled" is the backend's verified-members audience.
    var audience by rememberSaveable { mutableStateOf("followers") }
    var teamId by rememberSaveable { mutableStateOf("") }
    var requiredFeature by rememberSaveable { mutableStateOf("") }
    var attempted by rememberSaveable { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<UiPublisherExclusivePost?>(null) }
    val savedMessage = stringResource(Res.string.premium_studio_posts_saved)
    val deletedMessage = stringResource(Res.string.premium_studio_deleted)

    LaunchedEffect(backend, epoch, localEpoch) {
        loading = true
        failed = false
        val result = runCatching { backend.store.publisherExclusivePosts() }
        items = result.getOrDefault(emptyList())
        failed = result.isFailure
        loading = false
    }
    val audienceValid = when (audience) {
        "team" -> teamId.isNotBlank()
        "entitled" -> requiredFeature.isNotBlank()
        else -> true
    }

    PremiumSection(
        glyph = CaSymbols.visibility,
        title = stringResource(Res.string.premium_studio_posts_title),
        subtitle = stringResource(Res.string.premium_studio_posts_body),
    ) {
        StudioLoadState(loading, failed) { localEpoch++ }
        OutlinedTextField(
            value = title,
            onValueChange = { title = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(Res.string.premium_studio_posts_title_field)) },
            supportingText = if (attempted && title.isBlank()) {
                { Text(stringResource(Res.string.premium_studio_required)) }
            } else {
                null
            },
            isError = attempted && title.isBlank(),
            singleLine = true,
            enabled = !busy,
        )
        OutlinedTextField(
            value = body,
            onValueChange = { body = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(Res.string.premium_studio_posts_text)) },
            supportingText = if (attempted && body.isBlank()) {
                { Text(stringResource(Res.string.premium_studio_required)) }
            } else {
                null
            },
            isError = attempted && body.isBlank(),
            minLines = 2,
            maxLines = 5,
            enabled = !busy,
        )
        StudioFieldLabel(stringResource(Res.string.premium_studio_posts_audience))
        PremiumChoiceChips(
            options = listOf(
                "followers" to stringResource(Res.string.premium_studio_audience_followers),
                "team" to stringResource(Res.string.premium_studio_audience_team),
                "entitled" to stringResource(Res.string.premium_studio_audience_verified),
            ),
            selected = audience,
            enabled = !busy,
            onSelect = { audience = it },
        )
        if (audience == "team") {
            OutlinedTextField(
                value = teamId,
                onValueChange = { teamId = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(Res.string.premium_studio_posts_team_id)) },
                supportingText = if (attempted && teamId.isBlank()) {
                    { Text(stringResource(Res.string.premium_studio_required)) }
                } else {
                    null
                },
                isError = attempted && teamId.isBlank(),
                singleLine = true,
                enabled = !busy,
            )
        }
        if (audience == "entitled") {
            OutlinedTextField(
                value = requiredFeature,
                onValueChange = { requiredFeature = it.trim().lowercase() },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(Res.string.premium_studio_posts_feature)) },
                supportingText = {
                    Text(
                        if (attempted && requiredFeature.isBlank()) {
                            stringResource(Res.string.premium_studio_required)
                        } else {
                            stringResource(Res.string.premium_studio_posts_feature_help)
                        },
                    )
                },
                isError = attempted && requiredFeature.isBlank(),
                singleLine = true,
                enabled = !busy,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                enabled = !busy,
                onClick = {
                    attempted = true
                    if (title.isBlank() || body.isBlank() || !audienceValid) return@Button
                    busy = true
                    scope.launch {
                        val failure = runCatching {
                            backend.store.savePublisherExclusivePost(
                                editingId, title.trim(), body.trim(), audience,
                                requiredFeature.trim().takeIf { audience == "entitled" && it.isNotEmpty() },
                                teamId.trim().takeIf { audience == "team" && it.isNotEmpty() },
                            )
                        }.getOrElse { it.message ?: savedMessage }
                        busy = false
                        onBanner(failure ?: savedMessage, failure != null)
                        if (failure == null) {
                            editingId = null
                            title = ""
                            body = ""
                            attempted = false
                            localEpoch++
                        }
                    }
                },
                modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                shape = RoundedCornerShape(18.dp),
            ) { Text(stringResource(Res.string.premium_studio_posts_save)) }
            if (editingId != null) {
                OutlinedButton(
                    enabled = !busy,
                    onClick = {
                        editingId = null
                        title = ""
                        body = ""
                        attempted = false
                    },
                    modifier = Modifier.heightIn(min = 52.dp),
                    shape = RoundedCornerShape(18.dp),
                ) { Text(stringResource(Res.string.premium_studio_cancel)) }
            }
        }
        if (!loading && items.isEmpty()) {
            PremiumEmpty(stringResource(Res.string.premium_studio_posts_empty))
        }
        items.forEach { item ->
            val audienceLabel = stringResource(
                when (item.audience) {
                    "team" -> Res.string.premium_studio_audience_team
                    "entitled" -> Res.string.premium_studio_audience_verified
                    else -> Res.string.premium_studio_audience_followers
                },
            )
            StudioRow(title = item.title, supporting = audienceLabel) {
                TextButton(
                    enabled = !busy,
                    onClick = {
                        editingId = item.id
                        title = item.title
                        body = item.body
                        audience = item.audience
                        teamId = item.teamId.orEmpty()
                        requiredFeature = item.requiredFeature.orEmpty()
                        attempted = false
                    },
                ) { Text(stringResource(Res.string.premium_studio_edit)) }
                TextButton(enabled = !busy, onClick = { pendingDelete = item }) {
                    Text(stringResource(Res.string.premium_studio_delete), color = c.error)
                }
            }
        }
    }

    pendingDelete?.let { item ->
        PremiumConfirmDialog(
            title = stringResource(Res.string.premium_studio_posts_delete_title),
            body = stringResource(Res.string.premium_studio_posts_delete_body, item.title),
            confirmLabel = stringResource(Res.string.premium_studio_delete),
            busy = busy,
            onDismiss = { pendingDelete = null },
            onConfirm = {
                busy = true
                scope.launch {
                    val failure = runCatching { backend.store.deletePublisherExclusivePost(item.id) }
                        .getOrElse { it.message ?: deletedMessage }
                    busy = false
                    pendingDelete = null
                    onBanner(failure ?: deletedMessage, failure != null)
                    if (failure == null) localEpoch++
                }
            },
        )
    }
}

// ---- collections ----

@Composable
private fun StudioCollections(backend: IdeBackend, epoch: Int, onBanner: (String, Boolean) -> Unit) {
    val c = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var items by remember { mutableStateOf<List<UiVerifiedCollection>>(emptyList()) }
    var collectionItems by remember { mutableStateOf<List<UiVerifiedCollectionItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    var localEpoch by remember { mutableStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var title by rememberSaveable { mutableStateOf("") }
    var description by rememberSaveable { mutableStateOf("") }
    var visibility by rememberSaveable { mutableStateOf("public") }
    var selectedId by rememberSaveable { mutableStateOf("") }
    var selectedTitle by rememberSaveable { mutableStateOf("") }
    var projectId by rememberSaveable { mutableStateOf("") }
    var position by rememberSaveable { mutableStateOf("0") }
    var attempted by rememberSaveable { mutableStateOf(false) }
    var itemAttempted by rememberSaveable { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<UiVerifiedCollection?>(null) }
    var pendingRemoveItem by remember { mutableStateOf<UiVerifiedCollectionItem?>(null) }
    val createdMessage = stringResource(Res.string.premium_studio_col_created)
    val deletedMessage = stringResource(Res.string.premium_studio_deleted)
    val itemAddedMessage = stringResource(Res.string.premium_studio_col_item_added)
    val removedMessage = stringResource(Res.string.premium_studio_removed)

    LaunchedEffect(backend, epoch, localEpoch) {
        loading = true
        failed = false
        val result = runCatching { backend.store.verifiedCollections() }
        items = result.getOrDefault(emptyList())
        failed = result.isFailure
        if (selectedId.isNotBlank()) {
            collectionItems = runCatching { backend.store.verifiedCollectionItems(selectedId) }
                .getOrDefault(emptyList())
        }
        loading = false
    }
    val positionValue = position.toIntOrNull()
    val positionValid = positionValue != null && positionValue >= 0

    PremiumSection(
        glyph = CaSymbols.layers,
        title = stringResource(Res.string.premium_studio_col_title),
        subtitle = stringResource(Res.string.premium_studio_col_body),
    ) {
        StudioLoadState(loading, failed) { localEpoch++ }
        OutlinedTextField(
            value = title,
            onValueChange = { title = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(Res.string.premium_studio_col_name)) },
            supportingText = if (attempted && title.trim().length < 2) {
                { Text(stringResource(Res.string.premium_studio_required)) }
            } else {
                null
            },
            isError = attempted && title.trim().length < 2,
            singleLine = true,
            enabled = !busy,
        )
        OutlinedTextField(
            value = description,
            onValueChange = { description = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(Res.string.premium_studio_col_desc)) },
            minLines = 2,
            maxLines = 4,
            enabled = !busy,
        )
        StudioFieldLabel(stringResource(Res.string.premium_studio_col_visibility))
        PremiumChoiceChips(
            options = listOf(
                "public" to stringResource(Res.string.premium_studio_visibility_public),
                "unlisted" to stringResource(Res.string.premium_studio_visibility_unlisted),
                "private" to stringResource(Res.string.premium_studio_visibility_private),
            ),
            selected = visibility,
            enabled = !busy,
            onSelect = { visibility = it },
        )
        Button(
            enabled = !busy,
            onClick = {
                attempted = true
                if (title.trim().length < 2) return@Button
                busy = true
                scope.launch {
                    val failure = runCatching {
                        backend.store.createVerifiedCollection(title.trim(), description.trim(), visibility)
                    }.getOrElse { it.message ?: createdMessage }
                    busy = false
                    onBanner(failure ?: createdMessage, failure != null)
                    if (failure == null) {
                        title = ""
                        description = ""
                        attempted = false
                        localEpoch++
                    }
                }
            },
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            shape = RoundedCornerShape(18.dp),
        ) { Text(stringResource(Res.string.premium_studio_col_create)) }
        if (!loading && items.isEmpty()) {
            PremiumEmpty(stringResource(Res.string.premium_studio_col_empty))
        }
        items.forEach { item ->
            val visibilityLabel = stringResource(
                when (item.visibility) {
                    "unlisted" -> Res.string.premium_studio_visibility_unlisted
                    "private" -> Res.string.premium_studio_visibility_private
                    else -> Res.string.premium_studio_visibility_public
                },
            )
            StudioRow(title = item.title, supporting = visibilityLabel) {
                TextButton(
                    enabled = !busy,
                    onClick = {
                        selectedId = item.id
                        selectedTitle = item.title
                        localEpoch++
                    },
                ) { Text(stringResource(Res.string.premium_studio_col_select)) }
                TextButton(enabled = !busy, onClick = { pendingDelete = item }) {
                    Text(stringResource(Res.string.premium_studio_delete), color = c.error)
                }
            }
        }
        if (selectedId.isNotBlank()) {
            StudioFieldLabel(stringResource(Res.string.premium_studio_col_items, selectedTitle))
            OutlinedTextField(
                value = projectId,
                onValueChange = { projectId = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(Res.string.premium_studio_col_project_id)) },
                supportingText = if (itemAttempted && projectId.isBlank()) {
                    { Text(stringResource(Res.string.premium_studio_required)) }
                } else {
                    null
                },
                isError = itemAttempted && projectId.isBlank(),
                singleLine = true,
                enabled = !busy,
            )
            OutlinedTextField(
                value = position,
                onValueChange = { position = it.filter(Char::isDigit).take(3) },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(Res.string.premium_studio_col_position)) },
                supportingText = if (itemAttempted && !positionValid) {
                    { Text(stringResource(Res.string.premium_studio_col_position_invalid)) }
                } else {
                    null
                },
                isError = itemAttempted && !positionValid,
                singleLine = true,
                enabled = !busy,
            )
            Button(
                enabled = !busy,
                onClick = {
                    itemAttempted = true
                    if (projectId.isBlank() || !positionValid) return@Button
                    busy = true
                    scope.launch {
                        val failure = runCatching {
                            backend.store.addVerifiedCollectionItem(selectedId, projectId.trim(), positionValue)
                        }.getOrElse { it.message ?: itemAddedMessage }
                        busy = false
                        onBanner(failure ?: itemAddedMessage, failure != null)
                        if (failure == null) {
                            projectId = ""
                            itemAttempted = false
                            localEpoch++
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                shape = RoundedCornerShape(18.dp),
            ) { Text(stringResource(Res.string.premium_studio_col_add_item)) }
            if (collectionItems.isEmpty()) {
                PremiumEmpty(stringResource(Res.string.premium_studio_col_items_empty))
            }
            collectionItems.sortedBy { it.position }.forEach { item ->
                StudioRow(
                    title = item.projectId,
                    supporting = stringResource(Res.string.premium_studio_col_position) + " " + item.position,
                ) {
                    TextButton(enabled = !busy, onClick = { pendingRemoveItem = item }) {
                        Text(stringResource(Res.string.premium_studio_remove), color = c.error)
                    }
                }
            }
        }
    }

    pendingDelete?.let { item ->
        PremiumConfirmDialog(
            title = stringResource(Res.string.premium_studio_col_delete_title),
            body = stringResource(Res.string.premium_studio_col_delete_body, item.title),
            confirmLabel = stringResource(Res.string.premium_studio_delete),
            busy = busy,
            onDismiss = { pendingDelete = null },
            onConfirm = {
                busy = true
                scope.launch {
                    val failure = runCatching { backend.store.deleteVerifiedCollection(item.id) }
                        .getOrElse { it.message ?: deletedMessage }
                    busy = false
                    pendingDelete = null
                    if (failure == null && selectedId == item.id) {
                        selectedId = ""
                        selectedTitle = ""
                        collectionItems = emptyList()
                    }
                    onBanner(failure ?: deletedMessage, failure != null)
                    if (failure == null) localEpoch++
                }
            },
        )
    }
    pendingRemoveItem?.let { item ->
        PremiumConfirmDialog(
            title = stringResource(Res.string.premium_studio_col_remove_item_title),
            body = stringResource(Res.string.premium_studio_col_remove_item_body, item.projectId),
            confirmLabel = stringResource(Res.string.premium_studio_remove),
            busy = busy,
            onDismiss = { pendingRemoveItem = null },
            onConfirm = {
                busy = true
                scope.launch {
                    val failure = runCatching {
                        backend.store.removeVerifiedCollectionItem(selectedId, item.projectId)
                    }.getOrElse { it.message ?: removedMessage }
                    busy = false
                    pendingRemoveItem = null
                    onBanner(failure ?: removedMessage, failure != null)
                    if (failure == null) localEpoch++
                }
            },
        )
    }
}

// ---- teams ----

@Composable
private fun teamRoleLabel(role: String): String = stringResource(
    when (role) {
        "owner" -> Res.string.premium_studio_team_role_owner
        "admin" -> Res.string.premium_studio_team_role_admin
        else -> Res.string.premium_studio_team_role_developer
    },
)

@Composable
private fun StudioTeams(backend: IdeBackend, epoch: Int, onBanner: (String, Boolean) -> Unit) {
    val c = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var teams by remember { mutableStateOf<List<UiPublisherTeam>>(emptyList()) }
    var invitations by remember { mutableStateOf<List<UiPublisherTeamInvitation>>(emptyList()) }
    var members by remember { mutableStateOf<List<UiPublisherTeamMember>>(emptyList()) }
    var audit by remember { mutableStateOf<List<UiPublisherTeamAuditEntry>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    var localEpoch by remember { mutableStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var teamName by rememberSaveable { mutableStateOf("") }
    var teamSlug by rememberSaveable { mutableStateOf("") }
    var selectedTeamId by rememberSaveable { mutableStateOf("") }
    var inviteUserId by rememberSaveable { mutableStateOf("") }
    var inviteRole by rememberSaveable { mutableStateOf("developer") }
    var projectId by rememberSaveable { mutableStateOf("") }
    var permission by rememberSaveable { mutableStateOf("read") }
    var attempted by rememberSaveable { mutableStateOf(false) }
    var pendingRemove by remember { mutableStateOf<UiPublisherTeamMember?>(null) }
    val createdMessage = stringResource(Res.string.premium_studio_team_created)
    val invitedMessage = stringResource(Res.string.premium_studio_team_invited)
    val linkedMessage = stringResource(Res.string.premium_studio_team_project_linked)
    val roleUpdatedMessage = stringResource(Res.string.premium_studio_team_role_updated)
    val removedMessage = stringResource(Res.string.premium_studio_removed)
    val invitationDoneMessage = stringResource(Res.string.premium_studio_team_invitation_done)

    LaunchedEffect(backend, epoch, localEpoch) {
        loading = true
        failed = false
        val teamsResult = runCatching { backend.store.publisherTeams() }
        teams = teamsResult.getOrDefault(emptyList())
        failed = teamsResult.isFailure
        invitations = runCatching { backend.store.publisherTeamInvitations() }.getOrDefault(emptyList())
        if (selectedTeamId.isBlank()) selectedTeamId = teams.firstOrNull()?.id.orEmpty()
        if (selectedTeamId.isNotBlank()) {
            members = runCatching { backend.store.publisherTeamMembers(selectedTeamId) }.getOrDefault(emptyList())
            audit = runCatching { backend.store.publisherTeamAudit(selectedTeamId) }.getOrDefault(emptyList())
        }
        loading = false
    }
    val slugValid = isValidPremiumSlug(teamSlug.trim().lowercase())

    PremiumSection(
        glyph = CaSymbols.hub,
        title = stringResource(Res.string.premium_studio_teams_title),
        subtitle = stringResource(Res.string.premium_studio_teams_body),
    ) {
        StudioLoadState(loading, failed) { localEpoch++ }
        if (!loading && teams.isEmpty()) {
            PremiumEmpty(stringResource(Res.string.premium_studio_teams_empty))
        }
        teams.forEach { team ->
            StudioRow(
                title = team.name,
                supporting = team.slug + " · " + teamRoleLabel(team.role),
            ) {
                TextButton(
                    enabled = !busy,
                    onClick = {
                        selectedTeamId = team.id
                        localEpoch++
                    },
                ) {
                    Text(
                        stringResource(Res.string.premium_studio_team_manage),
                        fontWeight = if (selectedTeamId == team.id) FontWeight.Bold else FontWeight.Normal,
                    )
                }
            }
        }
        OutlinedTextField(
            value = teamName,
            onValueChange = { teamName = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(Res.string.premium_studio_team_name)) },
            supportingText = if (attempted && teamName.trim().length < 2) {
                { Text(stringResource(Res.string.premium_studio_required)) }
            } else {
                null
            },
            isError = attempted && teamName.trim().length < 2,
            singleLine = true,
            enabled = !busy,
        )
        OutlinedTextField(
            value = teamSlug,
            onValueChange = { teamSlug = it.trim().lowercase() },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(Res.string.premium_studio_team_slug)) },
            supportingText = if ((attempted || teamSlug.isNotBlank()) && !slugValid) {
                { Text(stringResource(Res.string.premium_studio_team_slug_invalid)) }
            } else {
                null
            },
            isError = (attempted || teamSlug.isNotBlank()) && !slugValid,
            singleLine = true,
            enabled = !busy,
        )
        Button(
            enabled = !busy,
            onClick = {
                attempted = true
                if (teamName.trim().length < 2 || !slugValid) return@Button
                busy = true
                scope.launch {
                    val failure = runCatching {
                        backend.store.createPublisherTeam(teamName.trim(), teamSlug.trim())
                    }.getOrElse { it.message ?: createdMessage }
                    busy = false
                    onBanner(failure ?: createdMessage, failure != null)
                    if (failure == null) {
                        teamName = ""
                        teamSlug = ""
                        attempted = false
                        localEpoch++
                    }
                }
            },
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            shape = RoundedCornerShape(18.dp),
        ) { Text(stringResource(Res.string.premium_studio_team_create)) }

        if (selectedTeamId.isBlank()) {
            PremiumEmpty(stringResource(Res.string.premium_studio_team_select_first))
        } else {
            StudioFieldLabel(stringResource(Res.string.premium_studio_team_members))
            if (members.isEmpty()) {
                PremiumEmpty(stringResource(Res.string.premium_studio_team_members_empty))
            }
            members.forEach { member ->
                val supporting = teamRoleLabel(member.role) +
                    (member.joinedAt?.take(10)?.let {
                        " · " + stringResource(Res.string.premium_studio_team_joined, it)
                    } ?: "")
                StudioRow(title = member.userId, supporting = supporting) {
                    if (member.role != "owner") {
                        TextButton(
                            enabled = !busy,
                            onClick = {
                                busy = true
                                val nextRole = if (member.role == "admin") "developer" else "admin"
                                scope.launch {
                                    val failure = runCatching {
                                        backend.store.setPublisherTeamMemberRole(
                                            selectedTeamId, member.userId, nextRole,
                                        )
                                    }.getOrElse { it.message ?: roleUpdatedMessage }
                                    busy = false
                                    onBanner(failure ?: roleUpdatedMessage, failure != null)
                                    if (failure == null) localEpoch++
                                }
                            },
                        ) {
                            Text(
                                stringResource(
                                    if (member.role == "admin") Res.string.premium_studio_team_make_developer
                                    else Res.string.premium_studio_team_make_admin,
                                ),
                            )
                        }
                        TextButton(enabled = !busy, onClick = { pendingRemove = member }) {
                            Text(stringResource(Res.string.premium_studio_remove), color = c.error)
                        }
                    }
                }
            }
            OutlinedTextField(
                value = inviteUserId,
                onValueChange = { inviteUserId = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(Res.string.premium_studio_team_invite_user)) },
                singleLine = true,
                enabled = !busy,
            )
            PremiumChoiceChips(
                options = listOf(
                    "developer" to stringResource(Res.string.premium_studio_team_role_developer),
                    "admin" to stringResource(Res.string.premium_studio_team_role_admin),
                ),
                selected = inviteRole,
                enabled = !busy,
                onSelect = { inviteRole = it },
            )
            Button(
                enabled = !busy && inviteUserId.isNotBlank(),
                onClick = {
                    busy = true
                    scope.launch {
                        val failure = runCatching {
                            backend.store.invitePublisherTeamMember(
                                selectedTeamId, inviteUserId.trim(), inviteRole,
                            )
                        }.getOrElse { it.message ?: invitedMessage }
                        busy = false
                        onBanner(failure ?: invitedMessage, failure != null)
                        if (failure == null) {
                            inviteUserId = ""
                            localEpoch++
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                shape = RoundedCornerShape(18.dp),
            ) { Text(stringResource(Res.string.premium_studio_team_invite)) }
            OutlinedTextField(
                value = projectId,
                onValueChange = { projectId = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(Res.string.premium_studio_team_project_id)) },
                singleLine = true,
                enabled = !busy,
            )
            StudioFieldLabel(stringResource(Res.string.premium_studio_team_permission))
            PremiumChoiceChips(
                options = listOf(
                    "read" to stringResource(Res.string.premium_studio_permission_read),
                    "release" to stringResource(Res.string.premium_studio_permission_release),
                    "manage" to stringResource(Res.string.premium_studio_permission_manage),
                ),
                selected = permission,
                enabled = !busy,
                onSelect = { permission = it },
            )
            Button(
                enabled = !busy && projectId.isNotBlank(),
                onClick = {
                    busy = true
                    scope.launch {
                        val failure = runCatching {
                            backend.store.setPublisherTeamProject(
                                selectedTeamId, projectId.trim(), permission,
                            )
                        }.getOrElse { it.message ?: linkedMessage }
                        busy = false
                        onBanner(failure ?: linkedMessage, failure != null)
                        if (failure == null) {
                            projectId = ""
                            localEpoch++
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                shape = RoundedCornerShape(18.dp),
            ) { Text(stringResource(Res.string.premium_studio_team_link_project)) }
            StudioFieldLabel(stringResource(Res.string.premium_studio_team_audit))
            if (audit.isEmpty()) {
                PremiumEmpty(stringResource(Res.string.premium_studio_team_audit_empty))
            }
            audit.take(20).forEach { entry ->
                StudioRow(
                    title = humanizeFeatureKey(entry.action),
                    supporting = listOfNotNull(entry.actorId, entry.createdAt.take(10))
                        .joinToString(" · "),
                )
            }
        }

        val pendingInvitations = invitations.filter { it.status == "pending" }
        if (pendingInvitations.isNotEmpty()) {
            StudioFieldLabel(stringResource(Res.string.premium_studio_team_invitations))
            pendingInvitations.forEach { invitation ->
                StudioRow(
                    title = stringResource(
                        Res.string.premium_studio_team_invitation, teamRoleLabel(invitation.role),
                    ),
                    supporting = invitation.teamId,
                ) {
                    TextButton(
                        enabled = !busy,
                        onClick = {
                            busy = true
                            scope.launch {
                                val failure = runCatching {
                                    backend.store.respondPublisherTeamInvitation(invitation.id, true)
                                }.getOrElse { it.message ?: invitationDoneMessage }
                                busy = false
                                onBanner(failure ?: invitationDoneMessage, failure != null)
                                if (failure == null) localEpoch++
                            }
                        },
                    ) { Text(stringResource(Res.string.premium_studio_team_accept)) }
                    TextButton(
                        enabled = !busy,
                        onClick = {
                            busy = true
                            scope.launch {
                                val failure = runCatching {
                                    backend.store.respondPublisherTeamInvitation(invitation.id, false)
                                }.getOrElse { it.message ?: invitationDoneMessage }
                                busy = false
                                onBanner(failure ?: invitationDoneMessage, failure != null)
                                if (failure == null) localEpoch++
                            }
                        },
                    ) { Text(stringResource(Res.string.premium_studio_team_decline), color = c.error) }
                }
            }
        }
    }

    pendingRemove?.let { member ->
        PremiumConfirmDialog(
            title = stringResource(Res.string.premium_studio_team_remove_title),
            body = stringResource(Res.string.premium_studio_team_remove_body, member.userId),
            confirmLabel = stringResource(Res.string.premium_studio_remove),
            busy = busy,
            onDismiss = { pendingRemove = null },
            onConfirm = {
                busy = true
                scope.launch {
                    val failure = runCatching {
                        backend.store.removePublisherTeamMember(selectedTeamId, member.userId)
                    }.getOrElse { it.message ?: removedMessage }
                    busy = false
                    pendingRemove = null
                    onBanner(failure ?: removedMessage, failure != null)
                    if (failure == null) localEpoch++
                }
            },
        )
    }
}

// ---- GitHub ----

@Composable
private fun StudioGitHub(backend: IdeBackend, epoch: Int, onBanner: (String, Boolean) -> Unit) {
    val c = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val uriHandler = LocalUriHandler.current
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    var repositories by remember { mutableStateOf<List<UiGitHubRepository>>(emptyList()) }
    var connections by remember { mutableStateOf<List<UiGitHubConnection>>(emptyList()) }
    var snapshots by remember { mutableStateOf<List<UiGitHubReleaseSnapshot>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    var localEpoch by remember { mutableStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var reposLoaded by remember { mutableStateOf(false) }
    var authUrl by remember { mutableStateOf<String?>(null) }
    var selectedConnectionId by rememberSaveable { mutableStateOf("") }
    var storeSlug by rememberSaveable { mutableStateOf("") }
    var assetName by rememberSaveable { mutableStateOf("") }
    var confirmDisconnect by remember { mutableStateOf(false) }
    val authFailedMessage = stringResource(Res.string.premium_studio_github_auth_failed)
    val connectNote = stringResource(Res.string.premium_studio_github_connect_note)
    val repoConnectedMessage = stringResource(Res.string.premium_studio_github_repo_connected)
    val syncedMessage = stringResource(Res.string.premium_studio_github_synced)
    val approvedMessage = stringResource(Res.string.premium_studio_github_approved)
    val preparedMessage = stringResource(Res.string.premium_studio_github_prepared)
    val disconnectedMessage = stringResource(Res.string.premium_studio_github_disconnected)
    val copiedMessage = stringResource(Res.string.premium_studio_copied)

    LaunchedEffect(backend, epoch, localEpoch) {
        loading = true
        failed = false
        val result = runCatching { backend.store.githubConnections() }
        connections = result.getOrDefault(emptyList())
        failed = result.isFailure
        if (selectedConnectionId.isNotBlank()) {
            snapshots = runCatching { backend.store.githubReleaseSnapshots(selectedConnectionId) }
                .getOrDefault(emptyList())
        }
        loading = false
    }
    val prepareValid = storeSlug.isNotBlank() && assetName.endsWith(".zip", ignoreCase = true)

    PremiumSection(
        glyph = CaSymbols.sync,
        title = stringResource(Res.string.premium_studio_github_title),
        subtitle = stringResource(Res.string.premium_studio_github_body),
    ) {
        StudioLoadState(loading, failed) { localEpoch++ }
        Button(
            enabled = !busy,
            onClick = {
                busy = true
                scope.launch {
                    val url = runCatching { backend.store.startGitHubAuthorization() }.getOrNull()
                    busy = false
                    if (url != null && url.startsWith("https://github.com/login/oauth/authorize")) {
                        authUrl = url
                        runCatching { uriHandler.openUri(url) }
                            .onFailure { onBanner(it.message ?: authFailedMessage, true) }
                        onBanner(connectNote, false)
                    } else {
                        authUrl = null
                        onBanner(url ?: authFailedMessage, true)
                    }
                }
            },
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            shape = RoundedCornerShape(18.dp),
        ) { Text(stringResource(Res.string.premium_studio_github_connect)) }
        authUrl?.let { url ->
            Surface(shape = RoundedCornerShape(18.dp), color = c.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    StudioFieldLabel(stringResource(Res.string.premium_studio_github_auth_url))
                    SelectionContainer {
                        Text(
                            url,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            color = c.onSurfaceVariant,
                        )
                    }
                    Text(
                        connectNote,
                        style = MaterialTheme.typography.bodySmall,
                        color = c.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                runCatching { uriHandler.openUri(url) }
                                    .onFailure { onBanner(it.message ?: authFailedMessage, true) }
                            },
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) { Text(stringResource(Res.string.premium_studio_github_open)) }
                        OutlinedButton(
                            onClick = {
                                clipboard.setText(AnnotatedString(url))
                                onBanner(copiedMessage, false)
                            },
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) { Text(stringResource(Res.string.premium_studio_copy)) }
                    }
                }
            }
        }
        OutlinedButton(
            enabled = !busy,
            onClick = {
                busy = true
                scope.launch {
                    repositories = runCatching { backend.store.githubRepositories() }
                        .getOrDefault(emptyList())
                    reposLoaded = true
                    busy = false
                }
            },
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            shape = RoundedCornerShape(18.dp),
        ) { Text(stringResource(Res.string.premium_studio_github_load_repos)) }
        if (reposLoaded && repositories.isEmpty()) {
            PremiumEmpty(stringResource(Res.string.premium_studio_github_repos_empty))
        }
        repositories.forEach { repository ->
            val visibilityLabel = stringResource(
                if (repository.isPrivate) Res.string.premium_studio_github_private
                else Res.string.premium_studio_github_public,
            )
            StudioRow(
                title = repository.fullName,
                supporting = visibilityLabel + " · " + repository.defaultBranch,
            ) {
                TextButton(
                    enabled = !busy,
                    onClick = {
                        busy = true
                        scope.launch {
                            val failure = runCatching {
                                backend.store.connectGitHubRepository(repository.id, repository.fullName)
                            }.getOrElse { it.message ?: repoConnectedMessage }
                            busy = false
                            onBanner(failure ?: repoConnectedMessage, failure != null)
                            if (failure == null) localEpoch++
                        }
                    },
                ) { Text(stringResource(Res.string.premium_studio_github_connect_repo)) }
            }
        }
        StudioFieldLabel(stringResource(Res.string.premium_studio_github_connections))
        if (!loading && connections.isEmpty()) {
            PremiumEmpty(stringResource(Res.string.premium_studio_github_connections_empty))
        }
        connections.forEach { connection ->
            val supporting = listOfNotNull(
                humanizeFeatureKey(connection.status),
                connection.lastSyncedAt?.take(10)?.let {
                    stringResource(Res.string.premium_studio_github_last_sync, it)
                },
            ).joinToString(" · ")
            StudioRow(title = connection.repositoryFullName, supporting = supporting) {
                TextButton(
                    enabled = !busy,
                    onClick = {
                        busy = true
                        selectedConnectionId = connection.id
                        scope.launch {
                            val failure = runCatching { backend.store.syncGitHubReleases(connection.id) }
                                .getOrElse { it.message ?: syncedMessage }
                            busy = false
                            onBanner(failure ?: syncedMessage, failure != null)
                            localEpoch++
                        }
                    },
                ) { Text(stringResource(Res.string.premium_studio_github_sync)) }
            }
            if (selectedConnectionId == connection.id) {
                OutlinedTextField(
                    value = storeSlug,
                    onValueChange = { storeSlug = it.trim().lowercase() },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(Res.string.premium_studio_github_store_slug)) },
                    singleLine = true,
                    enabled = !busy,
                )
                OutlinedTextField(
                    value = assetName,
                    onValueChange = { assetName = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(Res.string.premium_studio_github_asset)) },
                    supportingText = if ((storeSlug.isNotBlank() || assetName.isNotBlank()) && !prepareValid) {
                        { Text(stringResource(Res.string.premium_studio_github_asset_invalid)) }
                    } else {
                        null
                    },
                    isError = (storeSlug.isNotBlank() || assetName.isNotBlank()) && !prepareValid,
                    singleLine = true,
                    enabled = !busy,
                )
                if (snapshots.isEmpty()) {
                    PremiumEmpty(stringResource(Res.string.premium_studio_github_snapshots_empty))
                }
                snapshots.forEach { snapshot ->
                    StudioRow(
                        title = snapshot.releaseName.ifBlank { snapshot.tagName },
                        supporting = snapshot.tagName + " · " + humanizeFeatureKey(snapshot.approvalStatus),
                    ) {
                        when {
                            snapshot.approvalStatus == "pending" -> TextButton(
                                enabled = !busy,
                                onClick = {
                                    busy = true
                                    scope.launch {
                                        val failure = runCatching {
                                            backend.store.approveGitHubRelease(
                                                connection.id, snapshot.githubReleaseId,
                                            )
                                        }.getOrElse { it.message ?: approvedMessage }
                                        busy = false
                                        onBanner(failure ?: approvedMessage, failure != null)
                                        if (failure == null) localEpoch++
                                    }
                                },
                            ) { Text(stringResource(Res.string.premium_studio_github_approve)) }
                            snapshot.approvalStatus == "approved" && snapshot.preparedVersionId == null ->
                                TextButton(
                                    enabled = !busy && prepareValid,
                                    onClick = {
                                        busy = true
                                        scope.launch {
                                            val failure = runCatching {
                                                backend.store.prepareGitHubStoreSubmission(
                                                    connection.id, snapshot.githubReleaseId,
                                                    storeSlug.trim(), assetName.trim(),
                                                )
                                            }.getOrElse { it.message ?: preparedMessage }
                                            busy = false
                                            onBanner(failure ?: preparedMessage, failure != null)
                                            if (failure == null) localEpoch++
                                        }
                                    },
                                ) { Text(stringResource(Res.string.premium_studio_github_prepare)) }
                            snapshot.preparedVersionId != null -> Text(
                                stringResource(
                                    Res.string.premium_studio_github_prepared_done,
                                    snapshot.preparedVersionId!!.take(8),
                                ),
                                style = MaterialTheme.typography.labelMedium,
                                color = c.primary,
                                modifier = Modifier.padding(horizontal = 8.dp),
                            )
                        }
                    }
                }
            }
        }
        OutlinedButton(
            enabled = !busy,
            onClick = { confirmDisconnect = true },
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            shape = RoundedCornerShape(18.dp),
        ) {
            Text(stringResource(Res.string.premium_studio_github_disconnect), color = c.error)
        }
    }

    if (confirmDisconnect) {
        PremiumConfirmDialog(
            title = stringResource(Res.string.premium_studio_github_disconnect_title),
            body = stringResource(Res.string.premium_studio_github_disconnect_body),
            confirmLabel = stringResource(Res.string.premium_studio_github_disconnect),
            busy = busy,
            onDismiss = { confirmDisconnect = false },
            onConfirm = {
                busy = true
                scope.launch {
                    val failure = runCatching { backend.store.revokeGitHub() }
                        .getOrElse { it.message ?: disconnectedMessage }
                    busy = false
                    confirmDisconnect = false
                    if (failure == null) {
                        repositories = emptyList()
                        snapshots = emptyList()
                        selectedConnectionId = ""
                        authUrl = null
                    }
                    onBanner(failure ?: disconnectedMessage, failure != null)
                    if (failure == null) localEpoch++
                }
            },
        )
    }
}

// ---- ownership claims ----

@Composable
private fun StudioClaims(backend: IdeBackend, epoch: Int, onBanner: (String, Boolean) -> Unit) {
    val scope = rememberCoroutineScope()
    var claims by remember { mutableStateOf<List<UiProjectOwnershipClaim>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    var localEpoch by remember { mutableStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var projectId by rememberSaveable { mutableStateOf("") }
    var evidence by rememberSaveable { mutableStateOf("") }
    var attempted by rememberSaveable { mutableStateOf(false) }
    val sentMessage = stringResource(Res.string.premium_studio_claims_sent)

    LaunchedEffect(backend, epoch, localEpoch) {
        loading = true
        failed = false
        val result = runCatching { backend.store.publisherOwnershipClaims() }
        claims = result.getOrDefault(emptyList())
        failed = result.isFailure
        loading = false
    }
    val links = evidence.lines().map { it.trim() }.filter { it.isNotEmpty() }.distinct()
    val invalidLink = links.firstOrNull { !isValidWebUrl(it) }
    val evidenceError = when {
        links.isEmpty() -> stringResource(Res.string.premium_verify_evidence_empty)
        links.size > 10 -> stringResource(Res.string.premium_verify_evidence_too_many)
        invalidLink != null -> stringResource(Res.string.premium_verify_evidence_invalid, invalidLink)
        else -> null
    }

    PremiumSection(
        glyph = CaSymbols.verified,
        title = stringResource(Res.string.premium_studio_claims_title),
        subtitle = stringResource(Res.string.premium_studio_claims_body),
    ) {
        StudioLoadState(loading, failed) { localEpoch++ }
        OutlinedTextField(
            value = projectId,
            onValueChange = { projectId = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(Res.string.premium_studio_claims_project)) },
            supportingText = if (attempted && projectId.isBlank()) {
                { Text(stringResource(Res.string.premium_studio_required)) }
            } else {
                null
            },
            isError = attempted && projectId.isBlank(),
            singleLine = true,
            enabled = !busy,
        )
        OutlinedTextField(
            value = evidence,
            onValueChange = { evidence = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(Res.string.premium_studio_claims_evidence)) },
            placeholder = { Text(stringResource(Res.string.premium_studio_claims_evidence_hint)) },
            supportingText = if (attempted && evidenceError != null) {
                { Text(evidenceError) }
            } else {
                null
            },
            isError = attempted && evidenceError != null,
            minLines = 2,
            maxLines = 5,
            enabled = !busy,
        )
        Button(
            enabled = !busy,
            onClick = {
                attempted = true
                if (projectId.isBlank() || evidenceError != null) return@Button
                busy = true
                scope.launch {
                    val failure = runCatching {
                        backend.store.submitPublisherOwnershipClaim(projectId.trim(), links)
                    }.getOrElse { it.message ?: sentMessage }
                    busy = false
                    onBanner(failure ?: sentMessage, failure != null)
                    if (failure == null) {
                        projectId = ""
                        evidence = ""
                        attempted = false
                        localEpoch++
                    }
                }
            },
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            shape = RoundedCornerShape(18.dp),
        ) { Text(stringResource(Res.string.premium_studio_claims_submit)) }
        if (!loading && claims.isEmpty()) {
            PremiumEmpty(stringResource(Res.string.premium_studio_claims_empty))
        }
        claims.forEach { claim ->
            val supporting = listOfNotNull(
                stringResource(Res.string.premium_studio_claims_status, humanizeFeatureKey(claim.status)),
                claim.reviewerNote?.takeIf { it.isNotBlank() }?.let {
                    stringResource(Res.string.premium_studio_claims_note, it)
                },
            ).joinToString(" · ")
            StudioRow(title = claim.projectId, supporting = supporting)
        }
    }
}
