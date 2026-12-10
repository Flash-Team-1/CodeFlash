package dev.ide.store

/**
 * Moderation: the review queue, a decision on a submission, and the report queue.
 *
 * Its own port rather than more methods on [StoreSubmissionService], because the two are opposite sides of
 * the same table and only one of them is for everybody. Publishing is something any signed-in account
 * does; moderating is something an account in `store_admins` does, and a host that wires the store still
 * ships to a thousand devices where [available] is false.
 *
 * **The authority is the database, never this.** Every function behind this port re-checks
 * `store_is_admin()` in its own body and raises for anyone else, so [amIModerator] is not a permission
 * check — it is what stops a non-moderator being shown a screen whose every button would fail.
 */

/** Who sent a submission, as the queue shows them. */
data class SubmissionSubmitter(
    val userId: String,
    val handle: String? = null,
    val displayName: String? = null,
    val verified: Boolean = false,
    /**
     * Whether this publisher is banned.
     *
     * Their pending uploads still reach the queue: a ban takes their published work down, and what is
     * waiting for review is exactly what a moderator has to be able to refuse.
     */
    val banned: Boolean = false,
)

/** One file inside a submitted archive, from the manifest the submitter's IDE recorded. */
data class SubmissionFile(val path: String, val sizeBytes: Long)

/**
 * The listing a submission belongs to, as the store has it NOW.
 *
 * The proposed changes are in [PendingSubmission.listingPatch], and the reviewer is shown both: approving
 * applies the patch, so this is the only moment anyone sees the words side by side before they are public.
 */
data class SubmissionListing(
    val slug: String,
    val title: String,
    val summary: String = "",
    val description: String = "",
    val category: String = "",
    val language: String? = null,
    val tags: List<String> = emptyList(),
    /** `pending`, `approved`, `rejected` or `unpublished`. */
    val status: String = "",
    /** The listing's published icon in the public media bucket, or null while it has none. */
    val iconPath: String? = null,
    /** The listing's published screenshots, in the public media bucket. */
    val screenshots: List<String> = emptyList(),
    val installs: Int = 0,
)

/**
 * One version waiting for a decision, or one recently decided.
 *
 * [storagePath] addresses the PRIVATE uploads bucket while the version is pending, and the public
 * payloads bucket once it is approved. Which bucket a reader wants is therefore a function of [status],
 * not a second field: see [StoreModerationService.payloadUrl].
 */
data class PendingSubmission(
    val versionId: String,
    val version: String,
    val versionCode: Int = 0,
    /** `pending`, `approved`, `rejected` or `withdrawn`. */
    val status: String,
    val storagePath: String,
    val sizeBytes: Long = 0,
    val sha256: String? = null,
    val fileCount: Int = 0,
    val files: List<SubmissionFile> = emptyList(),
    val changelog: String? = null,
    val createdAt: String? = null,
    val reviewedAt: String? = null,
    /** The note a moderator left, which the submitter is shown. */
    val reviewNote: String? = null,
    /** Screenshots submitted with this version, in the PRIVATE bucket until it is approved. */
    val screenshotPaths: List<String> = emptyList(),
    /** The app icon submitted with this version, in the private bucket. Null when it shipped none. */
    val iconPath: String? = null,
    /**
     * The listing text this version proposes, by field name (`title`, `summary`, `description`,
     * `category`, `tags`). Empty when it proposes no change, which is every version from a client that
     * predates listing edits.
     */
    val listingPatch: Map<String, String> = emptyMap(),
    val submitter: SubmissionSubmitter? = null,
    val listing: SubmissionListing,
)

/** The review queue as one read: what is waiting, and the last few decisions. */
data class ReviewQueue(
    val pending: List<PendingSubmission> = emptyList(),
    val recent: List<PendingSubmission> = emptyList(),
    /** The whole queue's size, which is not `pending.size` when the read was limited. */
    val pendingCount: Int = 0,
)

/** Why something was reported, and what it was. */
data class ReportedContent(
    val reportId: String,
    val reason: String,
    /** What the reporter typed, when they typed anything. */
    val detail: String? = null,
    val createdAt: String? = null,
    val itemSlug: String? = null,
    val itemTitle: String? = null,
    /** True when the whole project was flagged; false when one review was. */
    val isItemReport: Boolean = false,
    /** The flagged review's author, for a review report. Identifies the review together with the slug. */
    val reviewAuthorId: String? = null,
    val reviewStars: Int = 0,
    val reviewText: String? = null,
    /** `visible` or `hidden`, so the action can say Hide or Restore. */
    val reviewStatus: String? = null,
    /** The reported project's listing state (`approved`, `unlisted`, `removed`), so the actions fit it. */
    val itemStatus: String? = null,
    /** Why an `unlisted` project is held: `archived` by a moderator, or `reports`. */
    val itemHoldKind: String? = null,
    /** How many reports are open on the project, this one included. */
    val itemOpenReports: Int = 0,
    /** True when a publisher was reported rather than a project or a review. */
    val isPublisherReport: Boolean = false,
    val publisherHandle: String? = null,
    val publisherName: String? = null,
    val publisherBanned: Boolean = false,
)

/**
 * A publisher as the Verify tab lists them.
 *
 * [verifiedUntil] is an ISO-8601 UTC time. It is null when the publisher is not verified, and also when
 * they are verified for good.
 */
data class ManagedPublisher(
    val userId: String,
    val handle: String,
    val displayName: String,
    val avatarUrl: String? = null,
    val verified: Boolean = false,
    val verifiedUntil: String? = null,
    val items: Int = 0,
)

/**
 * A verification reminder for the signed-in publisher. [dueAt] is ISO-8601 UTC; [daysLeft] is whole days.
 */
data class VerificationNotice(
    val id: String,
    val body: String,
    val dueAt: String,
    val read: Boolean,
    val verifiedUntil: String?,
    val daysLeft: Int,
)

/** The caller's own verified status: whether it holds, the date it runs to, and the days left. */
data class MyVerification(
    val verified: Boolean,
    val verifiedUntil: String?,
    val daysLeft: Int,
)

/**
 * A moderator's view of one project: what its menu offers depends on all of it.
 *
 * [status] is the listing state (`approved`, `unlisted`, `removed`, ...); [holdKind] says why an unlisted one
 * is held (`archived` or `reports`); [holdReason] is what its publisher was told. [purgeAt] is when a removed
 * one is deleted for good.
 */
data class ModeratedItem(
    val slug: String,
    val title: String,
    val status: String,
    val holdKind: String? = null,
    val holdReason: String? = null,
    val purgeAt: String? = null,
    val editorsChoice: Boolean = false,
    val publisherHandle: String? = null,
    val publisherName: String? = null,
    val publisherBanned: Boolean = false,
    val publisherVerified: Boolean = false,
    /** Its approved versions, newest first: what it can be rolled back to. */
    val versions: List<ModeratedVersion> = emptyList(),
    /** The open reports on it, oldest first. */
    val openReports: List<ModeratedReport> = emptyList(),
)

data class ModeratedVersion(val version: String, val versionCode: Int, val current: Boolean)

data class ModeratedReport(val reason: String, val detail: String? = null, val createdAt: String? = null)

/**
 * The moderation port.
 *
 * Reads and writes both need the moderator's session, so an implementation holds the account service the
 * same way [StoreSubmissionService] does.
 */
interface StoreModerationService {
    /** Whether this build has a moderation transport at all. False hides every moderation surface. */
    fun moderationAvailable(): Boolean = false

    /**
     * Whether the signed-in account is a moderator.
     *
     * False signed out, and false for a signed-in account that is not in `store_admins`. A network failure
     * is also false: not knowing is not a reason to show the screen, and the buttons would fail anyway.
     */
    fun amIModerator(): Boolean = false

    /** What is waiting, oldest first, and the last few decisions. */
    fun queue(limit: Int = 50): StoreResult<ReviewQueue> =
        StoreResult.Unavailable("Moderation is not available in this build")

    /**
     * Approve [submission] and publish it.
     *
     * Two operations in one call, in this order and no other. The archive is copied from the private
     * uploads bucket to a clean `{slug}/{version}.zip` in the public one and checked to be served, and only
     * then is the decision recorded — which repoints the row at the public path and flips its status in a
     * single statement. Flipping first would publish an item whose payload 404s on every install, and
     * would leave the submitter's uuid in a public URL.
     *
     * The screenshots and the app icon travel the same private-to-public route, and a version that ships
     * none leaves the listing's alone unless [clearIconIfMissing] says the publisher removed theirs.
     *
     * [note] is optional here: an approval that needs saying something is rare, and a rejection is where a
     * note is mandatory.
     */
    fun approve(
        submission: PendingSubmission,
        note: String? = null,
        clearIconIfMissing: Boolean = false,
    ): StoreResult<String> = StoreResult.Unavailable("Moderation is not available in this build")

    /**
     * Refuse [submission], with the reason the submitter is sent.
     *
     * The note is required, by this port and by the database: a rejection with no reason is a dead end for
     * whoever receives it, and the upload stays where it is so the record survives the decision.
     */
    fun reject(submission: PendingSubmission, note: String): StoreResult<String> =
        StoreResult.Unavailable("Moderation is not available in this build")

    /** Open reports, oldest first. */
    fun reports(limit: Int = 50): StoreResult<List<ReportedContent>> =
        StoreResult.Unavailable("Moderation is not available in this build")

    /** Hide a flagged review, or put it back. The rating average follows automatically. */
    fun setReviewHidden(itemSlug: String, authorId: String, hidden: Boolean): StoreResult<Unit> =
        StoreResult.Unavailable("Moderation is not available in this build")

    /**
     * Close a report. [actioned] when something was done about it, false when nothing needed doing.
     *
     * Separate from hiding a review on purpose: a moderator may hide one and still want the flag in the
     * queue while they decide about the account behind it.
     */
    fun resolveReport(reportId: String, actioned: Boolean): StoreResult<Unit> =
        StoreResult.Unavailable("Moderation is not available in this build")

    /** The moderator's view of project [slug], or null when there is no such project. */
    fun item(slug: String): StoreResult<ModeratedItem?> =
        StoreResult.Unavailable("Moderation is not available in this build")

    /** Put project [slug] in Editor's Choice, or take it out. */
    fun setEditorsChoice(slug: String, on: Boolean): StoreResult<String> =
        StoreResult.Unavailable("Moderation is not available in this build")

    /**
     * Archive project [slug] (off the listings, its page and installs kept), telling its publisher [reason],
     * or with [archived] false put an archived, held or removed one back in the listings.
     */
    fun archive(slug: String, archived: Boolean, reason: String?): StoreResult<String> =
        StoreResult.Unavailable("Moderation is not available in this build")

    /** Remove project [slug]: gone at once, deleted for good after the grace period. [reason] goes to its publisher. */
    fun remove(slug: String, reason: String): StoreResult<String> =
        StoreResult.Unavailable("Moderation is not available in this build")

    /** Serve project [slug]'s earlier approved version [versionCode] from now on, telling its publisher [reason]. */
    fun rollback(slug: String, versionCode: Int, reason: String): StoreResult<String> =
        StoreResult.Unavailable("Moderation is not available in this build")

    /** Ban or unban the publisher [handle]: a banned publisher's projects leave the store. */
    fun setPublisherBanned(handle: String, banned: Boolean): StoreResult<Unit> =
        StoreResult.Unavailable("Moderation is not available in this build")

    /** Give or take the verified tick of the publisher [handle]. */
    fun setPublisherVerified(handle: String, verified: Boolean): StoreResult<Unit> =
        StoreResult.Unavailable("Moderation is not available in this build")

    /**
     * Where [submission]'s archive can be fetched from, or null when this build cannot say.
     *
     * A pending archive is in a private bucket and needs the moderator's session, which is why this is a
     * URL and not a promise that anyone can open it.
     */
    fun payloadUrl(submission: PendingSubmission): String? = null

    /**
     * Download one object the moderator may read, to [intoPath].
     *
     * Serves both buckets: a pending submission's screenshots are private, and its archive is too. The
     * catalog source's own download cannot be reused because that one is anonymous and public-bucket only.
     */
    fun downloadObject(bucket: String, storagePath: String, intoPath: String): StoreResult<Unit> =
        StoreResult.Unavailable("Moderation is not available in this build")

    /** Publishers for the Verify tab, newest verifications first. Moderators only. */
    fun managedPublishers(query: String? = null, limit: Int = 100): StoreResult<List<ManagedPublisher>> =
        StoreResult.Unavailable("Moderation is not available in this build")

    /**
     * Verify [userId] for [days] ([mode] `days`), for good (`forever`), or take the verification away (`off`).
     *
     * `days` needs [days] between 1 and 3650. The database refuses anything else too.
     */
    fun setVerified(userId: String, mode: String, days: Int? = null): StoreResult<Unit> =
        StoreResult.Unavailable("Moderation is not available in this build")

    /** Reminders that are due now for the signed-in publisher, newest first. */
    fun verificationNotices(): StoreResult<List<VerificationNotice>> =
        StoreResult.Unavailable("Moderation is not available in this build")

    /** The caller's own verified status, shown on their You screen. */
    fun myVerification(): StoreResult<MyVerification?> =
        StoreResult.Unavailable("Moderation is not available in this build")

    /** Mark reminders as read so they stop showing. */
    fun markVerificationNoticesRead(ids: List<String>): StoreResult<Unit> =
        StoreResult.Unavailable("Moderation is not available in this build")

    /** The plans a publisher can buy, with their prices. */
    fun verificationPlans(): StoreResult<List<VerificationPlan>> =
        StoreResult.Unavailable("Payments are not available in this build")

    /** The signed-in publisher's own payment requests, newest first. */
    fun myPaymentRequests(limit: Int = 10): StoreResult<List<PaymentRequest>> =
        StoreResult.Unavailable("Payments are not available in this build")

    /** Send a Vodafone Cash payment for a plan, with the transfer reference. One open request at a time. */
    fun requestVerificationPayment(plan: String, reference: String): StoreResult<Unit> =
        StoreResult.Unavailable("Payments are not available in this build")

    /** Verification requests waiting for an admin, newest first. Moderators only. */
    fun renewalRequests(limit: Int = 50): StoreResult<List<RenewalRequest>> =
        StoreResult.Unavailable("Moderation is not available in this build")

    /** Mark one request as handled, so it leaves the list. Moderators only. */
    fun markRenewalHandled(id: String): StoreResult<Unit> =
        StoreResult.Unavailable("Moderation is not available in this build")

    /** Ask the admin to renew the signed-in publisher's verification. One request per week. */
    fun requestRenewal(note: String?): StoreResult<Unit> =
        StoreResult.Unavailable("Moderation is not available in this build")

    /** Every payment plan, including ones switched off. Moderators only. */
    fun adminPlans(): StoreResult<List<AdminPlan>> =
        StoreResult.Unavailable("Moderation is not available in this build")

    /** Change a plan's price, or set an offer ([listPriceEgp] is the normal price; null means no offer). Moderators only. */
    fun setPlan(code: String, priceEgp: Int, listPriceEgp: Int?, active: Boolean): StoreResult<Unit> =
        StoreResult.Unavailable("Moderation is not available in this build")

    /** Payments waiting for an admin, newest first. Moderators only. */
    fun paymentRequestsForReview(limit: Int = 50): StoreResult<List<AdminPaymentRequest>> =
        StoreResult.Unavailable("Moderation is not available in this build")

    /** Confirm a payment, which extends the buyer's verification. Moderators only. */
    fun confirmPayment(id: String): StoreResult<Unit> =
        StoreResult.Unavailable("Moderation is not available in this build")

    /** Reject a payment with a short note the buyer sees. Moderators only. */
    fun rejectPayment(id: String, note: String?): StoreResult<Unit> =
        StoreResult.Unavailable("Moderation is not available in this build")

    /** Every feature with its rollout settings. Moderators only. */
    fun adminFeatures(): StoreResult<List<AdminFeature>> =
        StoreResult.Unavailable("Moderation is not available in this build")

    /** Create or change a feature's rollout. [percent] is 0..100; [audience] is "all" or "verified"; [allowUserIds] always get it. */
    fun setFeature(key: String, enabled: Boolean, percent: Int, audience: String, allowUserIds: List<String>): StoreResult<Unit> =
        StoreResult.Unavailable("Moderation is not available in this build")

    /** Every published build, newest first. Moderators only. */
    fun adminReleases(limit: Int = 20): StoreResult<List<AdminRelease>> =
        StoreResult.Unavailable("Moderation is not available in this build")

    /** Publish a build for in-app update. [channel] is "stable" or "beta". */
    fun publishRelease(
        versionCode: Int, versionName: String, channel: String, downloadUrl: String, notes: String?,
        percent: Int, audience: String, mandatory: Boolean = false,
    ): StoreResult<Unit> =
        StoreResult.Unavailable("Moderation is not available in this build")

    /** Switch a build on or off, or change who gets it and how many. */
    fun setRelease(id: String, enabled: Boolean, percent: Int, audience: String, mandatory: Boolean? = null): StoreResult<Unit> =
        StoreResult.Unavailable("Moderation is not available in this build")

    /** Remove a build for good. Moderators only. */
    fun deleteRelease(id: String): StoreResult<Unit> =
        StoreResult.Unavailable("Moderation is not available in this build")

    /** Every plugin on the Get plugins list. Moderators only. */
    fun adminPlugins(): StoreResult<List<AdminPlugin>> =
        StoreResult.Unavailable("Moderation is not available in this build")

    /** Add a plugin to the Get plugins list, or update it when [id] is already listed. */
    fun upsertPlugin(
        id: String, name: String, version: String, downloadUrl: String,
        pageUrl: String?, tagline: String?, description: String?, publisher: String,
    ): StoreResult<Unit> =
        StoreResult.Unavailable("Moderation is not available in this build")

    /** Take a plugin off the Get plugins list. */
    fun deletePlugin(id: String): StoreResult<Unit> =
        StoreResult.Unavailable("Moderation is not available in this build")

    /** Publisher accounts for the control panel, newest first, with ban and admin state. Admins only. */
    fun adminUsers(query: String? = null, limit: Int = 100): StoreResult<List<AdminUser>> =
        StoreResult.Unavailable("Moderation is not available in this build")

    /** Ban or unban a publisher. A banned publisher cannot publish. Admins only. */
    fun setBanned(userId: String, banned: Boolean): StoreResult<Unit> =
        StoreResult.Unavailable("Moderation is not available in this build")

    /** Give admin access to a publisher, or remove it. Admins only. */
    fun setAdmin(userId: String, admin: Boolean): StoreResult<Unit> =
        StoreResult.Unavailable("Moderation is not available in this build")

    /** Every store item for the control panel, newest first, optionally filtered by title or slug. Admins only. */
    fun adminItems(query: String? = null, limit: Int = 100): StoreResult<List<AdminStoreItem>> =
        StoreResult.Unavailable("Moderation is not available in this build")

    /** Set an item's status: "approved", "unpublished" or "rejected". Admins only. */
    fun setItemStatus(itemId: String, status: String): StoreResult<Unit> =
        StoreResult.Unavailable("Moderation is not available in this build")

    /** Delete a store item for good. Admins only. */
    fun deleteItem(itemId: String): StoreResult<Unit> =
        StoreResult.Unavailable("Moderation is not available in this build")

    /** The newest admin actions, newest first. Admins only. */
    fun actionLog(limit: Int = 100): StoreResult<List<AdminLogEntry>> =
        StoreResult.Unavailable("Moderation is not available in this build")

    /**
     * Send a notice. [audience] is "all", "verified" or "user"; "user" takes the publisher's [handle].
     * Admins only.
     */
    fun sendAnnouncement(
        title: String,
        body: String,
        level: String,
        audience: String,
        handle: String?,
        link: String?,
    ): StoreResult<Unit> = StoreResult.Unavailable("Moderation is not available in this build")

    /** Every notice with its read count, newest first. Admins only. */
    fun announcements(limit: Int = 50): StoreResult<List<StoreAnnouncement>> =
        StoreResult.Unavailable("Moderation is not available in this build")

    /** Switch a notice on or off without deleting it. Admins only. */
    fun setAnnouncementActive(id: String, active: Boolean): StoreResult<Unit> =
        StoreResult.Unavailable("Moderation is not available in this build")

    /** The notices meant for the signed-in account that it has not read yet. */
    fun myAnnouncements(limit: Int = 20): StoreResult<List<StoreAnnouncement>> =
        StoreResult.Unavailable("Moderation is not available in this build")

    /** Record that the signed-in account has read a notice, so it is not pulled again. */
    fun markAnnouncementRead(id: String): StoreResult<Unit> =
        StoreResult.Unavailable("Moderation is not available in this build")

    /** The features on for this caller, by key. [device] stands in for the account when nobody is signed in. */
    fun myFeatures(device: String?): StoreResult<Map<String, Boolean>> =
        StoreResult.Unavailable("Moderation is not available in this build")

    /** The newest build this caller is offered, or null when there is none. The caller checks it is newer than the running one. */
    fun latestUpdate(device: String?, installedVersionCode: Int? = null): StoreResult<AppUpdate?> =
        StoreResult.Unavailable("Moderation is not available in this build")

    companion object {
        val Unsupported: StoreModerationService = object : StoreModerationService {}
    }
}

/** One plan as an admin sees it: its price, its offer price, and whether buyers can see it. */
data class AdminPlan(
    val code: String,
    val days: Int?,
    val priceEgp: Int,
    val listPriceEgp: Int?,
    val active: Boolean,
)

/** A payment waiting for an admin, with who sent it and the transfer reference. */
data class AdminPaymentRequest(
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
data class AdminFeature(
    val key: String,
    val enabled: Boolean,
    val percent: Int,
    val audience: String,
    val allowUserIds: List<String>,
)

/** A published build as an admin sees it. */
data class AdminRelease(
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
data class AdminPlugin(
    val id: String,
    val name: String,
    val version: String,
    val downloadUrl: String,
    val pageUrl: String?,
    val tagline: String,
    val description: String,
)

/** A publisher account as the control panel sees it. */
data class AdminUser(
    val userId: String,
    val handle: String,
    val displayName: String,
    val verified: Boolean,
    val banned: Boolean,
    val isAdmin: Boolean,
    val joinedAt: String,
)

/** A store item as the control panel sees it. */
data class AdminStoreItem(
    val id: String,
    val title: String,
    val slug: String,
    val kind: String,
    val status: String,
    val featured: Boolean,
    val installs: Int,
    val publisher: String,
)

/** One admin action in the log. [actor] is the admin's handle. */
data class AdminLogEntry(
    val id: String,
    val action: String,
    val target: String,
    val detail: String,
    val at: String,
    val actor: String,
)

/** A notice from the admins. [reads] and [target] are filled for the admin list; a user's own pull leaves them empty. */
data class StoreAnnouncement(
    val id: String,
    val title: String,
    val body: String,
    val level: String,
    val audience: String = "",
    val target: String = "",
    val link: String = "",
    val active: Boolean = true,
    val createdAt: String = "",
    val reads: Int = 0,
)

/** A build the app can offer as an update. [delta] is set only when the caller already runs [AppDelta.baseVersionCode]. */
data class AppUpdate(
    val versionCode: Int,
    val versionName: String,
    val channel: String,
    val downloadUrl: String,
    val notes: String?,
    val mandatory: Boolean = false,
    val fullSha256: String? = null,
    val fullSize: Long = 0L,
    val delta: AppDelta? = null,
)

/** A patch that turns the installed build [baseVersionCode] into the offered one. Applied on the device, then checked against [AppUpdate.fullSha256]. */
data class AppDelta(
    val url: String,
    val size: Long,
    val baseVersionCode: Int,
)

/** A publisher's request for verification, waiting for an admin. */
data class RenewalRequest(
    val id: String,
    val userId: String,
    val handle: String,
    val displayName: String,
    val note: String?,
    val createdAt: String,
    val verified: Boolean,
    val verifiedUntil: String?,
)

/** One plan a publisher can buy. [days] is null for a permanent plan; [listPriceEgp] is set while an offer runs. */
data class VerificationPlan(
    val code: String,
    val days: Int?,
    val priceEgp: Int,
    val listPriceEgp: Int?,
)

/** A payment the signed-in publisher sent, and where it stands. */
data class PaymentRequest(
    val id: String,
    val planCode: String,
    val amountEgp: Int,
    val status: String,
    val adminNote: String?,
    val createdAt: String,
)
