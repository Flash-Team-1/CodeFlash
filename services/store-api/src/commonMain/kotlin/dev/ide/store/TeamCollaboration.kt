package dev.ide.store

/**
 * Team collaboration port: teams, invites, roles, shared projects, realtime
 * co-editing, comments, presence, history and the server feature flag that
 * gates all of it (025_team_collaboration.sql).
 *
 * The code ships in BOTH editions; whether it is reachable is the server's
 * decision. [flagState] is asked at start and refreshed (realtime on the flag
 * row, poll as fallback): flag off hides every entry point here AND every RPC
 * behind this port rejects, so hiding is presentation, not protection. The
 * edition string is client-reported — a modified stable build could claim
 * "beta" — while audience (verified/usernames/rollout) and role enforcement
 * are computed server-side from account data. That split is stated plainly
 * because the beta audience is a rollout gate, not a security boundary.
 *
 * Roles: owner > admin > editor > viewer. A viewer cannot edit even from a
 * modified client (the RPC re-checks), and kick/suspend land on the next
 * call because membership is read live in the database.
 */

enum class TeamRole { OWNER, ADMIN, EDITOR, VIEWER;

    val wire: String get() = name.lowercase()
    val rank: Int get() = when (this) { OWNER -> 4; ADMIN -> 3; EDITOR -> 2; VIEWER -> 1 }
    fun atLeast(other: TeamRole): Boolean = rank >= other.rank

    companion object {
        fun fromWire(wire: String?): TeamRole =
            entries.firstOrNull { it.wire == wire?.lowercase() } ?: VIEWER
    }
}

data class TeamFlagState(
    val enabled: Boolean = false,
    /** Whether THIS account in THIS edition may use team collaboration now. */
    val allowed: Boolean = false,
    val audience: String = "beta",
    val edition: String = "stable",
)

/** The flag as a moderator edits it (Moderation screen, admin/moderator only). */
data class TeamFlagAdmin(
    val enabled: Boolean,
    val audience: String,
    val usernames: List<String>,
    val rolloutPercent: Int,
    val updatedAt: String? = null,
)

data class TeamFlagAuditEntry(
    val id: Long,
    val actor: String?,
    val oldValue: String?,
    val newValue: String,
    val createdAt: String,
)

data class TeamSummary(
    val id: String,
    val name: String,
    val photoUrl: String?,
    val ownerId: String,
    val myRole: TeamRole,
    val myStatus: String = "active",
    val memberCount: Int = 0,
    val projectCount: Int = 0,
    /** Team description set by an owner/admin (031), or null. */
    val description: String? = null,
    /** Role a new invitee joins with when the inviter picks none (server default). */
    val defaultRole: TeamRole = TeamRole.EDITOR,
    val createdAt: String? = null,
    /** Active members with a fresh presence heartbeat in this team's projects. */
    val onlineCount: Int = 0,
    /** Pending invitations (owner/admin only; 0 for editor/viewer). */
    val pendingInvites: Int = 0,
)

data class TeamMember(
    val userId: String,
    val role: TeamRole,
    val status: String = "active",
    val color: String,
    val handle: String? = null,
    val displayName: String? = null,
    val avatarUrl: String? = null,
    val verified: Boolean = false,
    /** Custom member label set by an owner/admin (e.g. "Android lead"), or null. */
    val label: String? = null,
)

data class TeamInvite(
    val inviteId: String,
    val teamId: String,
    val teamName: String,
    val teamPhotoUrl: String?,
    val role: TeamRole,
    val expiresAt: String?,
)

data class TeamInviteLink(
    val inviteId: String,
    /** Raw token, shown once for the share sheet; the server stores its hash. */
    val token: String,
    val expiresAt: String?,
    val maxUses: Int,
)

data class TeamProjectSummary(
    val projectId: String,
    val teamId: String,
    val name: String,
    val localRef: String?,
    val fileCount: Int = 0,
    val lastSeq: Long = 0,
)

data class TeamFileSnapshot(val path: String, val content: String, val version: Long)

data class TeamProjectSnapshot(
    val projectId: String,
    val teamId: String,
    val lastSeq: Long,
    val files: List<TeamFileSnapshot>,
)

/** One sequenced op from the server log (edit, or file create/delete/rename). */
data class TeamRemoteOp(
    val seq: Long,
    val path: String,
    val author: String,
    val fileVersion: Long?,
    val kind: String,
    /** Edit components; empty for file ops. Restore ops carry [restoreContent]. */
    val op: TeamTextOp?,
    val newPath: String? = null,
    val restoreContent: String? = null,
)

/** Result of submitting an edit: landed, or conflict with intervening ops. */
sealed interface TeamApplyResult {
    data class Applied(val version: Long, val seq: Long) : TeamApplyResult
    data class Conflict(val version: Long, val intervening: List<TeamRemoteOp>) : TeamApplyResult
}

data class TeamPresence(
    val userId: String,
    val path: String?,
    val cursor: Int?,
    val selectionStart: Int?,
    val selectionEnd: Int?,
    val following: String?,
    val color: String,
    val handle: String? = null,
    val displayName: String? = null,
    val avatarUrl: String? = null,
    val role: TeamRole = TeamRole.VIEWER,
)

data class TeamComment(
    val commentId: String,
    val path: String,
    val line: Int,
    val author: String,
    val handle: String? = null,
    val displayName: String? = null,
    val avatarUrl: String? = null,
    val body: String,
    val resolved: Boolean = false,
    val createdAt: String? = null,
)

data class TeamHistoryEntry(
    val id: Long,
    val author: String?,
    val handle: String? = null,
    val displayName: String? = null,
    val avatarUrl: String? = null,
    val fileVersion: Long,
    val sizeChars: Int,
    val createdAt: String?,
    /** The author's current team role, when the server returns it (older servers do not). */
    val role: TeamRole? = null,
)

data class TeamActivityEntry(
    val id: Long,
    val actor: String?,
    val handle: String? = null,
    val displayName: String? = null,
    val avatarUrl: String? = null,
    val kind: String,
    val detail: String,
    val createdAt: String?,
)

data class TeamNotification(
    val id: Long,
    val kind: String,
    val teamId: String?,
    val teamName: String?,
    val payload: String,
    val read: Boolean,
    val createdAt: String?,
)

/** One emoji reaction tally on a discussion message; [mine] = I reacted. */
data class TeamReaction(
    val emoji: String,
    val count: Int = 0,
    val mine: Boolean = false,
)

/**
 * One message in the team discussion (full chat). [body] is Markdown with
 * fenced code blocks. A deleted message keeps its row with [deleted] set so
 * replies/pins keep their anchor; the server blanks the body. [label] is the
 * author's custom member label at read time; [replyAuthorLabel]/[replyBody]
 * are the quoted original's display label and (truncated) body.
 */
data class TeamDiscussionMessage(
    val id: String,
    val teamId: String,
    val projectId: String? = null,
    val author: String,
    val handle: String? = null,
    val displayName: String? = null,
    val avatarUrl: String? = null,
    val verified: Boolean = false,
    val role: TeamRole = TeamRole.VIEWER,
    val label: String? = null,
    val body: String = "",
    val replyTo: String? = null,
    val replyAuthorLabel: String? = null,
    val replyBody: String? = null,
    val edited: Boolean = false,
    val deleted: Boolean = false,
    val pinned: Boolean = false,
    val createdAt: String? = null,
    val mine: Boolean = false,
    val reactions: List<TeamReaction> = emptyList(),
    /** Filled by the caller from [TeamCollaborationService.discussionAttachments]. */
    val attachments: List<TeamAttachment> = emptyList(),
)

/**
 * One file attached to a discussion message (029_team_chat_advanced.sql).
 * The bytes live in the private `team-chat-attachments` bucket at
 * [storagePath] = {teamId}/{messageId}/{fileName}; there is no public URL —
 * read via a signed URL or [TeamCollaborationService.downloadDiscussionAttachment].
 */
data class TeamAttachment(
    val id: String,
    val messageId: String,
    val teamId: String,
    val uploader: String,
    val storagePath: String,
    val fileName: String,
    val contentType: String = "application/octet-stream",
    val sizeBytes: Long = 0,
    val createdAt: String? = null,
)

/**
 * One active member's read marker. They have read a message when
 * [lastReadAt] >= the message's createdAt (ISO timestamps compare
 * lexicographically); null = never marked read. Kicked/suspended members
 * are excluded server-side.
 */
data class TeamReadReceipt(
    val userId: String,
    val handle: String? = null,
    val displayName: String? = null,
    val avatarUrl: String? = null,
    val role: TeamRole = TeamRole.VIEWER,
    val label: String? = null,
    val verified: Boolean = false,
    val lastReadAt: String? = null,
    val mine: Boolean = false,
)

/** One previous body of an edited message; author/admin-readable only. */
data class TeamMessageEdit(
    val id: Long,
    val messageId: String,
    val editor: String,
    val previousBody: String,
    val editedAt: String? = null,
)

/** A discussion page plus my read state: [lastReadAt] drives the unread separator. */
data class TeamDiscussionState(
    val messages: List<TeamDiscussionMessage> = emptyList(),
    val lastReadAt: String? = null,
    val unread: Int = 0,
)

/** Counts only — an owner/admin never reads another team's code through this. */
data class TeamStats(
    val members: Int = 0,
    val projects: Int = 0,
    val files: Int = 0,
    val ops: Int = 0,
    val comments: Int = 0,
    val openComments: Int = 0,
    val teams: Int = 0,
)

interface TeamCollaborationService {
    /** Whether this build has a team transport at all (endpoint + account). */
    fun available(): Boolean = false

    /** This build's edition, sent with every call: "beta" or "stable". */
    fun edition(): String = "stable"

    /** Flag check: at start, then realtime/poll refresh. */
    fun flagState(): StoreResult<TeamFlagState> =
        StoreResult.Unavailable("Team collaboration is not available in this build")

    // Moderation control (admin/moderator only; works while the flag is off).
    fun adminFlag(): StoreResult<TeamFlagAdmin> =
        StoreResult.Unavailable("Not available in this build")
    fun adminSetFlag(
        enabled: Boolean, audience: String, usernames: List<String>, rolloutPercent: Int,
    ): StoreResult<TeamFlagAdmin> = StoreResult.Unavailable("Not available in this build")
    fun adminFlagAudit(limit: Int = 50): StoreResult<List<TeamFlagAuditEntry>> =
        StoreResult.Unavailable("Not available in this build")
    fun stats(teamId: String? = null): StoreResult<TeamStats> =
        StoreResult.Unavailable("Not available in this build")

    fun myTeams(): StoreResult<List<TeamSummary>> =
        StoreResult.Unavailable("Team collaboration is not available in this build")
    fun createTeam(
        name: String, photoUrl: String? = null,
        description: String? = null, defaultRole: TeamRole? = null,
    ): StoreResult<TeamSummary> =
        StoreResult.Unavailable("Team collaboration is not available in this build")
    /**
     * Admin+. A null [description]/[defaultRole] keeps the stored value; an
     * empty description clears it (the server applies the same rule).
     */
    fun updateTeam(
        teamId: String, name: String, photoUrl: String?,
        description: String? = null, defaultRole: TeamRole? = null,
    ): StoreResult<Unit> =
        StoreResult.Unavailable("Team collaboration is not available in this build")
    fun members(teamId: String): StoreResult<List<TeamMember>> =
        StoreResult.Unavailable("Team collaboration is not available in this build")
    fun inviteByUsername(teamId: String, username: String, role: TeamRole): StoreResult<Unit> =
        StoreResult.Unavailable("Team collaboration is not available in this build")
    fun inviteLink(
        teamId: String, role: TeamRole, maxUses: Int = 1, expiresHours: Int = 168,
    ): StoreResult<TeamInviteLink> =
        StoreResult.Unavailable("Team collaboration is not available in this build")
    fun myInvites(): StoreResult<List<TeamInvite>> =
        StoreResult.Unavailable("Team collaboration is not available in this build")
    fun respondInvite(inviteId: String, accept: Boolean): StoreResult<String> =
        StoreResult.Unavailable("Team collaboration is not available in this build")
    fun acceptInviteLink(token: String): StoreResult<String> =
        StoreResult.Unavailable("Team collaboration is not available in this build")
    fun revokeInvite(inviteId: String): StoreResult<Unit> =
        StoreResult.Unavailable("Team collaboration is not available in this build")

    /** action: role | kick | suspend | unsuspend | transfer. Instant server-side. */
    fun setMember(teamId: String, userId: String, action: String, role: TeamRole? = null): StoreResult<Unit> =
        StoreResult.Unavailable("Team collaboration is not available in this build")
    fun leaveTeam(teamId: String): StoreResult<Unit> =
        StoreResult.Unavailable("Team collaboration is not available in this build")

    fun shareProject(
        teamId: String, name: String, localRef: String?,
        files: List<TeamFileSnapshot>,
    ): StoreResult<TeamProjectSummary> =
        StoreResult.Unavailable("Team collaboration is not available in this build")
    /** Upload one batch of project files (chunked share / re-sync). Returns files stored. */
    fun uploadFiles(projectId: String, files: List<TeamFileSnapshot>): StoreResult<Int> =
        StoreResult.Unavailable("Team collaboration is not available in this build")
    fun projects(teamId: String): StoreResult<List<TeamProjectSummary>> =
        StoreResult.Unavailable("Team collaboration is not available in this build")
    fun snapshot(projectId: String): StoreResult<TeamProjectSnapshot> =
        StoreResult.Unavailable("Team collaboration is not available in this build")

    /** Submit one component op against [baseVersion]; conflict returns the intervening ops to transform over. */
    fun applyOp(
        projectId: String, path: String, baseVersion: Long, op: TeamTextOp,
    ): StoreResult<TeamApplyResult> =
        StoreResult.Unavailable("Team collaboration is not available in this build")

    /** Reconnect resync / realtime-gap backfill: ops after [afterSeq]. */
    fun opsSince(projectId: String, afterSeq: Long, limit: Int = 500): StoreResult<List<TeamRemoteOp>> =
        StoreResult.Unavailable("Team collaboration is not available in this build")

    /** kind: create | delete | rename. */
    fun fileOp(
        projectId: String, kind: String, path: String,
        newPath: String? = null, content: String = "",
    ): StoreResult<Long> =
        StoreResult.Unavailable("Team collaboration is not available in this build")

    /** Heartbeat with cursor/selection; returns everyone's fresh presence. */
    fun presenceBeat(
        projectId: String, path: String?, cursor: Int?,
        selectionStart: Int?, selectionEnd: Int?, following: String?,
    ): StoreResult<List<TeamPresence>> =
        StoreResult.Unavailable("Team collaboration is not available in this build")
    fun presence(projectId: String): StoreResult<List<TeamPresence>> =
        StoreResult.Unavailable("Team collaboration is not available in this build")

    fun addComment(projectId: String, path: String, line: Int, body: String): StoreResult<Unit> =
        StoreResult.Unavailable("Team collaboration is not available in this build")
    fun comments(projectId: String, path: String? = null): StoreResult<List<TeamComment>> =
        StoreResult.Unavailable("Team collaboration is not available in this build")
    fun resolveComment(commentId: String, resolved: Boolean): StoreResult<Unit> =
        StoreResult.Unavailable("Team collaboration is not available in this build")

    fun history(projectId: String, path: String, limit: Int = 50): StoreResult<List<TeamHistoryEntry>> =
        StoreResult.Unavailable("Team collaboration is not available in this build")
    fun historyText(historyId: Long): StoreResult<String> =
        StoreResult.Unavailable("Team collaboration is not available in this build")
    fun historyRestore(historyId: Long): StoreResult<Long> =
        StoreResult.Unavailable("Team collaboration is not available in this build")

    fun activity(teamId: String, limit: Int = 100): StoreResult<List<TeamActivityEntry>> =
        StoreResult.Unavailable("Team collaboration is not available in this build")
    fun notifications(): StoreResult<List<TeamNotification>> =
        StoreResult.Unavailable("Team collaboration is not available in this build")
    fun markNotificationsRead(ids: List<Long>): StoreResult<Unit> =
        StoreResult.Unavailable("Team collaboration is not available in this build")

    // ---- discussion (full team chat; Markdown + fenced code) ----

    /** Latest [limit] messages, oldest first; [projectId] scopes to a project thread. */
    fun discussion(
        teamId: String, projectId: String? = null, limit: Int = 200,
    ): StoreResult<TeamDiscussionState> =
        StoreResult.Unavailable("Team collaboration is not available in this build")
    fun postDiscussion(
        teamId: String, projectId: String?, body: String, replyTo: String?,
    ): StoreResult<String> =
        StoreResult.Unavailable("Team collaboration is not available in this build")
    fun editDiscussion(messageId: String, body: String): StoreResult<Unit> =
        StoreResult.Unavailable("Team collaboration is not available in this build")
    fun deleteDiscussion(messageId: String): StoreResult<Unit> =
        StoreResult.Unavailable("Team collaboration is not available in this build")
    /** Owner/admin only (server re-checks). */
    fun pinDiscussion(messageId: String, pinned: Boolean): StoreResult<Unit> =
        StoreResult.Unavailable("Team collaboration is not available in this build")
    /** Toggle my [emoji] reaction on a message. */
    fun reactDiscussion(messageId: String, emoji: String): StoreResult<Unit> =
        StoreResult.Unavailable("Team collaboration is not available in this build")
    fun markDiscussionRead(teamId: String): StoreResult<Unit> =
        StoreResult.Unavailable("Team collaboration is not available in this build")
    /** Display labels of members typing now (also my typing heartbeat). */
    fun discussionTyping(teamId: String, typing: Boolean = false): StoreResult<List<String>> =
        StoreResult.Unavailable("Team collaboration is not available in this build")
    /** Owner/admin only; empty/null [label] clears it. */
    fun setMemberLabel(teamId: String, userId: String, label: String?): StoreResult<Unit> =
        StoreResult.Unavailable("Team collaboration is not available in this build")

    // ---- advanced chat: attachments, receipts, edit history, search ----

    /**
     * Attachments of one message, or the team's latest when [messageId] is
     * null; newest first either way (group by messageId to render).
     */
    fun discussionAttachments(
        teamId: String, messageId: String? = null, limit: Int = 500,
    ): StoreResult<List<TeamAttachment>> =
        StoreResult.Unavailable("Team collaboration is not available in this build")

    /**
     * Upload [bytes] to the private bucket under the caller's own message
     * and register the metadata. The message must already exist (post it
     * first); only its author may attach. Caps: 25 MiB, 10 per message.
     */
    fun uploadDiscussionAttachment(
        teamId: String, messageId: String, fileName: String,
        contentType: String, bytes: ByteArray,
    ): StoreResult<TeamAttachment> =
        StoreResult.Unavailable("Team collaboration is not available in this build")

    /** Delete the object + metadata. Author or owner/admin (server re-checks). */
    fun deleteDiscussionAttachment(attachment: TeamAttachment): StoreResult<Unit> =
        StoreResult.Unavailable("Team collaboration is not available in this build")

    /** Short-lived signed URL for rendering/downloading in a viewer. */
    fun discussionAttachmentSignedUrl(
        storagePath: String, expiresSeconds: Int = 3600,
    ): StoreResult<String> =
        StoreResult.Unavailable("Team collaboration is not available in this build")

    /** Download the attachment bytes with the account's own session. */
    fun downloadDiscussionAttachment(storagePath: String): StoreResult<ByteArray> =
        StoreResult.Unavailable("Team collaboration is not available in this build")

    /** Every active member's read marker (who read up to when). */
    fun discussionReadReceipts(teamId: String): StoreResult<List<TeamReadReceipt>> =
        StoreResult.Unavailable("Team collaboration is not available in this build")

    /** Previous bodies, oldest first. Author or owner/admin only. */
    fun discussionEditHistory(messageId: String): StoreResult<List<TeamMessageEdit>> =
        StoreResult.Unavailable("Team collaboration is not available in this build")

    /**
     * Filtered search, newest first, deleted excluded. [projectId] null
     * searches every scope (team channel + projects); set, only that
     * project's channel. [query] is a case-insensitive substring.
     */
    fun searchDiscussion(
        teamId: String, query: String? = null, authorId: String? = null,
        pinnedOnly: Boolean = false, hasCode: Boolean = false,
        projectId: String? = null, limit: Int = 50,
    ): StoreResult<List<TeamDiscussionMessage>> =
        StoreResult.Unavailable("Team collaboration is not available in this build")

    companion object {
        val Unsupported: TeamCollaborationService = object : TeamCollaborationService {}
    }
}
