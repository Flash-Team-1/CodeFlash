package dev.ide.store

/**
 * Real-time collaborative team editing contracts.
 *
 * A team shares projects; members edit the same files in the same editor and see each other's
 * changes instantly. The server (migration 020) is the authority for membership and roles:
 * only members with an edit role may publish document operations, and the realtime channel
 * topic is scoped per shared project. Document sync itself is operation-based (see
 * [CollabTextOp] + [CollabOps]) so concurrent typing in one file merges instead of clobbering.
 */

enum class CollabRole(val wire: String) {
    OWNER("owner"), ADMIN("admin"), EDITOR("editor"), VIEWER("viewer");

    val canEdit: Boolean get() = this != VIEWER
    val canManage: Boolean get() = this == OWNER || this == ADMIN

    companion object {
        fun fromWire(wire: String?): CollabRole =
            entries.firstOrNull { it.wire == wire } ?: VIEWER
    }
}

data class CollabTeam(
    val id: String,
    val name: String,
    val slug: String,
    val ownerId: String,
    val myRole: CollabRole = CollabRole.VIEWER,
    val memberCount: Int = 0,
    val createdAt: String? = null,
)

data class CollabMember(
    val userId: String,
    val handle: String? = null,
    val displayName: String? = null,
    val avatarUrl: String? = null,
    val verified: Boolean = false,
    val role: CollabRole = CollabRole.VIEWER,
    val joinedAt: String? = null,
)

data class CollabInvite(
    val id: String,
    val teamId: String,
    val teamName: String = "",
    val invitedByHandle: String? = null,
    val role: CollabRole = CollabRole.EDITOR,
    val status: String = "pending",
    val createdAt: String? = null,
)

/** A project shared with a team. [slug] is the store slug when it is also published, else a local id. */
data class CollabProject(
    val id: String,
    val teamId: String,
    val name: String,
    val slug: String? = null,
    val createdBy: String? = null,
    val createdAt: String? = null,
)

/** Who is in a shared project right now, and where. Broadcast over presence, never persisted. */
data class CollabPresence(
    val userId: String,
    val handle: String? = null,
    val displayName: String? = null,
    val avatarUrl: String? = null,
    val verified: Boolean = false,
    /** Project-relative path of the open file, or null when in the project but not in a file. */
    val filePath: String? = null,
    val cursor: Int = -1,
    val selectionStart: Int = -1,
    val selectionEnd: Int = -1,
    /** Stable per-user colour index (0..7) for cursors/avatar rings. */
    val colorIndex: Int = 0,
    val onlineAtMs: Long = 0L,
) {
    val label: String get() = displayName ?: handle?.let { "@$it" } ?: userId.take(8)
}

/**
 * One document operation: replace [rangeStart, rangeEnd) with [inserted] in [filePath].
 *
 * [baseVersion] is the document version the author saw; [version] is assigned by the server
 * log when the op is appended (0 while only local). [lamport] + [authorId] break ties between
 * concurrent ops deterministically on every client. [opId] makes retries/echoes idempotent.
 */
data class CollabTextOp(
    val opId: String,
    val projectId: String,
    val filePath: String,
    val authorId: String,
    val authorHandle: String? = null,
    val authorName: String? = null,
    val authorAvatarUrl: String? = null,
    val authorVerified: Boolean = false,
    val baseVersion: Long = 0,
    val version: Long = 0,
    val lamport: Long = 0,
    val rangeStart: Int,
    val rangeEnd: Int,
    val inserted: String,
    val createdAtMs: Long = 0L,
) {
    val deletedLength: Int get() = (rangeEnd - rangeStart).coerceAtLeast(0)
    val delta: Int get() = inserted.length - deletedLength
}

/** File-tree events that sync alongside document ops. */
enum class CollabFileEventKind(val wire: String) {
    CREATED("created"), RENAMED("renamed"), DELETED("deleted"), SAVED("saved");

    companion object {
        fun fromWire(wire: String?): CollabFileEventKind =
            entries.firstOrNull { it.wire == wire } ?: SAVED
    }
}

data class CollabFileEvent(
    val id: String,
    val projectId: String,
    val kind: CollabFileEventKind,
    val filePath: String,
    val newPath: String? = null,
    val authorId: String,
    val authorHandle: String? = null,
    val authorName: String? = null,
    val authorAvatarUrl: String? = null,
    val createdAtMs: Long = 0L,
)

/** One activity-feed row: who did what, where, when. */
data class CollabActivity(
    val id: String,
    val projectId: String? = null,
    val teamId: String? = null,
    val actorId: String,
    val actorHandle: String? = null,
    val actorName: String? = null,
    val actorAvatarUrl: String? = null,
    val actorVerified: Boolean = false,
    val action: String,
    val filePath: String? = null,
    val detail: String? = null,
    val createdAt: String? = null,
)

/** The collaboration port. [Unsupported] on builds without a configured backend. */
enum class CollabRealtimeState { CONNECTING, CONNECTED, OFFLINE, CLOSED }

/**
 * One live room connection for a shared project. Broadcast/presence only — durability is the
 * op log ([CollabService.appendOp] / [CollabService.opsSince]). Null from
 * [CollabService.startRealtime] means this platform/build has no realtime transport (iOS for
 * now); teams, invites and resync still work over REST.
 */
interface CollabRealtimeSession : AutoCloseable {
    fun sendOp(op: CollabTextOp)
    fun sendCursor(presence: CollabPresence)
    fun sendFileEvent(event: CollabFileEvent)
    fun trackPresence(presence: CollabPresence)
    override fun close()
}

interface CollabService {
    fun available(): Boolean = false

    fun myTeams(): StoreResult<List<CollabTeam>> = StoreResult.Unavailable("Collaboration is not available in this build")
    fun createTeam(name: String, slug: String): StoreResult<CollabTeam> =
        StoreResult.Unavailable("Collaboration is not available in this build")
    fun teamMembers(teamId: String): StoreResult<List<CollabMember>> =
        StoreResult.Unavailable("Collaboration is not available in this build")
    /** Invite by @handle. The server resolves the handle; unknown handles fail cleanly. */
    fun inviteByHandle(teamId: String, handle: String, role: CollabRole): StoreResult<Unit> =
        StoreResult.Unavailable("Collaboration is not available in this build")
    fun myInvites(): StoreResult<List<CollabInvite>> = StoreResult.Unavailable("Collaboration is not available in this build")
    fun respondInvite(inviteId: String, accept: Boolean): StoreResult<Unit> =
        StoreResult.Unavailable("Collaboration is not available in this build")
    fun setMemberRole(teamId: String, userId: String, role: CollabRole): StoreResult<Unit> =
        StoreResult.Unavailable("Collaboration is not available in this build")
    fun removeMember(teamId: String, userId: String): StoreResult<Unit> =
        StoreResult.Unavailable("Collaboration is not available in this build")
    fun leaveTeam(teamId: String): StoreResult<Unit> = StoreResult.Unavailable("Collaboration is not available in this build")

    fun teamProjects(teamId: String): StoreResult<List<CollabProject>> =
        StoreResult.Unavailable("Collaboration is not available in this build")
    fun shareProject(teamId: String, name: String, slug: String?): StoreResult<CollabProject> =
        StoreResult.Unavailable("Collaboration is not available in this build")

    /** Append one op to the server log. The server re-checks membership + edit role. */
    fun appendOp(op: CollabTextOp): StoreResult<Long> = StoreResult.Unavailable("Collaboration is not available in this build")
    /** Ops for a file after [sinceVersion], oldest first — reconnect resync. */
    fun opsSince(projectId: String, filePath: String, sinceVersion: Long, limit: Int = 500): StoreResult<List<CollabTextOp>> =
        StoreResult.Unavailable("Collaboration is not available in this build")
    fun recordFileEvent(event: CollabFileEvent): StoreResult<Unit> =
        StoreResult.Unavailable("Collaboration is not available in this build")
    fun activity(teamId: String?, projectId: String?, limit: Int = 50): StoreResult<List<CollabActivity>> =
        StoreResult.Unavailable("Collaboration is not available in this build")

    /** Signed-in identity for presence/history attribution, or null when signed out. */
    fun myIdentity(): CollabPresence? = null

    /**
     * Join the live room for [projectId]. The server authorizes the private channel by team
     * membership (migration 020); a non-member join is refused and reported OFFLINE.
     */
    fun startRealtime(
        projectId: String,
        onOp: (CollabTextOp) -> Unit = {},
        onCursor: (CollabPresence) -> Unit = {},
        onPresence: (List<CollabPresence>) -> Unit = {},
        onFileEvent: (CollabFileEvent) -> Unit = {},
        onState: (CollabRealtimeState) -> Unit = {},
    ): CollabRealtimeSession? = null

    companion object {
        val Unsupported: CollabService = object : CollabService {}
    }
}
