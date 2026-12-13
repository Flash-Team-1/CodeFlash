package dev.ide.store

/**
 * Server-authoritative verification and premium capability contracts.
 *
 * Verification proves identity/role; entitlements grant individual product capabilities.
 * A verified account is not automatically entitled to every premium feature, and a client
 * must never treat these DTOs as authorization for a write without a server-side check.
 */
enum class VerifiedPlusRole(val wire: String) {
    DEVELOPER("developer"),
    PUBLISHER("publisher"),
    STUDIO("studio"),
}

enum class VerificationRequestStatus(val wire: String) {
    PENDING("pending"),
    APPROVED("approved"),
    REJECTED("rejected"),
    SUSPENDED("suspended"),
}

enum class VerifiedPlusFeature(val key: String) {
    PREMIUM_PROFILE("premium_profile"),
    ADVANCED_ANALYTICS("advanced_analytics"),
    FEATURED_CONTENT("featured_content"),
    PROFILE_THEMES("profile_themes"),
    PUBLISHER_STUDIO("publisher_studio"),
    RELEASE_MANAGER("release_manager"),
    DOWNLOAD_INSIGHTS("download_insights"),
    PUBLISHER_ANNOUNCEMENTS("publisher_announcements"),
    TEAM_MANAGEMENT("team_management"),
    EXCLUSIVE_POSTS("exclusive_posts"),
    PRIORITY_MESSAGES("priority_messages"),
    CREATOR_SPOTLIGHT("creator_spotlight"),
    DEVELOPER_PORTFOLIO("developer_portfolio"),
    DEVELOPER_API("developer_api"),
    GITHUB_SYNC("github_sync"),
    EARLY_ACCESS("early_access"),
    PRIORITY_SUPPORT("priority_support"),
    VERIFIED_COLLECTIONS("verified_collections"),
    OWNERSHIP_PROTECTION("ownership_protection"),
    AD_FREE("ad_free"),
    AI_POINTS_BONUS("ai_points_bonus"),
    BETA_CHANNEL("beta_channel"),
    PRIORITY_REVIEW("priority_review"),
    PINNED_REPLY("pinned_reply"),
    CLOUD_SYNC("cloud_sync"),
    PREMIUM_THEMES("premium_themes"),
}

/** An entitlement grant returned by a trusted backend. */
data class PublisherEntitlement(
    val id: String,
    val featureKey: String,
    val grantSource: String,
    val startsAt: String,
    val expiresAt: String? = null,
    val revokedAt: String? = null,
) {
    val revoked: Boolean
        get() = revokedAt != null
}

/** The signed-in publisher's premium profile configuration. */
data class PublisherPremiumProfile(
    val bannerUrl: String? = null,
    val themeKey: String = "default",
    val portfolioSlug: String? = null,
    val portfolioVisible: Boolean = false,
    val bio: String? = null,
    val skills: List<String> = emptyList(),
    val externalLinks: List<String> = emptyList(),
)

/** The signed-in user's verification state. */
data class VerifiedPlusAccount(
    val verified: Boolean,
    val role: VerifiedPlusRole? = null,
    val requestStatus: VerificationRequestStatus? = null,
    val entitlements: List<PublisherEntitlement> = emptyList(),
) {
}

/** A pending identity request shown only to authorized moderators. */
data class VerificationReviewRequest(
    val id: String,
    val userId: String,
    val requestedRole: VerifiedPlusRole,
    val evidence: List<String>,
    val createdAt: String,
)

/** Public-facing publisher analytics; values are aggregates, never viewer identities. */
data class PublisherAnalytics(
    val profileViews: Long = 0,
    val projectViews: Long = 0,
    val downloads: Long = 0,
    val uniqueDownloads: Long? = null,
    val followerCount: Long = 0,
    val periodStart: String? = null,
    val periodEnd: String? = null,
)

/**
 * Verified+ transport port. The Supabase implementation uses the signed-in user's JWT and
 * PostgREST RLS. Default methods keep hosts and test doubles source-compatible while UI wiring
 * and the remaining server capabilities are delivered. Mutations must remain server-authorized.
 */

/** Metadata for a publisher API key. Stored hashes and secrets are never returned by list calls. */
data class PublisherApiKey(
    val id: String,
    val name: String,
    val scopes: List<String>,
    val lastUsedAt: String? = null,
    val expiresAt: String? = null,
    val revokedAt: String? = null,
    val createdAt: String? = null,
)

/** One-time API key creation response. Show [secret] once; never persist it in app preferences. */
data class CreatedPublisherApiKey(
    val id: String,
    val secret: String,
    val name: String,
    val scopes: List<String>,
    val expiresAt: String? = null,
)

/** A publisher's featured project/post pin. */
data class PublisherFeaturedItem(val id: String, val itemType: String, val itemId: String, val position: Int)

/** A publisher announcement. */
data class PublisherAnnouncement(
    val id: String, val title: String, val body: String,
    val linkUrl: String? = null, val scheduledAt: String? = null,
    val publishedAt: String? = null, val disabledAt: String? = null,
)

/** A Verified+ collection owned by a publisher. */
data class VerifiedCollection(
    val id: String, val title: String, val description: String, val visibility: String,
)

/** A team and the current user's role in it. */
data class PublisherTeam(val id: String, val name: String, val slug: String, val role: String)

data class PublisherTeamInvitation(
    val id: String, val teamId: String, val invitedUserId: String,
    val role: String, val status: String, val createdAt: String,
)

data class PublisherTeamMember(val userId: String, val role: String, val invitedBy: String?, val joinedAt: String?)
data class PublisherTeamAuditEntry(val id: String, val actorId: String?, val targetUserId: String?, val action: String, val details: String, val createdAt: String)
data class VerifiedCollectionItem(val projectId: String, val position: Int)
data class GitHubRepository(val id: Long, val fullName: String, val isPrivate: Boolean, val htmlUrl: String, val defaultBranch: String)
data class GitHubConnection(val id: String, val repositoryFullName: String, val status: String, val lastSyncedAt: String?)
data class GitHubReleaseSnapshot(val id: String, val connectionId: String, val githubReleaseId: Long, val tagName: String, val releaseName: String, val htmlUrl: String, val approvalStatus: String, val preparedVersionId: String? = null)

/** A project ownership claim and its review status. */
data class ProjectOwnershipClaim(
    val id: String, val projectId: String, val status: String,
    val createdAt: String, val reviewerNote: String? = null,
    val evidence: List<String> = emptyList(),
)

data class PublisherExclusivePost(
    val id: String, val title: String, val body: String, val audience: String,
    val requiredFeature: String? = null, val teamId: String? = null,
    val publishedAt: String? = null,
)

/** One month's premium AI-points grant, as recorded by the server ledger (migration 019). */
data class PremiumAiGrant(
    val granted: Boolean,
    val points: Int,
    val period: String,
    val credited: Boolean,
)

/** One cloud-sync blob: settings, themes, shortcuts, templates or a limited project backup. */
data class PremiumSyncBlob(
    val kind: String,
    val payloadJson: String,
    val updatedAt: String? = null,
)

/** A publisher's pinned reply under a review of their project. */
data class PinnedReply(
    val id: String,
    val itemSlug: String,
    val reviewAuthorId: String,
    val publisherId: String,
    val body: String,
    val pinned: Boolean = true,
    val updatedAt: String? = null,
)

/** A beta channel a verified publisher opens for one project. */
data class BetaChannel(
    val publisherId: String,
    val itemSlug: String,
    val audience: String,
    val active: Boolean = true,
)

/** A support / impersonation / report request; verified accounts are queued first server-side. */
data class PremiumSupportRequest(
    val id: String,
    val category: String,
    val subject: String,
    val status: String,
    val priority: Int = 1,
    val createdAt: String? = null,
)

interface VerifiedPlusService {
    fun available(): Boolean = false

    fun myAccount(): StoreResult<VerifiedPlusAccount> =
        StoreResult.Unavailable("Verified+ is not available in this build")

    fun publisherAnalytics(handle: String): StoreResult<PublisherAnalytics> =
        StoreResult.Unavailable("Publisher analytics are not available in this build")

    fun myPremiumProfile(): StoreResult<PublisherPremiumProfile> =
        StoreResult.Unavailable("Premium profile is not available in this build")

    /** Public premium profile for a publisher handle (banner/theme/skills/links), if visible. */
    fun publicPremiumProfile(handle: String): StoreResult<PublisherPremiumProfile?> =
        StoreResult.Unavailable("Public premium profiles are not available")
    /** Published announcements for a publisher handle, newest first. */
    fun publicAnnouncements(handle: String): StoreResult<List<PublisherAnnouncement>> =
        StoreResult.Unavailable("Public announcements are not available")
    fun savePremiumProfile(profile: PublisherPremiumProfile): StoreResult<Unit> =
        StoreResult.Unavailable("Premium profile editing is not available in this build")

    fun requestVerification(
        role: VerifiedPlusRole,
        evidence: List<String>,
    ): StoreResult<String> =
        StoreResult.Unavailable("Verification requests are not available in this build")

    fun adminRequests(): StoreResult<List<VerificationReviewRequest>> =
        StoreResult.Unavailable("Verification review is not available in this build")

    fun adminReviewRequest(id: String, approved: Boolean, note: String? = null): StoreResult<Unit> =
        StoreResult.Unavailable("Verification review is not available in this build")

    fun adminGrantEntitlement(userId: String, featureKey: String, expiresAt: String? = null): StoreResult<String> =
        StoreResult.Unavailable("Entitlement management is not available in this build")

    fun adminRevokeEntitlement(id: String, note: String? = null): StoreResult<Unit> =
        StoreResult.Unavailable("Entitlement management is not available in this build")

    /** Active and historical grants for a selected publisher; the implementation must enforce moderator access. */
    fun adminEntitlements(userId: String): StoreResult<List<PublisherEntitlement>> =
        StoreResult.Unavailable("Verified+ entitlement lookup is not available in this build")


    fun publisherApiKeys(): StoreResult<List<PublisherApiKey>> =
        StoreResult.Unavailable("Publisher API keys are not available in this build")

    fun createPublisherApiKey(name: String, scopes: List<String>, expiresAt: String? = null): StoreResult<CreatedPublisherApiKey> =
        StoreResult.Unavailable("Publisher API keys are not available in this build")

    fun revokePublisherApiKey(id: String): StoreResult<Boolean> =
        StoreResult.Unavailable("Publisher API keys are not available in this build")

    fun featuredItems(): StoreResult<List<PublisherFeaturedItem>> =
        StoreResult.Unavailable("Featured content is not available in this build")

    fun addFeaturedItem(itemType: String, itemId: String, position: Int): StoreResult<Unit> =
        StoreResult.Unavailable("Featured content is not available in this build")

    fun removeFeaturedItem(id: String): StoreResult<Unit> =
        StoreResult.Unavailable("Featured content is not available in this build")

    fun publisherAnnouncements(): StoreResult<List<PublisherAnnouncement>> =
        StoreResult.Unavailable("Publisher announcements are not available in this build")

    fun savePublisherAnnouncement(
        id: String?, title: String, body: String, linkUrl: String?, scheduledAt: String?,
    ): StoreResult<Unit> =
        StoreResult.Unavailable("Publisher announcements are not available in this build")

    fun setPublisherAnnouncementActive(id: String, active: Boolean): StoreResult<Unit> =
        StoreResult.Unavailable("Publisher announcements are not available in this build")

    fun verifiedCollections(): StoreResult<List<VerifiedCollection>> =
        StoreResult.Unavailable("Verified collections are not available in this build")

    fun createVerifiedCollection(title: String, description: String, visibility: String): StoreResult<String> =
        StoreResult.Unavailable("Verified collections are not available in this build")

    fun deleteVerifiedCollection(id: String): StoreResult<Unit> =
        StoreResult.Unavailable("Verified collections are not available in this build")

    fun addVerifiedCollectionItem(collectionId: String, projectId: String, position: Int): StoreResult<Unit> =
        StoreResult.Unavailable("Collection items are not available in this build")

    fun removeVerifiedCollectionItem(collectionId: String, projectId: String): StoreResult<Unit> =
        StoreResult.Unavailable("Collection items are not available in this build")

    fun publisherTeams(): StoreResult<List<PublisherTeam>> =
        StoreResult.Unavailable("Team management is not available in this build")

    fun createPublisherTeam(name: String, slug: String): StoreResult<String> =
        StoreResult.Unavailable("Team creation is not available in this build")

    fun teamInvitations(): StoreResult<List<PublisherTeamInvitation>> =
        StoreResult.Unavailable("Team invitations are not available in this build")

    fun inviteTeamMember(teamId: String, userId: String, role: String): StoreResult<String> =
        StoreResult.Unavailable("Team management is not available in this build")

    fun respondTeamInvitation(invitationId: String, accept: Boolean): StoreResult<Boolean> =
        StoreResult.Unavailable("Team invitations are not available in this build")

    fun removeTeamMember(teamId: String, userId: String): StoreResult<Boolean> =
        StoreResult.Unavailable("Team management is not available in this build")

    fun setTeamProject(teamId: String, projectId: String, permission: String): StoreResult<Unit> =
        StoreResult.Unavailable("Team project management is not available in this build")
    fun teamMembers(teamId: String): StoreResult<List<PublisherTeamMember>> = StoreResult.Unavailable("Team member listing is not available")
    fun setTeamMemberRole(teamId: String, userId: String, role: String): StoreResult<Boolean> = StoreResult.Unavailable("Team role management is not available")
    fun teamAudit(teamId: String, limit: Int = 50): StoreResult<List<PublisherTeamAuditEntry>> = StoreResult.Unavailable("Team audit history is not available")
    fun verifiedCollectionItems(collectionId: String): StoreResult<List<VerifiedCollectionItem>> = StoreResult.Unavailable("Collection item listing is not available")
    fun reorderVerifiedCollectionItems(collectionId: String, projectIds: List<String>): StoreResult<Boolean> = StoreResult.Unavailable("Collection ordering is not available")
    fun githubStartAuthorization(): StoreResult<String> = StoreResult.Unavailable("GitHub integration is not available")
    fun githubRepositories(): StoreResult<List<GitHubRepository>> = StoreResult.Unavailable("GitHub repositories are not available")
    fun githubConnectRepository(repositoryId: Long, fullName: String): StoreResult<GitHubConnection> = StoreResult.Unavailable("GitHub repository connection is not available")
    fun githubConnections(): StoreResult<List<GitHubConnection>> = StoreResult.Unavailable("GitHub connections are not available")
    fun githubReleaseSnapshots(connectionId: String): StoreResult<List<GitHubReleaseSnapshot>> = StoreResult.Unavailable("GitHub release snapshots are not available")
    fun githubSyncReleases(connectionId: String): StoreResult<Int> = StoreResult.Unavailable("GitHub release sync is not available")
    fun githubApproveRelease(connectionId: String, releaseId: Long): StoreResult<Unit> = StoreResult.Unavailable("GitHub release approval is not available")
    fun githubPrepareStoreSubmission(connectionId: String, releaseId: Long, itemSlug: String, assetName: String): StoreResult<String> = StoreResult.Unavailable("GitHub Store handoff is not available")
    fun githubRevoke(): StoreResult<Boolean> = StoreResult.Unavailable("GitHub disconnect is not available")

    fun ownershipClaims(): StoreResult<List<ProjectOwnershipClaim>> =
        StoreResult.Unavailable("Ownership claims are not available in this build")

    fun adminOwnershipClaims(): StoreResult<List<ProjectOwnershipClaim>> =
        StoreResult.Unavailable("Ownership claim moderation is not available in this build")

    fun submitOwnershipClaim(projectId: String, evidence: List<String>): StoreResult<String> =
        StoreResult.Unavailable("Ownership claims are not available in this build")

    fun reviewOwnershipClaim(id: String, approved: Boolean, note: String? = null): StoreResult<Unit> =
        StoreResult.Unavailable("Ownership claim review is not available in this build")

    fun exclusivePosts(): StoreResult<List<PublisherExclusivePost>> =
        StoreResult.Unavailable("Exclusive posts are not available in this build")

    fun saveExclusivePost(
        id: String?, title: String, body: String, audience: String,
        requiredFeature: String? = null, teamId: String? = null,
    ): StoreResult<Unit> =
        StoreResult.Unavailable("Exclusive posts are not available in this build")

    fun deleteExclusivePost(id: String): StoreResult<Unit> =
        StoreResult.Unavailable("Exclusive posts are not available in this build")

    /** Materialise the core verified benefit bundle as entitlement rows. Returns active grant count. */
    fun syncVerifiedEntitlements(): StoreResult<Int> =
        StoreResult.Unavailable("Premium benefits are not available in this build")

    /** Claim this month's premium AI points (idempotent per UTC month, server ledger). */
    fun claimMonthlyAiPoints(points: Int = 500): StoreResult<PremiumAiGrant> =
        StoreResult.Unavailable("Premium AI points are not available in this build")

    /** Upload one cloud-sync blob ([kind]: settings/themes/shortcuts/templates/project_backup). */
    fun premiumSyncPut(kind: String, payloadJson: String): StoreResult<String> =
        StoreResult.Unavailable("Cloud sync is not available in this build")

    /** Download one cloud-sync blob, or null when none was uploaded yet. */
    fun premiumSyncGet(kind: String): StoreResult<PremiumSyncBlob?> =
        StoreResult.Unavailable("Cloud sync is not available in this build")

    /** Create or update the caller's pinned reply under a review of their project. */
    fun setPinnedReply(itemSlug: String, reviewAuthorId: String, body: String, pinned: Boolean = true): StoreResult<String> =
        StoreResult.Unavailable("Pinned replies are not available in this build")

    /** Pinned replies on a project, newest first. Public read. */
    fun pinnedReplies(itemSlug: String): StoreResult<List<PinnedReply>> =
        StoreResult.Unavailable("Pinned replies are not available in this build")

    /** Open or update a beta channel for one of the caller's projects. */
    fun setBetaChannel(itemSlug: String, audience: String, active: Boolean): StoreResult<Unit> =
        StoreResult.Unavailable("Beta channels are not available in this build")

    /** Whether the caller may access a publisher's beta channel for a project. */
    fun canAccessBeta(publisherId: String, itemSlug: String): StoreResult<Boolean> =
        StoreResult.Unavailable("Beta channels are not available in this build")

    /** File a support/impersonation/report request; verified accounts queue first. */
    fun createSupportRequest(category: String, subject: String, body: String): StoreResult<String> =
        StoreResult.Unavailable("Support requests are not available in this build")

    /** The caller's own support requests, newest first. */
    fun mySupportRequests(): StoreResult<List<PremiumSupportRequest>> =
        StoreResult.Unavailable("Support requests are not available in this build")

    /** Whether a handle is reserved for someone else (impersonation protection). */
    fun handleReserved(handle: String): StoreResult<Boolean> =
        StoreResult.Unavailable("Handle protection is not available in this build")

    /**
     * Record one publisher-analytics event through the analytics Edge Function, which resolves
     * the content owner server-side. [eventType]: profile_view/project_view/download.
     * [fingerprint] is a stable per-install id (hashed server-side); [eventKey] dedupes retries.
     */
    fun recordAnalyticsEvent(
        eventType: String, projectId: String?, publisherId: String?,
        fingerprint: String, eventKey: String,
    ): StoreResult<Unit> = StoreResult.Unavailable("Publisher analytics are not available in this build")

    companion object {
        val Unsupported: VerifiedPlusService = object : VerifiedPlusService {}
    }
}
