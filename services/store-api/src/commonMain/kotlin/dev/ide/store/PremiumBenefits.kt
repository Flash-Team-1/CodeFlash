package dev.ide.store

/**
 * The premium benefit catalogue and the one client-side entitlement rule.
 *
 * The server is the authority (migration 019: `cf_has_premium_benefit`); this mirrors it only so
 * the UI can show a benefit as active or locked without a round trip per row. A benefit is held
 * when an active entitlement grants its key, or when the account is verified and the key is part
 * of the core verified bundle. Nothing here can grant anything — writes are re-checked by RLS/RPC.
 */
object PremiumBenefits {

    /** Benefits every verified publisher gets, mirroring `cf_premium_core_keys()` in migration 019. */
    val coreKeys: Set<String> = setOf(
        "ad_free", "ai_points_bonus", "early_access", "beta_channel", "priority_review",
        "pinned_reply", "cloud_sync", "premium_themes", "priority_support",
        "premium_profile", "profile_themes", "featured_content", "publisher_announcements",
        "exclusive_posts", "verified_collections", "ownership_protection", "publisher_studio",
        "developer_portfolio", "download_insights",
    )

    /** Every benefit key the hub can display, in display order. */
    val catalogue: List<String> = listOf(
        "ad_free", "ai_points_bonus", "premium_profile", "profile_themes", "premium_themes",
        "featured_content", "publisher_announcements", "exclusive_posts", "beta_channel",
        "advanced_analytics", "download_insights", "priority_review", "pinned_reply",
        "cloud_sync", "early_access", "verified_collections", "team_management",
        "github_sync", "developer_api", "release_manager", "ownership_protection",
        "priority_support", "priority_messages", "developer_portfolio", "publisher_studio",
    )

    /**
     * Whether [entitlements] (plus verified status) hold [key] at [nowIso] (ISO-8601 UTC).
     * ISO timestamps compare correctly as strings when they share the same format, which the
     * backend's `timestamptz` JSON output does; an unparseable expiry is treated as still active
     * rather than locking a paying user out on a formatting surprise.
     */
    fun hasBenefit(
        entitlements: List<PublisherEntitlement>,
        verified: Boolean,
        key: String,
        nowIso: String,
    ): Boolean {
        if (verified && key in coreKeys) return true
        return entitlements.any { grant ->
            grant.featureKey == key && grant.revokedAt == null &&
                (grant.startsAt.isBlank() || grant.startsAt <= nowIso) &&
                (grant.expiresAt == null || grant.expiresAt > nowIso)
        }
    }

    /** The catalogue keys currently held, in catalogue order. */
    fun activeKeys(
        entitlements: List<PublisherEntitlement>,
        verified: Boolean,
        nowIso: String,
    ): List<String> = catalogue.filter { hasBenefit(entitlements, verified, it, nowIso) }

    /** Human fallback for a feature key with no catalogue copy: `ai_points_bonus` → `Ai points bonus`. */
    fun humanize(key: String): String =
        key.split('_', '-').filter { it.isNotBlank() }
            .joinToString(" ") { word -> word.replaceFirstChar { it.uppercaseChar() } }
            .ifBlank { key }
}
