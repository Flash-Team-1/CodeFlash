package dev.ide.core

import dev.ide.platform.log.Log
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import kotlin.io.path.isDirectory
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.readText
import kotlin.io.path.writeText

/**
 * Local history: a copy of each version of a file, kept beside the project (separate from Git), so an edit
 * can be undone after the editor's own undo is gone (the tab closed, the app restarted, a bad Find and Replace
 * saved).
 *
 * Versions are recorded AUTOMATICALLY, with no manual save: [recordEdit] is fed every buffer edit and keeps a
 * debounced snapshot once typing settles (or after [MAX_WAIT_MS] of continuous typing), and [recordSave] keeps
 * the saved text at once. The first version of a file also keeps the text it replaced, so the version before
 * any edit is there. Each snapshot carries who made it ([Author]: name/avatar/team role, when known) in a
 * `<id>.meta` sidecar, so the history sheet can attribute every entry — including an unsaved `//comment`
 * typed into a team file, which is exactly the edit that used to leave no trace here.
 *
 * Each file gets a directory under [root] named by a hash of its project-relative path, holding one snapshot
 * per version as `<epoch millis>.txt`, newest kept, at most [MAX_SNAPSHOTS] each. Debounced edits write on
 * background threads; a save (manual or team-synced) writes SYNCHRONOUSLY, so the version exists the moment
 * the save returns — and a failed history write is logged at ERROR (the non-fatal dialog) and thrown to the
 * caller, never swallowed. That silence was the bug behind "I saved manually and it still wasn't recorded":
 * every drop (outside the project root, an IO error, a clean tab whose save never reached the backend) left
 * no trace and no message.
 */
class LocalHistory(private val root: Path, private val projectRoot: Path) {
    private val writer: ExecutorService = BackgroundThreads.single("local-history")
    private val scheduler: ScheduledExecutorService =
        Executors.newSingleThreadScheduledExecutor(BackgroundThreads.factory("local-history-debounce", numbered = false))

    /** Who made a version, as far as this device knows. All fields optional: signed out, only [label] may be absent too. */
    data class Author(
        val label: String? = null,
        val avatarUrl: String? = null,
        /** Team role wire name (`owner`/`admin`/`editor`/`viewer`) when the edit was made in a team session. */
        val role: String? = null,
    )

    /** One kept version: [id] is its time (epoch millis), unique within a file. */
    data class Snapshot(
        val id: Long,
        val sizeChars: Long,
        val author: Author? = null,
        /** Project-relative path of the file this version belongs to, when recorded. */
        val relPath: String? = null,
    )

    /** A debounced edit waiting to settle: the earliest [before], the latest [after]. */
    private class Pending(
        val file: Path,
        val dir: Path,
        val relPath: String,
        var before: String?,
        var after: String,
        var author: Author?,
        val firstAtMs: Long,
        var future: ScheduledFuture<*>? = null,
    )

    private val pending = ConcurrentHashMap<Path, Pending>()

    private val log = Log.logger("ide.localHistory")

    /** Last ERROR surfaced per history directory, so a retry loop (team submit polling) cannot dialog-spam. */
    private val lastErrorAt = ConcurrentHashMap<String, Long>()

    /**
     * Surface a history write failure to the user (ERROR + throwable = the non-fatal dialog), at most once
     * per minute per file: the failure is real and must be seen, but a background retry must not stack dialogs.
     */
    private fun surfaceError(dir: Path?, fileName: String, e: Throwable) {
        val key = (dir?.toString() ?: fileName) + "|" + e.javaClass.simpleName + "|" + e.message
        val now = System.currentTimeMillis()
        val last = lastErrorAt.put(key, now)
        if (last != null && now - last < ERROR_SURFACE_INTERVAL_MS) return
        log.error("Couldn't record local history for $fileName: ${e.message ?: e.javaClass.simpleName}", e)
    }

    /**
     * An edit landed in [file]'s buffer: [after] is the buffer now, [before] the text it diverged from (the
     * last saved/loaded text). Coalesced per file and written once typing pauses for [DEBOUNCE_MS] — never
     * later than [MAX_WAIT_MS] after the first keystroke of the burst — so a version appears in history
     * whether or not the user ever saves. A revert back to [before] records nothing.
     */
    fun recordEdit(file: Path, before: String?, after: String, author: Author? = null): Boolean {
        if (after.length > MAX_CHARS) {
            log.warn("Local history skipped for ${file.name}: ${after.length} chars exceeds the $MAX_CHARS cap")
            return false
        }
        val abs = canonical(file)
        val dir = dirFor(abs) ?: run {
            // Outside this project (an external file, or a sibling root the path mapper did not
            // claim): history simply does not cover it. Never an ERROR dialog — that raw
            // IOException popup on every save was the reported bug.
            log.warn("Local history skipped for ${file.name}: outside the project root")
            return false
        }
        val now = System.currentTimeMillis()
        val entry = pending.compute(abs) { _, existing ->
            if (existing == null) {
                Pending(abs, dir, relPathOf(abs), before, after, author, now)
            } else {
                // Keep the earliest before (the version the burst started from); latest text/author win.
                if (existing.before == null) existing.before = before
                existing.after = after
                if (author != null) existing.author = author
                existing
            }
        } ?: return false
        synchronized(entry) {
            entry.future?.cancel(false)
            val waited = now - entry.firstAtMs
            val delay = minOf(DEBOUNCE_MS, (MAX_WAIT_MS - waited).coerceAtLeast(0))
            entry.future = scheduler.schedule({ flushPending(abs) }, delay, TimeUnit.MILLISECONDS)
        }
        return true
    }

    /**
     * Keep [after], the text [file] was just saved with. [before] is what was on disk before the save; it is kept
     * too when the file has no history yet, so the version before the first edit survives. Any debounced edit
     * still pending for the file is superseded by the save (its text is this text, or older).
     *
     * Synchronous and immediate: when this returns, the version is on disk (or was already the latest kept
     * version — an unchanged save records nothing new, so pressing Save repeatedly never spams history,
     * yet a first save of text that reached disk by another route, e.g. team sync, still mints its entry).
     * Returns true when a version for [after] is kept. Throws [IOException] when the
     * write fails or [file] is outside the project; the caller surfaces it (manual save: the backend's
     * error dialog + the tab stays dirty, so Save retries; team sync: logged, sync itself never breaks).
     * The one
     * deliberate non-record is the [MAX_CHARS] cap, which returns false with a WARN.
     */
    @Throws(IOException::class)
    fun recordSave(file: Path, before: String?, after: String, author: Author? = null): Boolean {
        if (after.length > MAX_CHARS) {
            log.warn("Local history skipped for ${file.name}: ${after.length} chars exceeds the $MAX_CHARS cap")
            return false
        }
        val abs = canonical(file)
        val dir = dirFor(abs) ?: run {
            // Outside this project: not covered by its history, and NOT a save failure. Throwing
            // here turned a successful write into the raw IOException dialog and a dirty tab.
            log.warn("Local history skipped for ${file.name}: outside the project root")
            return false
        }
        pending.remove(abs)?.let { synchronized(it) { it.future?.cancel(false) } }
        // Drain debounced writes queued before this save so dedup compares against the true latest version
        // and ids stay in time order; the save's own write then happens on this thread, not the writer's.
        runCatching { writer.submit {}.get(5, TimeUnit.SECONDS) }
        try {
            writeVersion(dir, relPathOf(abs), before, after, author, System.currentTimeMillis())
        } catch (e: IOException) {
            throw IOException("Local history for ${file.name}: ${e.message ?: e.javaClass.simpleName}", e)
        } catch (e: Exception) {
            throw IOException("Local history for ${file.name}: ${e.message ?: e.javaClass.simpleName}", e)
        }
        return true
    }

    /** Write [file]'s pending debounced edit now (the history sheet opening, a tab closing). */
    fun flushPending(file: Path) {
        val abs = canonical(file)
        val entry = pending.remove(abs) ?: return
        synchronized(entry) { entry.future?.cancel(false) }
        if (entry.after == entry.before) return // typed, then reverted before settling: nothing to keep
        writer.execute {
            try {
                writeVersion(entry.dir, entry.relPath, entry.before, entry.after, entry.author, System.currentTimeMillis())
            } catch (e: Exception) {
                // No caller to throw to on this thread: surfacing is the whole point (never silent).
                surfaceError(entry.dir, entry.file.name, e)
            }
        }
    }

    /** The kept versions of [file], newest first. A still-debouncing edit is flushed first, so it is listed. */
    fun snapshots(file: Path): List<Snapshot> {
        flushPending(file)
        // The flush above writes on the writer thread; wait for it (and any save already queued) so the
        // version the user just typed is in the list they are looking at, not the next opening of it.
        runCatching { writer.submit {}.get(5, TimeUnit.SECONDS) }
        val dir = dirFor(file) ?: return emptyList()
        if (!dir.isDirectory()) return emptyList()
        return ids(dir).sortedDescending().map { id ->
            val meta = readMeta(dir, id)
            Snapshot(
                id = id,
                // Chars when recorded (comparable with team history's char_length); bytes for older entries.
                sizeChars = meta?.chars ?: runCatching { Files.size(dir.resolve("$id.txt")) }.getOrDefault(0L),
                author = meta?.author,
                relPath = meta?.relPath,
            )
        }
    }

    /** The text of [file]'s version [id], or null when it is gone. */
    fun text(file: Path, id: Long): String? {
        val dir = dirFor(file) ?: return null
        return runCatching { dir.resolve("$id.txt").readText() }.getOrNull()
    }

    /** Wait for pending writes (tests, shutdown). Debounced edits are flushed, not dropped. */
    fun flush() {
        pending.keys.toList().forEach { flushPending(it) }
        writer.submit {}.get(5, TimeUnit.SECONDS)
    }

    /**
     * Write one version: the pre-edit [before] first when the file has no history yet (unattributed — it is
     * the text that was already there), then [after] attributed to [author]. Identical consecutive content is
     * kept once, which is also what deduplicates a save landing on top of its own debounced edit snapshot.
     */
    private fun writeVersion(dir: Path, relPath: String, before: String?, after: String, author: Author?, now: Long) {
        Files.createDirectories(dir)
        if (ids(dir).isEmpty() && before != null && before != after && before.length <= MAX_CHARS) {
            writeSnapshot(dir, now - 1, before, null, relPath)
        }
        val latest = ids(dir).maxOrNull()
        if (latest != null && runCatching { dir.resolve("$latest.txt").readText() }.getOrNull() == after) {
            // Same content already kept (e.g. the debounced edit beat the save to it): backfill attribution
            // onto that entry instead of dropping who made it.
            if (author != null && readMeta(dir, latest)?.author == null) {
                writeMeta(dir, latest, author, relPath, after.length.toLong())
            }
            return
        }
        writeSnapshot(dir, now, after, author, relPath)
        prune(dir)
    }

    private fun writeSnapshot(dir: Path, atMs: Long, text: String, author: Author?, relPath: String) {
        var id = atMs
        while (Files.exists(dir.resolve("$id.txt"))) id++
        dir.resolve("$id.txt").writeText(text)
        writeMeta(dir, id, author, relPath, text.length.toLong())
    }

    private class Meta(val author: Author?, val relPath: String?, val chars: Long? = null)

    // Sidecar format: one `key=value` per line, values escaped for `\`, newline and carriage return.
    private fun writeMeta(dir: Path, id: Long, author: Author?, relPath: String?, chars: Long? = null) {
        val lines = buildList {
            author?.label?.let { add("author=" + escape(it)) }
            author?.avatarUrl?.let { add("avatar=" + escape(it)) }
            author?.role?.let { add("role=" + escape(it)) }
            relPath?.let { add("path=" + escape(it)) }
            chars?.let { add("chars=$it") }
        }
        if (lines.isEmpty()) return
        // Not runCatching: a lost sidecar is a lost attribution, which must surface like any history failure.
        dir.resolve("$id.meta").writeText(lines.joinToString("\n"))
    }

    private fun readMeta(dir: Path, id: Long): Meta? {
        val raw = runCatching { dir.resolve("$id.meta").readText() }.getOrNull() ?: return null
        val fields = raw.lineSequence().mapNotNull { line ->
            val eq = line.indexOf('=')
            if (eq <= 0) null else line.substring(0, eq) to unescape(line.substring(eq + 1))
        }.toMap()
        val author = Author(fields["author"], fields["avatar"], fields["role"])
            .takeIf { it.label != null || it.avatarUrl != null || it.role != null }
        return Meta(author, fields["path"], fields["chars"]?.toLongOrNull())
    }

    private fun escape(value: String): String =
        value.replace("\\", "\\\\").replace("\n", "\\n").replace("\r", "\\r")

    private fun unescape(value: String): String {
        val out = StringBuilder(value.length)
        var i = 0
        while (i < value.length) {
            val c = value[i]
            if (c == '\\' && i + 1 < value.length) {
                when (value[i + 1]) {
                    'n' -> out.append('\n')
                    'r' -> out.append('\r')
                    '\\' -> out.append('\\')
                    else -> out.append(value[i + 1])
                }
                i += 2
            } else {
                out.append(c)
                i++
            }
        }
        return out.toString()
    }

    private fun ids(dir: Path): List<Long> {
        if (!dir.isDirectory()) return emptyList()
        // A listing failure must not read as "no history yet" (that mints duplicates / drops dedup): throw.
        return dir.listDirectoryEntries("*.txt").mapNotNull { it.name.removeSuffix(".txt").toLongOrNull() }
    }

    private fun prune(dir: Path) {
        val ids = ids(dir).sorted()
        if (ids.size <= MAX_SNAPSHOTS) return
        ids.take(ids.size - MAX_SNAPSHOTS).forEach { id ->
            runCatching { Files.deleteIfExists(dir.resolve("$id.txt")) }
            runCatching { Files.deleteIfExists(dir.resolve("$id.meta")) }
        }
    }

    /**
     * [path] with symlinks resolved where it exists. The project root and an editor file path routinely
     * arrive through different spellings of the same place on Android (`/data/data/<pkg>/…` vs
     * `/data/user/0/<pkg>/…`, a team root vs the open project's root): a plain `startsWith` then judged
     * the file "outside the project" and history silently recorded nothing, manual save included.
     */
    private fun canonical(path: Path): Path {
        val abs = path.toAbsolutePath().normalize()
        runCatching { return abs.toRealPath() }
        val parent = abs.parent ?: return abs
        val realParent = runCatching { parent.toRealPath() }.getOrNull() ?: return abs
        return realParent.resolve(abs.name)
    }

    private fun relPathOf(abs: Path): String {
        val project = canonical(projectRoot)
        val file = canonical(abs)
        return if (file.startsWith(project)) project.relativize(file).joinToString("/") else file.name
    }

    /** The history directory of [file], keyed by its path relative to the project; null outside the project. */
    private fun dirFor(file: Path): Path? {
        val abs = canonical(file)
        val project = canonical(projectRoot)
        if (!abs.startsWith(project)) return null
        val rel = project.relativize(abs).joinToString("/")
        val digest = MessageDigest.getInstance("SHA-1").digest(rel.toByteArray(Charsets.UTF_8))
        return root.resolve(digest.take(10).joinToString("") { "%02x".format(it) })
    }

    companion object {
        /** Versions kept per file; older ones are dropped. */
        const val MAX_SNAPSHOTS = 50

        /** A file larger than this is not kept (a generated or data file, not something edited by hand). */
        const val MAX_CHARS = 1_000_000

        /** Quiet time after the last keystroke before an edit burst becomes a history version. */
        const val DEBOUNCE_MS = 1_200L

        /** Longest a continuous typing burst goes without a version being kept. */
        const val MAX_WAIT_MS = 10_000L

        /** Minimum gap between user-visible dialogs for the same history failure (retries still throw). */
        const val ERROR_SURFACE_INTERVAL_MS = 60_000L
    }
}
