package dev.ide.store.impl

import dev.ide.platform.JsonReader
import dev.ide.platform.JsonWriter
import dev.ide.store.PremiumAiGrant
import dev.ide.store.PremiumSyncBlob
import dev.ide.store.PinnedReply
import dev.ide.store.BetaChannel
import dev.ide.store.PremiumSupportRequest
import dev.ide.store.PublisherAnalytics
import dev.ide.store.PublisherExclusivePost
import dev.ide.store.ProjectOwnershipClaim
import dev.ide.store.PublisherTeam
import dev.ide.store.PublisherTeamInvitation
import dev.ide.store.PublisherTeamMember
import dev.ide.store.PublisherTeamAuditEntry
import dev.ide.store.VerifiedCollectionItem
import dev.ide.store.GitHubRepository
import dev.ide.store.GitHubConnection
import dev.ide.store.GitHubReleaseSnapshot



import dev.ide.store.VerifiedCollection
import dev.ide.store.PublisherAnnouncement
import dev.ide.store.PublisherFeaturedItem
import dev.ide.store.PublisherApiKey
import dev.ide.store.CreatedPublisherApiKey
import dev.ide.store.PublisherEntitlement
import dev.ide.store.PublisherPremiumProfile
import dev.ide.store.StoreResult
import dev.ide.store.VerificationRequestStatus
import dev.ide.store.VerifiedPlusAccount
import dev.ide.store.VerifiedPlusRole
import dev.ide.store.VerifiedPlusService
import dev.ide.store.VerificationReviewRequest
import dev.ide.store.impl.platform.StoreHttp

/**
 * Authenticated Verified+ transport.
 *
 * Uses the signed-in user's access token and PostgREST RLS. No service-role key is accepted
 * or stored here. Every write remains subject to database-side policy.
 */
class SupabaseVerifiedPlusService(
    url: String,
    private val apiKey: String,
    private val session: SupabaseAccountService,
    connectTimeoutMs: Int = 10_000,
    readTimeoutMs: Int = 20_000,
) : VerifiedPlusService {

    private val base = url.trimEnd('/')
    private val http = StoreHttp(connectTimeoutMs, readTimeoutMs)

    override fun available(): Boolean = base.isNotBlank() && apiKey.isNotBlank()

    override fun myAccount(): StoreResult<VerifiedPlusAccount> {
        if (!available()) return StoreResult.Unavailable("Verified+ is not configured")
        val signedIn = session.current()
            ?: return StoreResult.Failed("Sign in to view your Verified+ account", 401)
        val token = session.bearer()
            ?: return StoreResult.Failed("Your session has expired. Sign in again.", 401)

        val requests = authenticatedGet(
            "/rest/v1/cf_verification_requests" +
                "?select=requested_role,status&user_id=eq.${signedIn.userId}" +
                "&order=created_at.desc&limit=1",
            token,
        )
        if (requests !is StoreResult.Ok) return requests.asAccountFailure()

        val entitlements = authenticatedGet(
            "/rest/v1/cf_publisher_entitlements" +
                "?select=id,feature_key,grant_source,starts_at,expires_at,revoked_at" +
                "&user_id=eq.${signedIn.userId}&order=created_at.desc",
            token,
        )
        if (entitlements !is StoreResult.Ok) return entitlements.asAccountFailure()

        val request = JsonReader.arr(JsonReader.parseOrNull(requests.value)).firstOrNull()
        val requestStatus = JsonReader.str(request, "status")?.toRequestStatus()
        val role = if (requestStatus == VerificationRequestStatus.APPROVED) {
            JsonReader.str(request, "requested_role")?.toRole()
        } else null

        val grants = JsonReader.arr(JsonReader.parseOrNull(entitlements.value)).mapNotNull { row ->
            val id = JsonReader.str(row, "id") ?: return@mapNotNull null
            val feature = JsonReader.str(row, "feature_key") ?: return@mapNotNull null
            PublisherEntitlement(
                id = id,
                featureKey = feature,
                grantSource = JsonReader.str(row, "grant_source") ?: "unknown",
                startsAt = JsonReader.str(row, "starts_at") ?: "",
                expiresAt = JsonReader.str(row, "expires_at"),
                revokedAt = JsonReader.str(row, "revoked_at"),
            )
        }

        return StoreResult.Ok(
            VerifiedPlusAccount(
                verified = requestStatus == VerificationRequestStatus.APPROVED,
                role = role,
                requestStatus = requestStatus,
                entitlements = grants,
            ),
        )
    }

    override fun requestVerification(
        role: VerifiedPlusRole,
        evidence: List<String>,
    ): StoreResult<String> {
        if (!available()) return StoreResult.Unavailable("Verified+ is not configured")
        if (evidence.size > MAX_EVIDENCE_ITEMS || evidence.any { it.isBlank() || it.length > MAX_EVIDENCE_LENGTH }) {
            return StoreResult.Failed("Evidence must contain up to 10 non-empty references, each at most 2,000 characters")
        }
        val signedIn = session.current()
            ?: return StoreResult.Failed("Sign in before requesting verification", 401)
        val token = session.bearer()
            ?: return StoreResult.Failed("Your session has expired. Sign in again.", 401)

        val body = buildString {
            append("{\"user_id\":")
            append(SupabaseStoreSource.jsonStr(signedIn.userId))
            append(",\"requested_role\":")
            append(SupabaseStoreSource.jsonStr(role.wire))
            append(",\"status\":\"pending\",\"evidence\":[")
            evidence.forEachIndexed { index, item ->
                if (index > 0) append(',')
                append(SupabaseStoreSource.jsonStr(item.trim()))
            }
            append("]}")
        }

        val reply = request(
            method = "POST",
            path = "/rest/v1/cf_verification_requests?select=id",
            body = body,
            token = token,
            headers = mapOf("Prefer" to "return=representation"),
        )
        return when (reply) {
            is StoreResult.Ok -> {
                val id = JsonReader.str(JsonReader.arr(JsonReader.parseOrNull(reply.value)).firstOrNull(), "id")
                if (id.isNullOrBlank()) StoreResult.Failed("Verification request was saved but no request id was returned")
                else StoreResult.Ok(id)
            }
            is StoreResult.Unavailable -> StoreResult.Unavailable(reply.reason)
            is StoreResult.Failed -> StoreResult.Failed(reply.message, reply.status)
        }
    }

    override fun myPremiumProfile(): StoreResult<PublisherPremiumProfile> {
        val userId = session.current()?.userId ?: return StoreResult.Failed("Sign in to view your premium profile", 401)
        val token = session.bearer() ?: return StoreResult.Failed("Your session has expired. Sign in again.", 401)
        return when (val result = request("GET", "/rest/v1/cf_publisher_profiles?select=banner_url,theme_key,portfolio_slug,portfolio_visible,bio,skills,external_links&user_id=eq." + userId + "&limit=1", null, token)) {
            is StoreResult.Ok -> {
                val row = JsonReader.arr(JsonReader.parseOrNull(result.value)).firstOrNull()
                if (row == null) StoreResult.Ok(PublisherPremiumProfile()) else {
                    val obj = JsonReader.obj(row)
                    StoreResult.Ok(PublisherPremiumProfile(
                        bannerUrl = JsonReader.str(row, "banner_url"),
                        themeKey = JsonReader.str(row, "theme_key") ?: "default",
                        portfolioSlug = JsonReader.str(row, "portfolio_slug"),
                        portfolioVisible = obj?.get("portfolio_visible") as? Boolean ?: false,
                        bio = JsonReader.str(row, "bio"),
                        skills = JsonReader.arr(obj?.get("skills")).mapNotNull { it as? String },
                        externalLinks = JsonReader.arr(obj?.get("external_links")).mapNotNull { it as? String },
                    ))
                }
            }
            is StoreResult.Unavailable -> StoreResult.Unavailable(result.reason)
            is StoreResult.Failed -> StoreResult.Failed(result.message, result.status)
        }
    }

    private fun publisherIdForHandle(handle: String, token: String): String? {
        val clean = handle.trim().trimStart('@').lowercase()
        if (clean.isEmpty() || clean.any { !it.isLetterOrDigit() && it != '_' && it != '-' && it != '.' }) return null
        val result = request(
            "GET",
            "/rest/v1/store_publishers?select=id&handle=eq.$clean&limit=1",
            null, token,
        )
        if (result !is StoreResult.Ok) return null
        val row = JsonReader.arr(JsonReader.parseOrNull(result.value)).firstOrNull() ?: return null
        return JsonReader.str(row, "id")
    }

    override fun publicPremiumProfile(handle: String): StoreResult<PublisherPremiumProfile?> {
        if (!available()) return StoreResult.Unavailable("Verified+ is not configured")
        val token = session.bearer() ?: apiKey
        val userId = publisherIdForHandle(handle, token) ?: return StoreResult.Ok(null)
        return when (val result = request(
            "GET",
            "/rest/v1/cf_publisher_profiles?select=banner_url,theme_key,portfolio_slug,portfolio_visible,bio,skills,external_links&user_id=eq.$userId&portfolio_visible=eq.true&limit=1",
            null, token,
        )) {
            is StoreResult.Ok -> {
                val row = JsonReader.arr(JsonReader.parseOrNull(result.value)).firstOrNull()
                    ?: return StoreResult.Ok(null)
                val obj = JsonReader.obj(row)
                StoreResult.Ok(
                    PublisherPremiumProfile(
                        bannerUrl = JsonReader.str(row, "banner_url"),
                        themeKey = JsonReader.str(row, "theme_key") ?: "default",
                        portfolioSlug = JsonReader.str(row, "portfolio_slug"),
                        portfolioVisible = true,
                        bio = JsonReader.str(row, "bio"),
                        skills = JsonReader.arr(obj?.get("skills")).mapNotNull { it as? String },
                        externalLinks = JsonReader.arr(obj?.get("external_links"))
                            .mapNotNull { it as? String },
                    ),
                )
            }
            is StoreResult.Unavailable -> StoreResult.Unavailable(result.reason)
            is StoreResult.Failed -> StoreResult.Failed(result.message, result.status)
        }
    }

    override fun publicAnnouncements(handle: String): StoreResult<List<PublisherAnnouncement>> {
        if (!available()) return StoreResult.Unavailable("Verified+ is not configured")
        val token = session.bearer() ?: apiKey
        val userId = publisherIdForHandle(handle, token) ?: return StoreResult.Ok(emptyList())
        return when (val result = request(
            "GET",
            "/rest/v1/cf_publisher_announcements?select=id,title,body,link_url,scheduled_at,published_at,disabled_at" +
                "&publisher_id=eq.$userId&published_at=not.is.null&disabled_at=is.null&order=published_at.desc&limit=20",
            null, token,
        )) {
            is StoreResult.Ok -> StoreResult.Ok(
                JsonReader.arr(JsonReader.parseOrNull(result.value)).mapNotNull { row ->
                    PublisherAnnouncement(
                        id = JsonReader.str(row, "id") ?: return@mapNotNull null,
                        title = JsonReader.str(row, "title") ?: "",
                        body = JsonReader.str(row, "body") ?: "",
                        linkUrl = JsonReader.str(row, "link_url"),
                        scheduledAt = JsonReader.str(row, "scheduled_at"),
                        publishedAt = JsonReader.str(row, "published_at"),
                        disabledAt = JsonReader.str(row, "disabled_at"),
                    )
                },
            )
            is StoreResult.Unavailable -> StoreResult.Unavailable(result.reason)
            is StoreResult.Failed -> StoreResult.Failed(result.message, result.status)
        }
    }

    override fun savePremiumProfile(profile: PublisherPremiumProfile): StoreResult<Unit> {
        if (profile.themeKey !in ALLOWED_THEMES) return StoreResult.Failed("Choose a supported profile theme")
        if ((profile.bio?.length ?: 0) > 500) return StoreResult.Failed("Premium profile bio must be at most 500 characters")
        if (profile.skills.size > 20 || profile.skills.any { it.isBlank() || it.length > 40 }) return StoreResult.Failed("Add up to 20 skills, each at most 40 characters")
        if (profile.externalLinks.size > 10 || profile.externalLinks.any { it.isBlank() || it.length > 500 }) return StoreResult.Failed("Add up to 10 external links, each at most 500 characters")
        val userId = session.current()?.userId ?: return StoreResult.Failed("Sign in to edit your premium profile", 401)
        val token = session.bearer() ?: return StoreResult.Failed("Your session has expired. Sign in again.", 401)
        fun nullable(value: String?): String = value?.takeIf { it.isNotBlank() }?.let { SupabaseStoreSource.jsonStr(it) } ?: "null"
        fun array(values: List<String>): String = values.joinToString(prefix = "[", postfix = "]") { SupabaseStoreSource.jsonStr(it.trim()) }
        val body = buildString {
            append("{\"user_id\":").append(SupabaseStoreSource.jsonStr(userId))
            append(",\"banner_url\":").append(nullable(profile.bannerUrl))
            append(",\"theme_key\":").append(SupabaseStoreSource.jsonStr(profile.themeKey))
            append(",\"portfolio_slug\":").append(nullable(profile.portfolioSlug))
            append(",\"portfolio_visible\":").append(profile.portfolioVisible)
            append(",\"bio\":").append(nullable(profile.bio))
            append(",\"skills\":").append(array(profile.skills))
            append(",\"external_links\":").append(array(profile.externalLinks))
            append("}")
        }
        return unit(request("POST", "/rest/v1/cf_publisher_profiles?on_conflict=user_id", body, token,
            headers = mapOf("Prefer" to "resolution=merge-duplicates,return=minimal")))
    }
    override fun adminRequests(): StoreResult<List<VerificationReviewRequest>> {
        if (!available()) return StoreResult.Unavailable("Verified+ is not configured")
        val token = session.bearer() ?: return StoreResult.Failed("Sign in to review verification requests", 401)
        return when (val result = request("GET", "/rest/v1/cf_verification_requests?select=id,user_id,requested_role,evidence,created_at&status=eq.pending&order=created_at.asc&limit=100", null, token)) {
            is StoreResult.Ok -> {
                val rows = JsonReader.arr(JsonReader.parseOrNull(result.value))
                StoreResult.Ok(rows.mapNotNull { row ->
                    val role = JsonReader.str(row, "requested_role")?.toRole() ?: return@mapNotNull null
                    val evidence = JsonReader.arr(JsonReader.obj(row)?.get("evidence")).mapNotNull { it as? String }
                    VerificationReviewRequest(
                        id = JsonReader.str(row, "id") ?: return@mapNotNull null,
                        userId = JsonReader.str(row, "user_id") ?: return@mapNotNull null,
                        requestedRole = role, evidence = evidence,
                        createdAt = JsonReader.str(row, "created_at") ?: "",
                    )
                })
            }
            is StoreResult.Unavailable -> StoreResult.Unavailable(result.reason)
            is StoreResult.Failed -> StoreResult.Failed(result.message, result.status)
        }
    }

    override fun adminReviewRequest(id: String, approved: Boolean, note: String?): StoreResult<Unit> {
        val token = session.bearer() ?: return StoreResult.Failed("Sign in to review verification requests", 401)
        val decision = if (approved) "approved" else "rejected"
        val body = "{\"p_request_id\":" + SupabaseStoreSource.jsonStr(id) + ",\"p_decision\":" + SupabaseStoreSource.jsonStr(decision) + ",\"p_note\":" + (note?.let { SupabaseStoreSource.jsonStr(it) } ?: "null") + "}"
        return unit(rpc("cf_admin_review_verification", body, token))
    }

    override fun adminGrantEntitlement(userId: String, featureKey: String, expiresAt: String?): StoreResult<String> {
        val token = session.bearer() ?: return StoreResult.Failed("Sign in to manage entitlements", 401)
        if (featureKey !in ALLOWED_FEATURES) return StoreResult.Failed("Unknown Verified+ feature")
        val body = "{\"p_user_id\":" + SupabaseStoreSource.jsonStr(userId) + ",\"p_feature_key\":" + SupabaseStoreSource.jsonStr(featureKey) + ",\"p_expires_at\":" + (expiresAt?.let { SupabaseStoreSource.jsonStr(it) } ?: "null") + "}"
        return when (val result = rpc("cf_admin_grant_entitlement", body, token)) {
            is StoreResult.Ok -> {
                val parsed = JsonReader.parseOrNull(result.value)
                val id = (parsed as? String) ?: JsonReader.str(parsed, "id") ?: result.value.trim('"')
                StoreResult.Ok(id)
            }
            is StoreResult.Unavailable -> StoreResult.Unavailable(result.reason)
            is StoreResult.Failed -> StoreResult.Failed(result.message, result.status)
        }
    }

    override fun adminEntitlements(userId: String): StoreResult<List<PublisherEntitlement>> {
        if (!available()) return StoreResult.Unavailable("Verified+ is not configured")
        if (userId.isBlank()) return StoreResult.Failed("Choose a publisher account")
        val token = session.bearer() ?: return StoreResult.Failed("Sign in to manage entitlements", 401)
        val body = "{\\"p_user_id\\":" + SupabaseStoreSource.jsonStr(userId) + "}"
        return when (val result = rpc("cf_admin_list_verified_plus_entitlements", body, token)) {
            is StoreResult.Ok -> {
                val rows = JsonReader.arr(JsonReader.parseOrNull(result.value))
                StoreResult.Ok(rows.mapNotNull { row ->
                    val id = JsonReader.str(row, "id") ?: return@mapNotNull null
                    val feature = JsonReader.str(row, "feature_key") ?: return@mapNotNull null
                    PublisherEntitlement(
                        id = id,
                        featureKey = feature,
                        grantSource = JsonReader.str(row, "grant_source") ?: "unknown",
                        startsAt = JsonReader.str(row, "starts_at") ?: "",
                        expiresAt = JsonReader.str(row, "expires_at"),
                        revokedAt = JsonReader.str(row, "revoked_at"),
                    )
                })
            }
            is StoreResult.Unavailable -> StoreResult.Unavailable(result.reason)
            is StoreResult.Failed -> StoreResult.Failed(result.message, result.status)
        }
    }

    override fun adminRevokeEntitlement(id: String, note: String?): StoreResult<Unit> {
        val token = session.bearer() ?: return StoreResult.Failed("Sign in to manage entitlements", 401)
        val body = "{\"p_entitlement_id\":" + SupabaseStoreSource.jsonStr(id) + ",\"p_note\":" + (note?.let { SupabaseStoreSource.jsonStr(it) } ?: "null") + "}"
        return unit(rpc("cf_admin_revoke_entitlement", body, token))
    }


    override fun publisherApiKeys(): StoreResult<List<PublisherApiKey>> {
        val token = session.bearer() ?: return StoreResult.Failed("Sign in to manage API keys", 401)
        return when (val result = rpc("cf_list_publisher_api_keys", "{}", token)) {
            is StoreResult.Ok -> {
                val rows = JsonReader.arr(JsonReader.parseOrNull(result.value))
                StoreResult.Ok(rows.mapNotNull { row ->
                    val obj = JsonReader.obj(row)
                    val id = JsonReader.str(row, "id") ?: return@mapNotNull null
                    PublisherApiKey(
                        id = id,
                        name = JsonReader.str(row, "name") ?: "API key",
                        scopes = JsonReader.arr(obj?.get("scopes")).mapNotNull { it as? String },
                        lastUsedAt = JsonReader.str(row, "last_used_at"),
                        expiresAt = JsonReader.str(row, "expires_at"),
                        revokedAt = JsonReader.str(row, "revoked_at"),
                        createdAt = JsonReader.str(row, "created_at"),
                    )
                })
            }
            is StoreResult.Unavailable -> StoreResult.Unavailable(result.reason)
            is StoreResult.Failed -> StoreResult.Failed(result.message, result.status)
        }
    }

    override fun createPublisherApiKey(
        name: String, scopes: List<String>, expiresAt: String?,
    ): StoreResult<CreatedPublisherApiKey> {
        val token = session.bearer() ?: return StoreResult.Failed("Sign in to create an API key", 401)
        if (name.isBlank() || name.length > 80) return StoreResult.Failed("API key name must be 1–80 characters")
        if (scopes.isEmpty() || scopes.size > 8 || scopes.any { it !in ALLOWED_API_SCOPES }) {
            return StoreResult.Failed("Choose 1–8 supported API scopes")
        }
        val scopeJson = scopes.distinct().joinToString(prefix = "[", postfix = "]") { SupabaseStoreSource.jsonStr(it) }
        val body = "{\"p_name\":" + SupabaseStoreSource.jsonStr(name.trim()) +
            ",\"p_scopes\":" + scopeJson +
            ",\"p_expires_at\":" + (expiresAt?.let { SupabaseStoreSource.jsonStr(it) } ?: "null") + "}"
        return when (val result = rpc("cf_create_publisher_api_key", body, token)) {
            is StoreResult.Ok -> {
                val row = JsonReader.arr(JsonReader.parseOrNull(result.value)).firstOrNull()
                val id = JsonReader.str(row, "id")
                val secret = JsonReader.str(row, "secret")
                if (id.isNullOrBlank() || secret.isNullOrBlank()) {
                    StoreResult.Failed("The API key was created but its one-time secret was not returned. Revoke it before retrying.")
                } else {
                    StoreResult.Ok(CreatedPublisherApiKey(
                        id = id, secret = secret,
                        name = JsonReader.str(row, "key_name") ?: name.trim(),
                        scopes = scopes.distinct(), expiresAt = JsonReader.str(row, "expires_at"),
                    ))
                }
            }
            is StoreResult.Unavailable -> StoreResult.Unavailable(result.reason)
            is StoreResult.Failed -> StoreResult.Failed(result.message, result.status)
        }
    }

    override fun revokePublisherApiKey(id: String): StoreResult<Boolean> {
        val token = session.bearer() ?: return StoreResult.Failed("Sign in to revoke an API key", 401)
        val result = rpc("cf_revoke_publisher_api_key", "{\"p_key_id\":" + SupabaseStoreSource.jsonStr(id) + "}", token)
        return when (result) {
            is StoreResult.Ok -> StoreResult.Ok(JsonReader.parseOrNull(result.value) as? Boolean ?: result.value.trim() == "true")
            is StoreResult.Unavailable -> StoreResult.Unavailable(result.reason)
            is StoreResult.Failed -> StoreResult.Failed(result.message, result.status)
        }
    }


    override fun featuredItems(): StoreResult<List<PublisherFeaturedItem>> {
        val userId = session.current()?.userId ?: return StoreResult.Failed("Sign in to view featured content", 401)
        val token = session.bearer() ?: return StoreResult.Failed("Your session has expired", 401)
        return when (val result = request("GET",
            "/rest/v1/cf_publisher_featured_items?select=id,item_type,item_id,position&user_id=eq.$userId&order=item_type.asc,position.asc",
            null, token)) {
            is StoreResult.Ok -> StoreResult.Ok(JsonReader.arr(JsonReader.parseOrNull(result.value)).mapNotNull { row ->
                val id = JsonReader.str(row, "id") ?: return@mapNotNull null
                PublisherFeaturedItem(id, JsonReader.str(row, "item_type") ?: return@mapNotNull null,
                    JsonReader.str(row, "item_id") ?: return@mapNotNull null,
                    JsonReader.int(row, "position", 0))
            })
            is StoreResult.Unavailable -> StoreResult.Unavailable(result.reason)
            is StoreResult.Failed -> StoreResult.Failed(result.message, result.status)
        }
    }

    override fun addFeaturedItem(itemType: String, itemId: String, position: Int): StoreResult<Unit> {
        if (itemType !in setOf("project", "post") || itemId.isBlank() || itemId.length > 160 || position !in 1..5)
            return StoreResult.Failed("Invalid featured item")
        val userId = session.current()?.userId ?: return StoreResult.Failed("Sign in to feature content", 401)
        val token = session.bearer() ?: return StoreResult.Failed("Your session has expired", 401)
        val body = "{\"user_id\":" + SupabaseStoreSource.jsonStr(userId) +
            ",\"item_type\":" + SupabaseStoreSource.jsonStr(itemType) +
            ",\"item_id\":" + SupabaseStoreSource.jsonStr(itemId.trim()) +
            ",\"position\":" + position + "}"
        return unit(request("POST", "/rest/v1/cf_publisher_featured_items", body, token,
            headers = mapOf("Prefer" to "return=minimal")))
    }

    override fun removeFeaturedItem(id: String): StoreResult<Unit> {
        val userId = session.current()?.userId ?: return StoreResult.Failed("Sign in to manage featured content", 401)
        val token = session.bearer() ?: return StoreResult.Failed("Your session has expired", 401)
        return unit(request("DELETE", "/rest/v1/cf_publisher_featured_items?id=eq.$id&user_id=eq.$userId",
            null, token, headers = mapOf("Prefer" to "return=minimal")))
    }

    override fun publisherAnnouncements(): StoreResult<List<PublisherAnnouncement>> {
        val userId = session.current()?.userId ?: return StoreResult.Failed("Sign in to manage announcements", 401)
        val token = session.bearer() ?: return StoreResult.Failed("Your session has expired", 401)
        return when (val result = request("GET",
            "/rest/v1/cf_publisher_announcements?select=id,title,body,link_url,scheduled_at,published_at,disabled_at&publisher_id=eq.$userId&order=created_at.desc",
            null, token)) {
            is StoreResult.Ok -> StoreResult.Ok(JsonReader.arr(JsonReader.parseOrNull(result.value)).mapNotNull { row ->
                PublisherAnnouncement(
                    id = JsonReader.str(row, "id") ?: return@mapNotNull null,
                    title = JsonReader.str(row, "title") ?: "",
                    body = JsonReader.str(row, "body") ?: "",
                    linkUrl = JsonReader.str(row, "link_url"),
                    scheduledAt = JsonReader.str(row, "scheduled_at"),
                    publishedAt = JsonReader.str(row, "published_at"),
                    disabledAt = JsonReader.str(row, "disabled_at"),
                )
            })
            is StoreResult.Unavailable -> StoreResult.Unavailable(result.reason)
            is StoreResult.Failed -> StoreResult.Failed(result.message, result.status)
        }
    }

    override fun savePublisherAnnouncement(
        id: String?, title: String, body: String, linkUrl: String?, scheduledAt: String?,
    ): StoreResult<Unit> {
        if (title.isBlank() || title.length > 120 || body.isBlank() || body.length > 5000 ||
            (linkUrl != null && (!linkUrl.startsWith("https://") || linkUrl.length > 1000)))
            return StoreResult.Failed("Check the announcement title, body and HTTPS link")
        val userId = session.current()?.userId ?: return StoreResult.Failed("Sign in to manage announcements", 401)
        val token = session.bearer() ?: return StoreResult.Failed("Your session has expired", 401)
        fun nullable(v: String?) = v?.takeIf { it.isNotBlank() }?.let { SupabaseStoreSource.jsonStr(it) } ?: "null"
        val bodyJson = "{\"publisher_id\":" + SupabaseStoreSource.jsonStr(userId) +
            ",\"title\":" + SupabaseStoreSource.jsonStr(title.trim()) +
            ",\"body\":" + SupabaseStoreSource.jsonStr(body.trim()) +
            ",\"link_url\":" + nullable(linkUrl) +
            ",\"scheduled_at\":" + nullable(scheduledAt) + "}"
        val path = if (id.isNullOrBlank()) "/rest/v1/cf_publisher_announcements"
            else "/rest/v1/cf_publisher_announcements?id=eq.$id&publisher_id=eq.$userId"
        return unit(request(if (id.isNullOrBlank()) "POST" else "PATCH", path, bodyJson, token,
            headers = mapOf("Prefer" to "return=minimal")))
    }

    override fun setPublisherAnnouncementActive(id: String, active: Boolean): StoreResult<Unit> {
        val token = session.bearer() ?: return StoreResult.Failed("Sign in to manage announcements", 401)
        val body = "{\"p_announcement_id\":" + SupabaseStoreSource.jsonStr(id) + ",\"p_active\":" + active + "}"
        return when (val result = rpc("cf_set_publisher_announcement_active", body, token)) {
            is StoreResult.Ok -> if (JsonReader.parseOrNull(result.value) as? Boolean == true) StoreResult.Ok(Unit)
                else StoreResult.Failed("Announcement was not updated; it may be scheduled for a future time")
            is StoreResult.Unavailable -> StoreResult.Unavailable(result.reason)
            is StoreResult.Failed -> StoreResult.Failed(result.message, result.status)
        }
    }

    override fun verifiedCollections(): StoreResult<List<VerifiedCollection>> {
        val userId = session.current()?.userId ?: return StoreResult.Failed("Sign in to view collections", 401)
        val token = session.bearer() ?: return StoreResult.Failed("Your session has expired", 401)
        return when (val result = request("GET",
            "/rest/v1/cf_verified_collections?select=id,title,description,visibility&owner_id=eq.$userId&order=updated_at.desc",
            null, token)) {
            is StoreResult.Ok -> StoreResult.Ok(JsonReader.arr(JsonReader.parseOrNull(result.value)).mapNotNull { row ->
                VerifiedCollection(
                    id = JsonReader.str(row, "id") ?: return@mapNotNull null,
                    title = JsonReader.str(row, "title") ?: "",
                    description = JsonReader.str(row, "description") ?: "",
                    visibility = JsonReader.str(row, "visibility") ?: "private",
                )
            })
            is StoreResult.Unavailable -> StoreResult.Unavailable(result.reason)
            is StoreResult.Failed -> StoreResult.Failed(result.message, result.status)
        }
    }

    override fun createVerifiedCollection(title: String, description: String, visibility: String): StoreResult<String> {
        if (title.trim().length !in 2..100 || description.length > 2000 || visibility !in setOf("public","unlisted","private"))
            return StoreResult.Failed("Invalid collection details")
        val userId = session.current()?.userId ?: return StoreResult.Failed("Sign in to create a collection", 401)
        val token = session.bearer() ?: return StoreResult.Failed("Your session has expired", 401)
        val body = "{\"owner_id\":" + SupabaseStoreSource.jsonStr(userId) +
            ",\"title\":" + SupabaseStoreSource.jsonStr(title.trim()) +
            ",\"description\":" + SupabaseStoreSource.jsonStr(description.trim()) +
            ",\"visibility\":" + SupabaseStoreSource.jsonStr(visibility) + "}"
        return when (val result = request("POST", "/rest/v1/cf_verified_collections?select=id", body, token,
            headers = mapOf("Prefer" to "return=representation"))) {
            is StoreResult.Ok -> JsonReader.str(JsonReader.arr(JsonReader.parseOrNull(result.value)).firstOrNull(), "id")
                ?.let { StoreResult.Ok(it) } ?: StoreResult.Failed("Collection saved but no id was returned")
            is StoreResult.Unavailable -> StoreResult.Unavailable(result.reason)
            is StoreResult.Failed -> StoreResult.Failed(result.message, result.status)
        }
    }

    override fun deleteVerifiedCollection(id: String): StoreResult<Unit> {
        val userId = session.current()?.userId ?: return StoreResult.Failed("Sign in to manage collections", 401)
        val token = session.bearer() ?: return StoreResult.Failed("Your session has expired", 401)
        return unit(request("DELETE", "/rest/v1/cf_verified_collections?id=eq.$id&owner_id=eq.$userId",
            null, token, headers = mapOf("Prefer" to "return=minimal")))
    }

    override fun publisherTeams(): StoreResult<List<PublisherTeam>> {
        val userId = session.current()?.userId ?: return StoreResult.Failed("Sign in to view teams", 401)
        val token = session.bearer() ?: return StoreResult.Failed("Your session has expired", 401)
        return when (val result = request("GET",
            "/rest/v1/cf_publisher_teams?select=id,name,slug,owner_id&order=created_at.desc",
            null, token)) {
            is StoreResult.Ok -> StoreResult.Ok(JsonReader.arr(JsonReader.parseOrNull(result.value)).mapNotNull { row ->
                PublisherTeam(
                    id = JsonReader.str(row, "id") ?: return@mapNotNull null,
                    name = JsonReader.str(row, "name") ?: "",
                    slug = JsonReader.str(row, "slug") ?: "",
                    role = if (JsonReader.str(row, "owner_id") == userId) "owner" else "member",
                )
            })
            is StoreResult.Unavailable -> StoreResult.Unavailable(result.reason)
            is StoreResult.Failed -> StoreResult.Failed(result.message, result.status)
        }
    }


    override fun createPublisherTeam(name: String, slug: String): StoreResult<String> {
        val cleanName = name.trim()
        val cleanSlug = slug.trim().lowercase()
        if (cleanName.length !in 2..80 || !cleanSlug.matches(Regex("^[a-z0-9][a-z0-9-]{1,48}[a-z0-9]$")))
            return StoreResult.Failed("Team name or slug is invalid")
        val userId = session.current()?.userId ?: return StoreResult.Failed("Sign in to create a team", 401)
        val token = session.bearer() ?: return StoreResult.Failed("Your session has expired", 401)
        val body = "{\"name\":" + SupabaseStoreSource.jsonStr(cleanName) +
            ",\"slug\":" + SupabaseStoreSource.jsonStr(cleanSlug) +
            ",\"owner_id\":" + SupabaseStoreSource.jsonStr(userId) + "}"
        return when (val result = request("POST", "/rest/v1/cf_publisher_teams?select=id", body, token,
            headers = mapOf("Prefer" to "return=representation"))) {
            is StoreResult.Ok -> JsonReader.str(JsonReader.arr(JsonReader.parseOrNull(result.value)).firstOrNull(), "id")
                ?.let { StoreResult.Ok(it) } ?: StoreResult.Failed("Team was created but no id was returned")
            is StoreResult.Unavailable -> StoreResult.Unavailable(result.reason)
            is StoreResult.Failed -> StoreResult.Failed(result.message, result.status)
        }
    }

    override fun teamInvitations(): StoreResult<List<PublisherTeamInvitation>> {
        val userId = session.current()?.userId ?: return StoreResult.Failed("Sign in to view team invitations", 401)
        val token = session.bearer() ?: return StoreResult.Failed("Your session has expired", 401)
        return when (val result = request("GET",
            "/rest/v1/cf_publisher_team_invitations?select=id,team_id,invited_user_id,role,status,created_at&invited_user_id=eq.$userId&order=created_at.desc",
            null, token)) {
            is StoreResult.Ok -> StoreResult.Ok(JsonReader.arr(JsonReader.parseOrNull(result.value)).mapNotNull { row ->
                PublisherTeamInvitation(
                    id = JsonReader.str(row, "id") ?: return@mapNotNull null,
                    teamId = JsonReader.str(row, "team_id") ?: return@mapNotNull null,
                    invitedUserId = JsonReader.str(row, "invited_user_id") ?: return@mapNotNull null,
                    role = JsonReader.str(row, "role") ?: "developer",
                    status = JsonReader.str(row, "status") ?: "pending",
                    createdAt = JsonReader.str(row, "created_at") ?: "",
                )
            })
            is StoreResult.Unavailable -> StoreResult.Unavailable(result.reason)
            is StoreResult.Failed -> StoreResult.Failed(result.message, result.status)
        }
    }

    override fun addVerifiedCollectionItem(collectionId: String, projectId: String, position: Int): StoreResult<Unit> {
        if (projectId.isBlank() || projectId.length > 160 || position !in 0..100)
            return StoreResult.Failed("Invalid collection item")
        val token = session.bearer() ?: return StoreResult.Failed("Sign in to edit collections", 401)
        val body = "{\"collection_id\":" + SupabaseStoreSource.jsonStr(collectionId) +
            ",\"project_id\":" + SupabaseStoreSource.jsonStr(projectId.trim()) +
            ",\"position\":" + position + "}"
        return unit(request("POST", "/rest/v1/cf_verified_collection_items", body, token,
            headers = mapOf("Prefer" to "resolution=merge-duplicates,return=minimal")))
    }

    override fun removeVerifiedCollectionItem(collectionId: String, projectId: String): StoreResult<Unit> {
        val token = session.bearer() ?: return StoreResult.Failed("Sign in to edit collections", 401)
        return unit(request("DELETE", "/rest/v1/cf_verified_collection_items?collection_id=eq.$collectionId&project_id=eq.$projectId",
            null, token, headers = mapOf("Prefer" to "return=minimal")))
    }

    override fun adminOwnershipClaims(): StoreResult<List<ProjectOwnershipClaim>> {
        val token = session.bearer() ?: return StoreResult.Failed("Sign in to review ownership claims", 401)
        return when (val result = request("GET",
            "/rest/v1/cf_project_ownership_claims?select=id,project_id,evidence,status,created_at,reviewer_note&status=eq.pending&order=created_at.asc&limit=100",
            null, token)) {
            is StoreResult.Ok -> StoreResult.Ok(JsonReader.arr(JsonReader.parseOrNull(result.value)).mapNotNull { row ->
                ProjectOwnershipClaim(
                    id = JsonReader.str(row, "id") ?: return@mapNotNull null,
                    projectId = JsonReader.str(row, "project_id") ?: "",
                    status = JsonReader.str(row, "status") ?: "pending",
                    createdAt = JsonReader.str(row, "created_at") ?: "",
                    reviewerNote = JsonReader.str(row, "reviewer_note"),
                    evidence = JsonReader.arr(JsonReader.obj(row)?.get("evidence")).mapNotNull { it as? String },
                )
            })
            is StoreResult.Unavailable -> StoreResult.Unavailable(result.reason)
            is StoreResult.Failed -> StoreResult.Failed(result.message, result.status)
        }
    }

    override fun inviteTeamMember(teamId: String, userId: String, role: String): StoreResult<String> {
        if (role !in setOf("admin","developer")) return StoreResult.Failed("Team role must be admin or developer")
        val token = session.bearer() ?: return StoreResult.Failed("Sign in to invite team members", 401)
        val body = "{\"p_team_id\":" + SupabaseStoreSource.jsonStr(teamId) +
            ",\"p_invited_user_id\":" + SupabaseStoreSource.jsonStr(userId) +
            ",\"p_role\":" + SupabaseStoreSource.jsonStr(role) + "}"
        return when (val result = rpc("cf_invite_team_member", body, token)) {
            is StoreResult.Ok -> JsonReader.parseOrNull(result.value)?.toString()?.trim('"')
                ?.takeIf { it.isNotBlank() }?.let { StoreResult.Ok(it) }
                ?: StoreResult.Failed("Invitation was created but no id was returned")
            is StoreResult.Unavailable -> StoreResult.Unavailable(result.reason)
            is StoreResult.Failed -> StoreResult.Failed(result.message, result.status)
        }
    }

    override fun respondTeamInvitation(invitationId: String, accept: Boolean): StoreResult<Boolean> {
        val token = session.bearer() ?: return StoreResult.Failed("Sign in to respond to invitations", 401)
        return when (val result = rpc("cf_respond_team_invitation",
            "{\"p_invitation_id\":" + SupabaseStoreSource.jsonStr(invitationId) + ",\"p_accept\":" + accept + "}", token)) {
            is StoreResult.Ok -> StoreResult.Ok(JsonReader.parseOrNull(result.value) as? Boolean ?: result.value.trim() == "true")
            is StoreResult.Unavailable -> StoreResult.Unavailable(result.reason)
            is StoreResult.Failed -> StoreResult.Failed(result.message, result.status)
        }
    }

    override fun removeTeamMember(teamId: String, userId: String): StoreResult<Boolean> {
        val token = session.bearer() ?: return StoreResult.Failed("Sign in to manage team members", 401)
        return when (val result = rpc("cf_remove_team_member",
            "{\"p_team_id\":" + SupabaseStoreSource.jsonStr(teamId) +
                ",\"p_user_id\":" + SupabaseStoreSource.jsonStr(userId) + "}", token)) {
            is StoreResult.Ok -> StoreResult.Ok(JsonReader.parseOrNull(result.value) as? Boolean ?: result.value.trim() == "true")
            is StoreResult.Unavailable -> StoreResult.Unavailable(result.reason)
            is StoreResult.Failed -> StoreResult.Failed(result.message, result.status)
        }
    }

    override fun setTeamProject(teamId: String, projectId: String, permission: String): StoreResult<Unit> {
        val token = session.bearer() ?: return StoreResult.Failed("Sign in to manage team projects", 401)
        val body = "{\"p_team_id\":" + SupabaseStoreSource.jsonStr(teamId) +
            ",\"p_project_id\":" + SupabaseStoreSource.jsonStr(projectId) +
            ",\"p_permission\":" + SupabaseStoreSource.jsonStr(permission) + "}"
        return unit(rpc("cf_set_team_project", body, token))
    }

    override fun teamMembers(teamId: String): StoreResult<List<PublisherTeamMember>> {
        val token = session.bearer() ?: return StoreResult.Failed("Sign in to view team members", 401)
        val body = "{\"p_team_id\":" + SupabaseStoreSource.jsonStr(teamId) + "}"
        return when (val result = rpc("cf_list_team_members", body, token)) {
            is StoreResult.Ok -> StoreResult.Ok(JsonReader.arr(JsonReader.parseOrNull(result.value)).mapNotNull { row ->
                PublisherTeamMember(
                    userId = JsonReader.str(row, "user_id") ?: return@mapNotNull null,
                    role = JsonReader.str(row, "role") ?: "developer",
                    invitedBy = JsonReader.str(row, "invited_by"),
                    joinedAt = JsonReader.str(row, "joined_at"),
                )
            })
            is StoreResult.Unavailable -> StoreResult.Unavailable(result.reason)
            is StoreResult.Failed -> StoreResult.Failed(result.message, result.status)
        }
    }

    override fun setTeamMemberRole(teamId: String, userId: String, role: String): StoreResult<Boolean> {
        if (role !in setOf("admin", "developer")) return StoreResult.Failed("Invalid team role")
        val token = session.bearer() ?: return StoreResult.Failed("Sign in to change team roles", 401)
        val body = "{\"p_team_id\":" + SupabaseStoreSource.jsonStr(teamId) +
            ",\"p_user_id\":" + SupabaseStoreSource.jsonStr(userId) +
            ",\"p_role\":" + SupabaseStoreSource.jsonStr(role) + "}"
        return when (val result = rpc("cf_set_team_member_role", body, token)) {
            is StoreResult.Ok -> StoreResult.Ok(JsonReader.parseOrNull(result.value) as? Boolean ?: result.value.trim() == "true")
            is StoreResult.Unavailable -> StoreResult.Unavailable(result.reason)
            is StoreResult.Failed -> StoreResult.Failed(result.message, result.status)
        }
    }

    override fun teamAudit(teamId: String, limit: Int): StoreResult<List<PublisherTeamAuditEntry>> {
        val token = session.bearer() ?: return StoreResult.Failed("Sign in to view team audit", 401)
        val body = "{\"p_team_id\":" + SupabaseStoreSource.jsonStr(teamId) + ",\"p_limit\":" + limit.coerceIn(1,100) + "}"
        return when (val result = rpc("cf_get_team_audit", body, token)) {
            is StoreResult.Ok -> StoreResult.Ok(JsonReader.arr(JsonReader.parseOrNull(result.value)).mapNotNull { row ->
                PublisherTeamAuditEntry(
                    id = JsonReader.str(row, "id") ?: return@mapNotNull null,
                    actorId = JsonReader.str(row, "actor_id"),
                    targetUserId = JsonReader.str(row, "target_user_id"),
                    action = JsonReader.str(row, "action") ?: "unknown",
                    details = JsonReader.obj(row)?.get("details")?.toString() ?: "{}",
                    createdAt = JsonReader.str(row, "created_at") ?: "",
                )
            })
            is StoreResult.Unavailable -> StoreResult.Unavailable(result.reason)
            is StoreResult.Failed -> StoreResult.Failed(result.message, result.status)
        }
    }

    override fun verifiedCollectionItems(collectionId: String): StoreResult<List<VerifiedCollectionItem>> {
        val token = session.bearer() ?: return StoreResult.Failed("Sign in to view collection items", 401)
        return when (val result = request("GET",
            "/rest/v1/cf_verified_collection_items?select=project_id,position&collection_id=eq.$collectionId&order=position.asc",
            null, token)) {
            is StoreResult.Ok -> StoreResult.Ok(JsonReader.arr(JsonReader.parseOrNull(result.value)).mapNotNull { row ->
                val id = JsonReader.str(row, "project_id") ?: return@mapNotNull null
                val position = (JsonReader.obj(row)?.get("position") as? Number)?.toInt() ?: 0
                VerifiedCollectionItem(id, position)
            })
            is StoreResult.Unavailable -> StoreResult.Unavailable(result.reason)
            is StoreResult.Failed -> StoreResult.Failed(result.message, result.status)
        }
    }

    override fun reorderVerifiedCollectionItems(collectionId: String, projectIds: List<String>): StoreResult<Boolean> {
        if (projectIds.size > 50 || projectIds.any { it.isBlank() || it.length > 160 } || projectIds.distinct().size != projectIds.size)
            return StoreResult.Failed("Invalid collection order")
        val token = session.bearer() ?: return StoreResult.Failed("Sign in to reorder collection items", 401)
        val jsonIds = projectIds.joinToString(prefix = "[", postfix = "]") { SupabaseStoreSource.jsonStr(it) }
        val body = "{\"p_collection_id\":" + SupabaseStoreSource.jsonStr(collectionId) + ",\"p_project_ids\":" + jsonIds + "}"
        return when (val result = rpc("cf_reorder_verified_collection_items", body, token)) {
            is StoreResult.Ok -> StoreResult.Ok(JsonReader.parseOrNull(result.value) as? Boolean ?: result.value.trim() == "true")
            is StoreResult.Unavailable -> StoreResult.Unavailable(result.reason)
            is StoreResult.Failed -> StoreResult.Failed(result.message, result.status)
        }
    }

    private fun githubAction(action: String, fields: String = ""): StoreResult<String> {
        val token = session.bearer() ?: return StoreResult.Failed("Sign in to connect GitHub", 401)
        val body = "{\"action\":" + SupabaseStoreSource.jsonStr(action) + fields + "}"
        return request("POST", "/functions/v1/verified-plus-github", body, token)
    }

    override fun githubStartAuthorization(): StoreResult<String> = when (val result = githubAction("start")) {
        is StoreResult.Ok -> JsonReader.str(JsonReader.parseOrNull(result.value), "authorization_url")
            ?.let { StoreResult.Ok(it) } ?: StoreResult.Failed("GitHub authorization URL was not returned")
        is StoreResult.Unavailable -> StoreResult.Unavailable(result.reason)
        is StoreResult.Failed -> StoreResult.Failed(result.message, result.status)
    }

    override fun githubRepositories(): StoreResult<List<GitHubRepository>> = when (val result = githubAction("repositories")) {
        is StoreResult.Ok -> StoreResult.Ok(JsonReader.arr(JsonReader.obj(JsonReader.parseOrNull(result.value))?.get("repositories")).mapNotNull { row ->
            val obj = JsonReader.obj(row) ?: return@mapNotNull null
            GitHubRepository(
                id = (obj["id"] as? Number)?.toLong() ?: return@mapNotNull null,
                fullName = JsonReader.str(row, "full_name") ?: return@mapNotNull null,
                isPrivate = obj["private"] as? Boolean ?: false,
                htmlUrl = JsonReader.str(row, "html_url") ?: "",
                defaultBranch = JsonReader.str(row, "default_branch") ?: "main",
            )
        })
        is StoreResult.Unavailable -> StoreResult.Unavailable(result.reason)
        is StoreResult.Failed -> StoreResult.Failed(result.message, result.status)
    }

    override fun githubConnectRepository(repositoryId: Long, fullName: String): StoreResult<GitHubConnection> {
        if (repositoryId <= 0 || !fullName.matches(Regex("^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$")))
            return StoreResult.Failed("Invalid GitHub repository")
        val fields = ",\"repository_id\":" + repositoryId + ",\"repository_full_name\":" + SupabaseStoreSource.jsonStr(fullName)
        return when (val result = githubAction("connect", fields)) {
            is StoreResult.Ok -> {
                val row = JsonReader.obj(JsonReader.obj(JsonReader.parseOrNull(result.value))?.get("connection"))
                val id = JsonReader.str(row, "id")
                if (id == null) StoreResult.Failed("Repository connected but no connection id was returned")
                else StoreResult.Ok(GitHubConnection(id, JsonReader.str(row,"repository_full_name") ?: fullName, JsonReader.str(row,"status") ?: "active", null))
            }
            is StoreResult.Unavailable -> StoreResult.Unavailable(result.reason)
            is StoreResult.Failed -> StoreResult.Failed(result.message, result.status)
        }
    }

    override fun githubConnections(): StoreResult<List<GitHubConnection>> = when (val result = githubAction("snapshots")) {
        is StoreResult.Ok -> StoreResult.Ok(JsonReader.arr(JsonReader.obj(JsonReader.parseOrNull(result.value))?.get("connections")).mapNotNull { row ->
            GitHubConnection(
                id = JsonReader.str(row,"id") ?: return@mapNotNull null,
                repositoryFullName = JsonReader.str(row,"repository_full_name") ?: "",
                status = JsonReader.str(row,"status") ?: "active",
                lastSyncedAt = JsonReader.str(row,"last_synced_at"),
            )
        })
        is StoreResult.Unavailable -> StoreResult.Unavailable(result.reason)
        is StoreResult.Failed -> StoreResult.Failed(result.message, result.status)
    }

    override fun githubReleaseSnapshots(connectionId: String): StoreResult<List<GitHubReleaseSnapshot>> = when (val result = githubAction("snapshots")) {
        is StoreResult.Ok -> StoreResult.Ok(JsonReader.arr(JsonReader.obj(JsonReader.parseOrNull(result.value))?.get("snapshots")).mapNotNull { row ->
            if (JsonReader.str(row,"connection_id") != connectionId) return@mapNotNull null
            GitHubReleaseSnapshot(
                id = JsonReader.str(row,"id") ?: return@mapNotNull null,
                connectionId = connectionId,
                githubReleaseId = (JsonReader.obj(row)?.get("github_release_id") as? Number)?.toLong() ?: return@mapNotNull null,
                tagName = JsonReader.str(row,"tag_name") ?: "",
                releaseName = JsonReader.str(row,"release_name") ?: "",
                htmlUrl = JsonReader.str(row,"html_url") ?: "",
                approvalStatus = JsonReader.str(row,"approval_status") ?: "pending",
                preparedVersionId = JsonReader.str(row,"store_item_version_id"),
            )
        })
        is StoreResult.Unavailable -> StoreResult.Unavailable(result.reason)
        is StoreResult.Failed -> StoreResult.Failed(result.message, result.status)
    }

    override fun githubSyncReleases(connectionId: String): StoreResult<Int> {
        val fields = ",\"connection_id\":" + SupabaseStoreSource.jsonStr(connectionId)
        return when (val result = githubAction("sync", fields)) {
            is StoreResult.Ok -> StoreResult.Ok((JsonReader.obj(JsonReader.parseOrNull(result.value))?.get("imported") as? Number)?.toInt() ?: 0)
            is StoreResult.Unavailable -> StoreResult.Unavailable(result.reason)
            is StoreResult.Failed -> StoreResult.Failed(result.message, result.status)
        }
    }

    override fun githubApproveRelease(connectionId: String, releaseId: Long): StoreResult<Unit> {
        val fields = ",\"connection_id\":" + SupabaseStoreSource.jsonStr(connectionId) + ",\"release_id\":" + releaseId
        return unit(githubAction("approve_release", fields))
    }

    override fun githubPrepareStoreSubmission(connectionId: String, releaseId: Long, itemSlug: String, assetName: String): StoreResult<String> {
        if (releaseId <= 0 || itemSlug.isBlank() || itemSlug.length > 120 || assetName.isBlank() || assetName.length > 240)
            return StoreResult.Failed("Invalid GitHub release handoff details")
        val fields = ",\"connection_id\":" + SupabaseStoreSource.jsonStr(connectionId) +
            ",\"release_id\":" + releaseId +
            ",\"item_slug\":" + SupabaseStoreSource.jsonStr(itemSlug.trim()) +
            ",\"asset_name\":" + SupabaseStoreSource.jsonStr(assetName.trim())
        return when (val result = githubAction("prepare_store_submission", fields)) {
            is StoreResult.Ok -> JsonReader.str(JsonReader.parseOrNull(result.value), "version_id")
                ?.let { StoreResult.Ok(it) } ?: StoreResult.Failed("Store submission was prepared but no version id was returned")
            is StoreResult.Unavailable -> StoreResult.Unavailable(result.reason)
            is StoreResult.Failed -> StoreResult.Failed(result.message, result.status)
        }
    }

    override fun githubRevoke(): StoreResult<Boolean> = when (val result = githubAction("revoke")) {
        is StoreResult.Ok -> StoreResult.Ok(JsonReader.obj(JsonReader.parseOrNull(result.value))?.get("revoked") as? Boolean ?: false)
        is StoreResult.Unavailable -> StoreResult.Unavailable(result.reason)
        is StoreResult.Failed -> StoreResult.Failed(result.message, result.status)
    }

    override fun ownershipClaims(): StoreResult<List<ProjectOwnershipClaim>> {
        val userId = session.current()?.userId ?: return StoreResult.Failed("Sign in to view ownership claims", 401)
        val token = session.bearer() ?: return StoreResult.Failed("Your session has expired", 401)
        return when (val result = request("GET",
            "/rest/v1/cf_project_ownership_claims?select=id,project_id,evidence,status,created_at,reviewer_note&claimant_id=eq.$userId&order=created_at.desc",
            null, token)) {
            is StoreResult.Ok -> StoreResult.Ok(JsonReader.arr(JsonReader.parseOrNull(result.value)).mapNotNull { row ->
                ProjectOwnershipClaim(
                    id = JsonReader.str(row, "id") ?: return@mapNotNull null,
                    projectId = JsonReader.str(row, "project_id") ?: "",
                    status = JsonReader.str(row, "status") ?: "pending",
                    createdAt = JsonReader.str(row, "created_at") ?: "",
                    reviewerNote = JsonReader.str(row, "reviewer_note"),
                    evidence = JsonReader.arr(JsonReader.obj(row)?.get("evidence")).mapNotNull { it as? String },
                )
            })
            is StoreResult.Unavailable -> StoreResult.Unavailable(result.reason)
            is StoreResult.Failed -> StoreResult.Failed(result.message, result.status)
        }
    }

    override fun submitOwnershipClaim(projectId: String, evidence: List<String>): StoreResult<String> {
        if (projectId.isBlank() || projectId.length > 160 || evidence.isEmpty() || evidence.size > 10 ||
            evidence.any { it.isBlank() || it.length > 2000 }) return StoreResult.Failed("Provide a project id and up to 10 evidence references")
        val userId = session.current()?.userId ?: return StoreResult.Failed("Sign in to submit an ownership claim", 401)
        val token = session.bearer() ?: return StoreResult.Failed("Your session has expired", 401)
        val evidenceJson = evidence.joinToString(prefix = "[", postfix = "]") { SupabaseStoreSource.jsonStr(it.trim()) }
        val body = "{\"project_id\":" + SupabaseStoreSource.jsonStr(projectId.trim()) +
            ",\"claimant_id\":" + SupabaseStoreSource.jsonStr(userId) + ",\"evidence\":" + evidenceJson + "}"
        return when (val result = request("POST", "/rest/v1/cf_project_ownership_claims?select=id", body, token,
            headers = mapOf("Prefer" to "return=representation"))) {
            is StoreResult.Ok -> JsonReader.str(JsonReader.arr(JsonReader.parseOrNull(result.value)).firstOrNull(), "id")
                ?.let { StoreResult.Ok(it) } ?: StoreResult.Failed("Claim saved but no id was returned")
            is StoreResult.Unavailable -> StoreResult.Unavailable(result.reason)
            is StoreResult.Failed -> StoreResult.Failed(result.message, result.status)
        }
    }

    override fun reviewOwnershipClaim(id: String, approved: Boolean, note: String?): StoreResult<Unit> {
        val token = session.bearer() ?: return StoreResult.Failed("Sign in to review ownership claims", 401)
        val body = "{\"p_claim_id\":" + SupabaseStoreSource.jsonStr(id) +
            ",\"p_approved\":" + approved +
            ",\"p_note\":" + (note?.let { SupabaseStoreSource.jsonStr(it) } ?: "null") + "}"
        return unit(rpc("cf_review_project_ownership_claim", body, token))
    }

    override fun exclusivePosts(): StoreResult<List<PublisherExclusivePost>> {
        val userId = session.current()?.userId ?: return StoreResult.Failed("Sign in to view exclusive posts", 401)
        val token = session.bearer() ?: return StoreResult.Failed("Your session has expired", 401)
        return when (val result = request("GET",
            "/rest/v1/cf_exclusive_posts?select=id,title,body,audience,required_feature,team_id,published_at&publisher_id=eq.$userId&order=created_at.desc",
            null, token)) {
            is StoreResult.Ok -> StoreResult.Ok(JsonReader.arr(JsonReader.parseOrNull(result.value)).mapNotNull { row ->
                PublisherExclusivePost(
                    id = JsonReader.str(row, "id") ?: return@mapNotNull null,
                    title = JsonReader.str(row, "title") ?: "",
                    body = JsonReader.str(row, "body") ?: "",
                    audience = JsonReader.str(row, "audience") ?: "followers",
                    requiredFeature = JsonReader.str(row, "required_feature"),
                    teamId = JsonReader.str(row, "team_id"),
                    publishedAt = JsonReader.str(row, "published_at"),
                )
            })
            is StoreResult.Unavailable -> StoreResult.Unavailable(result.reason)
            is StoreResult.Failed -> StoreResult.Failed(result.message, result.status)
        }
    }

    override fun saveExclusivePost(
        id: String?, title: String, body: String, audience: String,
        requiredFeature: String?, teamId: String?,
    ): StoreResult<Unit> {
        if (title.isBlank() || title.length > 160 || body.isBlank() || body.length > 20000 ||
            audience !in setOf("followers","team","entitled") ||
            (audience == "team" && teamId.isNullOrBlank()) ||
            (audience == "entitled" && requiredFeature.isNullOrBlank()))
            return StoreResult.Failed("Check exclusive post title, body and audience")
        val userId = session.current()?.userId ?: return StoreResult.Failed("Sign in to manage exclusive posts", 401)
        val token = session.bearer() ?: return StoreResult.Failed("Your session has expired", 401)
        fun nullable(v: String?) = v?.takeIf { it.isNotBlank() }?.let { SupabaseStoreSource.jsonStr(it) } ?: "null"
        val json = "{\"publisher_id\":" + SupabaseStoreSource.jsonStr(userId) +
            ",\"title\":" + SupabaseStoreSource.jsonStr(title.trim()) +
            ",\"body\":" + SupabaseStoreSource.jsonStr(body.trim()) +
            ",\"audience\":" + SupabaseStoreSource.jsonStr(audience) +
            ",\"required_feature\":" + nullable(requiredFeature) +
            ",\"team_id\":" + nullable(teamId) + "}"
        val path = if (id.isNullOrBlank()) "/rest/v1/cf_exclusive_posts"
            else "/rest/v1/cf_exclusive_posts?id=eq.$id&publisher_id=eq.$userId"
        return unit(request(if (id.isNullOrBlank()) "POST" else "PATCH", path, json, token,
            headers = mapOf("Prefer" to "return=minimal")))
    }

    override fun deleteExclusivePost(id: String): StoreResult<Unit> {
        val userId = session.current()?.userId ?: return StoreResult.Failed("Sign in to manage exclusive posts", 401)
        val token = session.bearer() ?: return StoreResult.Failed("Your session has expired", 401)
        return unit(request("DELETE", "/rest/v1/cf_exclusive_posts?id=eq.$id&publisher_id=eq.$userId",
            null, token, headers = mapOf("Prefer" to "return=minimal")))
    }


    // --- Premium benefits (migration 019) -------------------------------------
    // Every method is a thin transport over a server RPC / RLS table. The database
    // re-checks the benefit on each call; nothing here can grant the caller anything.

    private fun bearerOrNull(): String? = session.bearer()

    override fun syncVerifiedEntitlements(): StoreResult<Int> {
        val token = bearerOrNull() ?: return StoreResult.Failed("Sign in to sync premium benefits", 401)
        return when (val r = rpc("cf_sync_verified_entitlements", "{}", token)) {
            is StoreResult.Ok -> StoreResult.Ok(r.value.trim().toIntOrNull() ?: 0)
            is StoreResult.Unavailable -> StoreResult.Unavailable(r.reason)
            is StoreResult.Failed -> StoreResult.Failed(r.message, r.status)
        }
    }

    override fun claimMonthlyAiPoints(points: Int): StoreResult<PremiumAiGrant> {
        val token = bearerOrNull() ?: return StoreResult.Failed("Sign in to claim AI points", 401)
        return when (val r = rpc("cf_claim_monthly_ai_points", "{\"p_points\":$points}", token)) {
            is StoreResult.Ok -> {
                val row = JsonReader.parseOrNull(r.value)
                val obj = JsonReader.obj(row)
                StoreResult.Ok(PremiumAiGrant(
                    granted = obj?.get("granted") == true,
                    points = (obj?.get("points") as? Number)?.toInt() ?: 0,
                    period = JsonReader.str(row, "period") ?: "",
                    credited = obj?.get("credited") == true,
                ))
            }
            is StoreResult.Unavailable -> StoreResult.Unavailable(r.reason)
            is StoreResult.Failed -> StoreResult.Failed(r.message, r.status)
        }
    }

    override fun premiumSyncPut(kind: String, payloadJson: String): StoreResult<String> {
        val token = bearerOrNull() ?: return StoreResult.Failed("Sign in to use cloud sync", 401)
        if (payloadJson.length > MAX_SYNC_PAYLOAD_CHARS) {
            return StoreResult.Failed("Sync payload is too large (256 KB limit)")
        }
        // payloadJson is embedded as a JSON value, not a string: validate it parses first so a
        // malformed blob can never break out of the RPC body.
        if (JsonReader.parseOrNull(payloadJson) == null) return StoreResult.Failed("Sync payload is not valid JSON")
        val body = "{\"p_kind\":" + SupabaseStoreSource.jsonStr(kind) + ",\"p_payload\":" + payloadJson + "}"
        return rpc("cf_premium_sync_put", body, token)
    }

    override fun premiumSyncGet(kind: String): StoreResult<PremiumSyncBlob?> {
        val userId = session.current()?.userId ?: return StoreResult.Failed("Sign in to use cloud sync", 401)
        val token = bearerOrNull() ?: return StoreResult.Failed("Your session has expired", 401)
        val path = "/rest/v1/cf_premium_sync_blobs?select=kind,payload,updated_at" +
            "&user_id=eq.$userId&kind=eq.$kind&limit=1"
        return when (val r = authenticatedGet(path, token)) {
            is StoreResult.Ok -> {
                val row = JsonReader.arr(JsonReader.parseOrNull(r.value)).firstOrNull()
                    ?: return StoreResult.Ok(null)
                val payload = JsonReader.obj(row)?.get("payload")
                StoreResult.Ok(PremiumSyncBlob(
                    kind = JsonReader.str(row, "kind") ?: kind,
                    payloadJson = payload?.let { JsonWriter.value(it) } ?: "{}",
                    updatedAt = JsonReader.str(row, "updated_at"),
                ))
            }
            is StoreResult.Unavailable -> StoreResult.Unavailable(r.reason)
            is StoreResult.Failed -> StoreResult.Failed(r.message, r.status)
        }
    }

    override fun setPinnedReply(itemSlug: String, reviewAuthorId: String, body: String, pinned: Boolean): StoreResult<String> {
        val token = bearerOrNull() ?: return StoreResult.Failed("Sign in to reply as the publisher", 401)
        val json = "{\"p_item_slug\":" + SupabaseStoreSource.jsonStr(itemSlug) +
            ",\"p_review_author_id\":" + SupabaseStoreSource.jsonStr(reviewAuthorId) +
            ",\"p_body\":" + SupabaseStoreSource.jsonStr(body.trim()) +
            ",\"p_pinned\":" + pinned + "}"
        return rpc("cf_set_pinned_reply", json, token)
    }

    override fun pinnedReplies(itemSlug: String): StoreResult<List<PinnedReply>> {
        val token = bearerOrNull() ?: return StoreResult.Failed("Sign in to read pinned replies", 401)
        val path = "/rest/v1/cf_review_replies?select=id,item_slug,review_author_id,publisher_id,body,pinned,updated_at" +
            "&item_slug=eq.$itemSlug&pinned=eq.true&order=updated_at.desc"
        return when (val r = authenticatedGet(path, token)) {
            is StoreResult.Ok -> StoreResult.Ok(
                JsonReader.arr(JsonReader.parseOrNull(r.value)).mapNotNull { row ->
                    val id = JsonReader.str(row, "id") ?: return@mapNotNull null
                    PinnedReply(
                        id = id,
                        itemSlug = JsonReader.str(row, "item_slug") ?: itemSlug,
                        reviewAuthorId = JsonReader.str(row, "review_author_id") ?: "",
                        publisherId = JsonReader.str(row, "publisher_id") ?: "",
                        body = JsonReader.str(row, "body") ?: "",
                        pinned = JsonReader.obj(row)?.get("pinned") == true,
                        updatedAt = JsonReader.str(row, "updated_at"),
                    )
                }
            )
            is StoreResult.Unavailable -> StoreResult.Unavailable(r.reason)
            is StoreResult.Failed -> StoreResult.Failed(r.message, r.status)
        }
    }

    override fun setBetaChannel(itemSlug: String, audience: String, active: Boolean): StoreResult<Unit> {
        val userId = session.current()?.userId ?: return StoreResult.Failed("Sign in to manage beta channels", 401)
        val token = bearerOrNull() ?: return StoreResult.Failed("Your session has expired", 401)
        if (audience !in setOf("followers", "verified", "public")) {
            return StoreResult.Failed("Beta audience must be followers, verified or public")
        }
        val json = "{\"publisher_id\":" + SupabaseStoreSource.jsonStr(userId) +
            ",\"item_slug\":" + SupabaseStoreSource.jsonStr(itemSlug) +
            ",\"audience\":" + SupabaseStoreSource.jsonStr(audience) +
            ",\"active\":" + active + "}"
        return unit(request("POST", "/rest/v1/cf_beta_channels?on_conflict=publisher_id,item_slug",
            json, token, headers = mapOf("Prefer" to "resolution=merge-duplicates,return=minimal")))
    }

    override fun canAccessBeta(publisherId: String, itemSlug: String): StoreResult<Boolean> {
        val token = bearerOrNull() ?: return StoreResult.Failed("Sign in to check beta access", 401)
        val json = "{\"p_publisher_id\":" + SupabaseStoreSource.jsonStr(publisherId) +
            ",\"p_item_slug\":" + SupabaseStoreSource.jsonStr(itemSlug) + "}"
        return when (val r = rpc("cf_can_access_beta", json, token)) {
            is StoreResult.Ok -> StoreResult.Ok(r.value.trim() == "true")
            is StoreResult.Unavailable -> StoreResult.Unavailable(r.reason)
            is StoreResult.Failed -> StoreResult.Failed(r.message, r.status)
        }
    }

    override fun createSupportRequest(category: String, subject: String, body: String): StoreResult<String> {
        val token = bearerOrNull() ?: return StoreResult.Failed("Sign in to contact support", 401)
        val json = "{\"p_category\":" + SupabaseStoreSource.jsonStr(category) +
            ",\"p_subject\":" + SupabaseStoreSource.jsonStr(subject.trim()) +
            ",\"p_body\":" + SupabaseStoreSource.jsonStr(body.trim()) + "}"
        return rpc("cf_create_support_request", json, token)
    }

    override fun mySupportRequests(): StoreResult<List<PremiumSupportRequest>> {
        val userId = session.current()?.userId ?: return StoreResult.Failed("Sign in to view support requests", 401)
        val token = bearerOrNull() ?: return StoreResult.Failed("Your session has expired", 401)
        val path = "/rest/v1/cf_support_requests?select=id,category,subject,status,priority,created_at" +
            "&user_id=eq.$userId&order=created_at.desc&limit=50"
        return when (val r = authenticatedGet(path, token)) {
            is StoreResult.Ok -> StoreResult.Ok(
                JsonReader.arr(JsonReader.parseOrNull(r.value)).mapNotNull { row ->
                    val id = JsonReader.str(row, "id") ?: return@mapNotNull null
                    PremiumSupportRequest(
                        id = id,
                        category = JsonReader.str(row, "category") ?: "support",
                        subject = JsonReader.str(row, "subject") ?: "",
                        status = JsonReader.str(row, "status") ?: "open",
                        priority = (JsonReader.obj(row)?.get("priority") as? Number)?.toInt() ?: 1,
                        createdAt = JsonReader.str(row, "created_at"),
                    )
                }
            )
            is StoreResult.Unavailable -> StoreResult.Unavailable(r.reason)
            is StoreResult.Failed -> StoreResult.Failed(r.message, r.status)
        }
    }

    override fun handleReserved(handle: String): StoreResult<Boolean> {
        val token = bearerOrNull() ?: return StoreResult.Failed("Sign in to check handle availability", 401)
        val userId = session.current()?.userId
        val json = "{\"p_handle\":" + SupabaseStoreSource.jsonStr(handle) +
            ",\"p_for_user\":" + (userId?.let { SupabaseStoreSource.jsonStr(it) } ?: "null") + "}"
        return when (val r = rpc("cf_handle_is_reserved", json, token)) {
            is StoreResult.Ok -> StoreResult.Ok(r.value.trim() == "true")
            is StoreResult.Unavailable -> StoreResult.Unavailable(r.reason)
            is StoreResult.Failed -> StoreResult.Failed(r.message, r.status)
        }
    }

    override fun recordAnalyticsEvent(
        eventType: String, projectId: String?, publisherId: String?,
        fingerprint: String, eventKey: String,
    ): StoreResult<Unit> {
        if (!available()) return StoreResult.Unavailable("Verified+ is not configured")
        fun nullable(v: String?) = v?.takeIf { it.isNotBlank() }?.let { SupabaseStoreSource.jsonStr(it) } ?: "null"
        val json = "{\"event_type\":" + SupabaseStoreSource.jsonStr(eventType) +
            ",\"project_id\":" + nullable(projectId) +
            ",\"publisher_id\":" + nullable(publisherId) +
            ",\"install_fingerprint\":" + SupabaseStoreSource.jsonStr(fingerprint) +
            ",\"event_key\":" + SupabaseStoreSource.jsonStr(eventKey) + "}"
        // Anonymous by design: the Edge Function resolves the owner from canonical store rows
        // and rate-limits ingestion; no user token is needed or sent.
        val response = http.request(
            "POST", "$base/functions/v1/verified-plus-analytics",
            mapOf("apikey" to apiKey, "Content-Type" to "application/json"), json,
        )
        return when {
            response.error != null -> StoreResult.Unavailable(response.error)
            response.status in 200..299 -> StoreResult.Ok(Unit)
            else -> StoreResult.Failed("Analytics event rejected (HTTP ${response.status})", response.status)
        }
    }

    private fun rpc(name: String, body: String, token: String): StoreResult<String> = request("POST", "/rest/v1/rpc/" + name, body, token)
    private fun unit(result: StoreResult<String>): StoreResult<Unit> = when (result) {
        is StoreResult.Ok -> StoreResult.Ok(Unit)
        is StoreResult.Unavailable -> StoreResult.Unavailable(result.reason)
        is StoreResult.Failed -> StoreResult.Failed(result.message, result.status)
    }
    /** Reads server aggregates; no viewer identities are returned to publishers. */
    override fun publisherAnalytics(handle: String): StoreResult<PublisherAnalytics> {
        val token = session.bearer() ?: return StoreResult.Failed("Sign in to view publisher analytics", 401)
        return when (val result = rpc("cf_get_publisher_analytics", "{}", token)) {
            is StoreResult.Ok -> {
                var profile = 0L
                var projects = 0L
                var downloads = 0L
                var uniqueDownloads = 0L
                JsonReader.arr(JsonReader.parseOrNull(result.value)).forEach { row ->
                    val type = JsonReader.str(row, "event_type")
                    val obj = JsonReader.obj(row)
                    val count = (obj?.get("event_count") as? Number)?.toLong() ?: 0L
                    val unique = (obj?.get("unique_installers") as? Number)?.toLong() ?: 0L
                    when (type) {
                        "profile_view" -> profile = count
                        "project_view" -> projects = count
                        "download" -> { downloads = count; uniqueDownloads = unique }
                    }
                }
                StoreResult.Ok(PublisherAnalytics(
                    profileViews = profile, projectViews = projects,
                    downloads = downloads, uniqueDownloads = uniqueDownloads,
                ))
            }
            is StoreResult.Unavailable -> StoreResult.Unavailable(result.reason)
            is StoreResult.Failed -> StoreResult.Failed(result.message, result.status)
        }
    }

    private fun authenticatedGet(path: String, token: String): StoreResult<String> =
        request("GET", path, null, token)

    private fun request(
        method: String,
        path: String,
        body: String?,
        token: String,
        headers: Map<String, String> = emptyMap(),
    ): StoreResult<String> {
        val requestHeaders = buildMap {
            put("apikey", apiKey)
            put("Authorization", "Bearer $token")
            if (body != null) put("Content-Type", "application/json")
            putAll(headers)
        }
        var response = http.request(method, "$base$path", requestHeaders, body)
        if (response.status == 401) {
            val refreshed = session.reauthorize(token)
            if (refreshed != null && refreshed != token) {
                val retryHeaders = requestHeaders.toMutableMap().apply {
                    put("Authorization", "Bearer $refreshed")
                }
                response = http.request(method, "$base$path", retryHeaders, body)
            }
        }
        return when {
            response.error != null -> StoreResult.Unavailable(response.error)
            response.status in 200..299 -> StoreResult.Ok(response.body)
            response.status == 429 || response.status >= 500 ->
                StoreResult.Unavailable("Verified+ service unavailable (HTTP ${response.status})")
            else -> {
                val parsed = JsonReader.parseOrNull(response.body)
                val message = JsonReader.str(parsed, "message")
                    ?: JsonReader.str(parsed, "error_description")
                    ?: "Verified+ request rejected (HTTP ${response.status})"
                StoreResult.Failed(message, response.status)
            }
        }
    }

    private fun String.toRole(): VerifiedPlusRole? = when (this) {
        "developer" -> VerifiedPlusRole.DEVELOPER
        "publisher" -> VerifiedPlusRole.PUBLISHER
        "studio" -> VerifiedPlusRole.STUDIO
        else -> null
    }

    private fun String.toRequestStatus(): VerificationRequestStatus? = when (this) {
        "pending" -> VerificationRequestStatus.PENDING
        "approved" -> VerificationRequestStatus.APPROVED
        "rejected" -> VerificationRequestStatus.REJECTED
        "suspended" -> VerificationRequestStatus.SUSPENDED
        else -> null
    }

    private fun StoreResult<String>.asAccountFailure(): StoreResult<VerifiedPlusAccount> = when (this) {
        is StoreResult.Ok -> StoreResult.Failed("Unexpected Verified+ response")
        is StoreResult.Unavailable -> StoreResult.Unavailable(reason)
        is StoreResult.Failed -> StoreResult.Failed(message, status)
    }

    companion object {
        private const val MAX_EVIDENCE_ITEMS = 10
        private const val MAX_SYNC_PAYLOAD_CHARS = 262_144
        private const val MAX_EVIDENCE_LENGTH = 2_000
        private val ALLOWED_THEMES = setOf("default", "midnight", "ocean", "sunset", "forest", "neon")
        private val ALLOWED_API_SCOPES = setOf("projects:read", "projects:write", "releases:read", "releases:write", "analytics:read", "profile:read")
        private val ALLOWED_FEATURES = setOf(
            "premium_profile", "advanced_analytics", "featured_content", "profile_themes",
            "publisher_studio", "release_manager", "download_insights", "publisher_announcements",
            "team_management", "exclusive_posts", "priority_messages",
            "developer_portfolio", "developer_api", "github_sync",
            "verified_collections", "ownership_protection",
            "ad_free", "ai_points_bonus", "early_access", "beta_channel", "priority_review",
            "pinned_reply", "cloud_sync", "premium_themes", "priority_support",
        )
    }
}
