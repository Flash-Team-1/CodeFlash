package dev.ide.ui

import dev.ide.ui.backend.BuildState
import dev.ide.ui.backend.IdeBackend
import dev.ide.ui.backend.IndexUiStatus
import dev.ide.ui.backend.NodeKind
import dev.ide.ui.backend.ProjectInfo
import dev.ide.ui.backend.SymbolHit
import dev.ide.ui.backend.TreeNode
import dev.ide.ui.backend.TreeViewMode
import dev.ide.ui.backend.UiCompletionResult
import dev.ide.ui.backend.UiDiagnostic
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The tab dirty-flag + save semantics in [IdeUiState] (the orange-dot logic and the save action). */
class SaveActionTest {

    private open class FakeBackend(private val disk: MutableMap<String, String>) : StubBackend() {
        val saved = ArrayList<Pair<String, String>>()
        override fun readFile(path: String) = disk[path] ?: ""
        override fun saveFile(path: String, text: String) { disk[path] = text; saved += path to text }
    }

    private fun openA(): Pair<IdeUiState, FakeBackend> {
        val backend = FakeBackend(mutableMapOf("/p/A.java" to "class A {}"))
        val state = IdeUiState(backend, mainDispatcher = kotlinx.coroutines.Dispatchers.Unconfined, ioDispatcher = kotlinx.coroutines.Dispatchers.Unconfined)
        runBlocking { state.openSuspend("/p/A.java", "A.java") } // open reads off-thread; await it in the test
        return state to backend
    }

    @Test
    fun saveWritesBufferAndClearsDirty() {
        val (state, backend) = openA()
        val file = state.active!!
        file.session.commitText("x")  // editing the shared buffer auto-marks the tab dirty (OpenFile.init)
        assertTrue(file.modified, "an edit marks the tab modified")

        val expected = file.text
        state.saveActive()
        assertEquals(listOf("/p/A.java" to expected), backend.saved, "save persists the buffer")
        assertFalse(file.modified, "saving clears the dirty flag")
    }

    @Test
    fun aFailedWriteKeepsTheTabDirtyAndDoesNotEscape() {
        // An unwritable project (an SD card, a revoked grant, a full volume) makes the backend throw. That
        // used to escape into the UI coroutine and kill the process on every save attempt. The save must be
        // absorbed here, and the tab must stay dirty: the buffer is not on disk, so it must not read as saved.
        val backend = object : FakeBackend(mutableMapOf("/p/A.java" to "class A {}")) {
            override fun saveFile(path: String, text: String): Unit =
                throw java.nio.file.AccessDeniedException(path)
        }
        val state = IdeUiState(backend, mainDispatcher = kotlinx.coroutines.Dispatchers.Unconfined, ioDispatcher = kotlinx.coroutines.Dispatchers.Unconfined)
        runBlocking { state.openSuspend("/p/A.java", "A.java") }
        val file = state.active!!
        file.session.commitText("x")
        assertTrue(file.modified, "an edit marks the tab modified")

        state.saveActive() // must not throw

        assertTrue(file.modified, "a save that failed must leave the tab dirty, not pretend it was written")
    }

    @Test
    fun caretMoveDoesNotDirty() {
        val (state, _) = openA()
        val file = state.active!!
        file.session.setCaret(2)  // a selection move never fires onTextEdit, so nothing marks it dirty
        file.recomputeDirty()     // and the debounced recompute confirms the buffer matches disk
        assertFalse(file.modified, "a caret/selection move must not dirty the file")
    }

    @Test
    fun revertingToSavedTextClearsDirty() {
        val (state, _) = openA()
        val file = state.active!!
        file.session.commitText("x")  // auto-marks dirty
        assertTrue(file.modified)
        file.session.backspace()      // delete it back to the on-disk text
        file.recomputeDirty()         // the debounced recompute clears the flag
        assertFalse(file.modified, "reverting to the saved text clears the dirty flag")
    }

    @Test
    fun manualSaveReachesBackendEvenWhenClean() {
        // Team sync / a build flush can put the buffer on disk and clear `modified` before the user
        // presses Save; the old clean-tab no-op then recorded no local-history version at all
        // ("I saved manually and it still wasn't recorded"). A manual save must reach the backend —
        // it dedups an unchanged version, so this guarantees the entry without spamming history.
        val (state, backend) = openA()
        val file = state.active!!
        assertFalse(file.modified)
        state.saveActive()
        assertEquals(
            listOf("/p/A.java" to file.text), backend.saved,
            "manual save of a clean tab still reaches the backend so history is recorded/retried",
        )
        assertFalse(file.modified, "and the tab stays clean")
    }
}
