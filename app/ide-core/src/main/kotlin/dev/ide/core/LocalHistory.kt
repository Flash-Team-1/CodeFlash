package dev.ide.core

import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.util.concurrent.ExecutorService
import java.util.concurrent.TimeUnit
import kotlin.io.path.isDirectory
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.readText
import kotlin.io.path.writeText

/**
 * Local history: a copy of each saved version of a file, kept beside the project (separate from Git), so an edit
 * can be undone after the editor's own undo is gone (the tab closed, the app restarted, a bad Find and Replace
 * saved).
 *
 * Each file gets a directory under [root] named by a hash of its project-relative path, holding one snapshot per
 * saved version as `<epoch millis>.txt`, newest kept, at most [MAX_SNAPSHOTS] each. The first save of a file also
 * keeps the text it replaced, so the version before any edit is there. Writes happen on a background thread: a
 * save stays as fast as before.
 */
class LocalHistory(private val root: Path, private val projectRoot: Path) {
    private val writer: ExecutorService = BackgroundThreads.single("local-history")

    /** Who made a change, for collaborative attribution in the history sheet. */
    data class Author(
        val userId: String,
        val displayName: String? = null,
        val handle: String? = null,
        val avatarUrl: String? = null,
        val verified: Boolean = false,
        /** True when the change arrived from a teammate rather than this device. */
        val remote: Boolean = false,
    ) {
        val label: String get() = displayName ?: handle?.let { "@$it" } ?: userId.take(8)
    }

    /** One kept version: [id] is its time (epoch millis), unique within a file. */
    data class Snapshot(val id: Long, val sizeChars: Long, val author: Author? = null)

    /**
     * Keep [after], the text [file] was just saved with. [before] is what was on disk before the save; it is kept
     * too when the file has no history yet, so the version before the first edit survives.
     */
    fun recordSave(file: Path, before: String?, after: String, author: Author? = null) {
        if (after.length > MAX_CHARS) return
        val dir = dirFor(file) ?: return
        val now = System.currentTimeMillis()
        writer.execute {
            runCatching {
                Files.createDirectories(dir)
                val existing = ids(dir)
                if (existing.isEmpty() && before != null && before != after && before.length <= MAX_CHARS) {
                    dir.resolve("${now - 1}.txt").writeText(before)
                }
                val latest = ids(dir).maxOrNull()
                if (latest != null && runCatching { dir.resolve("$latest.txt").readText() }.getOrNull() == after) return@runCatching
                dir.resolve("$now.txt").writeText(after)
                if (author != null) writeMeta(dir, now, author)
                prune(dir)
            }
        }
    }

    /**
     * Keep a version that arrived from a teammate, attributed to [author]. Bursts coalesce:
     * when the newest snapshot is by the same author inside [coalesceWindowMs], it is updated
     * in place (text + time) instead of adding a row per keystroke.
     */
    fun recordRemote(file: Path, after: String, author: Author, coalesceWindowMs: Long = 60_000) {
        if (after.length > MAX_CHARS) return
        val dir = dirFor(file) ?: return
        val now = System.currentTimeMillis()
        writer.execute {
            runCatching {
                Files.createDirectories(dir)
                val latest = ids(dir).maxOrNull()
                val latestAuthor = latest?.let { readMeta(dir, it) }
                if (latest != null && latestAuthor?.userId == author.userId &&
                    now - latest in 0..coalesceWindowMs
                ) {
                    dir.resolve("$latest.txt").writeText(after)
                    // Re-key to now so ordering and the displayed time stay honest.
                    runCatching { Files.move(dir.resolve("$latest.txt"), dir.resolve("$now.txt")) }
                    runCatching { Files.deleteIfExists(dir.resolve("$latest.meta")) }
                    writeMeta(dir, now, author)
                } else {
                    if (latest != null &&
                        runCatching { dir.resolve("$latest.txt").readText() }.getOrNull() == after
                    ) return@runCatching
                    dir.resolve("$now.txt").writeText(after)
                    writeMeta(dir, now, author)
                }
                prune(dir)
            }
        }
    }

    private fun writeMeta(dir: Path, id: Long, author: Author) {
        fun esc(v: String?) = (v ?: "").replace("\\", "\\\\").replace("\n", "\\n").replace("=", "\\=")
        val body = listOf(
            "userId=${esc(author.userId)}",
            "displayName=${esc(author.displayName)}",
            "handle=${esc(author.handle)}",
            "avatarUrl=${esc(author.avatarUrl)}",
            "verified=${author.verified}",
            "remote=${author.remote}",
        ).joinToString("\n")
        runCatching { dir.resolve("$id.meta").writeText(body) }
    }

    private fun readMeta(dir: Path, id: Long): Author? {
        val body = runCatching { dir.resolve("$id.meta").readText() }.getOrNull() ?: return null
        fun unesc(v: String) = v.replace("\\=", "=").replace("\\n", "\n").replace("\\\\", "\\")
        val fields = body.lineSequence().mapNotNull { line ->
            val eq = line.indexOf('=')
            if (eq <= 0) null else line.substring(0, eq) to unesc(line.substring(eq + 1))
        }.toMap()
        val userId = fields["userId"]?.takeIf { it.isNotBlank() } ?: return null
        return Author(
            userId = userId,
            displayName = fields["displayName"]?.takeIf { it.isNotBlank() },
            handle = fields["handle"]?.takeIf { it.isNotBlank() },
            avatarUrl = fields["avatarUrl"]?.takeIf { it.isNotBlank() },
            verified = fields["verified"] == "true",
            remote = fields["remote"] == "true",
        )
    }

    /** The kept versions of [file], newest first. */
    fun snapshots(file: Path): List<Snapshot> {
        val dir = dirFor(file) ?: return emptyList()
        if (!dir.isDirectory()) return emptyList()
        return ids(dir).sortedDescending().map { id -> Snapshot(id, runCatching { Files.size(dir.resolve("$id.txt")) }.getOrDefault(0L), readMeta(dir, id)) }
    }

    /** The text of [file]'s version [id], or null when it is gone. */
    fun text(file: Path, id: Long): String? {
        val dir = dirFor(file) ?: return null
        return runCatching { dir.resolve("$id.txt").readText() }.getOrNull()
    }

    /** Wait for pending writes (tests, shutdown). */
    fun flush() {
        writer.submit {}.get(5, TimeUnit.SECONDS)
    }

    private fun ids(dir: Path): List<Long> =
        runCatching { dir.listDirectoryEntries("*.txt").mapNotNull { it.name.removeSuffix(".txt").toLongOrNull() } }.getOrDefault(emptyList())

    private fun prune(dir: Path) {
        val ids = ids(dir).sorted()
        if (ids.size <= MAX_SNAPSHOTS) return
        ids.take(ids.size - MAX_SNAPSHOTS).forEach { runCatching { Files.deleteIfExists(dir.resolve("$it.txt")); Files.deleteIfExists(dir.resolve("$it.meta")) } }
    }

    /** The history directory of [file], keyed by its path relative to the project; null outside the project. */
    private fun dirFor(file: Path): Path? {
        val abs = file.toAbsolutePath().normalize()
        val project = projectRoot.toAbsolutePath().normalize()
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
    }
}
