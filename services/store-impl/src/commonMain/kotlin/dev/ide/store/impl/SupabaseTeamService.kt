package dev.ide.store.impl

import dev.ide.platform.JsonReader
import dev.ide.platform.JsonWriter
import dev.ide.store.StoreResult
import dev.ide.store.TeamActivityEntry
import dev.ide.store.TeamApplyResult
import dev.ide.store.TeamAttachment
import dev.ide.store.TeamMessageEdit
import dev.ide.store.TeamReadReceipt
import dev.ide.store.TeamCollaborationService
import dev.ide.store.TeamComment
import dev.ide.store.TeamDiscussionMessage
import dev.ide.store.TeamDiscussionState
import dev.ide.store.TeamFileSnapshot
import dev.ide.store.TeamFlagAdmin
import dev.ide.store.TeamFlagAuditEntry
import dev.ide.store.TeamFlagState
import dev.ide.store.TeamHistoryEntry
import dev.ide.store.TeamInvite
import dev.ide.store.TeamInviteLink
import dev.ide.store.TeamMember
import dev.ide.store.TeamNotification
import dev.ide.store.TeamOpComponent
import dev.ide.store.TeamPresence
import dev.ide.store.TeamReaction
import dev.ide.store.TeamProjectSnapshot
import dev.ide.store.TeamProjectSummary
import dev.ide.store.TeamRemoteOp
import dev.ide.store.TeamRole
import dev.ide.store.TeamStats
import dev.ide.store.TeamSummary
import dev.ide.store.TeamTextOp
import dev.ide.store.impl.platform.StoreFs
import dev.ide.store.impl.platform.StoreHttp

/**
 * Team collaboration over PostgREST RPCs (025_team_collaboration.sql), as the
 * signed-in account. There is no master key: every call carries the account's
 * own session plus the build's edition string, and the database re-checks
 * flag + audience + role in every function. The edition is client-reported
 * (a modified stable build could claim "beta"); audience and roles are
 * server-computed. See the migration header for the full statement.
 *
 * Realtime: the tables are published to Supabase Realtime with channel
 * authorization (team:{id} / team-project:{id} / team-flag), and this client
 * additionally polls ops/presence/flag at a short interval while a team
 * project is open — the poll is the transport that works on every host
 * today (no websocket stack in commonMain), and opsSince backfills any gap,
 * so a missed realtime event can never lose an edit. Presence is a heartbeat
 * row with a 30-second freshness window server-side.
 */
class SupabaseTeamService(
    url: String,
    private val apiKey: String,
    private val accounts: SupabaseAccountService,
    private val editionName: String = "stable",
    connectTimeoutMs: Int = 15_000,
    readTimeoutMs: Int = 60_000,
) : TeamCollaborationService {

    private val http = StoreHttp(connectTimeoutMs, readTimeoutMs)
    private val base = url.trimEnd('/')
    private val configured = url.isNotBlank() && apiKey.isNotBlank()

    override fun available(): Boolean = configured && accounts.authAvailable()
    override fun edition(): String = editionName

    // ---- transport ----

    private fun rpc(name: String, body: Map<String, Any?>): StoreResult<String> {
        if (!configured) return StoreResult.Unavailable("No store endpoint configured")
        val token = accounts.bearer() ?: return StoreResult.Failed("Sign in first")
        val payload = JsonWriter.value(body + ("p_edition" to editionName))
        val first = send(name, payload, token)
        // One refresh + one retry on 401, same as moderation: a team screen
        // can sit open past the token's life.
        if (first is StoreResult.Failed && first.status == 401) {
            val fresh = accounts.reauthorize(token) ?: return first
            return send(name, payload, fresh)
        }
        return first
    }

    /** RPCs without an edition parameter (admin flag control, stats, read marks). */
    private fun rpcNoEdition(name: String, body: Map<String, Any?>): StoreResult<String> {
        if (!configured) return StoreResult.Unavailable("No store endpoint configured")
        val token = accounts.bearer() ?: return StoreResult.Failed("Sign in first")
        val payload = JsonWriter.value(body)
        val first = send(name, payload, token)
        if (first is StoreResult.Failed && first.status == 401) {
            val fresh = accounts.reauthorize(token) ?: return first
            return send(name, payload, fresh)
        }
        return first
    }

    private fun send(name: String, payload: String, token: String): StoreResult<String> {
        val r = http.request(
            "POST", "$base/rest/v1/rpc/$name",
            mapOf(
                "apikey" to apiKey,
                "Authorization" to "Bearer $token",
                "Content-Type" to "application/json",
            ),
            payload,
        )
        return when {
            r.error != null -> StoreResult.Unavailable(r.error)
            r.status in 200..299 -> StoreResult.Ok(r.body)
            r.status == 429 || r.status >= 500 ->
                StoreResult.Unavailable("Team service unavailable (HTTP ${r.status})")
            else -> StoreResult.Failed(errorMessage(r.body) ?: "The server rejected that", r.status)
        }
    }

    private fun errorMessage(body: String): String? {
        val j = JsonReader.parseOrNull(body) ?: return null
        return listOf("message", "error", "msg")
            .firstNotNullOfOrNull { JsonReader.str(j, it)?.takeIf { s -> s.isNotBlank() } }
    }

    private fun <T> map(r: StoreResult<String>, parse: (Any?) -> T): StoreResult<T> = when (r) {
        is StoreResult.Ok -> StoreResult.Ok(parse(JsonReader.parseOrNull(r.value)))
        is StoreResult.Unavailable -> StoreResult.Unavailable(r.reason)
        is StoreResult.Failed -> StoreResult.Failed(r.message, r.status)
    }

    private fun unit(r: StoreResult<String>): StoreResult<Unit> = map(r) { }

    // ---- flag ----

    override fun flagState(): StoreResult<TeamFlagState> =
        map(rpc("team_flag_state", emptyMap())) { j ->
            TeamFlagState(
                enabled = JsonReader.bool(j, "enabled"),
                allowed = JsonReader.bool(j, "allowed"),
                audience = JsonReader.str(j, "audience") ?: "beta",
                edition = JsonReader.str(j, "edition") ?: editionName,
            )
        }

    override fun adminFlag(): StoreResult<TeamFlagAdmin> =
        map(rpcNoEdition("team_admin_flag_state", emptyMap())) { parseFlagAdmin(it) }

    override fun adminSetFlag(
        enabled: Boolean, audience: String, usernames: List<String>, rolloutPercent: Int,
    ): StoreResult<TeamFlagAdmin> = map(
        rpcNoEdition(
            "team_admin_set_flag",
            mapOf(
                "p_enabled" to enabled, "p_audience" to audience,
                "p_usernames" to usernames, "p_rollout_percent" to rolloutPercent,
            ),
        ),
    ) { parseFlagAdmin(it) }

    override fun adminFlagAudit(limit: Int): StoreResult<List<TeamFlagAuditEntry>> =
        map(rpcNoEdition("team_admin_flag_audit", mapOf("p_limit" to limit))) { j ->
            JsonReader.arr(j).map { e ->
                TeamFlagAuditEntry(
                    id = JsonReader.long(e, "id"),
                    actor = JsonReader.str(e, "actor"),
                    oldValue = JsonReader.obj(e)?.get("old_value")?.let { JsonWriter.value(it) },
                    newValue = JsonReader.obj(e)?.get("new_value")?.let { JsonWriter.value(it) } ?: "",
                    createdAt = JsonReader.str(e, "created_at") ?: "",
                )
            }
        }

    override fun stats(teamId: String?): StoreResult<TeamStats> =
        map(rpcNoEdition("team_stats", mapOf("p_team" to teamId))) { j ->
            TeamStats(
                members = JsonReader.int(j, "members"),
                projects = JsonReader.int(j, "projects"),
                files = JsonReader.int(j, "files"),
                ops = JsonReader.int(j, "ops"),
                comments = JsonReader.int(j, "comments"),
                openComments = JsonReader.int(j, "openComments"),
                teams = JsonReader.int(j, "teams"),
            )
        }

    private fun parseFlagAdmin(j: Any?): TeamFlagAdmin = TeamFlagAdmin(
        enabled = JsonReader.bool(j, "enabled"),
        audience = JsonReader.str(j, "audience") ?: "beta",
        usernames = JsonReader.strings(j, "usernames"),
        rolloutPercent = JsonReader.int(j, "rollout_percent", 100),
        updatedAt = JsonReader.str(j, "updated_at"),
    )

    // ---- teams & members ----

    override fun myTeams(): StoreResult<List<TeamSummary>> =
        map(rpc("team_my_teams", emptyMap())) { j -> JsonReader.arr(j).mapNotNull(::parseTeam) }

    override fun createTeam(
        name: String, photoUrl: String?, description: String?, defaultRole: TeamRole?,
    ): StoreResult<TeamSummary> =
        map(
            rpc(
                "team_create",
                buildMap<String, Any?> {
                    put("p_name", name); put("p_photo_url", photoUrl)
                    if (description != null) put("p_description", description)
                    if (defaultRole != null) put("p_default_role", defaultRole.wire)
                },
            ),
        ) { j ->
            parseTeam(j) ?: TeamSummary("", name, photoUrl, "", TeamRole.OWNER)
        }

    override fun updateTeam(
        teamId: String, name: String, photoUrl: String?,
        description: String?, defaultRole: TeamRole?,
    ): StoreResult<Unit> =
        unit(
            rpc(
                "team_update",
                buildMap<String, Any?> {
                    put("p_team", teamId); put("p_name", name); put("p_photo_url", photoUrl)
                    if (description != null) put("p_description", description)
                    if (defaultRole != null) put("p_default_role", defaultRole.wire)
                },
            ),
        )

    override fun members(teamId: String): StoreResult<List<TeamMember>> =
        map(rpc("team_members_list", mapOf("p_team" to teamId))) { j ->
            JsonReader.arr(j).mapNotNull(::parseMember)
        }

    override fun inviteByUsername(teamId: String, username: String, role: TeamRole): StoreResult<Unit> =
        unit(rpc("team_invite_username",
            mapOf("p_team" to teamId, "p_username" to username, "p_role" to role.wire)))

    override fun inviteLink(
        teamId: String, role: TeamRole, maxUses: Int, expiresHours: Int,
    ): StoreResult<TeamInviteLink> = map(
        rpc("team_invite_link", mapOf(
            "p_team" to teamId, "p_role" to role.wire,
            "p_max_uses" to maxUses, "p_expires_hours" to expiresHours,
        )),
    ) { j ->
        TeamInviteLink(
            inviteId = JsonReader.str(j, "inviteId") ?: "",
            token = JsonReader.str(j, "token") ?: "",
            expiresAt = JsonReader.str(j, "expiresAt"),
            maxUses = JsonReader.int(j, "maxUses", maxUses),
        )
    }

    override fun myInvites(): StoreResult<List<TeamInvite>> =
        map(rpc("team_my_invites", emptyMap())) { j ->
            JsonReader.arr(j).map { e ->
                TeamInvite(
                    inviteId = JsonReader.str(e, "inviteId") ?: "",
                    teamId = JsonReader.str(e, "teamId") ?: "",
                    teamName = JsonReader.str(e, "teamName") ?: "",
                    teamPhotoUrl = JsonReader.str(e, "teamPhotoUrl"),
                    role = TeamRole.fromWire(JsonReader.str(e, "role")),
                    expiresAt = JsonReader.str(e, "expiresAt"),
                )
            }
        }

    override fun respondInvite(inviteId: String, accept: Boolean): StoreResult<String> =
        map(rpc("team_respond_invite", mapOf("p_invite" to inviteId, "p_accept" to accept))) { j ->
            JsonReader.str(j, "teamId") ?: ""
        }

    override fun acceptInviteLink(token: String): StoreResult<String> =
        map(rpc("team_accept_link", mapOf("p_token" to token))) { j ->
            JsonReader.str(j, "teamId") ?: ""
        }

    override fun revokeInvite(inviteId: String): StoreResult<Unit> =
        unit(rpc("team_revoke_invite", mapOf("p_invite" to inviteId)))

    override fun setMember(
        teamId: String, userId: String, action: String, role: TeamRole?,
    ): StoreResult<Unit> = unit(
        rpc("team_set_member", mapOf(
            "p_team" to teamId, "p_user" to userId,
            "p_action" to action, "p_role" to role?.wire,
        )),
    )

    override fun leaveTeam(teamId: String): StoreResult<Unit> =
        unit(rpc("team_leave", mapOf("p_team" to teamId)))

    // ---- projects & co-editing ----

    override fun shareProject(
        teamId: String, name: String, localRef: String?, files: List<TeamFileSnapshot>,
    ): StoreResult<TeamProjectSummary> = map(
        rpc("team_share_project", mapOf(
            "p_team" to teamId, "p_name" to name, "p_local_ref" to localRef,
            "p_files" to files.map { mapOf("path" to it.path, "content" to it.content) },
        )),
    ) { j ->
        TeamProjectSummary(
            projectId = JsonReader.str(j, "projectId") ?: "",
            teamId = JsonReader.str(j, "teamId") ?: teamId,
            name = JsonReader.str(j, "name") ?: name,
            localRef = localRef,
            fileCount = files.size,
        )
    }

    override fun uploadFiles(
        projectId: String, files: List<TeamFileSnapshot>,
    ): StoreResult<Int> = map(
        rpc("team_upload_files", mapOf(
            "p_project" to projectId,
            "p_files" to files.map { mapOf("path" to it.path, "content" to it.content) },
        )),
    ) { j -> JsonReader.int(j, "uploaded", files.size) }

    override fun projects(teamId: String): StoreResult<List<TeamProjectSummary>> =
        map(rpc("team_projects_list", mapOf("p_team" to teamId))) { j ->
            JsonReader.arr(j).map { e ->
                TeamProjectSummary(
                    projectId = JsonReader.str(e, "projectId") ?: "",
                    teamId = JsonReader.str(e, "teamId") ?: teamId,
                    name = JsonReader.str(e, "name") ?: "",
                    localRef = JsonReader.str(e, "localRef"),
                    fileCount = JsonReader.int(e, "fileCount"),
                    lastSeq = JsonReader.long(e, "lastSeq"),
                )
            }
        }

    override fun snapshot(projectId: String): StoreResult<TeamProjectSnapshot> =
        map(rpc("team_project_snapshot", mapOf("p_project" to projectId))) { j ->
            TeamProjectSnapshot(
                projectId = JsonReader.str(j, "projectId") ?: projectId,
                teamId = JsonReader.str(j, "teamId") ?: "",
                lastSeq = JsonReader.long(j, "lastSeq"),
                files = JsonReader.arr(JsonReader.obj(j)?.get("files")).map { f ->
                    TeamFileSnapshot(
                        path = JsonReader.str(f, "path") ?: "",
                        content = JsonReader.str(f, "content") ?: "",
                        version = JsonReader.long(f, "version"),
                    )
                },
            )
        }

    override fun applyOp(
        projectId: String, path: String, baseVersion: Long, op: TeamTextOp,
    ): StoreResult<TeamApplyResult> = map(
        rpc("team_apply_ops", mapOf(
            "p_project" to projectId, "p_path" to path,
            "p_base_version" to baseVersion, "p_op" to opToJson(op),
        )),
    ) { j ->
        if (JsonReader.bool(j, "conflict")) {
            TeamApplyResult.Conflict(
                version = JsonReader.long(j, "version"),
                intervening = JsonReader.arr(JsonReader.obj(j)?.get("ops")).map { e ->
                    parseRemoteOp(e, path)
                },
            )
        } else {
            TeamApplyResult.Applied(
                version = JsonReader.long(j, "version"),
                seq = JsonReader.long(j, "seq"),
            )
        }
    }

    override fun opsSince(
        projectId: String, afterSeq: Long, limit: Int,
    ): StoreResult<List<TeamRemoteOp>> = map(
        rpc("team_ops_since", mapOf(
            "p_project" to projectId, "p_after_seq" to afterSeq, "p_limit" to limit,
        )),
    ) { j -> JsonReader.arr(j).map { e -> parseRemoteOp(e, JsonReader.str(e, "path") ?: "") } }

    override fun fileOp(
        projectId: String, kind: String, path: String, newPath: String?, content: String,
    ): StoreResult<Long> = map(
        rpc("team_file_op", mapOf(
            "p_project" to projectId, "p_kind" to kind, "p_path" to path,
            "p_new_path" to newPath, "p_content" to content,
        )),
    ) { j -> JsonReader.long(j, "seq") }

    override fun presenceBeat(
        projectId: String, path: String?, cursor: Int?,
        selectionStart: Int?, selectionEnd: Int?, following: String?,
    ): StoreResult<List<TeamPresence>> = map(
        rpc("team_presence_beat", mapOf(
            "p_project" to projectId, "p_path" to path, "p_cursor" to cursor,
            "p_sel_start" to selectionStart, "p_sel_end" to selectionEnd,
            "p_following" to following,
        )),
    ) { j -> parsePresence(j) }

    override fun presence(projectId: String): StoreResult<List<TeamPresence>> =
        map(rpc("team_presence_list", mapOf("p_project" to projectId))) { j -> parsePresence(j) }

    // ---- comments / history / activity / notifications ----

    override fun addComment(
        projectId: String, path: String, line: Int, body: String,
    ): StoreResult<Unit> = unit(
        rpc("team_comment_add", mapOf(
            "p_project" to projectId, "p_path" to path, "p_line" to line, "p_body" to body,
        )),
    )

    override fun comments(projectId: String, path: String?): StoreResult<List<TeamComment>> =
        map(rpc("team_comments_list", mapOf("p_project" to projectId, "p_path" to path))) { j ->
            JsonReader.arr(j).map { e ->
                TeamComment(
                    commentId = JsonReader.str(e, "commentId") ?: "",
                    path = JsonReader.str(e, "path") ?: "",
                    line = JsonReader.int(e, "line"),
                    author = JsonReader.str(e, "author") ?: "",
                    handle = JsonReader.str(e, "handle"),
                    displayName = JsonReader.str(e, "displayName"),
                    avatarUrl = JsonReader.str(e, "avatarUrl"),
                    body = JsonReader.str(e, "body") ?: "",
                    resolved = JsonReader.bool(e, "resolved"),
                    createdAt = JsonReader.str(e, "createdAt"),
                )
            }
        }

    override fun resolveComment(commentId: String, resolved: Boolean): StoreResult<Unit> =
        unit(rpc("team_comment_resolve", mapOf("p_comment" to commentId, "p_resolved" to resolved)))

    override fun history(
        projectId: String, path: String, limit: Int,
    ): StoreResult<List<TeamHistoryEntry>> = map(
        rpc("team_history_list", mapOf("p_project" to projectId, "p_path" to path, "p_limit" to limit)),
    ) { j ->
        JsonReader.arr(j).map { e ->
            TeamHistoryEntry(
                id = JsonReader.long(e, "id"),
                author = JsonReader.str(e, "author"),
                handle = JsonReader.str(e, "handle"),
                displayName = JsonReader.str(e, "displayName"),
                avatarUrl = JsonReader.str(e, "avatarUrl"),
                fileVersion = JsonReader.long(e, "fileVersion"),
                sizeChars = JsonReader.int(e, "sizeChars"),
                createdAt = JsonReader.str(e, "createdAt"),
                role = JsonReader.str(e, "role")?.let { dev.ide.store.TeamRole.fromWire(it) },
            )
        }
    }

    override fun historyText(historyId: Long): StoreResult<String> =
        map(rpc("team_history_text", mapOf("p_history_id" to historyId))) { j ->
            JsonReader.str(j, "content") ?: ""
        }

    override fun historyRestore(historyId: Long): StoreResult<Long> =
        map(rpc("team_history_restore", mapOf("p_history_id" to historyId))) { j ->
            JsonReader.long(j, "version")
        }

    override fun activity(teamId: String, limit: Int): StoreResult<List<TeamActivityEntry>> =
        map(rpc("team_activity_list", mapOf("p_team" to teamId, "p_limit" to limit))) { j ->
            JsonReader.arr(j).map { e ->
                TeamActivityEntry(
                    id = JsonReader.long(e, "id"),
                    actor = JsonReader.str(e, "actor"),
                    handle = JsonReader.str(e, "handle"),
                    displayName = JsonReader.str(e, "displayName"),
                    avatarUrl = JsonReader.str(e, "avatarUrl"),
                    kind = JsonReader.str(e, "kind") ?: "",
                    detail = JsonReader.obj(e)?.get("detail")?.let { JsonWriter.value(it) } ?: "{}",
                    createdAt = JsonReader.str(e, "createdAt"),
                )
            }
        }

    override fun notifications(): StoreResult<List<TeamNotification>> =
        map(rpc("team_notifications_list", emptyMap())) { j ->
            JsonReader.arr(j).map { e ->
                TeamNotification(
                    id = JsonReader.long(e, "id"),
                    kind = JsonReader.str(e, "kind") ?: "",
                    teamId = JsonReader.str(e, "teamId"),
                    teamName = JsonReader.str(e, "teamName"),
                    payload = JsonReader.obj(e)?.get("payload")?.let { JsonWriter.value(it) } ?: "{}",
                    read = JsonReader.bool(e, "read"),
                    createdAt = JsonReader.str(e, "createdAt"),
                )
            }
        }

    override fun markNotificationsRead(ids: List<Long>): StoreResult<Unit> =
        unit(rpcNoEdition("team_notifications_read", mapOf("p_ids" to ids)))

    // ---- discussion (full team chat) ----

    override fun discussion(
        teamId: String, projectId: String?, limit: Int,
    ): StoreResult<TeamDiscussionState> = map(
        rpc("team_discussion_list", mapOf(
            "p_team" to teamId, "p_project" to projectId, "p_limit" to limit,
        )),
    ) { j ->
        TeamDiscussionState(
            messages = JsonReader.arr(JsonReader.obj(j)?.get("messages"))
                .mapNotNull(::parseDiscussionMessage),
            lastReadAt = JsonReader.str(j, "lastReadAt"),
            unread = JsonReader.int(j, "unread"),
        )
    }

    override fun postDiscussion(
        teamId: String, projectId: String?, body: String, replyTo: String?,
    ): StoreResult<String> = map(
        rpc("team_discussion_post", mapOf(
            "p_team" to teamId, "p_project" to projectId,
            "p_body" to body, "p_reply_to" to replyTo,
        )),
    ) { j -> JsonReader.str(j, "id") ?: "" }

    override fun editDiscussion(messageId: String, body: String): StoreResult<Unit> =
        unit(rpc("team_discussion_edit", mapOf("p_message" to messageId, "p_body" to body)))

    override fun deleteDiscussion(messageId: String): StoreResult<Unit> =
        unit(rpc("team_discussion_delete", mapOf("p_message" to messageId)))

    override fun pinDiscussion(messageId: String, pinned: Boolean): StoreResult<Unit> =
        unit(rpc("team_discussion_pin", mapOf("p_message" to messageId, "p_pinned" to pinned)))

    override fun reactDiscussion(messageId: String, emoji: String): StoreResult<Unit> =
        unit(rpc("team_discussion_react", mapOf("p_message" to messageId, "p_emoji" to emoji)))

    override fun markDiscussionRead(teamId: String): StoreResult<Unit> =
        unit(rpc("team_discussion_mark_read", mapOf("p_team" to teamId)))

    override fun discussionTyping(teamId: String, typing: Boolean): StoreResult<List<String>> =
        map(rpc("team_discussion_typing", mapOf("p_team" to teamId, "p_typing" to typing))) { j ->
            JsonReader.arr(j).mapNotNull { e -> JsonReader.str(e, "label") }
        }

    override fun setMemberLabel(teamId: String, userId: String, label: String?): StoreResult<Unit> =
        unit(rpc("team_set_member_label", mapOf(
            "p_team" to teamId, "p_user" to userId, "p_label" to label,
        )))

    // ---- advanced chat: attachments, receipts, edit history, search ----
    // Bytes go through the Storage REST API with the account's own session;
    // the bucket is private and its RLS parses {teamId}/{messageId}/... out
    // of the path, so a non-member (or a kicked/suspended member) cannot
    // read, and only the message author can upload. Metadata is registered
    // by RPC afterwards, which re-checks flag + role + authorship and that
    // the object really exists.

    override fun discussionAttachments(
        teamId: String, messageId: String?, limit: Int,
    ): StoreResult<List<TeamAttachment>> = map(
        rpc("team_discussion_attachments_list", mapOf(
            "p_team" to teamId, "p_message" to messageId, "p_limit" to limit,
        )),
    ) { j -> JsonReader.arr(j).mapNotNull(::parseAttachment) }

    override fun uploadDiscussionAttachment(
        teamId: String, messageId: String, fileName: String,
        contentType: String, bytes: ByteArray,
    ): StoreResult<TeamAttachment> {
        if (!configured) return StoreResult.Unavailable("No store endpoint configured")
        if (bytes.isEmpty() || bytes.size > MAX_ATTACHMENT_BYTES) {
            return StoreResult.Failed("Attachment must be between 1 byte and 25 MiB")
        }
        val safeName = sanitizeFileName(fileName)
        val path = "$teamId/$messageId/$safeName"
        val token = accounts.bearer() ?: return StoreResult.Failed("Sign in first")
        val temp = StoreFs.tempPath("team-attachment", ".bin")
        try {
            if (!StoreFs.writeBytes(temp, bytes)) {
                return StoreResult.Unavailable("Could not stage the attachment")
            }
            var reply = http.upload(
                "POST", "$base/storage/v1/object/$ATTACHMENTS_BUCKET/$path",
                storageHeaders(token) + ("x-upsert" to "true"), temp,
                contentType.ifBlank { "application/octet-stream" },
            )
            if (reply.status == 401) {
                val fresh = accounts.reauthorize(token)
                    ?: return StoreResult.Failed("Sign in first", 401)
                reply = http.upload(
                    "POST", "$base/storage/v1/object/$ATTACHMENTS_BUCKET/$path",
                    storageHeaders(fresh) + ("x-upsert" to "true"), temp,
                    contentType.ifBlank { "application/octet-stream" },
                )
            }
            reply.error?.let { return StoreResult.Unavailable(it) }
            if (reply.status !in 200..299) {
                return StoreResult.Failed(
                    errorMessage(reply.body) ?: "Upload rejected (HTTP ${reply.status})",
                    reply.status,
                )
            }
        } finally {
            StoreFs.delete(temp)
        }
        val registered = map(
            rpc("team_discussion_attachment_register", mapOf(
                "p_message" to messageId, "p_file_name" to safeName,
                "p_content_type" to contentType.ifBlank { "application/octet-stream" },
                "p_size_bytes" to bytes.size,
            )),
        ) { j -> parseAttachment(j) }
        return when (registered) {
            is StoreResult.Ok -> registered.value?.let { StoreResult.Ok(it) }
                ?: StoreResult.Failed("The server did not return the attachment")
            // No metadata row may point at the object: remove it so a retry
            // starts clean instead of leaving an orphan behind.
            is StoreResult.Unavailable -> {
                deleteObject(path); StoreResult.Unavailable(registered.reason)
            }
            is StoreResult.Failed -> {
                deleteObject(path); StoreResult.Failed(registered.message, registered.status)
            }
        }
    }

    override fun deleteDiscussionAttachment(attachment: TeamAttachment): StoreResult<Unit> {
        // Object first (author/admin policy), then the metadata row; a 404
        // means the object is already gone and the row is the only leftover.
        val removed = deleteObject(attachment.storagePath)
        if (removed is StoreResult.Failed && removed.status != 404) return removed
        if (removed is StoreResult.Unavailable) return removed
        return unit(rpc(
            "team_discussion_attachment_delete", mapOf("p_attachment" to attachment.id),
        ))
    }

    override fun discussionAttachmentSignedUrl(
        storagePath: String, expiresSeconds: Int,
    ): StoreResult<String> {
        if (!configured) return StoreResult.Unavailable("No store endpoint configured")
        val token = accounts.bearer() ?: return StoreResult.Failed("Sign in first")
        val payload = JsonWriter.value(
            mapOf("expiresIn" to expiresSeconds.coerceIn(60, 86_400)),
        )
        fun sign(bearer: String) = http.request(
            "POST", "$base/storage/v1/object/sign/$ATTACHMENTS_BUCKET/$storagePath",
            storageHeaders(bearer) + ("Content-Type" to "application/json"), payload,
        )
        var reply = sign(token)
        if (reply.status == 401) {
            val fresh = accounts.reauthorize(token)
                ?: return StoreResult.Failed("Sign in first", 401)
            reply = sign(fresh)
        }
        reply.error?.let { return StoreResult.Unavailable(it) }
        if (reply.status !in 200..299) {
            return StoreResult.Failed(
                errorMessage(reply.body) ?: "Could not sign that file (HTTP ${reply.status})",
                reply.status,
            )
        }
        val signed = JsonReader.str(JsonReader.parseOrNull(reply.body), "signedURL")
            ?: return StoreResult.Failed("The server did not return a signed URL")
        return StoreResult.Ok(
            if (signed.startsWith("http")) signed else "$base/storage/v1$signed",
        )
    }

    override fun downloadDiscussionAttachment(storagePath: String): StoreResult<ByteArray> {
        if (!configured) return StoreResult.Unavailable("No store endpoint configured")
        val token = accounts.bearer() ?: return StoreResult.Failed("Sign in first")
        val url = "$base/storage/v1/object/$ATTACHMENTS_BUCKET/$storagePath"
        val temp = StoreFs.tempPath("team-attachment", ".bin")
        try {
            var reply = http.download(
                url, storageHeaders(token), temp, limitBytes = MAX_ATTACHMENT_BYTES.toLong(),
            )
            if (reply.status == 401) {
                val fresh = accounts.reauthorize(token)
                    ?: return StoreResult.Failed("Sign in first", 401)
                reply = http.download(
                    url, storageHeaders(fresh), temp,
                    limitBytes = MAX_ATTACHMENT_BYTES.toLong(),
                )
            }
            reply.error?.let { return StoreResult.Unavailable(it) }
            if (reply.tooLarge) return StoreResult.Failed("That attachment is too large")
            if (reply.status !in 200..299) {
                return StoreResult.Failed(
                    "Could not read that file (HTTP ${reply.status})", reply.status,
                )
            }
            val bytes = StoreFs.readBytes(temp)
                ?: return StoreResult.Unavailable("Could not read the downloaded file")
            return StoreResult.Ok(bytes)
        } finally {
            StoreFs.delete(temp)
        }
    }

    override fun discussionReadReceipts(teamId: String): StoreResult<List<TeamReadReceipt>> =
        map(rpc("team_discussion_read_receipts", mapOf("p_team" to teamId))) { j ->
            JsonReader.arr(j).map { e ->
                TeamReadReceipt(
                    userId = JsonReader.str(e, "userId") ?: "",
                    handle = JsonReader.str(e, "handle"),
                    displayName = JsonReader.str(e, "displayName"),
                    avatarUrl = JsonReader.str(e, "avatarUrl"),
                    role = TeamRole.fromWire(JsonReader.str(e, "role")),
                    label = JsonReader.str(e, "label"),
                    verified = JsonReader.bool(e, "verified"),
                    lastReadAt = JsonReader.str(e, "lastReadAt"),
                    mine = JsonReader.bool(e, "mine"),
                )
            }
        }

    override fun discussionEditHistory(messageId: String): StoreResult<List<TeamMessageEdit>> =
        map(rpc("team_discussion_edit_history", mapOf("p_message" to messageId))) { j ->
            JsonReader.arr(j).map { e ->
                TeamMessageEdit(
                    id = JsonReader.long(e, "id"),
                    messageId = JsonReader.str(e, "messageId") ?: messageId,
                    editor = JsonReader.str(e, "editor") ?: "",
                    previousBody = JsonReader.str(e, "previousBody") ?: "",
                    editedAt = JsonReader.str(e, "editedAt"),
                )
            }
        }

    override fun searchDiscussion(
        teamId: String, query: String?, authorId: String?,
        pinnedOnly: Boolean, hasCode: Boolean, projectId: String?, limit: Int,
    ): StoreResult<List<TeamDiscussionMessage>> = map(
        rpc("team_discussion_search", mapOf(
            "p_team" to teamId, "p_query" to query, "p_author" to authorId,
            "p_pinned_only" to pinnedOnly, "p_has_code" to hasCode,
            "p_project" to projectId, "p_limit" to limit,
        )),
    ) { j -> JsonReader.arr(j).mapNotNull(::parseDiscussionMessage) }

    private fun storageHeaders(token: String): Map<String, String> = mapOf(
        "apikey" to apiKey,
        "Authorization" to "Bearer $token",
    )

    private fun deleteObject(storagePath: String): StoreResult<Unit> {
        val token = accounts.bearer() ?: return StoreResult.Failed("Sign in first")
        fun delete(bearer: String) = http.request(
            "DELETE", "$base/storage/v1/object/$ATTACHMENTS_BUCKET/$storagePath",
            storageHeaders(bearer),
        )
        var reply = delete(token)
        if (reply.status == 401) {
            val fresh = accounts.reauthorize(token)
                ?: return StoreResult.Failed("Sign in first", 401)
            reply = delete(fresh)
        }
        reply.error?.let { return StoreResult.Unavailable(it) }
        return if (reply.status in 200..299) StoreResult.Ok(Unit)
        else StoreResult.Failed(
            errorMessage(reply.body) ?: "Could not delete that file (HTTP ${reply.status})",
            reply.status,
        )
    }

    private fun parseAttachment(j: Any?): TeamAttachment? {
        val id = JsonReader.str(j, "id") ?: return null
        return TeamAttachment(
            id = id,
            messageId = JsonReader.str(j, "messageId") ?: "",
            teamId = JsonReader.str(j, "teamId") ?: "",
            uploader = JsonReader.str(j, "uploader") ?: "",
            storagePath = JsonReader.str(j, "storagePath") ?: "",
            fileName = JsonReader.str(j, "fileName") ?: "",
            contentType = JsonReader.str(j, "contentType")
                ?: "application/octet-stream",
            sizeBytes = JsonReader.long(j, "sizeBytes"),
            createdAt = JsonReader.str(j, "createdAt"),
        )
    }

    /** One safe path segment: no slashes, no leading dots, bounded length. */
    private fun sanitizeFileName(fileName: String): String {
        val cleaned = fileName.substringAfterLast('/').substringAfterLast('\\')
            .map { c ->
                if (c.isLetterOrDigit() || c == '.' || c == '-' || c == '_') c else '_'
            }
            .joinToString("")
            .trim('.')
            .take(120)
        return cleaned.ifBlank { "file" }
    }

    private fun parseDiscussionMessage(j: Any?): TeamDiscussionMessage? {
        val id = JsonReader.str(j, "id") ?: return null
        return TeamDiscussionMessage(
            id = id,
            teamId = JsonReader.str(j, "teamId") ?: "",
            projectId = JsonReader.str(j, "projectId"),
            author = JsonReader.str(j, "author") ?: "",
            handle = JsonReader.str(j, "handle"),
            displayName = JsonReader.str(j, "displayName"),
            avatarUrl = JsonReader.str(j, "avatarUrl"),
            verified = JsonReader.bool(j, "verified"),
            role = TeamRole.fromWire(JsonReader.str(j, "role")),
            label = JsonReader.str(j, "label"),
            body = JsonReader.str(j, "body") ?: "",
            replyTo = JsonReader.str(j, "replyTo"),
            replyAuthorLabel = JsonReader.str(j, "replyAuthorLabel"),
            replyBody = JsonReader.str(j, "replyBody"),
            edited = JsonReader.bool(j, "edited"),
            deleted = JsonReader.bool(j, "deleted"),
            pinned = JsonReader.bool(j, "pinned"),
            createdAt = JsonReader.str(j, "createdAt"),
            mine = JsonReader.bool(j, "mine"),
            reactions = JsonReader.arr(JsonReader.obj(j)?.get("reactions")).map { r ->
                TeamReaction(
                    emoji = JsonReader.str(r, "emoji") ?: "",
                    count = JsonReader.int(r, "count"),
                    mine = JsonReader.bool(r, "mine"),
                )
            },
        )
    }

    // ---- parsing ----

    private fun parseTeam(j: Any?): TeamSummary? {
        val id = JsonReader.str(j, "id") ?: return null
        return TeamSummary(
            id = id,
            name = JsonReader.str(j, "name") ?: "",
            photoUrl = JsonReader.str(j, "photoUrl"),
            ownerId = JsonReader.str(j, "ownerId") ?: "",
            myRole = TeamRole.fromWire(JsonReader.str(j, "myRole")),
            myStatus = JsonReader.str(j, "myStatus") ?: "active",
            memberCount = JsonReader.int(j, "memberCount"),
            projectCount = JsonReader.int(j, "projectCount"),
            description = JsonReader.str(j, "description"),
            defaultRole = TeamRole.fromWire(JsonReader.str(j, "defaultRole")),
            createdAt = JsonReader.str(j, "createdAt"),
            onlineCount = JsonReader.int(j, "onlineCount"),
            pendingInvites = JsonReader.int(j, "pendingInvites"),
        )
    }

    private fun parseMember(j: Any?): TeamMember? {
        val userId = JsonReader.str(j, "userId") ?: return null
        return TeamMember(
            userId = userId,
            role = TeamRole.fromWire(JsonReader.str(j, "role")),
            status = JsonReader.str(j, "status") ?: "active",
            color = JsonReader.str(j, "color") ?: dev.ide.store.TeamOt.colorFor(userId),
            handle = JsonReader.str(j, "handle"),
            displayName = JsonReader.str(j, "displayName"),
            avatarUrl = JsonReader.str(j, "avatarUrl"),
            verified = JsonReader.bool(j, "verified"),
            label = JsonReader.str(j, "label"),
        )
    }

    private fun parsePresence(j: Any?): List<TeamPresence> =
        JsonReader.arr(j).map { e ->
            TeamPresence(
                userId = JsonReader.str(e, "userId") ?: "",
                path = JsonReader.str(e, "path"),
                cursor = JsonReader.obj(e)?.get("cursor")?.let { JsonReader.int(e, "cursor") },
                selectionStart = JsonReader.obj(e)?.get("selectionStart")
                    ?.let { JsonReader.int(e, "selectionStart") },
                selectionEnd = JsonReader.obj(e)?.get("selectionEnd")
                    ?.let { JsonReader.int(e, "selectionEnd") },
                following = JsonReader.str(e, "following"),
                color = JsonReader.str(e, "color")
                    ?: dev.ide.store.TeamOt.colorFor(JsonReader.str(e, "userId") ?: ""),
                handle = JsonReader.str(e, "handle"),
                displayName = JsonReader.str(e, "displayName"),
                avatarUrl = JsonReader.str(e, "avatarUrl"),
                role = TeamRole.fromWire(JsonReader.str(e, "role")),
            )
        }

    private fun parseRemoteOp(e: Any?, fallbackPath: String): TeamRemoteOp {
        val author = JsonReader.str(e, "author") ?: ""
        val kind = JsonReader.str(e, "kind") ?: "edit"
        val opJson = JsonReader.obj(e)?.get("op")
        val restoreContent = JsonReader.str(opJson, "content")
        val newPath = JsonReader.str(opJson, "newPath")
        val components = JsonReader.arr(opJson).mapNotNull { c ->
            val m = JsonReader.obj(c) ?: return@mapNotNull null
            when {
                m.containsKey("r") -> TeamOpComponent.Retain(JsonReader.int(c, "r"))
                m.containsKey("d") -> TeamOpComponent.Delete(JsonReader.int(c, "d"))
                m.containsKey("i") -> TeamOpComponent.Insert(JsonReader.str(c, "i") ?: "")
                else -> null
            }
        }
        return TeamRemoteOp(
            seq = JsonReader.long(e, "seq"),
            path = JsonReader.str(e, "path") ?: fallbackPath,
            author = author,
            fileVersion = JsonReader.obj(e)?.get("fileVersion")
                ?.let { JsonReader.long(e, "fileVersion") },
            kind = kind,
            op = if (kind == "edit" && restoreContent == null) {
                TeamTextOp(author, dev.ide.store.TeamOt.normalize(components))
            } else null,
            newPath = newPath,
            restoreContent = restoreContent,
        )
    }

    private fun opToJson(op: TeamTextOp): List<Map<String, Any?>> =
        op.components.map { c ->
            when (c) {
                is TeamOpComponent.Retain -> mapOf("r" to c.count)
                is TeamOpComponent.Delete -> mapOf("d" to c.count)
                is TeamOpComponent.Insert -> mapOf("i" to c.text)
            }
        }

    private companion object {
        /** Private bucket from 029_team_chat_advanced.sql. */
        const val ATTACHMENTS_BUCKET = "team-chat-attachments"

        /** 25 MiB, matching the bucket limit and the register RPC. */
        const val MAX_ATTACHMENT_BYTES = 26_214_400
    }
}
