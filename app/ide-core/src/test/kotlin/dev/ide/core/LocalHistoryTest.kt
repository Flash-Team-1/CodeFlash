package dev.ide.core

import java.io.IOException
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class LocalHistoryTest {
    private val project = Files.createTempDirectory("lh-project")
    private val history = LocalHistory(project.resolve(".platform/local-history"), project)
    private val file = project.resolve("src/Main.kt")

    @Test
    fun theFirstSaveKeepsWhatItReplacedThenEachNewVersionOnce() {
        history.recordSave(file, before = "v0", after = "v1")
        Thread.sleep(5)
        history.recordSave(file, before = "v1", after = "v1") // no change: not kept again
        Thread.sleep(5)
        history.recordSave(file, before = "v1", after = "v2")
        history.flush()
        val texts = history.snapshots(file).map { history.text(file, it.id) }
        assertEquals(listOf("v2", "v1", "v0"), texts, "newest first, the pre-edit version included")
    }

    @Test
    fun anUnsavedEditIsKeptAutomaticallyWithItsAuthor() {
        // The reported bug: typing a comment into a (team) file and opening Local History showed
        // "Nothing saved yet", because only an explicit save recorded a version.
        val naruto = LocalHistory.Author(label = "@naruto", avatarUrl = "https://x/a.png", role = "owner")
        history.recordEdit(file, before = "fun main() {}", after = "//Naruto\nfun main() {}", author = naruto)
        // Opening the sheet flushes the debounce: the version is there without waiting or saving.
        val kept = history.snapshots(file)
        assertEquals(
            listOf("//Naruto\nfun main() {}", "fun main() {}"),
            kept.map { history.text(file, it.id) },
            "the edited version, then the text it replaced",
        )
        assertEquals(naruto, kept.first().author, "attributed to who typed it, with team role")
        assertEquals(null, kept.last().author, "the pre-existing text is unattributed")
        assertEquals("src/Main.kt", kept.first().relPath)
        assertEquals("//Naruto\nfun main() {}".length.toLong(), kept.first().sizeChars)
    }

    @Test
    fun editBurstsCoalesceRevertsRecordNothingAndSaveDeduplicates() {
        val author = LocalHistory.Author(label = "@naruto", role = "editor")
        history.recordEdit(file, before = "v0", after = "v1", author = author)
        history.recordEdit(file, before = "v0", after = "v2", author = author)
        history.recordEdit(file, before = "v0", after = "v3", author = author)
        history.flush()
        assertEquals(
            listOf("v3", "v0"),
            history.snapshots(file).map { history.text(file, it.id) },
            "one version per settled burst, not per keystroke",
        )
        // Typed and reverted before settling: no version.
        history.recordEdit(file, before = "v3", after = "v3x", author = author)
        history.recordEdit(file, before = "v3", after = "v3", author = author)
        history.flush()
        assertEquals(2, history.snapshots(file).size)
        // Saving the text the debounced edit already kept does not duplicate it.
        history.recordEdit(file, before = "v3", after = "v4", author = author)
        history.flush()
        history.recordSave(file, before = "v3", after = "v4", author = author)
        history.flush()
        assertEquals(
            listOf("v4", "v3", "v0"),
            history.snapshots(file).map { history.text(file, it.id) },
        )
        assertEquals(author, history.snapshots(file).first().author)
    }

    @Test
    fun keepsAtMostTheNewestFiftyAndNothingOutsideTheProject() {
        for (i in 1..55) { history.recordSave(file, before = null, after = "v$i"); Thread.sleep(2) }
        history.flush()
        val kept = history.snapshots(file)
        assertEquals(LocalHistory.MAX_SNAPSHOTS, kept.size)
        assertEquals("v55", history.text(file, kept.first().id))
        // Outside the project: not covered, returns false, and must NOT fail the save or dialog —
        // throwing here was the raw IOException popup when a tab named the file through the
        // original root while the team copy was open (the path mapper now claims those files).
        assertEquals(false, history.recordSave(Files.createTempDirectory("elsewhere").resolve("x.kt"), null, "x"))
        assertEquals(false, history.recordEdit(Files.createTempDirectory("elsewhere").resolve("x.kt"), null, "x"))
        assertTrue(history.snapshots(Files.createTempDirectory("elsewhere").resolve("x.kt")).isEmpty())
    }

    @Test
    fun manualSaveAfterTeamSyncAlreadyWroteDiskRecordsOnceAndNeverSpams() {
        // Naruto's exact report: typed //Naruto in a team file, team sync put the text on disk and the
        // tab went clean, then he saved MANUALLY and nothing was recorded. The save now reaches the
        // backend with before == after; it must mint the attributed entry if missing, exactly once.
        val naruto = LocalHistory.Author(label = "@naruto", role = "owner")
        val text = "//Naruto\nfun main() {}"
        assertTrue(history.recordSave(file, before = text, after = text, author = naruto))
        // Immediately visible, no flush/debounce wait: the write is synchronous.
        val kept = history.snapshots(file)
        assertEquals(listOf(text), kept.map { history.text(file, it.id) })
        assertEquals(naruto, kept.first().author)
        // Pressing Save again on the unchanged file: no duplicate spam.
        repeat(3) { assertTrue(history.recordSave(file, before = text, after = text, author = naruto)) }
        assertEquals(1, history.snapshots(file).size)
        // A real change after that is a new version, still attributed.
        val next = "//Naruto\n//again\nfun main() {}"
        assertTrue(history.recordSave(file, before = text, after = next, author = naruto))
        assertEquals(listOf(next, text), history.snapshots(file).map { history.text(file, it.id) })
    }

    @Test
    fun aFailedHistoryWriteThrowsInsteadOfVanishing() {
        // History root blocked by a regular file: createDirectories must fail loudly to the caller
        // (manual save -> error dialog + tab stays dirty), not be swallowed by runCatching.
        val blocked = Files.createTempDirectory("lh-blocked")
        Files.writeString(blocked.resolve(".platform"), "not a directory")
        val broken = LocalHistory(blocked.resolve(".platform/local-history"), blocked)
        assertFailsWith<IOException> {
            broken.recordSave(blocked.resolve("Main.kt"), before = "v0", after = "//Naruto")
        }
    }

    @Test
    fun symlinkedRootSpellingStillRecords() {
        // Android spells the same project root two ways (/data/data/… vs /data/user/0/…): a file path
        // through the symlink must not be judged "outside the project" and dropped.
        val link = project.parent.resolve(project.fileName.toString() + "-link")
        runCatching { Files.createSymbolicLink(link, project) }.getOrElse { return }
        try {
            val viaLink = link.resolve("src/Main.kt")
            Files.createDirectories(file.parent)
            Files.writeString(file, "//Naruto")
            assertTrue(history.recordSave(viaLink, before = "v0", after = "//Naruto"))
            assertEquals(
                listOf("//Naruto", "v0"),
                history.snapshots(file).map { history.text(file, it.id) },
                "recorded via the symlinked spelling, readable via the real one",
            )
        } finally {
            runCatching { Files.deleteIfExists(link) }
        }
    }
}
