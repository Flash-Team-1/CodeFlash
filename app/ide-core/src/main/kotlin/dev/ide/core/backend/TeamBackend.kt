package dev.ide.core.backend

import dev.ide.platform.JsonReader
import dev.ide.platform.JsonWriter
import dev.ide.store.StoreResult
import dev.ide.store.TeamAttachment
import dev.ide.store.TeamCollaborationService
import dev.ide.store.TeamDiscussionMessage
import dev.ide.store.TeamOfflineQueue
import dev.ide.store.TeamOt
import dev.ide.store.TeamRole
import dev.ide.ui.backend.ProjectInfo
import dev.ide.ui.backend.TeamService
import dev.ide.ui.backend.UiTeam
import dev.ide.ui.backend.UiTeamActivity
import dev.ide.ui.backend.UiTeamAttachment
import dev.ide.ui.backend.UiTeamComment
import dev.ide.ui.backend.UiTeamDiscussionMessage
import dev.ide.ui.backend.UiTeamDiscussionState
import dev.ide.ui.backend.UiTeamFlag
import dev.ide.ui.backend.UiTeamFlagAdmin
import dev.ide.ui.backend.UiTeamFlagAudit
import dev.ide.ui.backend.UiTeamHistoryEntry
import dev.ide.ui.backend.UiTeamInvite
import dev.ide.ui.backend.UiTeamMember
import dev.ide.ui.backend.UiTeamMessageEdit
import dev.ide.ui.backend.UiTeamNotification
import dev.ide.ui.backend.UiTeamOutcome
import dev.ide.ui.backend.UiTeamPresence
import dev.ide.ui.backend.UiTeamProject
import dev.ide.ui.backend.UiTeamReadReceipt
import dev.ide.ui.backend.UiTeamReaction
import dev.ide.ui.backend.UiTeamSessionState
import dev.ide.ui.backend.UiTeamStats
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.exists
import kotlin.io.path.isDirectory
import kotlin.io.path.name
import kotlin.io.path.readText
import kotlin.io.path.writeText

/**
 * Team collaboration backend: the [TeamCollaborationService] port mapped to
 * UI DTOs, plus the live co-editing session.
 *
 * The session owns convergence locally: per file a [TeamOfflineQueue] holds
 * the base snapshot/version the local text diverged from. Local edits diff
 * against that base and submit one component op; a conflict answer carries
 * the intervening ops, the pending op is OT-transformed over them and
 * resubmitted. While offline the queue simply keeps diverging (persisted
 * under `.codeflash/team-queue.json` in the project) and merges on reconnect
 * through the same path. Remote ops are polled (opsSince backfill — a missed
 * realtime event loses nothing), transformed over any pending local edit,
 * written to disk, and announced via [UiTeamSessionState.remoteEpoch] so the
 * editor reloads the buffer. Presence heartbeats carry cursor/selection for
 * the colored remote-cursor layer and follow-teammate.
 *
 * Nothing here is the permission check: flag, audience and role are
 * re-checked by the database on every RPC. A viewer typing in a modified
 * client gets the server's refusal, and this class surfaces it.
 */
internal class TeamBackend(
    private val service: TeamCollaborationService,
    private val currentProject: () -> ProjectInfo?,
    private val projectsRoot: () -> Path?,
    private val myUserId: () -> String?,
) : TeamService {

    private val io = Dispatchers.IO
    private val scope = CoroutineScope(SupervisorJob() + io)
    private val mutex = Mutex()

    private val _flag = MutableStateFlow<UiTeamFlag?>(null)
    override val flag: StateFlow<UiTeamFlag?> = _flag.asStateFlow()
    private val _session = MutableStateFlow(UiTeamSessionState())
    override val session: StateFlow<UiTeamSessionState> = _session.asStateFlow()

    override fun available(): Boolean = service.available()
    override fun edition(): String = service.edition()

    init {
        if (service.available()) {
            scope.launch {
                refreshFlag()
                // Poll refresh: the flag row is also published to Realtime
                // (team-flag channel); polling is the host-independent path
                // and bounds staleness to half a minute. A flag flip hides
                // entry points and stops the session; data is preserved.
                while (true) {
                    delay(30_000)
                    val before = _flag.value?.allowed
                    refreshFlag()
                    if (before == true && _flag.value?.allowed == false) stopSession()
                }
            }
        }
    }

    override suspend fun refreshFlag(): UiTeamFlag? {
        if (!service.available()) return null
        val result = withContext(io) { service.flagState() }
        val value = (result as? StoreResult.Ok)?.value ?: return _flag.value
        val mapped = UiTeamFlag(value.enabled, value.allowed, value.audience, value.edition)
        _flag.value = mapped
        return mapped
    }

    // ---- mapping helpers ----

    private fun <T, R> StoreResult<T>.mapOutcome(map: (T) -> R): UiTeamOutcome<R> = when (this) {
        is StoreResult.Ok -> UiTeamOutcome.ok(map(value))
        is StoreResult.Unavailable -> UiTeamOutcome.fail(reason)
        is StoreResult.Failed -> UiTeamOutcome.fail(message)
    }

    private fun StoreResult<*>.errorOrNull(): String? = when (this) {
        is StoreResult.Ok -> null
        is StoreResult.Unavailable -> reason
        is StoreResult.Failed -> message
    }

    private fun label(handle: String?, displayName: String?, fallback: String?): String =
        displayName ?: handle?.let { "@$it" } ?: fallback?.take(8) ?: "?"

    // ---- teams / members / invites ----

    override suspend fun teams(): UiTeamOutcome<List<UiTeam>> =
        withContext(io) { service.myTeams() }.mapOutcome { list ->
            list.map {
                UiTeam(it.id, it.name, it.photoUrl, it.ownerId, it.myRole.wire,
                    it.myStatus, it.memberCount, it.projectCount)
            }
        }

    override suspend fun createTeam(name: String, photoUrl: String?): UiTeamOutcome<UiTeam> =
        withContext(io) { service.createTeam(name, photoUrl) }.mapOutcome {
            UiTeam(it.id, it.name, it.photoUrl, it.ownerId, it.myRole.wire,
                it.myStatus, it.memberCount, it.projectCount)
        }

    override suspend fun updateTeam(teamId: String, name: String, photoUrl: String?): String? =
        withContext(io) { service.updateTeam(teamId, name, photoUrl) }.errorOrNull()

    override suspend fun members(teamId: String): UiTeamOutcome<List<UiTeamMember>> =
        withContext(io) { service.members(teamId) }.mapOutcome { list ->
            list.map {
                UiTeamMember(it.userId, it.role.wire, it.status, it.color,
                    it.handle, it.displayName, it.avatarUrl, it.verified, it.label)
            }
        }

    override suspend fun inviteByUsername(teamId: String, username: String, role: String): String? =
        withContext(io) { service.inviteByUsername(teamId, username, TeamRole.fromWire(role)) }
            .errorOrNull()

    override suspend fun inviteLink(
        teamId: String, role: String, maxUses: Int, expiresHours: Int,
    ): UiTeamOutcome<String> =
        withContext(io) { service.inviteLink(teamId, TeamRole.fromWire(role), maxUses, expiresHours) }
            .mapOutcome { link ->
                // Web link first: it previews in any browser/chat and opens the app when installed
                // (MainActivity also accepts the edition/legacy schemes for older shared links).
                "https://flash.deltadev.me/codeflash/team/invite/${link.token}"
            }

    override suspend fun invites(): UiTeamOutcome<List<UiTeamInvite>> =
        withContext(io) { service.myInvites() }.mapOutcome { list ->
            list.map { UiTeamInvite(it.inviteId, it.teamId, it.teamName, it.teamPhotoUrl, it.role.wire, it.expiresAt) }
        }

    override suspend fun respondInvite(inviteId: String, accept: Boolean): String? =
        withContext(io) { service.respondInvite(inviteId, accept) }.errorOrNull()

    override suspend fun acceptInviteLink(token: String): String? =
        withContext(io) { service.acceptInviteLink(token) }.errorOrNull()

    override suspend fun revokeInvite(inviteId: String): String? =
        withContext(io) { service.revokeInvite(inviteId) }.errorOrNull()

    override suspend fun setMember(teamId: String, userId: String, action: String, role: String?): String? =
        withContext(io) {
            service.setMember(teamId, userId, action, role?.let { TeamRole.fromWire(it) })
        }.errorOrNull()

    override suspend fun leaveTeam(teamId: String): String? =
        withContext(io) { service.leaveTeam(teamId) }.errorOrNull()

    override suspend fun projects(teamId: String): UiTeamOutcome<List<UiTeamProject>> =
        withContext(io) { service.projects(teamId) }.mapOutcome { list ->
            list.map { UiTeamProject(it.projectId, it.teamId, it.name, it.localRef, it.fileCount) }
        }

    // ---- share / open ----

    override suspend fun shareCurrentProject(teamId: String): String? {
        val project = currentProject() ?: return "Open a project first"
        val root = Path.of(project.rootPath)
        val name = project.name.ifBlank { root.name ?: "Project" }
        val summary = shareChunked(teamId, name, root)
            ?: return shareError ?: "Could not share the project"
        startSessionInternal(summary.projectId, summary.teamId, summary.name, root)
        return null
    }

    private var shareError: String? = null

    /**
     * Create the team project empty, then upload its files in small batches.
     * One giant RPC payload for a whole project timed out / was rejected, so
     * nothing ever reached the team; batches of ~24 files / ~192 KB keep
     * every request small and a failed batch is reported, never silent.
     */
    private suspend fun shareChunked(
        teamId: String, name: String, root: Path,
    ): dev.ide.store.TeamProjectSummary? {
        shareError = null
        if (!root.isDirectory()) { shareError = "Open a project first"; return null }
        val files = withContext(io) { collectProjectFiles(root) }
        if (files.isEmpty()) { shareError = "No shareable files in this project"; return null }
        val created = withContext(io) { service.shareProject(teamId, name, root.name, emptyList()) }
        val summary = (created as? StoreResult.Ok)?.value
            ?: run { shareError = created.errorOrNull(); return null }
        var batch = mutableListOf<dev.ide.store.TeamFileSnapshot>()
        var batchChars = 0
        suspend fun flush(): Boolean {
            if (batch.isEmpty()) return true
            val result = withContext(io) { service.uploadFiles(summary.projectId, batch) }
            batch = mutableListOf(); batchChars = 0
            if (result is StoreResult.Ok) return true
            shareError = result.errorOrNull() ?: "Upload failed"
            return false
        }
        for (file in files) {
            batch += file; batchChars += file.content.length
            if (batch.size >= 24 || batchChars >= 192_000) {
                if (!flush()) return null
            }
        }
        if (!flush()) return null
        return summary.copy(fileCount = files.size)
    }

    override suspend fun shareProjectAt(rootPath: String, name: String, teamId: String): String? {
        val root = Path.of(rootPath)
        val summary = shareChunked(teamId, name.ifBlank { root.name ?: "Project" }, root)
            ?: return shareError ?: "Could not share the project"
        // If this is the open project, the co-editing session starts now.
        if (currentProject()?.rootPath == rootPath) {
            startSessionInternal(summary.projectId, summary.teamId, summary.name, root)
        }
        return null
    }

    override suspend fun openProject(projectId: String): UiTeamOutcome<String> {
        val snapshot = withContext(io) { service.snapshot(projectId) }
        val snap = (snapshot as? StoreResult.Ok)?.value
            ?: return UiTeamOutcome.fail(snapshot.errorOrNull() ?: "Could not open the shared project")
        val base = projectsRoot() ?: return UiTeamOutcome.fail("No projects directory on this host")
        val root = base.resolve("team-" + projectId.take(8))
        val error = withContext(io) {
            runCatching {
                // Mark the copy as team work, so Home can list it below the user's own projects with a
                // Team Work label instead of as an indistinguishable same-named duplicate. Under
                // `.codeflash/`, which collectProjectFiles skips, so the marker never uploads to the team.
                val marker = root.resolve(".codeflash/team-project.json")
                Files.createDirectories(marker.parent)
                marker.writeText(JsonWriter.value(mapOf(
                    "projectId" to projectId, "teamId" to snap.teamId,
                )))
                for (file in snap.files) {
                    val target = root.resolve(file.path).normalize()
                    if (!target.startsWith(root)) continue
                    Files.createDirectories(target.parent)
                    target.writeText(file.content)
                }
            }.exceptionOrNull()?.message
        }
        if (error != null) return UiTeamOutcome.fail(error)
        startSessionInternal(projectId, snap.teamId, root.name, root, snap)
        return UiTeamOutcome.ok(root.toString())
    }

    override suspend fun startSession(projectId: String) {
        val project = currentProject() ?: return
        val snapshot = withContext(io) { service.snapshot(projectId) }
        val snap = (snapshot as? StoreResult.Ok)?.value ?: return
        startSessionInternal(projectId, snap.teamId, project.name, Path.of(project.rootPath), snap)
    }

    private fun collectProjectFiles(root: Path): List<dev.ide.store.TeamFileSnapshot> {
        val skipDirs = setOf("build", ".git", ".gradle", ".idea", ".codeflash", "node_modules")
        val textExt = setOf(
            "kt", "kts", "java", "xml", "json", "md", "txt", "properties", "toml",
            "gradle", "html", "css", "js", "ts", "py", "c", "h", "cpp", "hpp", "pro",
            "yml", "yaml", "sh", "bat", "gitignore", "gitattributes", "editorconfig",
            "cfg", "ini", "conf", "sql", "graphql", "proto", "rs", "go", "swift",
            "dart", "php", "rb", "lua", "svg", "csv", "lock", "mf", "aidl", "rs",
        )
        val out = mutableListOf<dev.ide.store.TeamFileSnapshot>()
        if (!root.isDirectory()) return out
        Files.walk(root).use { stream ->
            stream.filter { Files.isRegularFile(it) }.forEach { file ->
                if (out.size >= 2000) return@forEach
                val rel = root.relativize(file)
                if (rel.any { it.name in skipDirs }) return@forEach
                val ext = file.name.substringAfterLast('.', "").lowercase()
                if (ext.isNotEmpty() && ext !in textExt && file.name.lowercase() !in textExt) {
                    return@forEach
                }
                if (Files.size(file) > 512_000) return@forEach
                runCatching {
                    val text = file.readText()
                    if (text.contains('\u0000')) return@runCatching // binary, not source
                    out += dev.ide.store.TeamFileSnapshot(
                        rel.toString().replace('\\', '/'), text, 0,
                    )
                }
            }
        }
        return out
    }

    // ---- live session ----

    private class FileState(
        val queue: TeamOfflineQueue,
        var currentText: String,
    )

    private var sessionJob: Job? = null
    private var sessionProjectId: String? = null
    private var sessionRoot: Path? = null
    private var lastSeq: Long = 0
    private val fileStates = mutableMapOf<String, FileState>()
    private var cursorPath: String? = null
    private var cursorOffset: Int? = null
    private var selStart: Int? = null
    private var selEnd: Int? = null
    private val submitJobs = mutableMapOf<String, Job>()

    private suspend fun startSessionInternal(
        projectId: String,
        teamId: String,
        projectName: String,
        root: Path,
        snapshot: dev.ide.store.TeamProjectSnapshot? = null,
    ) {
        stopSession()
        val snap = snapshot ?: (withContext(io) { service.snapshot(projectId) }
            as? StoreResult.Ok)?.value ?: return
        val myRole = withContext(io) { service.myTeams() }.let { r ->
            (r as? StoreResult.Ok)?.value?.firstOrNull { it.id == snap.teamId }?.myRole?.wire
        }
        mutex.withLock {
            sessionProjectId = projectId
            sessionRoot = root
            lastSeq = snap.lastSeq
            fileStates.clear()
            for (file in snap.files) {
                val local = root.resolve(file.path)
                val localText = if (local.exists()) runCatching { local.readText() }.getOrNull() else null
                // A local copy that differs from the snapshot is an offline
                // divergence: it becomes the pending side of the queue.
                fileStates[file.path] = FileState(
                    TeamOfflineQueue(file.version, file.content),
                    localText ?: file.content,
                )
            }
            restoreQueue(root)
        }
        _session.value = UiTeamSessionState(
            active = true, teamId = snap.teamId, projectId = projectId,
            projectName = projectName, localRoot = root.toString(),
            myRole = myRole, connected = true,
            pendingOffline = fileStates.values.any { it.currentText != it.queue.baseText },
        )
        sessionJob = scope.launch { sessionLoop(projectId) }
        // Flush anything that diverged offline before the session started.
        fileStates.keys.toList().forEach { scheduleSubmit(it) }
    }

    override fun stopSession() {
        sessionJob?.cancel()
        sessionJob = null
        submitJobs.values.forEach { it.cancel() }
        submitJobs.clear()
        sessionProjectId = null
        _session.value = UiTeamSessionState()
    }

    private suspend fun sessionLoop(projectId: String) {
        var beat = 0
        while (sessionProjectId == projectId) {
            delay(1_500)
            val ops = withContext(io) { service.opsSince(projectId, lastSeq) }
            when (ops) {
                is StoreResult.Ok -> {
                    if (!_session.value.connected) _session.update { it.copy(connected = true) }
                    for (op in ops.value) {
                        if (op.author == myUserId()) {
                            lastSeq = maxOf(lastSeq, op.seq)
                            continue
                        }
                        applyRemoteOp(op)
                        lastSeq = maxOf(lastSeq, op.seq)
                    }
                }
                else -> _session.update { it.copy(connected = false) }
            }
            if (beat % 4 == 3) reconcileFilesystem(projectId)
            if (++beat % 2 == 0) {
                val presence = withContext(io) {
                    service.presenceBeat(
                        projectId, cursorPath, cursorOffset, selStart, selEnd,
                        _session.value.followingUserId,
                    )
                }
                (presence as? StoreResult.Ok)?.value?.let { list ->
                    _session.update { state ->
                        state.copy(presence = list
                            .filter { it.userId != myUserId() }
                            .map {
                                UiTeamPresence(
                                    it.userId, it.path, it.cursor, it.selectionStart,
                                    it.selectionEnd, it.color,
                                    label(it.handle, it.displayName, it.userId),
                                    it.avatarUrl, it.role.wire,
                                )
                            })
                    }
                }
            }
        }
    }

    private suspend fun applyRemoteOp(op: dev.ide.store.TeamRemoteOp) {
        val root = sessionRoot ?: return
        mutex.withLock {
            when (op.kind) {
                "edit" -> {
                    val state = fileStates[op.path] ?: return@withLock
                    val remoteOps = listOfNotNull(
                        op.op ?: op.restoreContent?.let {
                            TeamOt.diff(state.queue.baseText, it, op.author)
                        },
                    )
                    val (merged, _) = state.queue.onReconnect(
                        state.currentText, remoteOps,
                        op.fileVersion ?: state.queue.baseVersion + 1, myUserId() ?: "me",
                    )
                    state.currentText = merged
                    writeLocal(root, op.path, merged)
                    _session.update {
                        it.copy(remoteEpoch = it.remoteEpoch + 1, lastRemotePath = op.path)
                    }
                }
                "create" -> {
                    val content = op.restoreContent ?: ""
                    val target = root.resolve(op.path).normalize()
                    if (target.startsWith(root)) {
                        Files.createDirectories(target.parent)
                        target.writeText(content)
                    }
                    fileStates[op.path] = FileState(
                        TeamOfflineQueue(op.fileVersion ?: 0, content), content,
                    )
                    _session.update { it.copy(remoteEpoch = it.remoteEpoch + 1, lastRemotePath = op.path) }
                }
                "delete" -> {
                    runCatching { Files.deleteIfExists(root.resolve(op.path).normalize()) }
                    fileStates.remove(op.path)
                    _session.update { it.copy(remoteEpoch = it.remoteEpoch + 1, lastRemotePath = op.path) }
                }
                "rename" -> {
                    val newPath = op.newPath ?: return@withLock
                    val from = root.resolve(op.path).normalize()
                    val to = root.resolve(newPath).normalize()
                    if (from.startsWith(root) && to.startsWith(root) && from.exists()) {
                        Files.createDirectories(to.parent)
                        runCatching { Files.move(from, to) }
                    }
                    fileStates.remove(op.path)?.let { fileStates[newPath] = it }
                    _session.update { it.copy(remoteEpoch = it.remoteEpoch + 1, lastRemotePath = newPath) }
                }
            }
            persistQueue(root)
        }
    }

    /**
     * Filesystem reconciliation: whatever the file tree did locally —
     * create, delete, rename, move, paste, external edit — reaches the team
     * even when it never passed through the editor buffer. New files upload
     * with content, vanished files delete server-side (a rename is a delete
     * plus a create with the same text), and on-disk edits submit as ops.
     */
    private suspend fun reconcileFilesystem(projectId: String) {
        val root = sessionRoot ?: return
        if (_session.value.myRole == "viewer") return
        val onDisk = withContext(io) { collectProjectFiles(root) }
            .associateBy { it.path }
        mutex.withLock {
            val known = fileStates.keys.toSet()
            for ((path, snap) in onDisk) {
                val state = fileStates[path]
                if (state == null) {
                    fileStates[path] = FileState(TeamOfflineQueue(0, snap.content), snap.content)
                    scope.launch(io) { service.fileOp(projectId, "create", path, null, snap.content) }
                } else if (snap.content != state.currentText &&
                    state.currentText == state.queue.baseText
                ) {
                    state.currentText = snap.content
                    scheduleSubmit(path)
                }
            }
            for (path in known - onDisk.keys) {
                fileStates.remove(path)
                scope.launch(io) { service.fileOp(projectId, "delete", path, null, "") }
            }
        }
    }

    private fun writeLocal(root: Path, relPath: String, text: String) {
        val target = root.resolve(relPath).normalize()
        if (!target.startsWith(root)) return
        runCatching {
            Files.createDirectories(target.parent)
            target.writeText(text)
        }
    }

    override fun onLocalEdit(path: String, text: String) {
        val root = sessionRoot ?: return
        val rel = relativize(root, path) ?: return
        if (_session.value.myRole == "viewer") return // server rejects too; don't queue noise
        val state = fileStates[rel] ?: run {
            // A file created locally after the session started: register it
            // with the team, then track it like any shared file.
            fileStates[rel] = FileState(TeamOfflineQueue(0, ""), text)
            val projectId = sessionProjectId ?: return
            scope.launch(io) {
                service.fileOp(projectId, "create", rel, null, text)
            }
            return
        }
        state.currentText = text
        _session.update { it.copy(pendingOffline = true) }
        scope.launch { mutex.withLock { persistQueue(root) } }
        scheduleSubmit(rel)
    }

    override fun onCursor(path: String, cursor: Int, selectionStart: Int, selectionEnd: Int) {
        val root = sessionRoot ?: return
        cursorPath = relativize(root, path)
        cursorOffset = cursor
        selStart = selectionStart
        selEnd = selectionEnd
    }

    override fun follow(userId: String?) {
        _session.update { it.copy(followingUserId = userId) }
    }

    private fun relativize(root: Path, path: String): String? {
        val p = Path.of(path)
        val rel = if (p.isAbsolute) {
            if (!p.startsWith(root)) return null
            root.relativize(p)
        } else p
        return rel.toString().replace('\\', '/')
    }

    private fun scheduleSubmit(relPath: String) {
        submitJobs[relPath]?.cancel()
        submitJobs[relPath] = scope.launch {
            delay(600)
            submitFile(relPath)
        }
    }

    /** Submit one file's pending op; transform-and-retry on conflict. */
    private suspend fun submitFile(relPath: String) {
        val projectId = sessionProjectId ?: return
        val root = sessionRoot ?: return
        mutex.withLock {
            val state = fileStates[relPath] ?: return
            var attempts = 0
            while (attempts++ < 6) {
                val pending = state.queue.pendingOp(state.currentText, myUserId() ?: "me")
                    ?: run {
                        _session.update {
                            it.copy(pendingOffline = fileStates.values.any { f ->
                                f.currentText != f.queue.baseText
                            })
                        }
                        persistQueue(root)
                        return
                    }
                val result = withContext(io) {
                    service.applyOp(projectId, relPath, state.queue.baseVersion, pending)
                }
                when (val value = (result as? StoreResult.Ok)?.value) {
                    is dev.ide.store.TeamApplyResult.Applied -> {
                        state.queue.onAccepted(state.currentText, value.version)
                        lastSeq = maxOf(lastSeq, value.seq)
                        _session.update {
                            it.copy(connected = true, pendingOffline = fileStates.values.any { f ->
                                f.currentText != f.queue.baseText
                            })
                        }
                        persistQueue(root)
                        return
                    }
                    is dev.ide.store.TeamApplyResult.Conflict -> {
                        val remote = value.intervening.mapNotNull { it.op }
                        val (merged, _) = state.queue.onReconnect(
                            state.currentText, remote, value.version, myUserId() ?: "me",
                        )
                        state.currentText = merged
                        writeLocal(root, relPath, merged)
                        _session.update {
                            it.copy(remoteEpoch = it.remoteEpoch + 1, lastRemotePath = relPath)
                        }
                        // loop: resubmit the rebased pending op
                    }
                    null -> {
                        // Offline or refused (kicked/suspended/flag off): keep
                        // the queue; the poll loop surfaces connected=false and
                        // the next edit/reconnect retries. Data is not lost.
                        _session.update { it.copy(connected = false, pendingOffline = true) }
                        persistQueue(root)
                        return
                    }
                }
            }
        }
    }

    // Offline queue persistence: dirty files only, base + current text.
    private fun queueFile(root: Path): Path = root.resolve(".codeflash/team-queue.json")

    private fun persistQueue(root: Path) {
        runCatching {
            val dirty = fileStates.filter { it.value.currentText != it.value.queue.baseText }
            val file = queueFile(root)
            if (dirty.isEmpty()) {
                Files.deleteIfExists(file)
                return
            }
            Files.createDirectories(file.parent)
            file.writeText(JsonWriter.value(mapOf(
                "projectId" to sessionProjectId,
                "files" to dirty.map { (path, state) ->
                    mapOf(
                        "path" to path,
                        "baseVersion" to state.queue.baseVersion,
                        "baseText" to state.queue.baseText,
                        "currentText" to state.currentText,
                    )
                },
            )))
        }
    }

    private fun restoreQueue(root: Path) {
        runCatching {
            val file = queueFile(root)
            if (!file.exists()) return
            val json = JsonReader.parseOrNull(file.readText()) ?: return
            if (JsonReader.str(json, "projectId") != sessionProjectId) return
            for (entry in JsonReader.arr(JsonReader.obj(json)?.get("files"))) {
                val path = JsonReader.str(entry, "path") ?: continue
                val baseText = JsonReader.str(entry, "baseText") ?: continue
                val current = JsonReader.str(entry, "currentText") ?: continue
                fileStates[path] = FileState(
                    TeamOfflineQueue(JsonReader.long(entry, "baseVersion"), baseText), current,
                )
            }
        }
    }

    // ---- comments / history / activity / notifications ----

    override suspend fun comments(path: String?): UiTeamOutcome<List<UiTeamComment>> {
        val projectId = sessionProjectId
            ?: return UiTeamOutcome.fail("No team project is open")
        val root = sessionRoot
        val rel = path?.let { root?.let { r -> relativize(r, it) } ?: it }
        return withContext(io) { service.comments(projectId, rel) }.mapOutcome { list ->
            list.map {
                UiTeamComment(it.commentId, it.path, it.line,
                    label(it.handle, it.displayName, it.author), it.avatarUrl,
                    it.body, it.resolved, it.createdAt)
            }
        }
    }

    override suspend fun addComment(path: String, line: Int, body: String): String? {
        val projectId = sessionProjectId ?: return "No team project is open"
        val rel = sessionRoot?.let { relativize(it, path) } ?: path
        return withContext(io) { service.addComment(projectId, rel, line, body) }.errorOrNull()
    }

    override suspend fun resolveComment(commentId: String, resolved: Boolean): String? =
        withContext(io) { service.resolveComment(commentId, resolved) }.errorOrNull()

    override suspend fun history(path: String): UiTeamOutcome<List<UiTeamHistoryEntry>> {
        val projectId = sessionProjectId
            ?: return UiTeamOutcome.fail("No team project is open")
        val rel = sessionRoot?.let { relativize(it, path) } ?: path
        return withContext(io) { service.history(projectId, rel) }.mapOutcome { list ->
            list.map {
                UiTeamHistoryEntry(it.id, label(it.handle, it.displayName, it.author),
                    it.avatarUrl, it.fileVersion, it.sizeChars, it.createdAt)
            }
        }
    }

    override suspend fun historyText(historyId: Long): UiTeamOutcome<String> =
        withContext(io) { service.historyText(historyId) }.mapOutcome { it }

    override suspend fun historyRestore(historyId: Long): String? {
        val error = withContext(io) { service.historyRestore(historyId) }.errorOrNull()
        if (error == null) {
            // The restore op arrives through the poll loop and reloads the file.
            _session.update { it.copy(remoteEpoch = it.remoteEpoch + 1) }
        }
        return error
    }

    override suspend fun activity(teamId: String): UiTeamOutcome<List<UiTeamActivity>> =
        withContext(io) { service.activity(teamId) }.mapOutcome { list ->
            list.map {
                UiTeamActivity(it.id, label(it.handle, it.displayName, it.actor),
                    it.avatarUrl, it.kind, it.createdAt)
            }
        }

    override suspend fun notifications(): UiTeamOutcome<List<UiTeamNotification>> =
        withContext(io) { service.notifications() }.mapOutcome { list ->
            list.map { UiTeamNotification(it.id, it.kind, it.teamId, it.teamName, it.read, it.createdAt) }
        }

    override suspend fun markNotificationsRead(ids: List<Long>) {
        withContext(io) { service.markNotificationsRead(ids) }
    }

    // ---- discussion (full team chat) ----

    override suspend fun discussion(teamId: String): UiTeamOutcome<UiTeamDiscussionState> =
        withContext(io) { service.discussion(teamId) }.mapOutcome { state ->
            UiTeamDiscussionState(
                messages = state.messages.map(::mapMessage),
                lastReadAt = state.lastReadAt,
                unread = state.unread,
            )
        }

    private fun mapMessage(m: TeamDiscussionMessage): UiTeamDiscussionMessage =
        UiTeamDiscussionMessage(
            id = m.id, teamId = m.teamId, projectId = m.projectId,
            author = m.author,
            authorLabel = label(m.handle, m.displayName, m.author),
            handle = m.handle, avatarUrl = m.avatarUrl,
            verified = m.verified, role = m.role.wire, label = m.label,
            body = m.body, replyTo = m.replyTo,
            replyAuthorLabel = m.replyAuthorLabel, replyBody = m.replyBody,
            edited = m.edited, deleted = m.deleted, pinned = m.pinned,
            createdAt = m.createdAt, mine = m.mine,
            reactions = m.reactions.map { UiTeamReaction(it.emoji, it.count, it.mine) },
            attachments = m.attachments.map(::mapAttachment),
        )

    private fun mapAttachment(a: TeamAttachment): UiTeamAttachment =
        UiTeamAttachment(
            id = a.id, messageId = a.messageId, teamId = a.teamId,
            uploader = a.uploader, storagePath = a.storagePath,
            fileName = a.fileName, contentType = a.contentType,
            sizeBytes = a.sizeBytes, createdAt = a.createdAt,
        )

    override suspend fun postDiscussion(teamId: String, body: String, replyTo: String?): String? =
        withContext(io) { service.postDiscussion(teamId, null, body, replyTo) }.errorOrNull()

    override suspend fun editDiscussion(messageId: String, body: String): String? =
        withContext(io) { service.editDiscussion(messageId, body) }.errorOrNull()

    override suspend fun deleteDiscussion(messageId: String): String? =
        withContext(io) { service.deleteDiscussion(messageId) }.errorOrNull()

    override suspend fun pinDiscussion(messageId: String, pinned: Boolean): String? =
        withContext(io) { service.pinDiscussion(messageId, pinned) }.errorOrNull()

    override suspend fun reactDiscussion(messageId: String, emoji: String): String? =
        withContext(io) { service.reactDiscussion(messageId, emoji) }.errorOrNull()

    override suspend fun markDiscussionRead(teamId: String): String? =
        withContext(io) { service.markDiscussionRead(teamId) }.errorOrNull()

    override suspend fun discussionTyping(teamId: String, typing: Boolean): UiTeamOutcome<List<String>> =
        withContext(io) { service.discussionTyping(teamId, typing) }.mapOutcome { it }

    override suspend fun setMemberLabel(teamId: String, userId: String, label: String?): String? =
        withContext(io) { service.setMemberLabel(teamId, userId, label) }.errorOrNull()

    // ---- advanced chat: attachments, receipts, edit history, search ----

    override suspend fun discussionAttachments(
        teamId: String, messageId: String?,
    ): UiTeamOutcome<List<UiTeamAttachment>> =
        withContext(io) { service.discussionAttachments(teamId, messageId) }
            .mapOutcome { list -> list.map(::mapAttachment) }

    override suspend fun uploadDiscussionAttachment(
        teamId: String, messageId: String, fileName: String,
        contentType: String, bytes: ByteArray,
    ): UiTeamOutcome<UiTeamAttachment> =
        withContext(io) {
            service.uploadDiscussionAttachment(teamId, messageId, fileName, contentType, bytes)
        }.mapOutcome(::mapAttachment)

    override suspend fun deleteDiscussionAttachment(attachment: UiTeamAttachment): String? =
        withContext(io) {
            service.deleteDiscussionAttachment(
                TeamAttachment(
                    id = attachment.id, messageId = attachment.messageId,
                    teamId = attachment.teamId, uploader = attachment.uploader,
                    storagePath = attachment.storagePath,
                    fileName = attachment.fileName,
                    contentType = attachment.contentType,
                    sizeBytes = attachment.sizeBytes,
                    createdAt = attachment.createdAt,
                ),
            )
        }.errorOrNull()

    override suspend fun discussionAttachmentSignedUrl(
        storagePath: String, expiresSeconds: Int,
    ): UiTeamOutcome<String> =
        withContext(io) { service.discussionAttachmentSignedUrl(storagePath, expiresSeconds) }
            .mapOutcome { it }

    override suspend fun downloadDiscussionAttachment(
        storagePath: String,
    ): UiTeamOutcome<ByteArray> =
        withContext(io) { service.downloadDiscussionAttachment(storagePath) }
            .mapOutcome { it }

    override suspend fun discussionReadReceipts(
        teamId: String,
    ): UiTeamOutcome<List<UiTeamReadReceipt>> =
        withContext(io) { service.discussionReadReceipts(teamId) }.mapOutcome { list ->
            list.map { r ->
                UiTeamReadReceipt(
                    userId = r.userId,
                    authorLabel = label(r.handle, r.displayName, r.userId),
                    handle = r.handle, avatarUrl = r.avatarUrl,
                    role = r.role.wire, label = r.label, verified = r.verified,
                    lastReadAt = r.lastReadAt, mine = r.mine,
                )
            }
        }

    override suspend fun discussionEditHistory(
        messageId: String,
    ): UiTeamOutcome<List<UiTeamMessageEdit>> =
        withContext(io) { service.discussionEditHistory(messageId) }.mapOutcome { list ->
            list.map { e ->
                UiTeamMessageEdit(e.id, e.messageId, e.editor, e.previousBody, e.editedAt)
            }
        }

    override suspend fun searchDiscussion(
        teamId: String, query: String?, authorId: String?,
        pinnedOnly: Boolean, hasCode: Boolean, projectId: String?, limit: Int,
    ): UiTeamOutcome<List<UiTeamDiscussionMessage>> =
        withContext(io) {
            service.searchDiscussion(
                teamId, query, authorId, pinnedOnly, hasCode, projectId, limit,
            )
        }.mapOutcome { list -> list.map(::mapMessage) }

    // ---- moderation flag control ----

    override suspend fun adminFlag(): UiTeamOutcome<UiTeamFlagAdmin> =
        withContext(io) { service.adminFlag() }.mapOutcome {
            UiTeamFlagAdmin(it.enabled, it.audience, it.usernames, it.rolloutPercent, it.updatedAt)
        }

    override suspend fun adminSetFlag(
        enabled: Boolean, audience: String, usernames: List<String>, rolloutPercent: Int,
    ): String? {
        val error = withContext(io) {
            service.adminSetFlag(enabled, audience, usernames, rolloutPercent)
        }.errorOrNull()
        if (error == null) refreshFlag()
        return error
    }

    override suspend fun adminFlagAudit(): UiTeamOutcome<List<UiTeamFlagAudit>> =
        withContext(io) { service.adminFlagAudit() }.mapOutcome { list ->
            list.map { UiTeamFlagAudit(it.id, it.actor, it.newValue, it.createdAt) }
        }

    override suspend fun stats(teamId: String?): UiTeamOutcome<UiTeamStats> =
        withContext(io) { service.stats(teamId) }.mapOutcome {
            UiTeamStats(it.members, it.projects, it.files, it.ops, it.comments, it.openComments, it.teams)
        }
}
