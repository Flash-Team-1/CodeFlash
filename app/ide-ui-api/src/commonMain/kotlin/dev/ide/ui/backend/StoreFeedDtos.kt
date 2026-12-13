package dev.ide.ui.backend

/**
 * The Explore feed, at the UI seam.
 *
 * Mirrors the engine's `dev.ide.store.StoreFeed` rather than reusing it, for the same reason every other
 * `Ui*` type exists: `ide-ui` must not depend on the store transport, so a build with no store at all
 * still compiles and renders. The mapping in `StoreBackend` is mechanical.
 *
 * The server owns which sections exist, in what order, and which mode the store is in; the UI owns
 * rendering. Unknown section types never arrive here — they are dropped during parsing.
 */

/** Which of the three Explore layouts to draw. */
enum class UiStoreMode { EMPTY, SPARSE, POPULATED }

/** The thresholds at which each shelf switches on. Server-controlled; these are only absent-field defaults. */
data class UiStoreThresholds(
    val charts: Int = 10,
    val collections: Int = 12,
    val recommendations: Int = 8,
)

/**
 * What the store looks like right now.
 *
 * [publishedProjectCount] drives the header badge — the honest disclosure that stops a three-item page
 * from reading as a bug.
 */
data class UiStoreState(
    val publishedProjectCount: Int = 0,
    /** False on an instance with publishing locked down: the pitch is hidden, the catalogue stays. */
    val acceptingSubmissions: Boolean = true,
    val thresholds: UiStoreThresholds = UiStoreThresholds(),
)

/** One entry on a ranked chart. */
data class UiChartEntry(
    val rank: Int,
    /** Null for a new entrant — the design renders an arrow with no number, so this must stay nullable. */
    val previousRank: Int?,
    val item: UiStoreItem,
) {
    /** Positions gained (positive), lost (negative), 0 when flat, null for a new entrant. */
    val delta: Int? get() = previousRank?.let { it - rank }
}

/**
 * One tab of the Top charts shelf.
 *
 * [metric] names what the tab ranks on. It is server-sent rather than derived from [key] so a tab added
 * to the store does not silently label itself with a count it is not ordered by.
 */
data class UiChartTab(
    val key: String,
    val label: String,
    val entries: List<UiChartEntry>,
    val metric: String? = null,
)

/** An editorial shelf. The title is an outcome, never a category. */
data class UiStoreCollection(
    val id: String,
    val eyebrow: String,
    val title: String,
    val iconId: String? = null,
    val projectCount: Int = 0,
    /** Up to three glyph ids for the overlapping icon stack. */
    val previewIconIds: List<String> = emptyList(),
)

data class UiStorePublisher(
    val id: String,
    val handle: String? = null,
    val name: String,
    val bio: String? = null,
    val verified: Boolean = false,
    val projectCount: Int = 0,
    val installCount: Int = 0,
    val rating: Float? = null,
    val followerCount: Int = 0,
)

/**
 * One ghost shelf's progress toward switching on.
 *
 * [title] and [note] come from the shelf being gated, so a shelf added server-side shows its own copy
 * instead of a generic card. The screen keeps hand-written copy for the shelves it knows about.
 */
data class UiGhostShelf(
    val key: String,
    val have: Int,
    val need: Int,
    val title: String? = null,
    val note: String? = null,
)

/**
 * One category of the store, as the store itself defines it.
 *
 * [id] is the slug a search filters by and [title] is what a reader sees, and they are not the same
 * string: the tile that says "Android apps" filters on `android-apps`. Carrying only the title is what
 * made the browse-by-kind tiles unable to filter anything.
 */
data class UiStoreCategory(val id: String, val title: String, val count: Int = 0)

/**
 * How a shelf is drawn.
 *
 * Chosen per shelf by the server, which is what lets a new shelf arrive with a new look and no app
 * release. Anything unrecognised has already become [ROWS] by the time it reaches here.
 */
enum class UiShelfLayout { ROWS, CAROUSEL, POSTER, GRID, RANK }

/** A section of the feed. Sealed so the screen's `when` is exhaustive over what it can draw. */
sealed interface UiFeedSection {
    val id: String

    data class Ticker(override val id: String, val terms: List<String>) : UiFeedSection
    data class Featured(override val id: String, val items: List<UiStoreItem>) : UiFeedSection

    data class Charts(
        override val id: String,
        val tabs: List<UiChartTab>,
        val computedAt: String? = null,
        val title: String? = null,
    ) : UiFeedSection

    data class Collections(
        override val id: String,
        val title: String,
        val subtitle: String? = null,
        val items: List<UiStoreCollection>,
    ) : UiFeedSection

    data class Categories(
        override val id: String,
        val title: String,
        val categories: List<UiStoreCategory>,
    ) : UiFeedSection

    data class Personalized(
        override val id: String,
        val title: String,
        val subtitle: String? = null,
        val items: List<UiStoreItem>,
    ) : UiFeedSection

    data class Spotlight(override val id: String, val publisher: UiStorePublisher) : UiFeedSection

    /**
     * A merchandised shelf: a title and a list of projects, drawn the way [layout] says.
     *
     * One section type covers every server-defined shelf, so adding "Most liked" or a seasonal promotion
     * needs a row in the store's shelf registry and nothing here.
     */
    data class Shelf(
        override val id: String,
        val title: String?,
        val subtitle: String? = null,
        val eyebrow: String? = null,
        val iconId: String? = null,
        val layout: UiShelfLayout = UiShelfLayout.ROWS,
        val items: List<UiStoreItem>,
    ) : UiFeedSection

    /** The sparse state's single list: everything, newest first. */
    data class Catalogue(
        override val id: String,
        val title: String,
        val items: List<UiStoreItem>,
    ) : UiFeedSection

    /** The publish argument. [projectCount] drives the interpolated headline and its ordinal. */
    data class PublishPitch(override val id: String, val projectCount: Int) : UiFeedSection

    /** The offline scaffolds. Rows come from the bundled templates, not the feed. */
    data class Bundled(override val id: String, val items: List<UiStoreItem> = emptyList()) : UiFeedSection

    data class GhostShelves(override val id: String, val shelves: List<UiGhostShelf>) : UiFeedSection
}

/** The whole feed, in server order, already filtered to sections this build can render. */
data class UiStoreFeed(
    val mode: UiStoreMode = UiStoreMode.POPULATED,
    val state: UiStoreState = UiStoreState(),
    val sections: List<UiFeedSection> = emptyList(),
    /** True when this came from the on-disk cache rather than the network — the UI says so. */
    val fromCache: Boolean = false,
) {
    /**
     * Every item mentioned anywhere in the feed, deduplicated by id.
     *
     * For looking one up by id — following a notification, for instance — where which shelf it happened to
     * appear on is irrelevant.
     */
    val allItems: List<UiStoreItem>
        get() = sections.flatMap { section ->
            when (section) {
                is UiFeedSection.Featured -> section.items
                is UiFeedSection.Shelf -> section.items
                is UiFeedSection.Catalogue -> section.items
                is UiFeedSection.Personalized -> section.items
                is UiFeedSection.Charts -> section.tabs.flatMap { tab -> tab.entries.map { it.item } }
                is UiFeedSection.Bundled -> section.items
                else -> emptyList()
            }
        }.distinctBy { it.id }
}

/** Why a publisher withdrew a submission, as the store records it ([wire] is the database value). */
enum class UiWithdrawReason(val wire: String) {
    FIX("fix"),
    LISTING("listing"),
    SLOW("slow"),
    CHANGED_MIND("changed_mind"),
}

/**
 * Where a submission stands.
 *
 * The full set the client must render, per the empty-state handoff. Each carries a different line and a
 * different action, so collapsing any two of them would hide something the submitter needs to act on.
 */
enum class UiSubmissionStatus {
    /** In review, waiting for a human. */
    SUBMITTED,

    /** Being built on a clean machine. */
    BUILDING,

    /** The reviewer wants changes; the notes are the point. */
    CHANGES_REQUESTED,

    /** Not accepted. Carries a reason. */
    REJECTED,

    /** Live. This one dismisses the empty state, because the store now has a project. */
    PUBLISHED,
}

/** One of the signed-in account's own submissions, as the status card shows it. */
data class UiStoreSubmission(
    val itemId: String,
    val projectName: String,
    val version: String,
    val status: UiSubmissionStatus,
    /** The reviewer's note, for [UiSubmissionStatus.CHANGES_REQUESTED] and [UiSubmissionStatus.REJECTED]. */
    val note: String? = null,
)

/** Where an install has got to. Mirrors the install button's state machine. */
/**
 * The phases an install passes through.
 *
 * There is deliberately no VERIFYING: the sha256 is computed while the archive streams, so verification
 * is not a phase the user waits through, it is a condition on [DOWNLOADING] completing at all.
 */
enum class UiInstallState { DOWNLOADING, IMPORTING, INSTALLED, FAILED }

/**
 * One item's install progress.
 *
 * Keyed by item id at the call site rather than held as a single value, because several installs can run
 * at once and the design is explicit that a row must show its OWN progress — the prototype shares one
 * value across rows and production must not.
 */
data class UiInstallProgress(
    val itemId: String,
    val state: UiInstallState,
    /** 0f..1f while downloading; meaningless in the other states. */
    val fraction: Float = 0f,
    /** Why it failed, for [UiInstallState.FAILED]. */
    val message: String? = null,
    /**
     * Where the project landed, for [UiInstallState.INSTALLED]; null in every other state.
     *
     * Carried here because the button that says "Open" has to have something to open. Without it the only
     * honest thing that tap could do was nothing, and the only thing it actually did was install a second
     * copy of a project that was already on the device.
     */
    val rootPath: String? = null,
)

// ---- Store accounts ----

/**
 * The signed-in store account.
 *
 * [handle] and [displayName] come from the publisher row rather than the OAuth profile. They arrive a
 * moment after the session does, because reading that row is a second call, so an account that has only
 * just signed in legitimately has nothing but an id.
 */
data class UiStoreAccount(
    val userId: String,
    val email: String? = null,
    val handle: String? = null,
    val displayName: String? = null,
    val avatarUrl: String? = null,
    val verified: Boolean = false,
    val isAdmin: Boolean = false,
) {
    /** What to show for this account, falling back through the fields that may not be set yet. */
    val label: String get() = displayName ?: handle ?: email ?: "Signed in"
}

/**
 * Where a sign-in has got to.
 *
 * [AwaitingBrowser] is its own phase because the app genuinely cannot tell what is happening during it:
 * the user is in a browser, may take a minute, and may simply never come back. A UI that showed a
 * spinner would be claiming progress it cannot observe.
 */
enum class UiSignInPhase { SignedOut, AwaitingBrowser, Completing, SignedIn, Failed }

/** [message] carries the reason in [UiSignInPhase.Failed], for the UI to show verbatim. */
data class UiStoreAuthState(
    val phase: UiSignInPhase = UiSignInPhase.SignedOut,
    val account: UiStoreAccount? = null,
    val message: String? = null,
) {
    val signedIn: Boolean get() = account != null
}

// ---- submitting ----

/**
 * The result of packaging a project, shown before anything is uploaded.
 *
 * [excluded] is the point of this screen, not a footnote: the archive is about to be made public, and the
 * packager drops keystores, `local.properties`, `.env` and `google-services.json`. Showing what was left
 * out is how the user can tell that happened, rather than trusting it silently.
 */
data class UiPackagedProject(
    val rootPath: String,
    val fileCount: Int,
    val totalBytes: Long,
    val sha256: String,
    val excluded: List<String>,
    /** Where the built zip is; the engine uploads and deletes it. Not shown to the user. */
    val archivePath: String,
)

/**
 * One page of search results.
 *
 * Paged because the store's catalogue outgrows any single response, and a search that silently stopped at
 * its first page would be telling the reader the store holds less than it does. [hasMore] is what the
 * caller scrolls on; it is the server's answer, not a guess from the page size.
 */
data class UiStoreSearchPage(
    val items: List<UiStoreItem> = emptyList(),
    val hasMore: Boolean = false,
    /** Set when the page could not be fetched at all. The results already on screen stay. */
    val error: String? = null,
)

/** What the submit form collects. Mirrors the engine's request, minus anything the engine can derive. */
data class UiSubmissionDraft(
    val title: String = "",
    val summary: String = "",
    val description: String = "",
    val category: String = "",
    val language: String? = null,
    val tags: List<String> = emptyList(),
    val version: String = "1.0.0",
    /** Local image paths to publish with the project, at most six. */
    val screenshotPaths: List<String> = emptyList(),
    /** Set to publish a new version of an item you already own; null creates a new one. */
    val itemSlug: String? = null,
    val changelog: String? = null,
    /**
     * The project's launcher icon as image bytes, for the listing to show instead of a glyph tile.
     *
     * Filled in by the screen rather than typed: the project already has an icon, and a form that asked
     * for it again would mostly collect nothing. It arrives as bytes because most projects' icons are XML
     * that has to be rendered, and rendering needs a canvas only the UI has. Null falls back to whatever
     * raster the engine can find on disk.
     */
    val iconBytes: ByteArray? = null,
    /**
     * Whether the listing fields in this draft are an EDIT to the item named by [itemSlug].
     *
     * Set by the form once it has the listing's current text in hand, so a submission can only propose a
     * change to something it actually showed. Without it a draft whose listing failed to load would send
     * empty fields that read as "remove everything".
     */
    val listingEdits: Boolean = false,
)

/**
 * A listing the signed-in account publishes, offered by the submit screen as something to UPDATE.
 *
 * [suggestedVersion] is the engine's answer to "what goes in the version field": one step above every
 * version already sent for this item, including any still under review, because the store refuses a
 * version code it has seen before.
 */
data class UiPublishedItem(
    val slug: String,
    val title: String,
    /** `approved`, `pending`, `rejected` or `unpublished`, as the store has it. */
    val status: String,
    /** The version installable right now, or null while the first one is still under review. */
    val publishedVersion: String? = null,
    val suggestedVersion: String = "1.0.0",
    /** The listing's icon in the media bucket, or null while nothing of it is published yet. */
    val iconPath: String? = null,
    /** The listing's one-line summary, as the store has it now. */
    val summary: String = "",
    /** The listing's long description, as the store has it now. */
    val description: String = "",
    /** The category slug the listing sits under. */
    val category: String = "",
    val tags: List<String> = emptyList(),
    /** The screenshots the listing shows, as paths in the public media bucket. */
    val screenshots: List<String> = emptyList(),
    /** The publisher hid it from the store themselves, so they can show it again. */
    val hiddenByOwner: Boolean = false,
)

/**
 * The signed-in account's own profile, as the You screen shows it.
 *
 * Distinct from [UiPublisherProfile], which is a stranger's page: this one carries the fields its owner
 * can edit and the counts only its owner is shown, such as how many submissions are still in review.
 */
data class UiMyProfile(
    val handle: String,
    val displayName: String,
    val bio: String? = null,
    val location: String? = null,
    val linkUrl: String? = null,
    /** From the identity provider, so it is shown but not edited here. */
    val avatarUrl: String? = null,
    val verified: Boolean = false,
    val followers: Int = 0,
    val publishedCount: Int = 0,
    val pendingCount: Int = 0,
    val totalInstalls: Int = 0,
    val totalLikes: Int = 0,
    val averageRating: Float? = null,
    /**
     * Whether this account moderates the store.
     *
     * Drives whether a moderation entry point is drawn at all. It is not what permits anything: every
     * moderator call is re-checked against `store_admins` by the backend, so a client that set this to
     * true would gain a screen whose every button answers "you are not a moderator".
     */
    val isModerator: Boolean = false,
    /** Submissions waiting for a decision, store-wide. Zero for everyone who is not a moderator. */
    val moderationQueue: Int = 0,
)


/** Safe publisher API key metadata; the one-time secret is never included in list DTOs. */
data class UiPublisherAnalytics(
    val profileViews: Long = 0, val projectViews: Long = 0,
    val downloads: Long = 0, val uniqueDownloads: Long? = null,
)

data class UiPublisherApiKey(
    val id: String, val name: String, val scopes: List<String>,
    val lastUsedAt: String? = null, val expiresAt: String? = null,
    val revokedAt: String? = null, val createdAt: String? = null,
)

/** Returned only by the create call; UI must display the secret once and discard it. */
data class UiCreatedPublisherApiKey(
    val id: String, val secret: String, val name: String,
    val scopes: List<String>, val expiresAt: String? = null,
)

data class UiPublisherFeaturedItem(
    val id: String, val itemType: String, val itemId: String, val position: Int,
)

data class UiPublisherAnnouncement(
    val id: String, val title: String, val body: String,
    val linkUrl: String? = null, val scheduledAt: String? = null,
    val publishedAt: String? = null, val disabledAt: String? = null,
)

data class UiVerifiedCollection(
    val id: String, val title: String, val description: String, val visibility: String,
)

data class UiPublisherTeamInvitation(
    val id: String, val teamId: String, val invitedUserId: String,
    val role: String, val status: String, val createdAt: String,
)

data class UiPublisherTeam(
    val id: String, val name: String, val slug: String, val role: String,
)
data class UiPublisherTeamMember(val userId: String, val role: String, val invitedBy: String?, val joinedAt: String?)
data class UiPublisherTeamAuditEntry(val id: String, val actorId: String?, val targetUserId: String?, val action: String, val details: String, val createdAt: String)
data class UiVerifiedCollectionItem(val projectId: String, val position: Int)
data class UiGitHubRepository(val id: Long, val fullName: String, val isPrivate: Boolean, val htmlUrl: String, val defaultBranch: String)
data class UiGitHubConnection(val id: String, val repositoryFullName: String, val status: String, val lastSyncedAt: String?)
data class UiGitHubReleaseSnapshot(val id: String, val connectionId: String, val githubReleaseId: Long, val tagName: String, val releaseName: String, val htmlUrl: String, val approvalStatus: String, val preparedVersionId: String? = null)

data class UiProjectOwnershipClaim(
    val id: String, val projectId: String, val status: String,
    val createdAt: String, val reviewerNote: String? = null,
    val evidence: List<String> = emptyList(),
)

data class UiPublisherExclusivePost(
    val id: String, val title: String, val body: String, val audience: String,
    val requiredFeature: String? = null, val teamId: String? = null,
    val publishedAt: String? = null,
)

/** Premium profile fields owned by the signed-in publisher. */
data class UiVerifiedPlusProfile(
    val bannerUrl: String? = null,
    val themeKey: String = "default",
    val portfolioSlug: String? = null,
    val portfolioVisible: Boolean = false,
    val bio: String? = null,
    val skills: List<String> = emptyList(),
    val externalLinks: List<String> = emptyList(),
)

/** A pending Verified+ identity review item shown to store moderators. */
data class UiVerificationReviewRequest(
    val id: String,
    val userId: String,
    val requestedRole: String,
    val evidence: List<String>,
    val createdAt: String,
    val handle: String? = null,
    val displayName: String? = null,
)

/** One premium capability grant attached to the signed-in publisher. */
data class UiPublisherEntitlement(
    val featureKey: String,
    val grantSource: String,
    val startsAt: String,
    val expiresAt: String? = null,
    val revokedAt: String? = null,
    /** Internal revocation handle; never shown in the UI. */
    val id: String = "",
)

/** Verified+ state for the signed-in account. */
data class UiVerifiedPlusAccount(
    val verified: Boolean,
    val role: String? = null,
    val requestStatus: String? = null,
    val entitlements: List<UiPublisherEntitlement> = emptyList(),
)

/** One month's premium AI-points grant (server ledger, migration 019). */
data class UiPremiumAiGrant(val granted: Boolean, val points: Int, val period: String, val credited: Boolean)

/** One cloud-sync blob downloaded from the premium sync store. */
data class UiPremiumSyncBlob(val kind: String, val payloadJson: String, val updatedAt: String? = null)

/** A publisher's pinned reply under a review. */
data class UiPinnedReply(
    val id: String, val itemSlug: String, val reviewAuthorId: String,
    val publisherId: String, val body: String, val pinned: Boolean = true, val updatedAt: String? = null,
)

/** A support/impersonation/report request; priority 0 queues first. */
data class UiPremiumSupportRequest(
    val id: String, val category: String, val subject: String,
    val status: String, val priority: Int = 1, val createdAt: String? = null,
)

// ---- collaboration ----

data class UiCollabTeam(
    val id: String, val name: String, val slug: String, val ownerId: String,
    val myRole: String = "viewer", val memberCount: Int = 0,
)

data class UiCollabMember(
    val userId: String, val handle: String? = null, val displayName: String? = null,
    val avatarUrl: String? = null, val verified: Boolean = false, val role: String = "viewer",
) {
    val label: String get() = displayName ?: handle?.let { "@$it" } ?: userId.take(8)
}

data class UiCollabInvite(
    val id: String, val teamId: String, val teamName: String = "",
    val role: String = "editor", val status: String = "pending", val createdAt: String? = null,
)

data class UiCollabProject(
    val id: String, val teamId: String, val name: String, val slug: String? = null,
)

data class UiCollabActivity(
    val id: String, val actorId: String, val actorLabel: String = "",
    val actorAvatarUrl: String? = null, val actorVerified: Boolean = false,
    val action: String, val filePath: String? = null, val detail: String? = null,
    val createdAt: String? = null,
)

data class UiCollabPresence(
    val userId: String, val handle: String? = null, val displayName: String? = null,
    val avatarUrl: String? = null, val verified: Boolean = false,
    val filePath: String? = null, val cursor: Int = -1,
    val selectionStart: Int = -1, val selectionEnd: Int = -1, val colorIndex: Int = 0,
) {
    val label: String get() = displayName ?: handle?.let { "@$it" } ?: userId.take(8)
}

data class UiCollabOp(
    val opId: String, val projectId: String, val filePath: String,
    val authorId: String, val authorHandle: String? = null, val authorName: String? = null,
    val authorAvatarUrl: String? = null, val authorVerified: Boolean = false,
    val baseVersion: Long = 0, val version: Long = 0, val lamport: Long = 0,
    val rangeStart: Int, val rangeEnd: Int, val inserted: String, val createdAtMs: Long = 0,
) {
    val authorLabel: String get() = authorName ?: authorHandle?.let { "@$it" } ?: authorId.take(8)
}

data class UiCollabFileEvent(
    val id: String, val kind: String, val filePath: String, val newPath: String? = null,
    val authorId: String, val authorLabel: String = "", val authorAvatarUrl: String? = null,
)

// ---- moderation ----

/**
 * The moderation surface's DTOs.
 *
 * They mirror the engine's `dev.ide.store.*` moderation types for the same reason every other `Ui*` type
 * does: the UI must not depend on the store transport, so a build with no store still compiles.
 */

/** Who sent a submission. */
data class UiSubmissionSubmitter(
    val userId: String,
    val handle: String? = null,
    val displayName: String? = null,
    val verified: Boolean = false,
    /** Their published work is already down; what is still in the queue is what a moderator must refuse. */
    val banned: Boolean = false,
) {
    val label: String get() = displayName ?: handle?.let { "@" + it } ?: userId.take(8)
}

/** One file in a submitted archive, from the manifest the submitter's IDE recorded. */
data class UiSubmissionFile(val path: String, val sizeBytes: Long)

/** The listing a submission belongs to, as the store has it now. */
data class UiSubmissionListing(
    val slug: String,
    val title: String,
    val summary: String = "",
    val description: String = "",
    val category: String = "",
    val language: String? = null,
    val tags: List<String> = emptyList(),
    val status: String = "",
    val iconPath: String? = null,
    val screenshots: List<String> = emptyList(),
    val installs: Int = 0,
)

/** One field a submission proposes to change, with what the listing says now beside it. */
data class UiListingEdit(val field: String, val current: String, val proposed: String)

/**
 * One submission in the review queue.
 *
 * [edits] is already reduced to the fields that actually differ from the live listing, because the only
 * question a reviewer has about a proposed edit is what changes.
 */
data class UiPendingSubmission(
    val versionId: String,
    val version: String,
    /** `pending`, `approved`, `rejected` or `withdrawn`. */
    val status: String,
    val sizeBytes: Long = 0,
    val sha256: String? = null,
    val fileCount: Int = 0,
    val files: List<UiSubmissionFile> = emptyList(),
    val changelog: String? = null,
    val submittedAtMs: Long = 0L,
    val reviewNote: String? = null,
    /** Screenshots submitted with this version. Private until it is approved, so they need the session. */
    val screenshotPaths: List<String> = emptyList(),
    val iconPath: String? = null,
    val edits: List<UiListingEdit> = emptyList(),
    val submitter: UiSubmissionSubmitter? = null,
    val listing: UiSubmissionListing,
)

/** Where a review copy of a submission landed ([rootPath], a project), or why there is none. Exactly one is set. */
data class UiSubmissionCheckout(val rootPath: String? = null, val message: String? = null)

/** What is waiting, and the last few decisions. */
data class UiModerationQueue(
    val pending: List<UiPendingSubmission> = emptyList(),
    val recent: List<UiPendingSubmission> = emptyList(),
    /** The whole queue, which is not `pending.size` when the read was limited. */
    val pendingCount: Int = 0,
    val loading: Boolean = false,
    /** Set when the queue could not be read; shown verbatim. */
    val error: String? = null,
)

/** One open report, with the content it is about. */
data class UiReportedContent(
    val reportId: String,
    val reason: String,
    val detail: String? = null,
    val itemSlug: String? = null,
    val itemTitle: String? = null,
    /** True when a whole project was flagged, false when one review was. */
    val isItemReport: Boolean = false,
    val reviewAuthorId: String? = null,
    val reviewStars: Int = 0,
    val reviewText: String? = null,
    /** True when the review has already been hidden, so the action reads Restore rather than Hide. */
    val reviewHidden: Boolean = false,
    /** The reported project's listing state, so its actions fit it. Null for a publisher report. */
    val itemState: UiListingState? = null,
    /** How many reports are open on the project, this one included. */
    val itemOpenReports: Int = 0,
    /** True when a publisher was reported rather than a project or a review. */
    val isPublisherReport: Boolean = false,
    val publisherHandle: String? = null,
    val publisherName: String? = null,
    val publisherBanned: Boolean = false,
)

/** One publisher on the Verify tab. [verifiedUntil] is an ISO time; null when not verified or verified for good. */
data class UiManagedPublisher(
    val userId: String,
    val handle: String,
    val displayName: String,
    val avatarUrl: String? = null,
    val verified: Boolean = false,
    val verifiedUntil: String? = null,
    val items: Int = 0,
)

/** A verification reminder. [dueAt] and [verifiedUntil] are ISO times; [daysLeft] is whole days. */
data class UiVerificationNotice(
    val id: String,
    val body: String,
    val dueAt: String,
    val read: Boolean,
    val verifiedUntil: String?,
    val daysLeft: Int,
)

/** The caller's own verified status: whether it holds, the date it runs to, and the days left. */
data class UiMyVerification(
    val verified: Boolean,
    val verifiedUntil: String?,
    val daysLeft: Int,
)

/** The Verify tab's publishers, or the reason they could not be read. */
data class UiPublisherPage(
    val publishers: List<UiManagedPublisher> = emptyList(),
    val error: String? = null,
)

/** [message] is shown verbatim on failure: the backend's quota and validation messages are user-facing. */
data class UiSubmitResult(
    val success: Boolean,
    val message: String,
    val submission: UiStoreSubmission? = null,
)

// ---- ratings and reviews ----

/** How the review list is ordered. */
enum class UiReviewSort { HELPFUL, RECENT }

/**
 * One review.
 *
 * [authorName] is null for a reviewer who has never published: the display name lives on the publisher
 * row, so the UI shows a neutral label rather than inventing one from an id.
 */
data class UiStoreReview(
    val authorId: String,
    val authorName: String? = null,
    val authorHandle: String? = null,
    val verified: Boolean = false,
    val stars: Int,
    val review: String? = null,
    val helpful: Int = 0,
    val votedByMe: Boolean = false,
    val appVersion: String? = null,
    val itemVersion: String? = null,
    /** Epoch millis, resolved by the engine; 0 when the backend sent nothing parseable. */
    val postedAtMs: Long = 0L,
    /** The publisher's answer to this review. */
    val reply: String? = null,
    val mine: Boolean = false,
)

/**
 * A newer version of a project installed from the store.
 *
 * [installedVersion] is what this device installed; [item] is the listing as the store has it now, carrying
 * [availableVersion]. [rootPath] is the folder the install lives in.
 */
/** One published version of a store project and its release notes, newest first in a list. */
data class UiVersionNote(
    val version: String,
    val versionCode: Int,
    /** Null when the publisher wrote none for this version. */
    val changelog: String? = null,
    /** ISO 8601, when the version went live; the UI renders it relative ("3 days ago"). */
    val publishedAt: String? = null,
)

data class UiStoreUpdate(
    val item: UiStoreItem,
    val installedVersion: String?,
    val availableVersion: String?,
    val rootPath: String,
)

/**
 * What the user changed in an installed store project since it was installed, by project-relative path.
 *
 * [modified] and [deleted] are files the store installed; an in-place update would undo those. [added] are
 * the user's own new files, which an update leaves alone. [known] is false for an install made before the
 * app kept a baseline: its changes cannot be told apart from the version itself, so it is never updated in
 * place.
 */
data class UiLocalChanges(
    val modified: List<String> = emptyList(),
    val deleted: List<String> = emptyList(),
    val added: List<String> = emptyList(),
    val known: Boolean = true,
    /** Whether the installed version's files are on this device, so the user's edits can be merged. */
    val canMerge: Boolean = false,
) {
    /** Whether an in-place update would overwrite anything the user did. */
    val blocksInPlace: Boolean get() = !known || modified.isNotEmpty() || deleted.isNotEmpty()
}

/**
 * What merging an update into an edited project did. [conflicts] are files the user has to look at: they
 * carry conflict markers where both sides changed the same lines (or, for a binary, the new version was
 * written beside theirs as `<name>.new`).
 */
data class UiStoreMergeResult(
    val success: Boolean,
    val message: String,
    val conflicts: List<String> = emptyList(),
    val rootPath: String? = null,
)

/**
 * The result of a Translate tap: the translated fields by name, or why there are none. A failure is a value
 * rather than an exception because the button has to say something either way.
 */
data class UiTranslation(
    val fields: Map<String, String> = emptyMap(),
    val error: String? = null,
)

/**
 * Everything the reviews panel draws.
 *
 * [average] and [count] come from the reviews themselves, so the headline agrees with the list beneath it;
 * the item's own rating fields are for ranking and can lag. [mine] is separate so the UI can pin the
 * reader's own review above the rest.
 */
data class UiReviewPage(
    val average: Float = -1f,
    val count: Int = 0,
    /** Stars 1..5 to how many reviews gave them; absent means zero. */
    val distribution: Map<Int, Int> = emptyMap(),
    val mine: UiStoreReview? = null,
    val reviews: List<UiStoreReview> = emptyList(),
    /** Whether asking from `reviews.size` would return more. The panel offers "show more" only then. */
    val hasMore: Boolean = false,
    val loading: Boolean = false,
    /** Set when the page could not be fetched; shown verbatim. */
    val error: String? = null,
    /** Whether the reader publishes this project, and so may answer its reviews. Decided by the backend. */
    val canReply: Boolean = false,
    /** Whether the reader is a moderator, and so may hide a review. */
    val canModerate: Boolean = false,
) {
    val hasAny: Boolean get() = count > 0 || mine != null
}

/**
 * Why something is being reported.
 *
 * A fixed set rather than free text: a moderator triaging a queue needs to sort by kind, and "other"
 * carries the detail field for everything that does not fit.
 */
enum class UiReportReason {
    MALWARE, SPAM, COPYRIGHT, INAPPROPRIATE, BROKEN, OTHER,

    /** A publisher pretending to be someone else. Offered only when reporting a publisher. */
    IMPERSONATION,
}

/** Where a project stands in the store's listings, as a moderator sees it. */
enum class UiListingState {
    LISTED,

    /** Taken off the listings by a moderator; its page, link and installs stay. */
    ARCHIVED,

    /** Off the listings because several people reported it, until a moderator looks. */
    HELD_FOR_REPORTS,

    /** Removed: gone everywhere, deleted for good after 30 days unless restored. */
    REMOVED,

    /** Not published (a draft, pending, rejected or unpublished by its publisher). */
    OTHER,
}

/**
 * A moderator's view of one project, which decides what their menu on its page offers.
 *
 * [holdReason] is what its publisher was told when it was archived or removed. [purgeAtMs] is when a removed
 * one is deleted for good.
 */
data class UiModeratedItem(
    val slug: String,
    val title: String,
    val state: UiListingState,
    val holdReason: String? = null,
    val purgeAtMs: Long? = null,
    val editorsChoice: Boolean = false,
    val publisherHandle: String? = null,
    val publisherName: String? = null,
    val publisherBanned: Boolean = false,
    val publisherVerified: Boolean = false,
    /** Its approved versions, newest first: what it can be rolled back to. */
    val versions: List<UiModeratedVersion> = emptyList(),
    val openReports: List<UiModeratedReport> = emptyList(),
)

data class UiModeratedVersion(val version: String, val versionCode: Int, val current: Boolean)

data class UiModeratedReport(val reason: String, val detail: String? = null)


// ---- publisher profiles ----

/**
 * A publisher's page.
 *
 * [averageRating] is weighted by each project's rating count, so a project with one five-star review does
 * not outweigh one with two hundred ratings. Null means nothing they published has been rated, which is a
 * different statement from an average of zero.
 */
data class UiPublisherProfile(
    val handle: String,
    val displayName: String,
    val bio: String? = null,
    val avatarUrl: String? = null,
    val location: String? = null,
    val linkUrl: String? = null,
    val verified: Boolean = false,
    val followers: Int = 0,
    val following: Boolean = false,
    /** When the publisher's account was created, ISO 8601. Null hides the "Joined" chip. */
    val joinedAt: String? = null,
    val projectCount: Int = 0,
    val totalInstalls: Int = 0,
    val totalLikes: Int = 0,
    val averageRating: Float? = null,
    val items: List<UiStoreItem> = emptyList(),
    val loading: Boolean = false,
    /** Set when the profile could not be loaded; shown verbatim. Distinct from "no such publisher". */
    val error: String? = null,
)

/** A verification request waiting for an admin. */
data class UiRenewalRequest(
    val id: String,
    val userId: String,
    val handle: String,
    val displayName: String,
    val note: String?,
    val createdAt: String,
    val verified: Boolean,
    val verifiedUntil: String?,
)

/** A plan a publisher can buy. [days] is null for a permanent plan; [listPriceEgp] is set while an offer runs. */
data class UiVerificationPlan(
    val code: String,
    val days: Int?,
    val priceEgp: Int,
    val listPriceEgp: Int?,
)

/** A payment the signed-in publisher sent, and where it stands ("pending", "confirmed" or "rejected"). */
data class UiPaymentRequest(
    val id: String,
    val planCode: String,
    val amountEgp: Int,
    val status: String,
    val adminNote: String?,
    val createdAt: String,
)

/** One plan as an admin sees it, including whether buyers can see it. */
data class UiAdminPlan(
    val code: String,
    val days: Int?,
    val priceEgp: Int,
    val listPriceEgp: Int?,
    val active: Boolean,
)

/** A payment waiting for an admin, with who sent it and the transfer reference. */
data class UiAdminPaymentRequest(
    val id: String,
    val userId: String,
    val handle: String,
    val displayName: String,
    val planCode: String,
    val amountEgp: Int,
    val reference: String,
    val status: String,
    val createdAt: String,
)

/** A feature flag as an admin sees it. */
data class UiAdminFeature(
    val key: String,
    val enabled: Boolean,
    val percent: Int,
    val audience: String,
    val allowUserIds: List<String>,
)

/** A published build as an admin sees it. */
data class UiAdminRelease(
    val id: String,
    val versionCode: Int,
    val versionName: String,
    val channel: String,
    val enabled: Boolean,
    val percent: Int,
    val audience: String,
    val downloadUrl: String,
    val notes: String?,
    val publishedAt: String,
    val mandatory: Boolean = false,
)

/** A plugin on the Get plugins list, as an admin edits it. */
data class UiAdminPlugin(
    val id: String,
    val name: String,
    val version: String,
    val downloadUrl: String,
    val pageUrl: String?,
    val tagline: String,
    val description: String,
)

/** A publisher account in the control panel, with its ban and admin state. */
data class UiAdminUser(
    val userId: String,
    val handle: String,
    val displayName: String,
    val verified: Boolean,
    val banned: Boolean,
    val isAdmin: Boolean,
    val joinedAt: String,
)

/** A store item in the control panel. */
data class UiAdminStoreItem(
    val id: String,
    val title: String,
    val slug: String,
    val kind: String,
    val status: String,
    val featured: Boolean,
    val installs: Int,
    val publisher: String,
)

/** One line of the admin action log. */
data class UiAdminLogEntry(
    val id: String,
    val action: String,
    val target: String,
    val detail: String,
    val at: String,
    val actor: String,
)

/** A notice from the admins. [reads] is filled for the admin list only. */
data class UiStoreAnnouncement(
    val id: String,
    val title: String,
    val body: String,
    /** "info", "warning" or "error". */
    val level: String,
    /** "all", "verified" or "user". Empty for a user's own pull. */
    val audience: String = "",
    /** The publisher's handle when [audience] is "user". */
    val target: String = "",
    val link: String = "",
    val active: Boolean = true,
    val createdAt: String = "",
    val reads: Int = 0,
)

/** A build the app offers as an update. */
data class UiAppUpdate(
    val versionCode: Int,
    val versionName: String,
    val channel: String,
    val downloadUrl: String,
    val notes: String?,
    val mandatory: Boolean = false,
    val fullSha256: String? = null,
    val fullSize: Long = 0L,
    val delta: UiAppDelta? = null,
)

/** A patch from the installed build [baseVersionCode] to this one. See [FileActions.fetchUpdateApk]. */
data class UiAppDelta(val url: String, val size: Long, val baseVersionCode: Int)
