package dev.ide.store.impl

import dev.ide.platform.JsonReader
import dev.ide.store.ManagedPublisher
import dev.ide.store.MyVerification
import dev.ide.store.AdminPaymentRequest
import dev.ide.store.AdminPlan
import dev.ide.store.AdminFeature
import dev.ide.store.AdminPlugin
import dev.ide.store.AdminUser
import dev.ide.store.StoreAnnouncement
import dev.ide.store.AdminStoreItem
import dev.ide.store.AdminLogEntry
import dev.ide.store.AdminRelease
import dev.ide.store.AppDelta
import dev.ide.store.AppUpdate
import dev.ide.store.PaymentRequest
import dev.ide.store.RenewalRequest
import dev.ide.store.VerificationPlan
import dev.ide.store.PendingSubmission
import dev.ide.store.ReportedContent
import dev.ide.store.ReviewQueue
import dev.ide.store.StoreModerationService
import dev.ide.store.StoreResult
import dev.ide.store.SubmissionFile
import dev.ide.store.SubmissionListing
import dev.ide.store.SubmissionSubmitter
import dev.ide.store.VerificationNotice
import dev.ide.store.impl.platform.StoreFs
import dev.ide.store.impl.platform.StoreHttp
import dev.ide.store.impl.platform.storeLog

/**
 * Moderation over PostgREST and Storage, as the signed-in moderator.
 *
 * There is no master key here and there is nowhere for one to be: every call carries the account's own
 * session, and what makes that session a moderator's is a row in `store_admins` that no client can read.
 * The functions this calls all re-check `store_is_admin()` in their bodies, so a signed-in stranger gets a
 * 403 from the database rather than being trusted by this class.
 *
 * The one thing the database cannot do is move an object between buckets, because Storage is HTTP. So
 * [approve] does that half here and hands the resulting public path to `store_review_version`, which does
 * everything else — the version flip, the screenshots, the icon and the reviewer stamp — in one
 * transaction. That split is why the order matters and why it is not negotiable: copy, verify, then
 * decide. The reverse publishes a listing whose payload is not there.
 */
class SupabaseModerationService(
    url: String,
    private val apiKey: String,
    private val accounts: SupabaseAccountService,
    connectTimeoutMs: Int = 15_000,
    readTimeoutMs: Int = 60_000,
) : StoreModerationService {

    private val http = StoreHttp(connectTimeoutMs, readTimeoutMs)
    private val base = url.trimEnd('/')
    private val configured = url.isNotBlank() && apiKey.isNotBlank()

    override fun moderationAvailable(): Boolean = configured && accounts.authAvailable()

    /**
     * Cached for the life of the session, because it is read to decide whether to draw a surface and that
     * question is asked on every visit to the profile screen. Cleared when the account changes, which is
     * the only thing that can change the answer for a given install.
     */
    private var cachedFor: String? = null
    private var cached: Boolean = false

    override fun amIModerator(): Boolean {
        if (!configured) return false
        val account = accounts.current() ?: run {
            cachedFor = null
            return false
        }
        if (cachedFor == account.userId) return cached
        val token = accounts.bearer() ?: return false
        // A network failure answers false rather than throwing: the caller is deciding whether to show a
        // screen, and "we could not ask" and "no" lead to the same screen.
        val answer = (rpc("store_am_i_admin", "{}", token) as? StoreResult.Ok)
            ?.value?.trim().equals("true", ignoreCase = true)
        cachedFor = account.userId
        cached = answer
        return answer
    }

    override fun queue(limit: Int): StoreResult<ReviewQueue> {
        val token = accounts.bearer() ?: return StoreResult.Failed("Sign in first")
        return when (val r = rpc("store_review_queue", """{"p_limit":$limit}""", token)) {
            is StoreResult.Ok -> {
                val root = JsonReader.parseOrNull(r.value)
                    ?: return StoreResult.Failed("The review queue was not valid JSON")
                StoreResult.Ok(
                    ReviewQueue(
                        pending = JsonReader.arr(JsonReader.obj(root)?.get("pending")).mapNotNull(::parseSubmission),
                        recent = JsonReader.arr(JsonReader.obj(root)?.get("recent")).mapNotNull(::parseSubmission),
                        pendingCount = JsonReader.int(root, "pendingCount"),
                    ),
                )
            }
            is StoreResult.Unavailable -> StoreResult.Unavailable(r.reason)
            is StoreResult.Failed -> StoreResult.Failed(r.message, r.status)
        }
    }

    override fun approve(
        submission: PendingSubmission,
        note: String?,
        clearIconIfMissing: Boolean,
    ): StoreResult<String> {
        val token = accounts.bearer() ?: return StoreResult.Failed("Sign in first")
        val slug = submission.listing.slug
        // Clean, version-scoped, and free of the submitter's uuid — which the private path begins with and
        // a public URL must not carry. The database refuses a path that still does.
        val publicPath = "$slug/${submission.version}.zip"

        when (val copied = copyObject(UPLOADS, submission.storagePath, PAYLOADS, publicPath, token)) {
            is StoreResult.Ok -> Unit
            is StoreResult.Unavailable -> return StoreResult.Unavailable(copied.reason)
            is StoreResult.Failed -> return StoreResult.Failed(copied.message, copied.status)
        }
        // Proof rather than assumption: an approval pointing at an unreachable object is worse than no
        // approval, because the listing then looks installable and is not. One byte settles it.
        when (val served = headPublicPayload(publicPath)) {
            is StoreResult.Ok -> Unit
            is StoreResult.Unavailable -> return StoreResult.Unavailable(served.reason)
            is StoreResult.Failed -> return StoreResult.Failed(
                "The copied payload is not being served (${served.message})", served.status,
            )
        }

        // Screenshots and the icon are best effort, individually. A published listing must never point at
        // an image that is not there, so only what actually landed is recorded; and one awkward image is
        // not a reason to refuse a project that is otherwise fine.
        //
        // Version-scoped keys, like the payload: the client caches an image by its storage path forever, so
        // v2's screenshots must not land where v1's are already cached on every device.
        val publishedShots = submission.screenshotPaths.mapIndexedNotNull { index, path ->
            val destination = "$slug/${submission.version}/shot-$index.${extensionOf(path)}"
            when (val r = copyObject(UPLOADS, path, MEDIA, destination, token)) {
                is StoreResult.Ok -> destination
                is StoreResult.Unavailable -> { storeLog("StoreModeration", "Screenshot $index not published: ${r.reason}"); null }
                is StoreResult.Failed -> { storeLog("StoreModeration", "Screenshot $index not published: ${r.message}"); null }
            }
        }

        var publishedIcon: String? = null
        // A copy that FAILED must keep the listing's current icon: a transient error is not the publisher
        // taking their icon off, and clearing one because of it is a change nobody decided.
        var keepIcon = !clearIconIfMissing
        submission.iconPath?.let { source ->
            val destination = "$slug/${submission.version}/icon.${extensionOf(source)}"
            when (val r = copyObject(UPLOADS, source, MEDIA, destination, token)) {
                is StoreResult.Ok -> { publishedIcon = destination; keepIcon = false }
                is StoreResult.Unavailable -> { storeLog("StoreModeration", "App icon not published: ${r.reason}"); keepIcon = true }
                is StoreResult.Failed -> { storeLog("StoreModeration", "App icon not published: ${r.message}"); keepIcon = true }
            }
        }

        val body = buildString {
            append('{')
            append(""""p_version":""").append(q(submission.versionId)).append(',')
            append(""""p_decision":"approve",""")
            append(""""p_note":""").append(note?.takeIf { it.isNotBlank() }?.let { q(it) } ?: "null").append(',')
            append(""""p_storage_path":""").append(q(publicPath)).append(',')
            append(""""p_screenshots":""")
                .append(if (publishedShots.isEmpty()) "null" else publishedShots.joinToString(",", "[", "]") { q(it) })
                .append(',')
            append(""""p_icon_path":""").append(publishedIcon?.let { q(it) } ?: "null").append(',')
            append(""""p_keep_icon":""").append(keepIcon)
            append('}')
        }
        return decision(body, token)
    }

    override fun reject(submission: PendingSubmission, note: String): StoreResult<String> {
        if (note.isBlank()) return StoreResult.Failed("A rejection needs a note the submitter can act on")
        val token = accounts.bearer() ?: return StoreResult.Failed("Sign in first")
        val body = """{"p_version":${q(submission.versionId)},"p_decision":"reject","p_note":${q(note)}}"""
        return decision(body, token)
    }

    /**
     * One decision RPC, and the `{ok, message}` it answers with.
     *
     * A refusal is [StoreResult.Failed] carrying the backend's own sentence: "was already approved" is
     * what a moderator sees when someone else got there first, and it is the useful thing to say.
     */
    private fun decision(body: String, token: String): StoreResult<String> =
        when (val r = rpc("store_review_version", body, token)) {
            is StoreResult.Ok -> {
                val json = JsonReader.parseOrNull(r.value)
                val message = JsonReader.str(json, "message")
                if (JsonReader.bool(json, "ok")) StoreResult.Ok(message ?: "Done")
                else StoreResult.Failed(message ?: "The store refused that decision")
            }
            is StoreResult.Unavailable -> StoreResult.Unavailable(r.reason)
            is StoreResult.Failed -> StoreResult.Failed(r.message, r.status)
        }

    override fun reports(limit: Int): StoreResult<List<ReportedContent>> {
        val token = accounts.bearer() ?: return StoreResult.Failed("Sign in first")
        return when (val r = rpc("store_report_queue", """{"p_limit":$limit}""", token)) {
            is StoreResult.Ok -> StoreResult.Ok(
                JsonReader.arr(JsonReader.parseOrNull(r.value)).mapNotNull(::parseReport),
            )
            is StoreResult.Unavailable -> StoreResult.Unavailable(r.reason)
            is StoreResult.Failed -> StoreResult.Failed(r.message, r.status)
        }
    }

    override fun setReviewHidden(itemSlug: String, authorId: String, hidden: Boolean): StoreResult<Unit> {
        val token = accounts.bearer() ?: return StoreResult.Failed("Sign in first")
        val body = """{"p_slug":${q(itemSlug)},"p_author":${q(authorId)},"p_hidden":$hidden}"""
        return unit(rpc("store_set_review_visibility", body, token))
    }

    override fun resolveReport(reportId: String, actioned: Boolean): StoreResult<Unit> {
        val token = accounts.bearer() ?: return StoreResult.Failed("Sign in first")
        return unit(rpc("store_resolve_report", """{"p_report":${q(reportId)},"p_actioned":$actioned}""", token))
    }

    override fun item(slug: String): StoreResult<dev.ide.store.ModeratedItem?> {
        val token = accounts.bearer() ?: return StoreResult.Failed("Sign in first")
        return when (val r = rpc("store_mod_item", """{"p_slug":${q(slug)}}""", token)) {
            is StoreResult.Ok -> StoreResult.Ok(parseModeratedItem(JsonReader.parseOrNull(r.value)))
            is StoreResult.Unavailable -> StoreResult.Unavailable(r.reason)
            is StoreResult.Failed -> StoreResult.Failed(r.message, r.status)
        }
    }

    override fun setEditorsChoice(slug: String, on: Boolean): StoreResult<String> =
        action("store_mod_set_editors_choice", """{"p_slug":${q(slug)},"p_on":$on}""")

    override fun archive(slug: String, archived: Boolean, reason: String?): StoreResult<String> =
        action(
            "store_mod_archive",
            """{"p_slug":${q(slug)},"p_archived":$archived,"p_reason":${reason?.let { q(it) } ?: "null"}}""",
        )

    override fun remove(slug: String, reason: String): StoreResult<String> =
        action("store_mod_remove", """{"p_slug":${q(slug)},"p_reason":${q(reason)}}""")

    override fun rollback(slug: String, versionCode: Int, reason: String): StoreResult<String> =
        action("store_mod_rollback", """{"p_slug":${q(slug)},"p_version_code":$versionCode,"p_reason":${q(reason)}}""")

    override fun setPublisherBanned(handle: String, banned: Boolean): StoreResult<Unit> {
        val token = accounts.bearer() ?: return StoreResult.Failed("Sign in first")
        return unit(rpc("store_set_publisher_banned", """{"p_handle":${q(handle)},"p_banned":$banned}""", token))
    }

    override fun setPublisherVerified(handle: String, verified: Boolean): StoreResult<Unit> {
        val token = accounts.bearer() ?: return StoreResult.Failed("Sign in first")
        return unit(rpc("store_set_publisher_verified", """{"p_handle":${q(handle)},"p_verified":$verified}""", token))
    }

    /** One moderator action RPC and the `{ok, message}` it answers with, the refusal's sentence kept as written. */
    private fun action(name: String, body: String): StoreResult<String> {
        val token = accounts.bearer() ?: return StoreResult.Failed("Sign in first")
        return when (val r = rpc(name, body, token)) {
            is StoreResult.Ok -> {
                val json = JsonReader.parseOrNull(r.value)
                val message = JsonReader.str(json, "message")
                if (JsonReader.bool(json, "ok")) StoreResult.Ok(message ?: "Done")
                else StoreResult.Failed(message ?: "The store refused that")
            }
            is StoreResult.Unavailable -> StoreResult.Unavailable(r.reason)
            is StoreResult.Failed -> StoreResult.Failed(r.message, r.status)
        }
    }

    override fun payloadUrl(submission: PendingSubmission): String? {
        if (!configured) return null
        val bucket = if (submission.status == "approved") PAYLOADS else UPLOADS
        return "$base/storage/v1/object/$bucket/${submission.storagePath}"
    }

    override fun downloadObject(bucket: String, storagePath: String, intoPath: String): StoreResult<Unit> {
        if (!configured) return StoreResult.Unavailable("No store endpoint configured")
        val token = accounts.bearer() ?: return StoreResult.Failed("Sign in first")
        val url = "$base/storage/v1/object/$bucket/$storagePath"
        var reply = http.download(url, authHeaders(token), intoPath)
        if (reply.status == 401) {
            // Same expired-session retry the JSON calls make. This one is worth making by hand because a
            // review fetches the archive after reading a queue that may be hours old.
            val fresh = accounts.reauthorize(token)
                ?: return StoreResult.Failed("Could not read that file (HTTP 401)", 401)
            reply = http.download(url, authHeaders(fresh), intoPath)
        }
        // A half-written file would decode as garbage, so it does not survive a failure; the transport
        // deletes what it could not finish writing.
        reply.error?.let { return StoreResult.Unavailable(it) }
        if (reply.status !in 200..299) {
            StoreFs.delete(intoPath)
            return StoreResult.Failed("Could not read that file (HTTP ${reply.status})", reply.status)
        }
        return StoreResult.Ok(Unit)
    }

    // ---- storage ----

    /**
     * Copy one object between buckets.
     *
     * A destination that already exists is replaced rather than refused. That case is a retry after a
     * decision that failed halfway through, and the object sitting there came from this same source — so
     * refusing would make the retry fail at the step least likely to be the problem.
     */
    private fun copyObject(
        fromBucket: String,
        sourceKey: String,
        toBucket: String,
        destinationKey: String,
        token: String,
    ): StoreResult<Unit> {
        val body = buildString {
            append('{')
            append(""""bucketId":""").append(q(fromBucket)).append(',')
            append(""""sourceKey":""").append(q(sourceKey)).append(',')
            append(""""destinationBucket":""").append(q(toBucket)).append(',')
            append(""""destinationKey":""").append(q(destinationKey))
            append('}')
        }
        val first = storagePost("/storage/v1/object/copy", body, token)
        if (first !is StoreResult.Failed || !isDuplicate(first)) return unit(first)
        // Storage answers a taken key as HTTP 400 carrying `"statusCode":"409"`, not as a 409.
        deleteObject(toBucket, destinationKey, token)
        return unit(storagePost("/storage/v1/object/copy", body, token))
    }

    private fun isDuplicate(failure: StoreResult.Failed<String>): Boolean =
        failure.status == 409 ||
            failure.message.contains("409") ||
            failure.message.contains("already exists", ignoreCase = true) ||
            failure.message.contains("Duplicate", ignoreCase = true)

    private fun deleteObject(bucket: String, key: String, token: String) {
        http.request("DELETE", "$base/storage/v1/object/$bucket/$key", authHeaders(token))
    }

    /** The public bucket serves an approved payload with no auth, so this proves what an install will see. */
    private fun headPublicPayload(publicPath: String): StoreResult<Unit> {
        val r = http.request(
            method = "GET",
            url = "$base/storage/v1/object/public/$PAYLOADS/$publicPath",
            // One byte is all the proof needed, and a 10 MB archive is not worth downloading for it.
            headers = mapOf("Range" to "bytes=0-0"),
        )
        r.error?.let { return StoreResult.Unavailable(it) }
        return if (r.status in 200..299) StoreResult.Ok(Unit) else StoreResult.Failed("HTTP ${r.status}", r.status)
    }

    private fun storagePost(path: String, body: String, token: String): StoreResult<String> =
        request("POST", "$base$path", body, token)

    // ---- transport ----

    private fun rpc(name: String, body: String, token: String): StoreResult<String> =
        request("POST", "$base/rest/v1/rpc/$name", body, token)

    private fun authHeaders(token: String): Map<String, String> =
        mapOf("apikey" to apiKey, "Authorization" to "Bearer $token")

    private fun request(method: String, url: String, body: String?, token: String): StoreResult<String> {
        if (!configured) return StoreResult.Unavailable("No store endpoint configured")
        val first = send(method, url, body, token)
        // The queue is read from a screen that can sit open for hours, so the token in hand is the one
        // most likely to have expired underneath it. One refresh and one retry, then the answer stands.
        if (first is StoreResult.Failed && first.status == 401) {
            val fresh = accounts.reauthorize(token) ?: return first
            return send(method, url, body, fresh)
        }
        return first
    }

    private fun send(method: String, url: String, body: String?, token: String): StoreResult<String> {
        val headers = buildMap {
            putAll(authHeaders(token))
            if (body != null) put("Content-Type", "application/json")
        }
        val r = http.request(method, url, headers, body)
        return when {
            r.error != null -> StoreResult.Unavailable(r.error)
            r.status in 200..299 -> StoreResult.Ok(r.body)
            // 401 is "not signed in"; 403 is "signed in and not a moderator", which the function body
            // says in as many words. Telling a signed-in moderator to sign in would be nonsense.
            r.status == 401 -> StoreResult.Failed("Sign in to moderate", r.status)
            r.status == 403 -> StoreResult.Failed(errorMessage(r.body) ?: "You are not a moderator", r.status)
            r.status == 429 || r.status >= 500 -> StoreResult.Unavailable("Store unavailable (HTTP ${r.status})")
            else -> StoreResult.Failed(errorMessage(r.body) ?: "The store rejected that", r.status)
        }
    }

    private fun errorMessage(body: String): String? {
        val j = JsonReader.parseOrNull(body) ?: return null
        return listOf("message", "error", "msg")
            .firstNotNullOfOrNull { JsonReader.str(j, it)?.takeIf { s -> s.isNotBlank() } }
    }

    override fun managedPublishers(query: String?, limit: Int): StoreResult<List<ManagedPublisher>> {
        val token = accounts.bearer() ?: return StoreResult.Failed("Sign in first")
        val search = if (query.isNullOrBlank()) "null" else q(query.trim())
        val body = """{"p_query":$search,"p_limit":$limit}"""
        return when (val r = rpc("store_admin_list_publishers", body, token)) {
            is StoreResult.Ok -> StoreResult.Ok(
                JsonReader.arr(JsonReader.parseOrNull(r.value)).mapNotNull(::parsePublisher),
            )
            is StoreResult.Unavailable -> StoreResult.Unavailable(r.reason)
            is StoreResult.Failed -> StoreResult.Failed(r.message, r.status)
        }
    }

    override fun setVerified(userId: String, mode: String, days: Int?): StoreResult<Unit> {
        val token = accounts.bearer() ?: return StoreResult.Failed("Sign in first")
        val daysJson = days?.toString() ?: "null"
        val body = """{"p_user":${q(userId)},"p_mode":${q(mode)},"p_days":$daysJson}"""
        return unit(rpc("store_admin_set_verified", body, token))
    }

    override fun verificationNotices(): StoreResult<List<VerificationNotice>> {
        val token = accounts.bearer() ?: return StoreResult.Failed("Sign in first")
        return when (val r = rpc("store_my_notifications", """{"p_limit":20}""", token)) {
            is StoreResult.Ok -> StoreResult.Ok(
                JsonReader.arr(JsonReader.parseOrNull(r.value)).mapNotNull(::parseNotice),
            )
            is StoreResult.Unavailable -> StoreResult.Unavailable(r.reason)
            is StoreResult.Failed -> StoreResult.Failed(r.message, r.status)
        }
    }

    override fun myVerification(): StoreResult<MyVerification?> {
        val token = accounts.bearer() ?: return StoreResult.Failed("Sign in first")
        return when (val r = rpc("store_my_verification", "{}", token)) {
            is StoreResult.Ok -> StoreResult.Ok(parseMyVerification(JsonReader.parseOrNull(r.value)))
            is StoreResult.Unavailable -> StoreResult.Unavailable(r.reason)
            is StoreResult.Failed -> StoreResult.Failed(r.message, r.status)
        }
    }

    override fun markVerificationNoticesRead(ids: List<String>): StoreResult<Unit> {
        val token = accounts.bearer() ?: return StoreResult.Failed("Sign in first")
        val list = ids.joinToString(",", "[", "]") { q(it) }
        return unit(rpc("store_mark_notifications_read", """{"p_ids":$list}""", token))
    }

    override fun requestRenewal(note: String?): StoreResult<Unit> {
        val token = accounts.bearer() ?: return StoreResult.Failed("Sign in first")
        val text = if (note.isNullOrBlank()) "null" else q(note.trim())
        return unit(rpc("store_request_renewal", """{"p_note":$text}""", token))
    }

    override fun renewalRequests(limit: Int): StoreResult<List<RenewalRequest>> {
        val token = accounts.bearer() ?: return StoreResult.Failed("Sign in first")
        return when (val r = rpc("store_admin_renewal_requests", """{"p_limit":$limit}""", token)) {
            is StoreResult.Ok -> StoreResult.Ok(
                JsonReader.arr(JsonReader.parseOrNull(r.value)).mapNotNull(::parseRenewal),
            )
            is StoreResult.Unavailable -> StoreResult.Unavailable(r.reason)
            is StoreResult.Failed -> StoreResult.Failed(r.message, r.status)
        }
    }

    override fun verificationPlans(): StoreResult<List<VerificationPlan>> {
        val token = accounts.bearer() ?: return StoreResult.Failed("Sign in first")
        return when (val r = rpc("store_payment_plans_list", "{}", token)) {
            is StoreResult.Ok -> StoreResult.Ok(
                JsonReader.arr(JsonReader.parseOrNull(r.value)).mapNotNull(::parsePlan),
            )
            is StoreResult.Unavailable -> StoreResult.Unavailable(r.reason)
            is StoreResult.Failed -> StoreResult.Failed(r.message, r.status)
        }
    }

    override fun myPaymentRequests(limit: Int): StoreResult<List<PaymentRequest>> {
        val token = accounts.bearer() ?: return StoreResult.Failed("Sign in first")
        return when (val r = rpc("store_my_payment_requests", """{"p_limit":$limit}""", token)) {
            is StoreResult.Ok -> StoreResult.Ok(
                JsonReader.arr(JsonReader.parseOrNull(r.value)).mapNotNull(::parsePayment),
            )
            is StoreResult.Unavailable -> StoreResult.Unavailable(r.reason)
            is StoreResult.Failed -> StoreResult.Failed(r.message, r.status)
        }
    }

    override fun requestVerificationPayment(plan: String, reference: String): StoreResult<Unit> {
        val token = accounts.bearer() ?: return StoreResult.Failed("Sign in first")
        val body = """{"p_plan":${q(plan)},"p_reference":${q(reference)}}"""
        return unit(rpc("store_request_verification_payment", body, token))
    }

    override fun markRenewalHandled(id: String): StoreResult<Unit> {
        val token = accounts.bearer() ?: return StoreResult.Failed("Sign in first")
        return unit(rpc("store_admin_handle_renewal", """{"p_id":${q(id)}}""", token))
    }

    override fun adminPlans(): StoreResult<List<AdminPlan>> {
        val token = accounts.bearer() ?: return StoreResult.Failed("Sign in first")
        return when (val r = rpc("store_admin_payment_plans", "{}", token)) {
            is StoreResult.Ok -> StoreResult.Ok(
                JsonReader.arr(JsonReader.parseOrNull(r.value)).mapNotNull(::parseAdminPlan),
            )
            is StoreResult.Unavailable -> StoreResult.Unavailable(r.reason)
            is StoreResult.Failed -> StoreResult.Failed(r.message, r.status)
        }
    }

    override fun setPlan(code: String, priceEgp: Int, listPriceEgp: Int?, active: Boolean): StoreResult<Unit> {
        val token = accounts.bearer() ?: return StoreResult.Failed("Sign in first")
        val list = listPriceEgp?.toString() ?: "null"
        val body = """{"p_code":${q(code)},"p_price":$priceEgp,"p_list_price":$list,"p_active":$active}"""
        return unit(rpc("store_admin_set_plan", body, token))
    }

    override fun paymentRequestsForReview(limit: Int): StoreResult<List<AdminPaymentRequest>> {
        val token = accounts.bearer() ?: return StoreResult.Failed("Sign in first")
        return when (val r = rpc("store_admin_payment_requests", """{"p_limit":$limit}""", token)) {
            is StoreResult.Ok -> StoreResult.Ok(
                JsonReader.arr(JsonReader.parseOrNull(r.value)).mapNotNull(::parseAdminPayment),
            )
            is StoreResult.Unavailable -> StoreResult.Unavailable(r.reason)
            is StoreResult.Failed -> StoreResult.Failed(r.message, r.status)
        }
    }

    override fun confirmPayment(id: String): StoreResult<Unit> {
        val token = accounts.bearer() ?: return StoreResult.Failed("Sign in first")
        return unit(rpc("store_admin_confirm_payment", """{"p_id":${q(id)}}""", token))
    }

    override fun rejectPayment(id: String, note: String?): StoreResult<Unit> {
        val token = accounts.bearer() ?: return StoreResult.Failed("Sign in first")
        val text = if (note.isNullOrBlank()) "null" else q(note.trim())
        return unit(rpc("store_admin_reject_payment", """{"p_id":${q(id)},"p_note":$text}""", token))
    }

    override fun adminFeatures(): StoreResult<List<AdminFeature>> {
        val token = accounts.bearer() ?: return StoreResult.Failed("Sign in first")
        return when (val r = rpc("store_admin_list_features", "{}", token)) {
            is StoreResult.Ok -> StoreResult.Ok(
                JsonReader.arr(JsonReader.parseOrNull(r.value)).mapNotNull(::parseFeature),
            )
            is StoreResult.Unavailable -> StoreResult.Unavailable(r.reason)
            is StoreResult.Failed -> StoreResult.Failed(r.message, r.status)
        }
    }

    override fun setFeature(
        key: String, enabled: Boolean, percent: Int, audience: String, allowUserIds: List<String>,
    ): StoreResult<Unit> {
        val token = accounts.bearer() ?: return StoreResult.Failed("Sign in first")
        val ids = allowUserIds.joinToString(",", "[", "]") { q(it) }
        val body = """{"p_key":${q(key)},"p_enabled":$enabled,"p_percent":$percent,"p_audience":${q(audience)},"p_allow_user_ids":$ids}"""
        return unit(rpc("store_admin_set_feature", body, token))
    }

    override fun adminReleases(limit: Int): StoreResult<List<AdminRelease>> {
        val token = accounts.bearer() ?: return StoreResult.Failed("Sign in first")
        return when (val r = rpc("store_admin_list_releases", """{"p_limit":$limit}""", token)) {
            is StoreResult.Ok -> StoreResult.Ok(
                JsonReader.arr(JsonReader.parseOrNull(r.value)).mapNotNull(::parseRelease),
            )
            is StoreResult.Unavailable -> StoreResult.Unavailable(r.reason)
            is StoreResult.Failed -> StoreResult.Failed(r.message, r.status)
        }
    }

    override fun publishRelease(
        versionCode: Int, versionName: String, channel: String, downloadUrl: String, notes: String?,
        percent: Int, audience: String, mandatory: Boolean,
    ): StoreResult<Unit> {
        val token = accounts.bearer() ?: return StoreResult.Failed("Sign in first")
        val text = if (notes.isNullOrBlank()) "null" else q(notes.trim())
        val body = """{"p_version_code":$versionCode,"p_version_name":${q(versionName)},"p_channel":${q(channel)},""" +
            """"p_download_url":${q(downloadUrl)},"p_notes":$text,"p_percent":$percent,"p_audience":${q(audience)},"p_mandatory":$mandatory}"""
        return unit(rpc("store_admin_publish_release", body, token))
    }

    override fun setRelease(id: String, enabled: Boolean, percent: Int, audience: String, mandatory: Boolean?): StoreResult<Unit> {
        val token = accounts.bearer() ?: return StoreResult.Failed("Sign in first")
        val body = """{"p_id":${q(id)},"p_enabled":$enabled,"p_percent":$percent,"p_audience":${q(audience)},"p_mandatory":$mandatory}"""
        return unit(rpc("store_admin_set_release", body, token))
    }

    override fun deleteRelease(id: String): StoreResult<Unit> {
        val token = accounts.bearer() ?: return StoreResult.Failed("Sign in first")
        return unit(rpc("store_admin_delete_release", """{"p_id":${q(id)}}""", token))
    }

    override fun adminPlugins(): StoreResult<List<AdminPlugin>> {
        val token = accounts.bearer() ?: return StoreResult.Failed("Sign in first")
        return when (val r = rpc("store_admin_list_plugins", "{}", token)) {
            is StoreResult.Ok -> StoreResult.Ok(
                JsonReader.arr(JsonReader.parseOrNull(r.value)).mapNotNull(::parsePlugin),
            )
            is StoreResult.Unavailable -> StoreResult.Unavailable(r.reason)
            is StoreResult.Failed -> StoreResult.Failed(r.message, r.status)
        }
    }

    override fun upsertPlugin(
        id: String, name: String, version: String, downloadUrl: String,
        pageUrl: String?, tagline: String?, description: String?, publisher: String,
    ): StoreResult<Unit> {
        val token = accounts.bearer() ?: return StoreResult.Failed("Sign in first")
        fun opt(s: String?) = if (s.isNullOrBlank()) "null" else q(s.trim())
        val body = """{"p_id":${q(id)},"p_name":${q(name)},"p_version":${q(version)},"p_download_url":${q(downloadUrl)},""" +
            """"p_page_url":${opt(pageUrl)},"p_tagline":${opt(tagline)},"p_description":${opt(description)},"p_publisher":${opt(publisher)}}"""
        return unit(rpc("store_admin_upsert_plugin", body, token))
    }

    override fun deletePlugin(id: String): StoreResult<Unit> {
        val token = accounts.bearer() ?: return StoreResult.Failed("Sign in first")
        return unit(rpc("store_admin_delete_plugin", """{"p_id":${q(id)}}""", token))
    }

    override fun adminUsers(query: String?, limit: Int): StoreResult<List<AdminUser>> {
        val token = accounts.bearer() ?: return StoreResult.Failed("Sign in first")
        val search = if (query.isNullOrBlank()) "null" else q(query.trim())
        return when (val r = rpc("store_admin_list_users", """{"p_query":$search,"p_limit":$limit}""", token)) {
            is StoreResult.Ok -> StoreResult.Ok(
                JsonReader.arr(JsonReader.parseOrNull(r.value)).mapNotNull(::parseAdminUser),
            )
            is StoreResult.Unavailable -> StoreResult.Unavailable(r.reason)
            is StoreResult.Failed -> StoreResult.Failed(r.message, r.status)
        }
    }

    override fun setBanned(userId: String, banned: Boolean): StoreResult<Unit> {
        val token = accounts.bearer() ?: return StoreResult.Failed("Sign in first")
        return unit(rpc("store_admin_set_banned", """{"p_user":${q(userId)},"p_banned":$banned}""", token))
    }

    override fun setAdmin(userId: String, admin: Boolean): StoreResult<Unit> {
        val token = accounts.bearer() ?: return StoreResult.Failed("Sign in first")
        return unit(rpc("store_admin_set_admin", """{"p_user":${q(userId)},"p_admin":$admin}""", token))
    }

    override fun adminItems(query: String?, limit: Int): StoreResult<List<AdminStoreItem>> {
        val token = accounts.bearer() ?: return StoreResult.Failed("Sign in first")
        val search = if (query.isNullOrBlank()) "null" else q(query.trim())
        return when (val r = rpc("store_admin_list_items", """{"p_query":$search,"p_limit":$limit}""", token)) {
            is StoreResult.Ok -> StoreResult.Ok(
                JsonReader.arr(JsonReader.parseOrNull(r.value)).mapNotNull(::parseAdminItem),
            )
            is StoreResult.Unavailable -> StoreResult.Unavailable(r.reason)
            is StoreResult.Failed -> StoreResult.Failed(r.message, r.status)
        }
    }

    override fun setItemStatus(itemId: String, status: String): StoreResult<Unit> {
        val token = accounts.bearer() ?: return StoreResult.Failed("Sign in first")
        return unit(rpc("store_admin_set_item_status", """{"p_item":${q(itemId)},"p_status":${q(status)}}""", token))
    }

    override fun deleteItem(itemId: String): StoreResult<Unit> {
        val token = accounts.bearer() ?: return StoreResult.Failed("Sign in first")
        return unit(rpc("store_admin_delete_item", """{"p_item":${q(itemId)}}""", token))
    }

    override fun actionLog(limit: Int): StoreResult<List<AdminLogEntry>> {
        val token = accounts.bearer() ?: return StoreResult.Failed("Sign in first")
        return when (val r = rpc("store_admin_list_log", """{"p_limit":$limit}""", token)) {
            is StoreResult.Ok -> StoreResult.Ok(
                JsonReader.arr(JsonReader.parseOrNull(r.value)).mapNotNull(::parseLogEntry),
            )
            is StoreResult.Unavailable -> StoreResult.Unavailable(r.reason)
            is StoreResult.Failed -> StoreResult.Failed(r.message, r.status)
        }
    }

    override fun sendAnnouncement(
        title: String, body: String, level: String, audience: String, handle: String?, link: String?,
    ): StoreResult<Unit> {
        val token = accounts.bearer() ?: return StoreResult.Failed("Sign in first")
        val handleJson = handle?.let { q(it) } ?: "null"
        val linkJson = link?.let { q(it) } ?: "null"
        val payload = """{"p_title":${q(title)},"p_body":${q(body)},"p_level":${q(level)},"p_audience":${q(audience)},"p_handle":$handleJson,"p_link":$linkJson}"""
        return unit(rpc("store_admin_send_announcement", payload, token))
    }

    override fun announcements(limit: Int): StoreResult<List<StoreAnnouncement>> {
        val token = accounts.bearer() ?: return StoreResult.Failed("Sign in first")
        return when (val r = rpc("store_admin_list_announcements", """{"p_limit":$limit}""", token)) {
            is StoreResult.Ok -> StoreResult.Ok(
                JsonReader.arr(JsonReader.parseOrNull(r.value)).mapNotNull(::parseAnnouncement),
            )
            is StoreResult.Unavailable -> StoreResult.Unavailable(r.reason)
            is StoreResult.Failed -> StoreResult.Failed(r.message, r.status)
        }
    }

    override fun setAnnouncementActive(id: String, active: Boolean): StoreResult<Unit> {
        val token = accounts.bearer() ?: return StoreResult.Failed("Sign in first")
        return unit(rpc("store_admin_set_announcement_active", """{"p_id":${q(id)},"p_active":$active}""", token))
    }

    override fun myAnnouncements(limit: Int): StoreResult<List<StoreAnnouncement>> {
        // Signed out there is nothing addressed to anyone, so that is an empty answer rather than a failure.
        val token = accounts.bearer() ?: return StoreResult.Ok(emptyList())
        return when (val r = rpc("store_my_announcements", """{"p_limit":$limit}""", token)) {
            is StoreResult.Ok -> StoreResult.Ok(
                JsonReader.arr(JsonReader.parseOrNull(r.value)).mapNotNull(::parseAnnouncement),
            )
            is StoreResult.Unavailable -> StoreResult.Unavailable(r.reason)
            is StoreResult.Failed -> StoreResult.Failed(r.message, r.status)
        }
    }

    override fun markAnnouncementRead(id: String): StoreResult<Unit> {
        val token = accounts.bearer() ?: return StoreResult.Failed("Sign in first")
        return unit(rpc("store_mark_announcement_read", """{"p_id":${q(id)}}""", token))
    }

    // These two use the signed-in account's token when there is one, so verified-only rollouts can match it.
    // Without a sign-in they fall back to the public key, which only reaches the all-users rollouts.
    override fun myFeatures(device: String?): StoreResult<Map<String, Boolean>> {
        val body = """{"p_device":${device?.let { q(it) } ?: "null"}}"""
        return when (val r = request("POST", "$base/rest/v1/rpc/store_my_features", body, accounts.bearer() ?: apiKey)) {
            is StoreResult.Ok -> StoreResult.Ok(
                JsonReader.obj(JsonReader.parseOrNull(r.value))?.mapValues { it.value == true }.orEmpty(),
            )
            is StoreResult.Unavailable -> StoreResult.Unavailable(r.reason)
            is StoreResult.Failed -> StoreResult.Failed(r.message, r.status)
        }
    }

    override fun latestUpdate(device: String?, installedVersionCode: Int?): StoreResult<AppUpdate?> {
        val body = """{"p_device":${device?.let { q(it) } ?: "null"},"p_installed":${installedVersionCode ?: "null"}}"""
        return when (val r = request("POST", "$base/rest/v1/rpc/store_latest_update_v2", body, accounts.bearer() ?: apiKey)) {
            is StoreResult.Ok -> StoreResult.Ok(parseUpdate(JsonReader.parseOrNull(r.value)))
            is StoreResult.Unavailable -> StoreResult.Unavailable(r.reason)
            is StoreResult.Failed -> StoreResult.Failed(r.message, r.status)
        }
    }

    private fun unit(result: StoreResult<String>): StoreResult<Unit> = when (result) {
        is StoreResult.Ok -> StoreResult.Ok(Unit)
        is StoreResult.Unavailable -> StoreResult.Unavailable(result.reason)
        is StoreResult.Failed -> StoreResult.Failed(result.message, result.status)
    }

    companion object {
        private const val UPLOADS = "store-uploads"
        private const val PAYLOADS = "store-payloads"
        private const val MEDIA = "store-media"

        private fun q(s: String) = SupabaseStoreSource.jsonStr(s)

        private fun extensionOf(path: String): String =
            path.substringAfterLast('.', "png").lowercase().takeIf { it.length in 1..5 } ?: "png"

        /**
         * One queue entry. A row with no version id or no listing is dropped rather than rendered
         * half-blank: it could not be acted on, and a card that cannot be acted on is worse than a gap.
         */
        internal fun parseSubmission(value: Any?): PendingSubmission? {
            val id = JsonReader.str(value, "id") ?: return null
            val listingJson = JsonReader.obj(value)?.get("item") ?: return null
            val slug = JsonReader.str(listingJson, "slug") ?: return null
            return PendingSubmission(
                versionId = id,
                version = JsonReader.str(value, "version").orEmpty(),
                versionCode = JsonReader.int(value, "versionCode"),
                status = JsonReader.str(value, "status").orEmpty(),
                storagePath = JsonReader.str(value, "storagePath").orEmpty(),
                sizeBytes = JsonReader.long(value, "sizeBytes"),
                sha256 = JsonReader.str(value, "sha256"),
                fileCount = JsonReader.int(value, "fileCount"),
                files = JsonReader.arr(JsonReader.obj(value)?.get("fileManifest")).mapNotNull { f ->
                    JsonReader.str(f, "path")?.let { SubmissionFile(it, JsonReader.long(f, "size")) }
                },
                changelog = JsonReader.str(value, "changelog"),
                createdAt = JsonReader.str(value, "createdAt"),
                reviewedAt = JsonReader.str(value, "reviewedAt"),
                reviewNote = JsonReader.str(value, "reviewNote"),
                screenshotPaths = JsonReader.strings(value, "screenshotPaths"),
                iconPath = JsonReader.str(value, "iconPath"),
                listingPatch = parsePatch(JsonReader.obj(value)?.get("listingPatch")),
                submitter = JsonReader.obj(value)?.get("submitter")?.let { s ->
                    JsonReader.str(s, "id")?.let { uid ->
                        SubmissionSubmitter(
                            userId = uid,
                            handle = JsonReader.str(s, "handle"),
                            displayName = JsonReader.str(s, "displayName"),
                            verified = JsonReader.bool(s, "verified"),
                            banned = JsonReader.bool(s, "banned"),
                        )
                    }
                },
                listing = SubmissionListing(
                    slug = slug,
                    title = JsonReader.str(listingJson, "title").orEmpty().ifBlank { slug },
                    summary = JsonReader.str(listingJson, "summary").orEmpty(),
                    description = JsonReader.str(listingJson, "description").orEmpty(),
                    category = JsonReader.str(listingJson, "category").orEmpty(),
                    language = JsonReader.str(listingJson, "language"),
                    tags = JsonReader.strings(listingJson, "tags"),
                    status = JsonReader.str(listingJson, "status").orEmpty(),
                    iconPath = JsonReader.str(listingJson, "iconPath"),
                    screenshots = JsonReader.strings(listingJson, "screenshots"),
                    installs = JsonReader.int(listingJson, "installs"),
                ),
            )
        }

        /**
         * The proposed listing text, flattened to strings.
         *
         * `tags` arrives as an array and every other key as a string, and the reviewer's card shows both as
         * one line, so joining here keeps the difference out of the UI. A key whose value is neither is
         * dropped rather than stringified into something like `[object]`.
         */
        internal fun parsePatch(value: Any?): Map<String, String> {
            val obj = JsonReader.obj(value) ?: return emptyMap()
            return buildMap {
                for ((k, v) in obj) {
                    when (v) {
                        is String -> put(k, v)
                        is List<*> -> put(k, v.filterIsInstance<String>().joinToString(", "))
                        else -> Unit
                    }
                }
            }
        }

        internal fun parseMyVerification(value: Any?): MyVerification? {
            if (value == null) return null
            return MyVerification(
                verified = JsonReader.bool(value, "verified"),
                verifiedUntil = JsonReader.str(value, "verifiedUntil"),
                daysLeft = JsonReader.int(value, "daysLeft"),
            )
        }

        internal fun parseNotice(value: Any?): VerificationNotice? {
            val id = JsonReader.str(value, "id") ?: return null
            return VerificationNotice(
                id = id,
                body = JsonReader.str(value, "body").orEmpty(),
                dueAt = JsonReader.str(value, "dueAt").orEmpty(),
                read = JsonReader.bool(value, "read"),
                verifiedUntil = JsonReader.str(value, "verifiedUntil"),
                daysLeft = JsonReader.int(value, "daysLeft"),
            )
        }

        internal fun parsePlan(value: Any?): VerificationPlan? {
            val code = JsonReader.str(value, "code") ?: return null
            return VerificationPlan(
                code = code,
                days = JsonReader.int(value, "days").takeIf { it > 0 },
                priceEgp = JsonReader.int(value, "priceEgp"),
                listPriceEgp = JsonReader.int(value, "listPriceEgp").takeIf { it > 0 },
            )
        }

        internal fun parsePayment(value: Any?): PaymentRequest? {
            val id = JsonReader.str(value, "id") ?: return null
            return PaymentRequest(
                id = id,
                planCode = JsonReader.str(value, "planCode").orEmpty(),
                amountEgp = JsonReader.int(value, "amountEgp"),
                status = JsonReader.str(value, "status").orEmpty(),
                adminNote = JsonReader.str(value, "adminNote"),
                createdAt = JsonReader.str(value, "createdAt").orEmpty(),
            )
        }

        internal fun parseRenewal(value: Any?): RenewalRequest? {
            val id = JsonReader.str(value, "id") ?: return null
            val userId = JsonReader.str(value, "userId") ?: return null
            return RenewalRequest(
                id = id,
                userId = userId,
                handle = JsonReader.str(value, "handle").orEmpty(),
                displayName = JsonReader.str(value, "displayName").orEmpty(),
                note = JsonReader.str(value, "note"),
                createdAt = JsonReader.str(value, "createdAt").orEmpty(),
                verified = JsonReader.bool(value, "verified"),
                verifiedUntil = JsonReader.str(value, "verifiedUntil"),
            )
        }

        internal fun parseAdminPlan(value: Any?): AdminPlan? {
            val code = JsonReader.str(value, "code") ?: return null
            return AdminPlan(
                code = code,
                days = JsonReader.int(value, "days").takeIf { it > 0 },
                priceEgp = JsonReader.int(value, "priceEgp"),
                listPriceEgp = JsonReader.int(value, "listPriceEgp").takeIf { it > 0 },
                active = JsonReader.bool(value, "active"),
            )
        }

        internal fun parseAdminPayment(value: Any?): AdminPaymentRequest? {
            val id = JsonReader.str(value, "id") ?: return null
            val userId = JsonReader.str(value, "userId") ?: return null
            return AdminPaymentRequest(
                id = id,
                userId = userId,
                handle = JsonReader.str(value, "handle").orEmpty(),
                displayName = JsonReader.str(value, "displayName").orEmpty(),
                planCode = JsonReader.str(value, "planCode").orEmpty(),
                amountEgp = JsonReader.int(value, "amountEgp"),
                reference = JsonReader.str(value, "reference").orEmpty(),
                status = JsonReader.str(value, "status").orEmpty(),
                createdAt = JsonReader.str(value, "createdAt").orEmpty(),
            )
        }

        internal fun parseFeature(value: Any?): AdminFeature? {
            val key = JsonReader.str(value, "key") ?: return null
            return AdminFeature(
                key = key,
                enabled = JsonReader.bool(value, "enabled"),
                percent = JsonReader.int(value, "percent"),
                audience = JsonReader.str(value, "audience").orEmpty(),
                allowUserIds = JsonReader.strings(value, "allowUserIds"),
            )
        }

        internal fun parseRelease(value: Any?): AdminRelease? {
            val id = JsonReader.str(value, "id") ?: return null
            return AdminRelease(
                id = id,
                versionCode = JsonReader.int(value, "versionCode"),
                versionName = JsonReader.str(value, "versionName").orEmpty(),
                channel = JsonReader.str(value, "channel").orEmpty(),
                enabled = JsonReader.bool(value, "enabled"),
                percent = JsonReader.int(value, "percent"),
                audience = JsonReader.str(value, "audience").orEmpty(),
                downloadUrl = JsonReader.str(value, "downloadUrl").orEmpty(),
                notes = JsonReader.str(value, "notes"),
                publishedAt = JsonReader.str(value, "publishedAt").orEmpty(),
                mandatory = JsonReader.bool(value, "mandatory"),
            )
        }

        internal fun parseAdminUser(value: Any?): AdminUser? {
            val userId = JsonReader.str(value, "userId") ?: return null
            return AdminUser(
                userId = userId,
                handle = JsonReader.str(value, "handle").orEmpty(),
                displayName = JsonReader.str(value, "displayName").orEmpty(),
                verified = JsonReader.bool(value, "verified"),
                banned = JsonReader.bool(value, "banned"),
                isAdmin = JsonReader.bool(value, "isAdmin"),
                joinedAt = JsonReader.str(value, "joinedAt").orEmpty(),
            )
        }

        internal fun parseAdminItem(value: Any?): AdminStoreItem? {
            val id = JsonReader.str(value, "id") ?: return null
            return AdminStoreItem(
                id = id,
                title = JsonReader.str(value, "title").orEmpty(),
                slug = JsonReader.str(value, "slug").orEmpty(),
                kind = JsonReader.str(value, "kind").orEmpty(),
                status = JsonReader.str(value, "status").orEmpty(),
                featured = JsonReader.bool(value, "featured"),
                installs = JsonReader.int(value, "installs"),
                publisher = JsonReader.str(value, "publisher").orEmpty(),
            )
        }

        internal fun parseLogEntry(value: Any?): AdminLogEntry? {
            val id = JsonReader.str(value, "id") ?: return null
            return AdminLogEntry(
                id = id,
                action = JsonReader.str(value, "action").orEmpty(),
                target = JsonReader.str(value, "target").orEmpty(),
                detail = JsonReader.str(value, "detail").orEmpty(),
                at = JsonReader.str(value, "at").orEmpty(),
                actor = JsonReader.str(value, "actor").orEmpty(),
            )
        }

        internal fun parseAnnouncement(value: Any?): StoreAnnouncement? {
            val id = JsonReader.str(value, "id") ?: return null
            return StoreAnnouncement(
                id = id,
                title = JsonReader.str(value, "title").orEmpty(),
                body = JsonReader.str(value, "body").orEmpty(),
                level = JsonReader.str(value, "level")?.takeIf { it.isNotBlank() } ?: "info",
                audience = JsonReader.str(value, "audience").orEmpty(),
                target = JsonReader.str(value, "target").orEmpty(),
                link = JsonReader.str(value, "link").orEmpty(),
                active = JsonReader.bool(value, "active", default = true),
                createdAt = JsonReader.str(value, "createdAt").orEmpty(),
                reads = JsonReader.int(value, "reads"),
            )
        }

        internal fun parsePlugin(value: Any?): AdminPlugin? {
            val id = JsonReader.str(value, "id") ?: return null
            return AdminPlugin(
                id = id,
                name = JsonReader.str(value, "name").orEmpty(),
                version = JsonReader.str(value, "version").orEmpty(),
                downloadUrl = JsonReader.str(value, "downloadUrl").orEmpty(),
                pageUrl = JsonReader.str(value, "pageUrl"),
                tagline = JsonReader.str(value, "tagline").orEmpty(),
                description = JsonReader.str(value, "description").orEmpty(),
            )
        }

        internal fun parseUpdate(value: Any?): AppUpdate? {
            val code = JsonReader.int(value, "versionCode")
            if (code <= 0) return null
            val url = JsonReader.str(value, "downloadUrl") ?: return null
            val deltaObj = JsonReader.obj(value)?.get("delta")
            val delta: AppDelta? = JsonReader.str(deltaObj, "url")?.let {
                AppDelta(
                    url = it,
                    size = JsonReader.int(deltaObj, "size").toLong(),
                    baseVersionCode = JsonReader.int(deltaObj, "baseVersionCode"),
                )
            }
            return AppUpdate(
                versionCode = code,
                versionName = JsonReader.str(value, "versionName").orEmpty(),
                channel = JsonReader.str(value, "channel").orEmpty(),
                downloadUrl = url,
                notes = JsonReader.str(value, "notes"),
                mandatory = JsonReader.bool(value, "mandatory"),
                fullSha256 = JsonReader.str(value, "sha256"),
                fullSize = JsonReader.int(value, "size").toLong(),
                delta = delta,
            )
        }

        internal fun parsePublisher(value: Any?): ManagedPublisher? {
            val id = JsonReader.str(value, "id") ?: return null
            val handle = JsonReader.str(value, "handle") ?: return null
            return ManagedPublisher(
                userId = id,
                handle = handle,
                displayName = JsonReader.str(value, "displayName").orEmpty(),
                avatarUrl = JsonReader.str(value, "avatarUrl"),
                verified = JsonReader.bool(value, "verified"),
                verifiedUntil = JsonReader.str(value, "verifiedUntil"),
                items = JsonReader.int(value, "items"),
            )
        }

        internal fun parseReport(value: Any?): ReportedContent? {
            val id = JsonReader.str(value, "id") ?: return null
            return ReportedContent(
                reportId = id,
                reason = JsonReader.str(value, "reason").orEmpty(),
                detail = JsonReader.str(value, "detail"),
                createdAt = JsonReader.str(value, "created_at"),
                itemSlug = JsonReader.str(value, "item_slug"),
                itemTitle = JsonReader.str(value, "item_title"),
                isItemReport = JsonReader.bool(value, "is_item_report"),
                reviewAuthorId = JsonReader.str(value, "review_author"),
                reviewStars = JsonReader.int(value, "review_stars"),
                reviewText = JsonReader.str(value, "review_text"),
                reviewStatus = JsonReader.str(value, "review_status"),
                itemStatus = JsonReader.str(value, "item_status"),
                itemHoldKind = JsonReader.str(value, "item_hold_kind"),
                itemOpenReports = JsonReader.int(value, "item_open_reports"),
                isPublisherReport = JsonReader.bool(value, "is_publisher_report"),
                publisherHandle = JsonReader.str(value, "publisher_handle"),
                publisherName = JsonReader.str(value, "publisher_name"),
                publisherBanned = JsonReader.bool(value, "publisher_banned"),
            )
        }

        /** The `store_mod_item` document, or null for a slug that names nothing. */
        internal fun parseModeratedItem(value: Any?): dev.ide.store.ModeratedItem? {
            val slug = JsonReader.str(value, "slug") ?: return null
            val publisher = JsonReader.obj(value)?.get("publisher")
            return dev.ide.store.ModeratedItem(
                slug = slug,
                title = JsonReader.str(value, "title") ?: slug,
                status = JsonReader.str(value, "status").orEmpty(),
                holdKind = JsonReader.str(value, "holdKind"),
                holdReason = JsonReader.str(value, "holdReason"),
                purgeAt = JsonReader.str(value, "purgeAt"),
                editorsChoice = JsonReader.bool(value, "editorsChoice"),
                publisherHandle = JsonReader.str(publisher, "handle"),
                publisherName = JsonReader.str(publisher, "name"),
                publisherBanned = JsonReader.bool(publisher, "banned"),
                publisherVerified = JsonReader.bool(publisher, "verified"),
                versions = JsonReader.arr(JsonReader.obj(value)?.get("versions")).mapNotNull { v ->
                    val name = JsonReader.str(v, "version") ?: return@mapNotNull null
                    dev.ide.store.ModeratedVersion(name, JsonReader.int(v, "versionCode"), JsonReader.bool(v, "current"))
                },
                openReports = JsonReader.arr(JsonReader.obj(value)?.get("openReports")).map { r ->
                    dev.ide.store.ModeratedReport(
                        reason = JsonReader.str(r, "reason").orEmpty(),
                        detail = JsonReader.str(r, "detail"),
                        createdAt = JsonReader.str(r, "createdAt"),
                    )
                },
            )
        }
    }
}
