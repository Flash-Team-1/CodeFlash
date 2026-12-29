package dev.ide.ui.backend

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Team collaboration as the UI sees it: teams, invites, roles, shared
 * projects, live co-editing presence, comments, history, activity and the
 * moderation flag control.
 *
 * The feature ships in both editions (stable + beta); whether it is
 * reachable is decided by the server flag ([flag], checked at start and
 * refreshed by realtime/poll). Flag off hides every entry point — and the
 * server rejects the calls anyway, so hiding is presentation, not
 * protection. Roles are enforced server-side on every write: a viewer
 * cannot edit even from a modified client, and kick/suspend land instantly.
 *
 * Co-editing itself (OT transform, offline queue, reconnect merge) lives in
 * the backend session; the editor only reports local text/cursor and draws
 * [UiTeamSessionState.presence] as colored remote cursors/selections.
 */

data class UiTeamOutcome<T>(val value: T? = null, val error: String? = null) {
    val ok: Boolean get() = error == null
    companion object {
        fun <T> ok(value: T): UiTeamOutcome<T> = UiTeamOutcome(value = value)
        fun <T> fail(error: String): UiTeamOutcome<T> = UiTeamOutcome(error = error)
    }
}

data class UiTeamFlag(
    val enabled: Boolean = false,
    val allowed: Boolean = false,
    val audience: String = "beta",
    val edition: String = "stable",
)

data class UiTeamFlagAdmin(
    val enabled: Boolean,
    val audience: String,
    val usernames: List<String>,
    val rolloutPercent: Int,
    val updatedAt: String? = null,
)

data class UiTeamFlagAudit(
    val id: Long,
    val actor: String?,
    val summary: String,
    val createdAt: String,
)

data class UiTeam(
    val id: String,
    val name: String,
    val photoUrl: String?,
    val ownerId: String,
    /** owner | admin | editor | viewer */
    val myRole: String,
    val myStatus: String = "active",
    val memberCount: Int = 0,
    val projectCount: Int = 0,
    /** Team description set by an owner/admin, or null. */
    val description: String? = null,
    /** admin | editor | viewer — what a new invitee joins as by default. */
    val defaultRole: String = "editor",
    val createdAt: String? = null,
    /** Active members in this team's projects right now (presence heartbeat). */
    val onlineCount: Int = 0,
    /** Pending invitations (owner/admin only; 0 for editor/viewer). */
    val pendingInvites: Int = 0,
) {
    val canManage: Boolean get() = myRole == "owner" || myRole == "admin"
    val canShare: Boolean get() = canManage || myRole == "editor"
}

/** Real share progress: files collected, then uploaded batch by batch. */
data class UiTeamShareProgress(
    /** collecting | uploading | done */
    val phase: String,
    val filesDone: Int = 0,
    val totalFiles: Int = 0,
) {
    val fraction: Float
        get() = if (totalFiles <= 0) 0f else (filesDone.toFloat() / totalFiles).coerceIn(0f, 1f)
}

data class UiTeamMember(
    val userId: String,
    val role: String,
    val status: String = "active",
    val color: String,
    val handle: String? = null,
    val displayName: String? = null,
    val avatarUrl: String? = null,
    val verified: Boolean = false,
    /** Custom member label set by an owner/admin, or null. */
    val label: String? = null,
) {
    /** How the member is named in lists (not the custom [label]). */
    val displayLabel: String get() = displayName ?: handle?.let { "@$it" } ?: userId.take(8)
}

data class UiTeamInvite(
    val inviteId: String,
    val teamId: String,
    val teamName: String,
    val teamPhotoUrl: String?,
    val role: String,
    val expiresAt: String?,
)

data class UiTeamProject(
    val projectId: String,
    val teamId: String,
    val name: String,
    val localRef: String?,
    val fileCount: Int = 0,
)

data class UiTeamPresence(
    val userId: String,
    /** Project-relative path the teammate is in, or null. */
    val path: String?,
    val cursor: Int?,
    val selectionStart: Int?,
    val selectionEnd: Int?,
    val color: String,
    val label: String,
    val avatarUrl: String? = null,
    val role: String = "viewer",
)

data class UiTeamComment(
    val commentId: String,
    val path: String,
    val line: Int,
    val authorLabel: String,
    val avatarUrl: String? = null,
    val body: String,
    val resolved: Boolean = false,
    val createdAt: String? = null,
)

data class UiTeamHistoryEntry(
    val id: Long,
    val authorLabel: String,
    val avatarUrl: String? = null,
    val fileVersion: Long,
    val sizeChars: Int,
    val createdAt: String?,
    /** [createdAt] as epoch millis, for merging with local entries in time order. Null when unparseable. */
    val createdAtMs: Long? = null,
    /** The author's current team role wire name (`owner`/`admin`/`editor`/`viewer`), when known. */
    val authorRole: String? = null,
    /** True when this device's user authored the version (its local twin is the same edit). */
    val mine: Boolean = false,
)

data class UiTeamActivity(
    val id: Long,
    val actorLabel: String,
    val avatarUrl: String? = null,
    val kind: String,
    val createdAt: String?,
    /** From the server detail payload: project/team/file name, when present. */
    val detailName: String? = null,
    val detailPath: String? = null,
    /** admin | editor | viewer, for invite/role events. */
    val detailRole: String? = null,
    val detailUsername: String? = null,
)

data class UiTeamNotification(
    val id: Long,
    val kind: String,
    val teamId: String?,
    val teamName: String?,
    val read: Boolean,
    val createdAt: String?,
)

/** One emoji reaction tally; [mine] = I reacted (tap toggles). */
data class UiTeamReaction(
    val emoji: String,
    val count: Int = 0,
    val mine: Boolean = false,
)

/** One team-discussion message; [body] is Markdown with fenced code blocks. */
data class UiTeamDiscussionMessage(
    val id: String,
    val teamId: String,
    val projectId: String? = null,
    val author: String,
    /** Display name for the author (displayName, else @handle, else short id). */
    val authorLabel: String,
    val handle: String? = null,
    val avatarUrl: String? = null,
    val verified: Boolean = false,
    /** owner | admin | editor | viewer */
    val role: String = "viewer",
    /** Author's custom member label, or null. */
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
    val reactions: List<UiTeamReaction> = emptyList(),
    /** Attached files, merged in by the caller from [TeamService.discussionAttachments]. */
    val attachments: List<UiTeamAttachment> = emptyList(),
)

/**
 * One file attached to a discussion message. Bytes are private: render via
 * [TeamService.discussionAttachmentSignedUrl] or download them with
 * [TeamService.downloadDiscussionAttachment]; there is no public URL.
 */
data class UiTeamAttachment(
    val id: String,
    val messageId: String,
    val teamId: String,
    val uploader: String,
    val storagePath: String,
    val fileName: String,
    val contentType: String = "application/octet-stream",
    val sizeBytes: Long = 0,
    val createdAt: String? = null,
) {
    val isImage: Boolean get() = contentType.startsWith("image/")
}

/**
 * One active member's read marker: they read a message when [lastReadAt]
 * >= the message's createdAt; null = never marked read.
 */
data class UiTeamReadReceipt(
    val userId: String,
    /** Display name (displayName, else @handle, else short id). */
    val authorLabel: String,
    val handle: String? = null,
    val avatarUrl: String? = null,
    /** owner | admin | editor | viewer */
    val role: String = "viewer",
    /** Custom member label, or null. */
    val label: String? = null,
    val verified: Boolean = false,
    val lastReadAt: String? = null,
    val mine: Boolean = false,
)

/** One previous body of an edited message; author/admin-readable only. */
data class UiTeamMessageEdit(
    val id: Long,
    val messageId: String,
    val editor: String,
    val previousBody: String,
    val editedAt: String? = null,
)

/** Discussion page + my read state ([lastReadAt] drives the unread separator). */
data class UiTeamDiscussionState(
    val messages: List<UiTeamDiscussionMessage> = emptyList(),
    val lastReadAt: String? = null,
    val unread: Int = 0,
)

data class UiTeamStats(
    val members: Int = 0,
    val projects: Int = 0,
    val files: Int = 0,
    val ops: Int = 0,
    val comments: Int = 0,
    val openComments: Int = 0,
    val teams: Int = 0,
)

/** Live co-editing session state the editor draws from. */
data class UiTeamSessionState(
    val active: Boolean = false,
    val teamId: String? = null,
    val projectId: String? = null,
    val projectName: String? = null,
    /** Local root the shared project is materialized in. */
    val localRoot: String? = null,
    val myRole: String? = null,
    val presence: List<UiTeamPresence> = emptyList(),
    val followingUserId: String? = null,
    val connected: Boolean = false,
    /** Local edits waiting for reconnect/acknowledgement. */
    val pendingOffline: Boolean = false,
    /** Bumped when a remote op changed a file on disk; the editor reloads. */
    val remoteEpoch: Int = 0,
    val lastRemotePath: String? = null,
)

interface TeamService {
    /** Whether this build has a team transport at all. */
    fun available(): Boolean = false

    /** "beta" or "stable" — known client-side, decided server-side. */
    fun edition(): String = "stable"

    /** Latest flag answer; null until the first check lands. */
    val flag: StateFlow<UiTeamFlag?> get() = MutableStateFlow(null)

    /** Check the flag now (start-up + poll refresh). */
    suspend fun refreshFlag(): UiTeamFlag? = null

    val session: StateFlow<UiTeamSessionState> get() = MutableStateFlow(UiTeamSessionState())

    suspend fun teams(): UiTeamOutcome<List<UiTeam>> = UiTeamOutcome.fail("Not available in this build")
    suspend fun createTeam(
        name: String, photoUrl: String?,
        description: String? = null, defaultRole: String? = null,
    ): UiTeamOutcome<UiTeam> =
        UiTeamOutcome.fail("Not available in this build")
    /** Admin+. Null [description]/[defaultRole] keeps the stored value; "" clears the description. */
    suspend fun updateTeam(
        teamId: String, name: String, photoUrl: String?,
        description: String? = null, defaultRole: String? = null,
    ): String? =
        "Not available in this build"
    suspend fun members(teamId: String): UiTeamOutcome<List<UiTeamMember>> =
        UiTeamOutcome.fail("Not available in this build")
    suspend fun inviteByUsername(teamId: String, username: String, role: String): String? =
        "Not available in this build"
    /** Returns the shareable invite link (edition-scoped scheme), or an error outcome. */
    suspend fun inviteLink(teamId: String, role: String, maxUses: Int, expiresHours: Int): UiTeamOutcome<String> =
        UiTeamOutcome.fail("Not available in this build")
    suspend fun invites(): UiTeamOutcome<List<UiTeamInvite>> =
        UiTeamOutcome.fail("Not available in this build")
    suspend fun respondInvite(inviteId: String, accept: Boolean): String? =
        "Not available in this build"
    suspend fun acceptInviteLink(token: String): String? = "Not available in this build"
    suspend fun revokeInvite(inviteId: String): String? = "Not available in this build"

    /** action: role | kick | suspend | unsuspend | transfer. */
    suspend fun setMember(teamId: String, userId: String, action: String, role: String?): String? =
        "Not available in this build"
    suspend fun leaveTeam(teamId: String): String? = "Not available in this build"

    suspend fun projects(teamId: String): UiTeamOutcome<List<UiTeamProject>> =
        UiTeamOutcome.fail("Not available in this build")

    /** Share the currently open project into [teamId] (editor+). Null = success. */
    suspend fun shareCurrentProject(
        teamId: String,
        onProgress: ((UiTeamShareProgress) -> Unit)? = null,
    ): String? = "Not available in this build"

    /**
     * Share the project at [rootPath] into [teamId] from the project page.
     * Re-sharing the same project updates its team copy. Null = success.
     */
    suspend fun shareProjectAt(
        rootPath: String, name: String, teamId: String,
        onProgress: ((UiTeamShareProgress) -> Unit)? = null,
    ): String? =
        "Not available in this build"

    /**
     * Open a shared project: materialize its files locally and start the
     * co-editing session. Returns the local root to open, or an error.
     */
    suspend fun openProject(projectId: String): UiTeamOutcome<String> =
        UiTeamOutcome.fail("Not available in this build")

    /** Attach the session to the already-open local project (after sharing). */
    suspend fun startSession(projectId: String) {}
    fun stopSession() {}

    /** Editor reports local text after an edit (debounced by the backend). */
    fun onLocalEdit(path: String, text: String) {}

    /** Editor reports caret/selection for presence + follow. */
    fun onCursor(path: String, cursor: Int, selectionStart: Int, selectionEnd: Int) {}

    fun follow(userId: String?) {}

    suspend fun comments(path: String? = null): UiTeamOutcome<List<UiTeamComment>> =
        UiTeamOutcome.fail("Not available in this build")
    suspend fun addComment(path: String, line: Int, body: String): String? =
        "Not available in this build"
    suspend fun resolveComment(commentId: String, resolved: Boolean): String? =
        "Not available in this build"

    suspend fun history(path: String): UiTeamOutcome<List<UiTeamHistoryEntry>> =
        UiTeamOutcome.fail("Not available in this build")
    suspend fun historyText(historyId: Long): UiTeamOutcome<String> =
        UiTeamOutcome.fail("Not available in this build")
    suspend fun historyRestore(historyId: Long): String? = "Not available in this build"

    /**
     * Submit any debounced/pending local edits NOW instead of at the next debounce tick, so opening Local
     * History right after typing shows the version that edit just created on the server too. No-op with no
     * live session.
     */
    fun flushPendingEdits() {}

    suspend fun activity(teamId: String): UiTeamOutcome<List<UiTeamActivity>> =
        UiTeamOutcome.fail("Not available in this build")
    suspend fun notifications(): UiTeamOutcome<List<UiTeamNotification>> =
        UiTeamOutcome.fail("Not available in this build")
    suspend fun markNotificationsRead(ids: List<Long>) {}

    // Discussion (full team chat). Mutations return an error string, null = success.
    suspend fun discussion(teamId: String): UiTeamOutcome<UiTeamDiscussionState> =
        UiTeamOutcome.fail("Not available in this build")
    suspend fun postDiscussion(teamId: String, body: String, replyTo: String?): String? =
        "Not available in this build"
    suspend fun editDiscussion(messageId: String, body: String): String? =
        "Not available in this build"
    suspend fun deleteDiscussion(messageId: String): String? =
        "Not available in this build"
    /** Owner/admin only (server re-checks). */
    suspend fun pinDiscussion(messageId: String, pinned: Boolean): String? =
        "Not available in this build"
    /** Toggle my [emoji] reaction. */
    suspend fun reactDiscussion(messageId: String, emoji: String): String? =
        "Not available in this build"
    suspend fun markDiscussionRead(teamId: String): String? =
        "Not available in this build"
    /** Labels of members typing now; the call doubles as my typing heartbeat. */
    suspend fun discussionTyping(teamId: String, typing: Boolean = false): UiTeamOutcome<List<String>> =
        UiTeamOutcome.fail("Not available in this build")
    /** Owner/admin only; empty/null [label] clears it. */
    suspend fun setMemberLabel(teamId: String, userId: String, label: String?): String? =
        "Not available in this build"

    // Advanced chat: attachments, read receipts, edit history, search.
    /** Attachments of one message, or the team's latest; newest first. */
    suspend fun discussionAttachments(
        teamId: String, messageId: String? = null,
    ): UiTeamOutcome<List<UiTeamAttachment>> =
        UiTeamOutcome.fail("Not available in this build")
    /**
     * Attach [bytes] to my own already-posted message (post first, then
     * attach). Caps: 25 MiB per file, 10 per message.
     */
    suspend fun uploadDiscussionAttachment(
        teamId: String, messageId: String, fileName: String,
        contentType: String, bytes: ByteArray,
    ): UiTeamOutcome<UiTeamAttachment> =
        UiTeamOutcome.fail("Not available in this build")
    /** Author or owner/admin only (server re-checks). Null = success. */
    suspend fun deleteDiscussionAttachment(attachment: UiTeamAttachment): String? =
        "Not available in this build"
    /** Short-lived signed URL for an image/file viewer. */
    suspend fun discussionAttachmentSignedUrl(
        storagePath: String, expiresSeconds: Int = 3600,
    ): UiTeamOutcome<String> = UiTeamOutcome.fail("Not available in this build")
    suspend fun downloadDiscussionAttachment(
        storagePath: String,
    ): UiTeamOutcome<ByteArray> = UiTeamOutcome.fail("Not available in this build")
    /** Every active member's read marker (who read up to when). */
    suspend fun discussionReadReceipts(
        teamId: String,
    ): UiTeamOutcome<List<UiTeamReadReceipt>> =
        UiTeamOutcome.fail("Not available in this build")
    /** Previous bodies, oldest first. Author or owner/admin only. */
    suspend fun discussionEditHistory(
        messageId: String,
    ): UiTeamOutcome<List<UiTeamMessageEdit>> =
        UiTeamOutcome.fail("Not available in this build")
    /**
     * Filtered search, newest first. [projectId] null searches every scope;
     * [query] is a case-insensitive substring.
     */
    suspend fun searchDiscussion(
        teamId: String, query: String? = null, authorId: String? = null,
        pinnedOnly: Boolean = false, hasCode: Boolean = false,
        projectId: String? = null, limit: Int = 50,
    ): UiTeamOutcome<List<UiTeamDiscussionMessage>> =
        UiTeamOutcome.fail("Not available in this build")

    // Moderation control (admin/moderator only; the server re-checks).
    suspend fun adminFlag(): UiTeamOutcome<UiTeamFlagAdmin> =
        UiTeamOutcome.fail("Not available in this build")
    suspend fun adminSetFlag(
        enabled: Boolean, audience: String, usernames: List<String>, rolloutPercent: Int,
    ): String? = "Not available in this build"
    suspend fun adminFlagAudit(): UiTeamOutcome<List<UiTeamFlagAudit>> =
        UiTeamOutcome.fail("Not available in this build")
    suspend fun stats(teamId: String?): UiTeamOutcome<UiTeamStats> =
        UiTeamOutcome.fail("Not available in this build")

    companion object {
        val Unsupported: TeamService = object : TeamService {}
    }
}
