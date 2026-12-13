package dev.ide.store.impl

import dev.ide.platform.JsonReader
import dev.ide.store.CollabActivity
import dev.ide.store.CollabFileEvent
import dev.ide.store.CollabInvite
import dev.ide.store.CollabMember
import dev.ide.store.CollabProject
import dev.ide.store.CollabOps
import dev.ide.store.CollabPresence
import dev.ide.store.CollabRealtimeSession
import dev.ide.store.CollabRealtimeState
import dev.ide.store.CollabRole
import dev.ide.store.CollabService
import dev.ide.store.CollabTeam
import dev.ide.store.CollabTextOp
import dev.ide.store.StoreResult
import dev.ide.store.impl.platform.StoreHttp
import dev.ide.store.impl.platform.createCollabRealtimeSession

/**
 * Authenticated collaboration transport over PostgREST + RPCs (migration 020).
 *
 * Membership and roles are re-checked by the database on every call; this client only carries
 * the signed-in user's token. Live broadcast/presence ride the realtime channel client
 * (jvmMain), while this service owns the durable side: teams, invites, the op log used for
 * reconnect resync, file events and the activity feed.
 */
class SupabaseCollabService(
    url: String,
    private val apiKey: String,
    private val session: SupabaseAccountService,
    connectTimeoutMs: Int = 10_000,
    readTimeoutMs: Int = 20_000,
) : CollabService {

    private val base = url.trimEnd('/')
    private val http = StoreHttp(connectTimeoutMs, readTimeoutMs)

    override fun available(): Boolean = base.isNotBlank() && apiKey.isNotBlank()

    override fun myTeams(): StoreResult<List<CollabTeam>> {
        val userId = session.current()?.userId ?: return StoreResult.Failed("Sign in to see your teams", 401)
        val token = session.bearer() ?: return StoreResult.Failed("Your session has expired", 401)
        // Membership rows first (my role per team), then the teams themselves.
        val memberships = authenticatedGet(
            "/rest/v1/cf_collab_team_members?select=team_id,role&user_id=eq.$userId", token,
        )
        if (memberships !is StoreResult.Ok) return memberships.mapFailure()
        val roles = JsonReader.arr(JsonReader.parseOrNull(memberships.value)).mapNotNull { row ->
            val teamId = JsonReader.str(row, "team_id") ?: return@mapNotNull null
            teamId to CollabRole.fromWire(JsonReader.str(row, "role"))
        }.toMap()
        if (roles.isEmpty()) return StoreResult.Ok(emptyList())
        val ids = roles.keys.joinToString(",")
        val teams = authenticatedGet(
            "/rest/v1/cf_collab_teams?select=id,name,slug,owner_id,created_at&id=in.($ids)&order=created_at.asc",
            token,
        )
        if (teams !is StoreResult.Ok) return teams.mapFailure()
        return StoreResult.Ok(JsonReader.arr(JsonReader.parseOrNull(teams.value)).mapNotNull { row ->
            val id = JsonReader.str(row, "id") ?: return@mapNotNull null
            CollabTeam(
                id = id,
                name = JsonReader.str(row, "name") ?: "",
                slug = JsonReader.str(row, "slug") ?: "",
                ownerId = JsonReader.str(row, "owner_id") ?: "",
                myRole = roles[id] ?: CollabRole.VIEWER,
                createdAt = JsonReader.str(row, "created_at"),
            )
        })
    }

    override fun createTeam(name: String, slug: String): StoreResult<CollabTeam> {
        val token = session.bearer() ?: return StoreResult.Failed("Sign in to create a team", 401)
        val body = "{\"p_name\":" + SupabaseStoreSource.jsonStr(name.trim()) +
            ",\"p_slug\":" + SupabaseStoreSource.jsonStr(slug.trim().lowercase()) + "}"
        return when (val r = rpc("cf_collab_create_team", body, token)) {
            is StoreResult.Ok -> StoreResult.Ok(
                CollabTeam(
                    id = r.value.trim().trim('"'), name = name.trim(), slug = slug.trim().lowercase(),
                    ownerId = session.current()?.userId ?: "", myRole = CollabRole.OWNER, memberCount = 1,
                ),
            )
            is StoreResult.Unavailable -> StoreResult.Unavailable(r.reason)
            is StoreResult.Failed -> StoreResult.Failed(r.message, r.status)
        }
    }

    override fun teamMembers(teamId: String): StoreResult<List<CollabMember>> {
        val token = session.bearer() ?: return StoreResult.Failed("Sign in to see team members", 401)
        val members = authenticatedGet(
            "/rest/v1/cf_collab_team_members?select=user_id,role,joined_at&team_id=eq.$teamId&order=joined_at.asc",
            token,
        )
        if (members !is StoreResult.Ok) return members.mapFailure()
        val rows = JsonReader.arr(JsonReader.parseOrNull(members.value))
        val ids = rows.mapNotNull { JsonReader.str(it, "user_id") }
        // Publisher directory for handle/name/avatar/verified, best-effort: a member without a
        // publisher row still lists by id rather than disappearing.
        val profiles = if (ids.isEmpty()) emptyMap() else {
            val reply = authenticatedGet(
                "/rest/v1/store_publishers?select=id,handle,display_name,avatar_url,verified" +
                    "&id=in.(${ids.joinToString(",")})",
                token,
            )
            if (reply is StoreResult.Ok) {
                JsonReader.arr(JsonReader.parseOrNull(reply.value)).mapNotNull { row ->
                    val id = JsonReader.str(row, "id") ?: return@mapNotNull null
                    id to row
                }.toMap()
            } else emptyMap()
        }
        return StoreResult.Ok(rows.mapNotNull { row ->
            val userId = JsonReader.str(row, "user_id") ?: return@mapNotNull null
            val profile = profiles[userId]
            CollabMember(
                userId = userId,
                handle = JsonReader.str(profile, "handle"),
                displayName = JsonReader.str(profile, "display_name"),
                avatarUrl = JsonReader.str(profile, "avatar_url"),
                verified = JsonReader.obj(profile)?.get("verified") == true,
                role = CollabRole.fromWire(JsonReader.str(row, "role")),
                joinedAt = JsonReader.str(row, "joined_at"),
            )
        })
    }

    override fun inviteByHandle(teamId: String, handle: String, role: CollabRole): StoreResult<Unit> {
        val token = session.bearer() ?: return StoreResult.Failed("Sign in to invite teammates", 401)
        val body = "{\"p_team_id\":" + SupabaseStoreSource.jsonStr(teamId) +
            ",\"p_handle\":" + SupabaseStoreSource.jsonStr(handle.trim()) +
            ",\"p_role\":" + SupabaseStoreSource.jsonStr(role.wire) + "}"
        return unit(rpc("cf_collab_invite_by_handle", body, token))
    }

    override fun myInvites(): StoreResult<List<CollabInvite>> {
        val userId = session.current()?.userId ?: return StoreResult.Failed("Sign in to see invites", 401)
        val token = session.bearer() ?: return StoreResult.Failed("Your session has expired", 401)
        val reply = authenticatedGet(
            "/rest/v1/cf_collab_invites?select=id,team_id,role,status,created_at" +
                "&invited_user_id=eq.$userId&status=eq.pending&order=created_at.desc",
            token,
        )
        if (reply !is StoreResult.Ok) return reply.mapFailure()
        val rows = JsonReader.arr(JsonReader.parseOrNull(reply.value))
        val teamIds = rows.mapNotNull { JsonReader.str(it, "team_id") }.distinct()
        val teamNames = if (teamIds.isEmpty()) emptyMap() else {
            val teams = authenticatedGet(
                "/rest/v1/cf_collab_teams?select=id,name&id=in.(${teamIds.joinToString(",")})", token,
            )
            if (teams is StoreResult.Ok) {
                JsonReader.arr(JsonReader.parseOrNull(teams.value)).mapNotNull { row ->
                    val id = JsonReader.str(row, "id") ?: return@mapNotNull null
                    id to (JsonReader.str(row, "name") ?: "")
                }.toMap()
            } else emptyMap()
        }
        return StoreResult.Ok(rows.mapNotNull { row ->
            val id = JsonReader.str(row, "id") ?: return@mapNotNull null
            val teamId = JsonReader.str(row, "team_id") ?: return@mapNotNull null
            CollabInvite(
                id = id, teamId = teamId, teamName = teamNames[teamId] ?: "",
                role = CollabRole.fromWire(JsonReader.str(row, "role")),
                status = JsonReader.str(row, "status") ?: "pending",
                createdAt = JsonReader.str(row, "created_at"),
            )
        })
    }

    override fun respondInvite(inviteId: String, accept: Boolean): StoreResult<Unit> {
        val token = session.bearer() ?: return StoreResult.Failed("Sign in to answer invites", 401)
        val body = "{\"p_invite_id\":" + SupabaseStoreSource.jsonStr(inviteId) + ",\"p_accept\":$accept}"
        return unit(rpc("cf_collab_respond_invite", body, token))
    }

    override fun setMemberRole(teamId: String, userId: String, role: CollabRole): StoreResult<Unit> {
        val token = session.bearer() ?: return StoreResult.Failed("Sign in to manage roles", 401)
        val body = "{\"p_team_id\":" + SupabaseStoreSource.jsonStr(teamId) +
            ",\"p_user_id\":" + SupabaseStoreSource.jsonStr(userId) +
            ",\"p_role\":" + SupabaseStoreSource.jsonStr(role.wire) + "}"
        return unit(rpc("cf_collab_set_member_role", body, token))
    }

    override fun removeMember(teamId: String, userId: String): StoreResult<Unit> {
        val token = session.bearer() ?: return StoreResult.Failed("Sign in to manage members", 401)
        val body = "{\"p_team_id\":" + SupabaseStoreSource.jsonStr(teamId) +
            ",\"p_user_id\":" + SupabaseStoreSource.jsonStr(userId) + "}"
        return unit(rpc("cf_collab_remove_member", body, token))
    }

    override fun leaveTeam(teamId: String): StoreResult<Unit> {
        val userId = session.current()?.userId ?: return StoreResult.Failed("Sign in to leave a team", 401)
        return removeMember(teamId, userId)
    }

    override fun teamProjects(teamId: String): StoreResult<List<CollabProject>> {
        val token = session.bearer() ?: return StoreResult.Failed("Sign in to see shared projects", 401)
        val reply = authenticatedGet(
            "/rest/v1/cf_collab_projects?select=id,team_id,name,slug,created_by,created_at" +
                "&team_id=eq.$teamId&order=created_at.asc",
            token,
        )
        if (reply !is StoreResult.Ok) return reply.mapFailure()
        return StoreResult.Ok(JsonReader.arr(JsonReader.parseOrNull(reply.value)).mapNotNull { row ->
            val id = JsonReader.str(row, "id") ?: return@mapNotNull null
            CollabProject(
                id = id, teamId = JsonReader.str(row, "team_id") ?: teamId,
                name = JsonReader.str(row, "name") ?: "",
                slug = JsonReader.str(row, "slug"),
                createdBy = JsonReader.str(row, "created_by"),
                createdAt = JsonReader.str(row, "created_at"),
            )
        })
    }

    override fun shareProject(teamId: String, name: String, slug: String?): StoreResult<CollabProject> {
        val token = session.bearer() ?: return StoreResult.Failed("Sign in to share a project", 401)
        val body = "{\"p_team_id\":" + SupabaseStoreSource.jsonStr(teamId) +
            ",\"p_name\":" + SupabaseStoreSource.jsonStr(name.trim()) +
            ",\"p_slug\":" + (slug?.let { SupabaseStoreSource.jsonStr(it) } ?: "null") + "}"
        return when (val r = rpc("cf_collab_share_project", body, token)) {
            is StoreResult.Ok -> StoreResult.Ok(
                CollabProject(
                    id = r.value.trim().trim('"'), teamId = teamId, name = name.trim(), slug = slug,
                    createdBy = session.current()?.userId,
                ),
            )
            is StoreResult.Unavailable -> StoreResult.Unavailable(r.reason)
            is StoreResult.Failed -> StoreResult.Failed(r.message, r.status)
        }
    }

    override fun appendOp(op: CollabTextOp): StoreResult<Long> {
        val token = session.bearer() ?: return StoreResult.Failed("Sign in to edit together", 401)
        val body = "{\"p_op_id\":" + SupabaseStoreSource.jsonStr(op.opId) +
            ",\"p_project_id\":" + SupabaseStoreSource.jsonStr(op.projectId) +
            ",\"p_file_path\":" + SupabaseStoreSource.jsonStr(op.filePath) +
            ",\"p_base_version\":${op.baseVersion},\"p_lamport\":${op.lamport}" +
            ",\"p_range_start\":${op.rangeStart},\"p_range_end\":${op.rangeEnd}" +
            ",\"p_inserted\":" + SupabaseStoreSource.jsonStr(op.inserted) + "}"
        return when (val r = rpc("cf_collab_append_op", body, token)) {
            is StoreResult.Ok -> StoreResult.Ok(r.value.trim().toLongOrNull() ?: 0L)
            is StoreResult.Unavailable -> StoreResult.Unavailable(r.reason)
            is StoreResult.Failed -> StoreResult.Failed(r.message, r.status)
        }
    }

    override fun opsSince(
        projectId: String, filePath: String, sinceVersion: Long, limit: Int,
    ): StoreResult<List<CollabTextOp>> {
        val token = session.bearer() ?: return StoreResult.Failed("Sign in to sync", 401)
        val encodedPath = filePath.replace(" ", "%20")
        val reply = authenticatedGet(
            "/rest/v1/cf_collab_ops?select=op_id,project_id,file_path,author_id,base_version,version,lamport,range_start,range_end,inserted,created_at" +
                "&project_id=eq.$projectId&file_path=eq.$encodedPath&version=gt.$sinceVersion" +
                "&order=version.asc&limit=${limit.coerceIn(1, 1000)}",
            token,
        )
        if (reply !is StoreResult.Ok) return reply.mapFailure()
        return StoreResult.Ok(JsonReader.arr(JsonReader.parseOrNull(reply.value)).mapNotNull { row ->
            val obj = JsonReader.obj(row) ?: return@mapNotNull null
            CollabTextOp(
                opId = JsonReader.str(row, "op_id") ?: return@mapNotNull null,
                projectId = JsonReader.str(row, "project_id") ?: projectId,
                filePath = JsonReader.str(row, "file_path") ?: filePath,
                authorId = JsonReader.str(row, "author_id") ?: "",
                baseVersion = (obj["base_version"] as? Number)?.toLong() ?: 0,
                version = (obj["version"] as? Number)?.toLong() ?: 0,
                lamport = (obj["lamport"] as? Number)?.toLong() ?: 0,
                rangeStart = (obj["range_start"] as? Number)?.toInt() ?: 0,
                rangeEnd = (obj["range_end"] as? Number)?.toInt() ?: 0,
                inserted = JsonReader.str(row, "inserted") ?: "",
            )
        })
    }

    override fun recordFileEvent(event: CollabFileEvent): StoreResult<Unit> {
        val token = session.bearer() ?: return StoreResult.Failed("Sign in to edit together", 401)
        val body = "{\"p_project_id\":" + SupabaseStoreSource.jsonStr(event.projectId) +
            ",\"p_kind\":" + SupabaseStoreSource.jsonStr(event.kind.wire) +
            ",\"p_file_path\":" + SupabaseStoreSource.jsonStr(event.filePath) +
            ",\"p_new_path\":" + (event.newPath?.let { SupabaseStoreSource.jsonStr(it) } ?: "null") + "}"
        return unit(rpc("cf_collab_record_file_event", body, token))
    }

    override fun activity(teamId: String?, projectId: String?, limit: Int): StoreResult<List<CollabActivity>> {
        val token = session.bearer() ?: return StoreResult.Failed("Sign in to see activity", 401)
        val filter = when {
            projectId != null -> "&project_id=eq.$projectId"
            teamId != null -> "&team_id=eq.$teamId"
            else -> ""
        }
        val reply = authenticatedGet(
            "/rest/v1/cf_collab_activity?select=id,team_id,project_id,actor_id,action,file_path,detail,created_at" +
                "$filter&order=created_at.desc&limit=${limit.coerceIn(1, 200)}",
            token,
        )
        if (reply !is StoreResult.Ok) return reply.mapFailure()
        return StoreResult.Ok(JsonReader.arr(JsonReader.parseOrNull(reply.value)).mapNotNull { row ->
            val id = JsonReader.str(row, "id") ?: return@mapNotNull null
            CollabActivity(
                id = id,
                teamId = JsonReader.str(row, "team_id"),
                projectId = JsonReader.str(row, "project_id"),
                actorId = JsonReader.str(row, "actor_id") ?: "",
                action = JsonReader.str(row, "action") ?: "",
                filePath = JsonReader.str(row, "file_path"),
                detail = JsonReader.str(row, "detail"),
                createdAt = JsonReader.str(row, "created_at"),
            )
        })
    }

    // --- transport -----------------------------------------------------------

    override fun myIdentity(): CollabPresence? = session.current()?.let { account ->
        CollabPresence(
            userId = account.userId,
            handle = account.handle,
            displayName = account.displayName,
            avatarUrl = account.avatarUrl,
            verified = account.verified,
            colorIndex = CollabOps.colorIndexFor(account.userId),
        )
    }

    override fun startRealtime(
        projectId: String,
        onOp: (CollabTextOp) -> Unit,
        onCursor: (CollabPresence) -> Unit,
        onPresence: (List<CollabPresence>) -> Unit,
        onFileEvent: (CollabFileEvent) -> Unit,
        onState: (CollabRealtimeState) -> Unit,
    ): CollabRealtimeSession? {
        val self = session.current() ?: return null
        if (!available()) return null
        return createCollabRealtimeSession(
            supabaseUrl = base,
            apiKey = apiKey,
            projectId = projectId,
            selfUserId = self.userId,
            token = { session.bearer() },
            onOp = onOp,
            onCursor = onCursor,
            onPresence = onPresence,
            onFileEvent = onFileEvent,
            onState = onState,
        )
    }

    private fun rpc(name: String, body: String, token: String): StoreResult<String> =
        request("POST", "/rest/v1/rpc/$name", body, token)

    private fun authenticatedGet(path: String, token: String): StoreResult<String> =
        request("GET", path, null, token)

    private fun unit(result: StoreResult<String>): StoreResult<Unit> = when (result) {
        is StoreResult.Ok -> StoreResult.Ok(Unit)
        is StoreResult.Unavailable -> StoreResult.Unavailable(result.reason)
        is StoreResult.Failed -> StoreResult.Failed(result.message, result.status)
    }

    private fun <T> StoreResult<String>.mapFailure(): StoreResult<T> = when (this) {
        is StoreResult.Ok -> StoreResult.Failed("Unexpected collaboration response")
        is StoreResult.Unavailable -> StoreResult.Unavailable(reason)
        is StoreResult.Failed -> StoreResult.Failed(message, status)
    }

    private fun request(
        method: String,
        path: String,
        body: String?,
        token: String,
    ): StoreResult<String> {
        if (!available()) return StoreResult.Unavailable("Collaboration is not configured")
        val headers = buildMap {
            put("apikey", apiKey)
            put("Authorization", "Bearer $token")
            if (body != null) put("Content-Type", "application/json")
        }
        var response = http.request(method, "$base$path", headers, body)
        if (response.status == 401) {
            val refreshed = session.reauthorize(token)
            if (refreshed != null && refreshed != token) {
                response = http.request(
                    method, "$base$path",
                    headers.toMutableMap().apply { put("Authorization", "Bearer $refreshed") },
                    body,
                )
            }
        }
        return when {
            response.error != null -> StoreResult.Unavailable(response.error)
            response.status in 200..299 -> StoreResult.Ok(response.body)
            response.status == 429 || response.status >= 500 ->
                StoreResult.Unavailable("Collaboration service unavailable (HTTP ${response.status})")
            else -> {
                val parsed = JsonReader.parseOrNull(response.body)
                val message = JsonReader.str(parsed, "message")
                    ?: JsonReader.str(parsed, "error_description")
                    ?: "Collaboration request rejected (HTTP ${response.status})"
                StoreResult.Failed(message, response.status)
            }
        }
    }
}
