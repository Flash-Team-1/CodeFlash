package dev.ide.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.ide.ui.backend.IdeBackend
import dev.ide.ui.backend.UiMyVerification
import dev.ide.ui.backend.UiVerifiedPlusAccount
import dev.ide.ui.backend.UiVerifiedPlusProfile
import dev.ide.ui.components.LinearProgressIndicator
import dev.ide.ui.dialog.AlertDialog
import dev.ide.ui.generated.resources.Res
import dev.ide.ui.generated.resources.*
import dev.ide.ui.icons.CaSymbols
import dev.ide.ui.theme.Symbol
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/**
 * The Verified+ hub: who the account is (badge, role, expiry), every benefit with its live
 * active/locked state, the identity-review request, and the premium profile editor.
 *
 * Verification proves identity; benefits are granted per account by the server. This screen
 * never offers a client-side unlock: a locked benefit stays locked until an entitlement for
 * it arrives in [UiVerifiedPlusAccount.entitlements].
 */

// ---- shared premium pieces (also used by PublisherStudioScreen) ----

/** A titled card section in the premium identity: glyph medallion, title, optional subtitle. */
@Composable
internal fun PremiumSection(
    glyph: Char,
    title: String,
    subtitle: String? = null,
    content: @Composable () -> Unit,
) {
    val c = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = c.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(
                    Modifier.size(44.dp).clip(CircleShape).background(c.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Symbol(glyph, contentDescription = null, size = 22.dp, tint = c.onPrimaryContainer, filled = true)
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        title,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = c.onSurface,
                    )
                    if (subtitle != null) {
                        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
                    }
                }
            }
            content()
        }
    }
}

/** Inline success/error feedback, the snackbar stand-in these screens share. */
@Composable
internal fun PremiumBanner(text: String, isError: Boolean) {
    val c = MaterialTheme.colorScheme
    val container = if (isError) c.errorContainer else c.primaryContainer
    val content = if (isError) c.onErrorContainer else c.onPrimaryContainer
    Surface(shape = RoundedCornerShape(18.dp), color = container, modifier = Modifier.fillMaxWidth()) {
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Symbol(
                if (isError) CaSymbols.error else CaSymbols.checkCircle,
                contentDescription = null, size = 20.dp, tint = content, filled = true,
            )
            Text(text, style = MaterialTheme.typography.bodyMedium, color = content, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
internal fun PremiumEmpty(text: String) {
    val c = MaterialTheme.colorScheme
    Surface(shape = RoundedCornerShape(18.dp), color = c.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = c.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
        )
    }
}

/** Single-choice chips (role, type, audience, visibility…), RTL-safe via [FlowRow]. */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun PremiumChoiceChips(
    options: List<Pair<String, String>>,
    selected: String,
    enabled: Boolean = true,
    onSelect: (String) -> Unit,
) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (value, label) ->
            FilterChip(
                selected = selected == value,
                enabled = enabled,
                onClick = { onSelect(value) },
                label = { Text(label) },
                leadingIcon = if (selected == value) {
                    { Symbol(CaSymbols.check, contentDescription = null, size = 16.dp) }
                } else {
                    null
                },
                modifier = Modifier.heightIn(min = 48.dp),
            )
        }
    }
}

/** Confirmation for a destructive action; the confirm button carries the error role. */
@Composable
internal fun PremiumConfirmDialog(
    title: String,
    body: String,
    confirmLabel: String,
    busy: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(title) },
        text = { Text(body) },
        confirmButton = {
            TextButton(enabled = !busy, onClick = onConfirm) {
                Text(confirmLabel, color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = {
            TextButton(enabled = !busy, onClick = onDismiss) {
                Text(stringResource(Res.string.premium_studio_cancel))
            }
        },
    )
}

/** A full web address: scheme, a dotted host, and no spaces. Shared by every link field. */
internal fun isValidWebUrl(value: String): Boolean {
    val v = value.trim()
    if (v.any { it.isWhitespace() }) return false
    val rest = when {
        v.startsWith("https://") -> v.removePrefix("https://")
        v.startsWith("http://") -> v.removePrefix("http://")
        else -> return false
    }
    val host = rest.substringBefore('/').substringBefore('?').substringBefore('#')
    return host.length >= 4 && host.contains('.') && !host.startsWith('.') && !host.endsWith('.')
}

/** Slugs the backend accepts for portfolios and teams. */
internal fun isValidPremiumSlug(value: String): Boolean =
    value.length in 3..32 && value.all { it in 'a'..'z' || it in '0'..'9' || it == '-' } &&
        (value.first() in 'a'..'z' || value.first() in '0'..'9') && !value.endsWith('-')

/** "cloud_sync" reads as "Cloud sync" — a raw key is never shown on its own. */
internal fun humanizeFeatureKey(key: String): String =
    key.split('_', '-').filter { it.isNotBlank() }
        .joinToString(" ") { it.replaceFirstChar { ch -> ch.uppercase() } }
        .ifBlank { key }

@Composable
internal fun premiumRoleLabel(role: String?): String = stringResource(
    when (role) {
        "developer" -> Res.string.premium_role_developer
        "studio" -> Res.string.premium_role_studio
        else -> Res.string.premium_role_publisher
    },
)

// ---- benefit catalog ----

private data class PremiumBenefit(
    val key: String,
    val glyph: Char,
    val title: StringResource,
    val description: StringResource,
)

private val PremiumCatalog = listOf(
    PremiumBenefit("premium_profile", CaSymbols.accountCircle, Res.string.premium_benefit_premium_profile_title, Res.string.premium_benefit_premium_profile_desc),
    PremiumBenefit("advanced_analytics", CaSymbols.trendingUp, Res.string.premium_benefit_advanced_analytics_title, Res.string.premium_benefit_advanced_analytics_desc),
    PremiumBenefit("featured_content", CaSymbols.star, Res.string.premium_benefit_featured_content_title, Res.string.premium_benefit_featured_content_desc),
    PremiumBenefit("profile_themes", CaSymbols.palette, Res.string.premium_benefit_profile_themes_title, Res.string.premium_benefit_profile_themes_desc),
    PremiumBenefit("publisher_studio", CaSymbols.tune, Res.string.premium_benefit_publisher_studio_title, Res.string.premium_benefit_publisher_studio_desc),
    PremiumBenefit("release_manager", CaSymbols.rocketLaunch, Res.string.premium_benefit_release_manager_title, Res.string.premium_benefit_release_manager_desc),
    PremiumBenefit("download_insights", CaSymbols.download, Res.string.premium_benefit_download_insights_title, Res.string.premium_benefit_download_insights_desc),
    PremiumBenefit("publisher_announcements", CaSymbols.forum, Res.string.premium_benefit_publisher_announcements_title, Res.string.premium_benefit_publisher_announcements_desc),
    PremiumBenefit("team_management", CaSymbols.hub, Res.string.premium_benefit_team_management_title, Res.string.premium_benefit_team_management_desc),
    PremiumBenefit("exclusive_posts", CaSymbols.visibility, Res.string.premium_benefit_exclusive_posts_title, Res.string.premium_benefit_exclusive_posts_desc),
    PremiumBenefit("priority_messages", CaSymbols.bolt, Res.string.premium_benefit_priority_messages_title, Res.string.premium_benefit_priority_messages_desc),
    PremiumBenefit("creator_spotlight", CaSymbols.localFireDepartment, Res.string.premium_benefit_creator_spotlight_title, Res.string.premium_benefit_creator_spotlight_desc),
    PremiumBenefit("developer_portfolio", CaSymbols.folderOpen, Res.string.premium_benefit_developer_portfolio_title, Res.string.premium_benefit_developer_portfolio_desc),
    PremiumBenefit("developer_api", CaSymbols.terminal, Res.string.premium_benefit_developer_api_title, Res.string.premium_benefit_developer_api_desc),
    PremiumBenefit("github_sync", CaSymbols.sync, Res.string.premium_benefit_github_sync_title, Res.string.premium_benefit_github_sync_desc),
    PremiumBenefit("early_access", CaSymbols.schedule, Res.string.premium_benefit_early_access_title, Res.string.premium_benefit_early_access_desc),
    PremiumBenefit("priority_support", CaSymbols.rateReview, Res.string.premium_benefit_priority_support_title, Res.string.premium_benefit_priority_support_desc),
    PremiumBenefit("verified_collections", CaSymbols.layers, Res.string.premium_benefit_verified_collections_title, Res.string.premium_benefit_verified_collections_desc),
    PremiumBenefit("ownership_protection", CaSymbols.verified, Res.string.premium_benefit_ownership_protection_title, Res.string.premium_benefit_ownership_protection_desc),
    PremiumBenefit("ad_free", CaSymbols.block, Res.string.premium_benefit_ad_free_title, Res.string.premium_benefit_ad_free_desc),
    PremiumBenefit("ai_points_bonus", CaSymbols.bolt, Res.string.premium_benefit_ai_points_bonus_title, Res.string.premium_benefit_ai_points_bonus_desc),
    PremiumBenefit("beta_channel", CaSymbols.construction, Res.string.premium_benefit_beta_channel_title, Res.string.premium_benefit_beta_channel_desc),
    PremiumBenefit("priority_review", CaSymbols.hourglassTop, Res.string.premium_benefit_priority_review_title, Res.string.premium_benefit_priority_review_desc),
    PremiumBenefit("pinned_reply", CaSymbols.bookmark, Res.string.premium_benefit_pinned_reply_title, Res.string.premium_benefit_pinned_reply_desc),
    PremiumBenefit("cloud_sync", CaSymbols.cloudDownload, Res.string.premium_benefit_cloud_sync_title, Res.string.premium_benefit_cloud_sync_desc),
    PremiumBenefit("premium_themes", CaSymbols.workspacePremium, Res.string.premium_benefit_premium_themes_title, Res.string.premium_benefit_premium_themes_desc),
)

/** The subset has no lock glyph; visibility is the closest bundled mark for gated content. */
private fun CaSymbols.visibility: Char = visibility

// ---- entry card for the You page ----

/**
 * Compact way into the hub from the You page: badge, live status line, PLUS pill, chevron.
 * Loads its own status so the You page needs no extra plumbing.
 */
@Composable
fun PremiumEntryCard(backend: IdeBackend, onOpen: () -> Unit) {
    val c = MaterialTheme.colorScheme
    var account by remember { mutableStateOf<UiVerifiedPlusAccount?>(null) }
    var loaded by remember { mutableStateOf(false) }
    LaunchedEffect(backend) {
        account = runCatching { backend.store.myVerifiedPlus() }.getOrNull()
        loaded = true
    }
    val active = account?.entitlements?.count { it.revokedAt == null } ?: 0
    val subtitle = when {
        !loaded -> stringResource(Res.string.premium_entry_subtitle)
        account?.verified == true -> stringResource(
            Res.string.premium_entry_verified, premiumRoleLabel(account?.role),
        )
        account?.requestStatus == "pending" -> stringResource(Res.string.premium_entry_pending)
        active > 0 -> stringResource(Res.string.premium_entry_active, active)
        else -> stringResource(Res.string.premium_entry_locked)
    }
    Surface(
        onClick = onOpen,
        shape = RoundedCornerShape(26.dp),
        color = c.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).heightIn(min = 72.dp),
    ) {
        Row(
            Modifier.padding(start = 16.dp, end = 12.dp, top = 14.dp, bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                Modifier.size(48.dp).clip(RoundedCornerShape(16.dp))
                    .background(Brush.linearGradient(listOf(c.primaryContainer, c.tertiaryContainer))),
                contentAlignment = Alignment.Center,
            ) {
                Symbol(
                    CaSymbols.verified,
                    contentDescription = stringResource(Res.string.premium_badge_description),
                    size = 26.dp, tint = c.onPrimaryContainer, filled = true,
                )
            }
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        stringResource(Res.string.premium_title),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = c.onSurface,
                    )
                    PremiumPlusPill()
                }
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = c.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Symbol(CaSymbols.chevronRight, contentDescription = stringResource(Res.string.premium_open), size = 22.dp, tint = c.onSurfaceVariant)
        }
    }
}

@Composable
private fun PremiumPlusPill() {
    val c = MaterialTheme.colorScheme
    Surface(shape = CircleShape, color = c.tertiaryContainer) {
        Text(
            stringResource(Res.string.premium_plus),
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = c.onTertiaryContainer,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
        )
    }
}

// ---- the hub ----

@Composable
fun PremiumHubScreen(
    backend: IdeBackend,
    onBack: () -> Unit,
    onOpenStudio: (() -> Unit)? = null,
    onOpenPayment: (() -> Unit)? = null,
) {
    val c = MaterialTheme.colorScheme
    var epoch by remember { mutableStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var loadFailed by remember { mutableStateOf(false) }
    var account by remember { mutableStateOf<UiVerifiedPlusAccount?>(null) }
    var verification by remember { mutableStateOf<UiMyVerification?>(null) }
    var profile by remember { mutableStateOf<UiVerifiedPlusProfile?>(null) }

    LaunchedEffect(backend, epoch) {
        loading = true
        loadFailed = false
        account = runCatching { backend.store.myVerifiedPlus() }.getOrNull()
        verification = runCatching { backend.store.myVerification() }.getOrNull()
        profile = runCatching { backend.store.myVerifiedPlusProfile() }.getOrNull()
        loadFailed = account == null
        loading = false
    }

    val activeByKey = account?.entitlements
        ?.filter { it.revokedAt == null }
        ?.associateBy { it.featureKey }
        .orEmpty()
    val unknownBenefits = activeByKey.keys.filter { key -> PremiumCatalog.none { it.key == key } }

    Surface(Modifier.fillMaxSize(), color = c.background) {
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            DetailTopBar(title = stringResource(Res.string.premium_hub_title), isSaved = false, onBack = onBack)
            LazyColumn(
                Modifier.widthIn(max = 720.dp).fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                item("hero") {
                    PremiumHero(account = account, verification = verification, activeCount = activeByKey.size)
                }
                if (!backend.store.verifiedPlusAvailable()) {
                    item("unavailable") {
                        PremiumBanner(stringResource(Res.string.premium_unavailable), isError = true)
                    }
                }
                if (loading) {
                    item("loading") {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            LinearProgressIndicator(Modifier.fillMaxWidth())
                            Text(
                                stringResource(Res.string.premium_loading),
                                style = MaterialTheme.typography.bodyMedium,
                                color = c.onSurfaceVariant,
                            )
                        }
                    }
                } else if (loadFailed) {
                    item("load-error") {
                        PremiumSection(
                            glyph = CaSymbols.error,
                            title = stringResource(Res.string.premium_title),
                        ) {
                            Text(
                                stringResource(Res.string.premium_load_error),
                                style = MaterialTheme.typography.bodyMedium,
                                color = c.onSurfaceVariant,
                            )
                            Button(onClick = { epoch++ }, modifier = Modifier.heightIn(min = 48.dp)) {
                                Text(stringResource(Res.string.premium_retry))
                            }
                        }
                    }
                }
                if (onOpenStudio != null || onOpenPayment != null) {
                    item("actions") {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            if (onOpenStudio != null) {
                                PremiumActionCard(
                                    glyph = CaSymbols.tune,
                                    title = stringResource(Res.string.premium_open_studio),
                                    body = stringResource(Res.string.premium_open_studio_body),
                                    onClick = onOpenStudio,
                                )
                            }
                            if (onOpenPayment != null) {
                                PremiumActionCard(
                                    glyph = CaSymbols.workspacePremium,
                                    title = stringResource(Res.string.premium_open_payment),
                                    body = stringResource(Res.string.premium_open_payment_body),
                                    onClick = onOpenPayment,
                                )
                            }
                        }
                    }
                }
                item("benefits-head") {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            stringResource(Res.string.premium_benefits_title),
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = c.onSurface,
                            modifier = Modifier.padding(horizontal = 4.dp),
                        )
                        Text(
                            stringResource(Res.string.premium_benefits_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = c.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 4.dp),
                        )
                    }
                }
                val rows = PremiumCatalog.chunked(2)
                items(rows.size, key = { "benefit-row-$it" }) { r ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        rows[r].forEach { benefit ->
                            val grant = activeByKey[benefit.key]
                            PremiumBenefitCard(
                                glyph = benefit.glyph,
                                title = stringResource(benefit.title),
                                description = stringResource(benefit.description),
                                active = grant != null,
                                expiresAt = grant?.expiresAt,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        if (rows[r].size == 1) Spacer(Modifier.weight(1f))
                    }
                }
                if (unknownBenefits.isNotEmpty()) {
                    items(unknownBenefits.size, key = { "benefit-unknown-$it" }) { i ->
                        val key = unknownBenefits[i]
                        PremiumBenefitCard(
                            glyph = CaSymbols.workspacePremium,
                            title = humanizeFeatureKey(key),
                            description = stringResource(Res.string.premium_benefit_unknown_desc),
                            active = true,
                            expiresAt = activeByKey[key]?.expiresAt,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                item("verify") {
                    PremiumVerificationSection(
                        backend = backend,
                        account = account,
                        onChanged = { epoch++ },
                    )
                }
                item("profile") {
                    PremiumProfileSection(
                        backend = backend,
                        entitled = "premium_profile" in activeByKey,
                        profile = profile,
                    )
                }
                item("extras") {
                    PremiumExtrasSection(backend = backend, activeKeys = activeByKey.keys)
                }
                item("note") {
                    Text(
                        stringResource(Res.string.premium_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = c.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun PremiumHero(
    account: UiVerifiedPlusAccount?,
    verification: UiMyVerification?,
    activeCount: Int,
) {
    val c = MaterialTheme.colorScheme
    val statusTitle = when {
        account?.verified == true -> stringResource(
            Res.string.premium_status_verified, premiumRoleLabel(account.role),
        )
        account?.requestStatus == "pending" -> stringResource(Res.string.premium_status_pending)
        account?.requestStatus == "rejected" -> stringResource(Res.string.premium_status_rejected)
        account?.requestStatus == "suspended" -> stringResource(Res.string.premium_status_suspended)
        else -> stringResource(Res.string.premium_status_none)
    }
    val statusBody = when {
        account?.verified == true -> verification?.verifiedUntil?.take(10)?.let {
            stringResource(Res.string.premium_until, it)
        } ?: stringResource(Res.string.premium_lifetime)
        account?.requestStatus == "pending" -> stringResource(Res.string.premium_status_pending_body)
        account?.requestStatus == "rejected" -> stringResource(Res.string.premium_status_rejected_body)
        account?.requestStatus == "suspended" -> stringResource(Res.string.premium_status_suspended_body)
        else -> stringResource(Res.string.premium_status_none_body)
    }
    Box(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(32.dp))
            .background(Brush.linearGradient(listOf(c.primaryContainer, c.tertiaryContainer))),
    ) {
        // Watermark badge at the one sanctioned 0.13 step, like the profile banner.
        Symbol(
            CaSymbols.verified, contentDescription = null, size = 168.dp,
            tint = c.onPrimaryContainer.copy(alpha = 0.13f), filled = true,
            modifier = Modifier.align(Alignment.TopEnd).offset(x = 34.dp, y = (-30).dp).rotate(-12f),
        )
        Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(
                    Modifier.size(56.dp).clip(CircleShape)
                        .background(c.onPrimaryContainer.copy(alpha = 0.13f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Symbol(
                        CaSymbols.verified,
                        contentDescription = stringResource(Res.string.premium_badge_description),
                        size = 32.dp, tint = c.onPrimaryContainer, filled = true,
                    )
                }
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            stringResource(Res.string.premium_title),
                            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                            color = c.onPrimaryContainer,
                        )
                        PremiumPlusPill()
                    }
                    Text(
                        stringResource(Res.string.premium_hub_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = c.onPrimaryContainer.copy(alpha = 0.85f),
                    )
                }
            }
            Text(
                statusTitle,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = c.onPrimaryContainer,
            )
            Text(
                statusBody,
                style = MaterialTheme.typography.bodyMedium,
                color = c.onPrimaryContainer.copy(alpha = 0.85f),
            )
            if (activeCount > 0) {
                Surface(shape = CircleShape, color = c.onPrimaryContainer.copy(alpha = 0.13f)) {
                    Row(
                        Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Symbol(CaSymbols.checkCircle, contentDescription = null, size = 16.dp, tint = c.onPrimaryContainer, filled = true)
                        Text(
                            stringResource(Res.string.premium_active_count, activeCount),
                            style = MaterialTheme.typography.labelLarge,
                            color = c.onPrimaryContainer,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PremiumActionCard(glyph: Char, title: String, body: String, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(24.dp),
        color = c.secondaryContainer,
        modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp),
    ) {
        Row(
            Modifier.padding(start = 16.dp, end = 12.dp, top = 14.dp, bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                Modifier.size(44.dp).clip(CircleShape)
                    .background(c.onSecondaryContainer.copy(alpha = 0.13f)),
                contentAlignment = Alignment.Center,
            ) {
                Symbol(glyph, contentDescription = null, size = 22.dp, tint = c.onSecondaryContainer, filled = true)
            }
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = c.onSecondaryContainer,
                )
                Text(body, style = MaterialTheme.typography.bodyMedium, color = c.onSecondaryContainer.copy(alpha = 0.85f))
            }
            Symbol(CaSymbols.chevronRight, contentDescription = title, size = 22.dp, tint = c.onSecondaryContainer)
        }
    }
}

@Composable
private fun PremiumBenefitCard(
    glyph: Char,
    title: String,
    description: String,
    active: Boolean,
    expiresAt: String?,
    modifier: Modifier = Modifier,
) {
    val c = MaterialTheme.colorScheme
    val container = if (active) c.primaryContainer else c.surfaceContainerLow
    val content = if (active) c.onPrimaryContainer else c.onSurface
    val supporting = if (active) c.onPrimaryContainer.copy(alpha = 0.85f) else c.onSurfaceVariant
    Surface(shape = RoundedCornerShape(24.dp), color = container, modifier = modifier.heightIn(min = 148.dp)) {
        Box {
            Symbol(
                glyph, contentDescription = null, size = 76.dp,
                tint = content.copy(alpha = 0.13f), filled = true,
                modifier = Modifier.align(Alignment.BottomEnd).offset(x = 16.dp, y = 16.dp),
            )
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(40.dp).clip(RoundedCornerShape(13.dp))
                            .background(content.copy(alpha = 0.13f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Symbol(glyph, contentDescription = null, size = 21.dp, tint = content, filled = active)
                    }
                    Spacer(Modifier.weight(1f))
                    Surface(
                        shape = CircleShape,
                        color = if (active) c.primary else c.surfaceContainerHighest,
                    ) {
                        Row(
                            Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Symbol(
                                if (active) CaSymbols.check else CaSymbols.visibility,
                                contentDescription = null, size = 13.dp,
                                tint = if (active) c.onPrimary else c.onSurfaceVariant,
                            )
                            Text(
                                stringResource(
                                    if (active) Res.string.premium_benefit_active else Res.string.premium_benefit_locked,
                                ),
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = if (active) c.onPrimary else c.onSurfaceVariant,
                            )
                        }
                    }
                }
                Text(
                    title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = content,
                )
                Text(description, style = MaterialTheme.typography.bodySmall, color = supporting)
                if (active) {
                    Text(
                        expiresAt?.take(10)?.let { stringResource(Res.string.premium_benefit_until, it) }
                            ?: stringResource(Res.string.premium_lifetime),
                        style = MaterialTheme.typography.labelMedium,
                        color = supporting,
                    )
                }
            }
        }
    }
}

@Composable
private fun PremiumVerificationSection(
    backend: IdeBackend,
    account: UiVerifiedPlusAccount?,
    onChanged: () -> Unit,
) {
    val c = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var role by rememberSaveable { mutableStateOf("developer") }
    var evidence by rememberSaveable { mutableStateOf("") }
    var attempted by rememberSaveable { mutableStateOf(false) }
    var sending by remember { mutableStateOf(false) }
    var banner by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    val sentMessage = stringResource(Res.string.premium_verify_sent)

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
        title = stringResource(Res.string.premium_verify_title),
        subtitle = stringResource(Res.string.premium_verify_body),
    ) {
        when {
            account?.verified == true -> PremiumBanner(
                stringResource(Res.string.premium_status_verified, premiumRoleLabel(account.role)),
                isError = false,
            )
            account?.requestStatus == "pending" -> PremiumBanner(
                stringResource(Res.string.premium_status_pending_body), isError = false,
            )
            account?.requestStatus == "suspended" -> PremiumBanner(
                stringResource(Res.string.premium_status_suspended_body), isError = true,
            )
            else -> {
                Text(
                    stringResource(Res.string.premium_verify_role),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = c.onSurface,
                )
                PremiumChoiceChips(
                    options = listOf(
                        "developer" to stringResource(Res.string.premium_role_developer),
                        "publisher" to stringResource(Res.string.premium_role_publisher),
                        "studio" to stringResource(Res.string.premium_role_studio),
                    ),
                    selected = role,
                    enabled = !sending,
                    onSelect = { role = it },
                )
                OutlinedTextField(
                    value = evidence,
                    onValueChange = { evidence = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(Res.string.premium_verify_evidence)) },
                    placeholder = { Text(stringResource(Res.string.premium_verify_evidence_hint)) },
                    supportingText = {
                        Text(
                            if (attempted && evidenceError != null) evidenceError
                            else stringResource(Res.string.premium_verify_evidence_help),
                        )
                    },
                    isError = attempted && evidenceError != null,
                    minLines = 3,
                    maxLines = 6,
                    enabled = !sending,
                )
                Button(
                    enabled = !sending,
                    onClick = {
                        attempted = true
                        if (evidenceError != null) return@Button
                        sending = true
                        banner = null
                        scope.launch {
                            val failure = runCatching {
                                backend.store.requestVerifiedPlusVerification(role, links)
                            }.getOrElse { it.message ?: sentMessage }
                            sending = false
                            if (failure == null) {
                                banner = sentMessage to false
                                evidence = ""
                                attempted = false
                                onChanged()
                            } else {
                                banner = failure to true
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    shape = RoundedCornerShape(18.dp),
                ) {
                    Text(
                        stringResource(
                            if (sending) Res.string.premium_verify_sending else Res.string.premium_verify_submit,
                        ),
                    )
                }
            }
        }
        banner?.let { (text, isError) -> PremiumBanner(text, isError) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PremiumProfileSection(
    backend: IdeBackend,
    entitled: Boolean,
    profile: UiVerifiedPlusProfile?,
) {
    val c = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var theme by rememberSaveable { mutableStateOf("default") }
    var slug by rememberSaveable { mutableStateOf("") }
    var bio by rememberSaveable { mutableStateOf("") }
    var bannerUrl by rememberSaveable { mutableStateOf("") }
    var skills by rememberSaveable { mutableStateOf("") }
    var linksText by rememberSaveable { mutableStateOf("") }
    var visible by rememberSaveable { mutableStateOf(false) }
    var seeded by rememberSaveable { mutableStateOf(false) }
    var attempted by rememberSaveable { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var banner by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    val savedMessage = stringResource(Res.string.premium_profile_saved)

    LaunchedEffect(profile) {
        if (profile != null && !seeded) {
            theme = profile.themeKey
            slug = profile.portfolioSlug.orEmpty()
            bio = profile.bio.orEmpty()
            bannerUrl = profile.bannerUrl.orEmpty()
            skills = profile.skills.joinToString(", ")
            linksText = profile.externalLinks.joinToString("\n")
            visible = profile.portfolioVisible
            seeded = true
        }
    }

    val slugError = if (slug.isNotBlank() && !isValidPremiumSlug(slug.trim().lowercase())) {
        stringResource(Res.string.premium_profile_slug_invalid)
    } else {
        null
    }
    val bannerError = if (bannerUrl.isNotBlank() && !isValidWebUrl(bannerUrl)) {
        stringResource(Res.string.premium_profile_banner_invalid)
    } else {
        null
    }
    val linkLines = linksText.lines().map { it.trim() }.filter { it.isNotEmpty() }.distinct()
    val invalidLink = linkLines.firstOrNull { !isValidWebUrl(it) }
    val linksError = invalidLink?.let { stringResource(Res.string.premium_profile_links_invalid, it) }

    // Theme swatches are gradients of theme container roles — no invented colours.
    val themes = listOf(
        Triple("default", Res.string.premium_theme_default, listOf(c.primaryContainer, c.tertiaryContainer)),
        Triple("midnight", Res.string.premium_theme_midnight, listOf(c.surfaceContainerHighest, c.primaryContainer)),
        Triple("ocean", Res.string.premium_theme_ocean, listOf(c.tertiaryContainer, c.secondaryContainer)),
        Triple("sunset", Res.string.premium_theme_sunset, listOf(c.tertiaryContainer, c.primaryContainer)),
        Triple("forest", Res.string.premium_theme_forest, listOf(c.secondaryContainer, c.tertiaryContainer)),
        Triple("neon", Res.string.premium_theme_neon, listOf(c.primaryContainer, c.secondaryContainer)),
    )

    PremiumSection(
        glyph = CaSymbols.palette,
        title = stringResource(Res.string.premium_profile_title),
        subtitle = stringResource(Res.string.premium_profile_body),
    ) {
        if (!entitled) {
            PremiumEmpty(stringResource(Res.string.premium_profile_locked))
            return@PremiumSection
        }
        Text(
            stringResource(Res.string.premium_profile_theme),
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            color = c.onSurface,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            themes.forEach { (key, labelRes, colors) ->
                val label = stringResource(labelRes)
                val selected = theme == key
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.width(76.dp),
                ) {
                    Box(
                        Modifier.size(width = 76.dp, height = 56.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(Brush.linearGradient(colors))
                            .then(
                                if (selected) Modifier.border(3.dp, c.primary, RoundedCornerShape(18.dp))
                                else Modifier.border(1.dp, c.outlineVariant, RoundedCornerShape(18.dp)),
                            )
                            .clickable(enabled = !saving) { theme = key }
                            .semantics { contentDescription = label },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (selected) {
                            Box(
                                Modifier.size(28.dp).clip(CircleShape).background(c.primary),
                                contentAlignment = Alignment.Center,
                            ) {
                                Symbol(CaSymbols.check, contentDescription = null, size = 17.dp, tint = c.onPrimary)
                            }
                        }
                    }
                    Text(
                        label,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                        ),
                        color = if (selected) c.primary else c.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        OutlinedTextField(
            value = slug,
            onValueChange = { slug = it.trim().lowercase() },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(Res.string.premium_profile_slug)) },
            placeholder = { Text(stringResource(Res.string.premium_profile_slug_hint)) },
            supportingText = { Text(slugError ?: stringResource(Res.string.premium_profile_slug_help)) },
            isError = (attempted || slug.isNotBlank()) && slugError != null,
            singleLine = true,
            enabled = !saving,
        )
        OutlinedTextField(
            value = bio,
            onValueChange = { bio = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(Res.string.premium_profile_bio)) },
            placeholder = { Text(stringResource(Res.string.premium_profile_bio_hint)) },
            minLines = 2,
            maxLines = 4,
            enabled = !saving,
        )
        OutlinedTextField(
            value = bannerUrl,
            onValueChange = { bannerUrl = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(Res.string.premium_profile_banner)) },
            supportingText = bannerError?.let { error -> { Text(error) } },
            isError = (attempted || bannerUrl.isNotBlank()) && bannerError != null,
            singleLine = true,
            enabled = !saving,
        )
        OutlinedTextField(
            value = skills,
            onValueChange = { skills = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(Res.string.premium_profile_skills)) },
            placeholder = { Text(stringResource(Res.string.premium_profile_skills_hint)) },
            minLines = 1,
            maxLines = 3,
            enabled = !saving,
        )
        OutlinedTextField(
            value = linksText,
            onValueChange = { linksText = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(Res.string.premium_profile_links)) },
            placeholder = { Text(stringResource(Res.string.premium_profile_links_hint)) },
            supportingText = linksError?.let { error -> { Text(error) } },
            isError = (attempted || linksText.isNotBlank()) && linksError != null,
            minLines = 2,
            maxLines = 4,
            enabled = !saving,
        )
        Surface(shape = RoundedCornerShape(18.dp), color = c.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
            Row(
                Modifier.padding(start = 16.dp, end = 12.dp, top = 10.dp, bottom = 10.dp)
                    .heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(Res.string.premium_profile_visible),
                        style = MaterialTheme.typography.titleSmall,
                        color = c.onSurface,
                    )
                    Text(
                        stringResource(Res.string.premium_profile_visible_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = c.onSurfaceVariant,
                    )
                }
                Switch(checked = visible, onCheckedChange = { visible = it }, enabled = !saving)
            }
        }
        Button(
            enabled = !saving,
            onClick = {
                attempted = true
                if (slugError != null || bannerError != null || linksError != null) return@Button
                saving = true
                banner = null
                val dto = UiVerifiedPlusProfile(
                    bannerUrl = bannerUrl.trim().takeIf { it.isNotEmpty() },
                    themeKey = theme,
                    portfolioSlug = slug.trim().takeIf { it.isNotEmpty() },
                    portfolioVisible = visible,
                    bio = bio.trim().takeIf { it.isNotEmpty() },
                    skills = skills.split(',').map { it.trim() }.filter { it.isNotEmpty() }.distinct(),
                    externalLinks = linkLines,
                )
                scope.launch {
                    val failure = runCatching { backend.store.saveVerifiedPlusProfile(dto) }
                        .getOrElse { it.message ?: savedMessage }
                    saving = false
                    banner = if (failure == null) savedMessage to false else failure to true
                }
            },
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            shape = RoundedCornerShape(18.dp),
        ) {
            Text(
                stringResource(
                    if (saving) Res.string.premium_profile_saving else Res.string.premium_profile_save,
                ),
            )
        }
        banner?.let { (text, isError) -> PremiumBanner(text, isError) }
    }
}


/**
 * The actionable premium tools: monthly AI-points claim, cloud-sync backup/restore of the
 * app settings blob, beta channel for followers, and priority support. Each action is
 * gated on its server-granted benefit; the server re-checks on every call.
 */
@Composable
private fun PremiumExtrasSection(backend: IdeBackend, activeKeys: Set<String>) {
    val c = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    var betaSlug by rememberSaveable { mutableStateOf("") }
    var supportSubject by rememberSaveable { mutableStateOf("") }
    var supportBody by rememberSaveable { mutableStateOf("") }
    val aiClaimedText = stringResource(Res.string.premium_extra_ai_claimed, 500, "")
    val aiAlreadyText = stringResource(Res.string.premium_extra_ai_already)
    val aiFailedText = stringResource(Res.string.premium_extra_ai_failed)
    val syncDoneText = stringResource(Res.string.premium_extra_sync_done)
    val syncRestoredText = stringResource(Res.string.premium_extra_sync_restored)
    val syncNoneText = stringResource(Res.string.premium_extra_sync_none)
    val betaDoneText = stringResource(Res.string.premium_extra_beta_done)
    val supportDoneText = stringResource(Res.string.premium_extra_support_done)

    PremiumSection(
        glyph = CaSymbols.workspacePremium,
        title = stringResource(Res.string.premium_extra_title),
        subtitle = stringResource(Res.string.premium_extra_subtitle),
    ) {
        feedback?.let { (text, isError) -> PremiumBanner(text, isError) }

        // Monthly AI points.
        Button(
            onClick = {
                if (busy) return@Button
                busy = true
                scope.launch {
                    val grant = runCatching { backend.store.claimMonthlyAiPoints() }.getOrNull()
                    feedback = when {
                        grant == null -> aiFailedText to true
                        grant.granted -> aiClaimedText.replace("500", grant.points.toString())
                            .replace("  ", " ") to false
                        else -> aiAlreadyText to false
                    }
                    busy = false
                }
            },
            enabled = !busy && "ai_points_bonus" in activeKeys,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) { Text(stringResource(Res.string.premium_extra_ai_claim)) }
        if ("ai_points_bonus" !in activeKeys) {
            Text(
                stringResource(Res.string.premium_extra_locked),
                style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant,
            )
        }

        // Cloud sync of settings/themes/shortcuts/templates blob.
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(
                onClick = {
                    if (busy) return@Button
                    busy = true
                    scope.launch {
                        val settings = runCatching { backend.settings.settings() }.getOrNull()
                        val payload = "{\"themeMode\":\"" + (settings?.themeMode ?: "dark") +
                            "\",\"accent\":\"" + (settings?.accent?.name ?: "Lime") +
                            "\",\"codeFont\":\"" + (settings?.codeFont ?: "jetbrains") +
                            "\",\"editorFontScale\":" + (settings?.editorFontScale ?: 1f) + "}"
                        val error = runCatching {
                            backend.store.premiumSyncPut("settings", payload)
                        }.getOrNull()
                        feedback = (error ?: syncDoneText) to (error != null)
                        busy = false
                    }
                },
                enabled = !busy && "cloud_sync" in activeKeys,
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
            ) { Text(stringResource(Res.string.premium_extra_sync_backup)) }
            Button(
                onClick = {
                    if (busy) return@Button
                    busy = true
                    scope.launch {
                        val blob = runCatching { backend.store.premiumSyncGet("settings") }.getOrNull()
                        feedback = if (blob == null) {
                            syncNoneText to true
                        } else {
                            runCatching {
                                backend.settings.setPreference("premium.cloudSync.settings", blob.payloadJson)
                            }
                            syncRestoredText to false
                        }
                        busy = false
                    }
                },
                enabled = !busy && "cloud_sync" in activeKeys,
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
            ) { Text(stringResource(Res.string.premium_extra_sync_restore)) }
        }

        // Beta channel for followers.
        OutlinedTextField(
            value = betaSlug,
            onValueChange = { betaSlug = it.trim().lowercase() },
            label = { Text(stringResource(Res.string.premium_extra_beta_slug)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Button(
            onClick = {
                if (busy || betaSlug.isBlank()) return@Button
                busy = true
                scope.launch {
                    val error = runCatching {
                        backend.store.setBetaChannel(betaSlug, "followers", true)
                    }.getOrNull()
                    feedback = (error ?: betaDoneText) to (error != null)
                    busy = false
                }
            },
            enabled = !busy && betaSlug.isNotBlank() && "beta_channel" in activeKeys,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) { Text(stringResource(Res.string.premium_extra_beta_open)) }

        // Priority support.
        OutlinedTextField(
            value = supportSubject,
            onValueChange = { supportSubject = it },
            label = { Text(stringResource(Res.string.premium_extra_support_subject)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = supportBody,
            onValueChange = { supportBody = it },
            label = { Text(stringResource(Res.string.premium_extra_support_body)) },
            minLines = 3,
            modifier = Modifier.fillMaxWidth(),
        )
        Button(
            onClick = {
                if (busy || supportSubject.isBlank() || supportBody.isBlank()) return@Button
                busy = true
                scope.launch {
                    val error = runCatching {
                        backend.store.createSupportRequest(
                            "general", supportSubject.trim(), supportBody.trim(),
                        )
                    }.getOrNull()
                    if (error == null) {
                        supportSubject = ""
                        supportBody = ""
                    }
                    feedback = (error ?: supportDoneText) to (error != null)
                    busy = false
                }
            },
            enabled = !busy && supportSubject.isNotBlank() && supportBody.isNotBlank() &&
                "priority_support" in activeKeys,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) { Text(stringResource(Res.string.premium_extra_support_send)) }
    }
}
