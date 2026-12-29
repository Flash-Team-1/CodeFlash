package dev.ide.ui.editor.core

import androidx.compose.ui.text.TextRange
import dev.ide.ui.editor.languageFor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MultiCaretTest {
    private fun session(text: String = "aaa\nbbb\nccc\n") =
        EditorSession(text, languageFor("a.txt"), TextRange(0))

    @Test
    fun typingAppliesAtEveryCaretAsOneUndoStep() {
        val s = session()
        s.setCaret(1)
        assertTrue(s.addCaretAt(5))
        assertTrue(s.addCaretAt(9))
        s.commitText("X")
        assertEquals("aXaa\nbXbb\ncXcc\n", s.doc.text)
        assertEquals(3, s.allSelections.size)
        assertTrue(s.undo())
        assertEquals("aaa\nbbb\nccc\n", s.doc.text)
        assertEquals(3, s.allSelections.size, "undo restores the carets too")
        assertTrue(s.redo())
        assertEquals("aXaa\nbXbb\ncXcc\n", s.doc.text)
    }

    @Test
    fun backspaceAndDeleteForwardApplyAtEveryCaret() {
        val s = session()
        s.setCaret(1); s.addCaretAt(5); s.addCaretAt(9)
        s.backspace()
        assertEquals("aa\nbb\ncc\n", s.doc.text)
        s.deleteForward()
        assertEquals("a\nb\nc\n", s.doc.text)
    }

    @Test
    fun typingReplacesEverySelection() {
        val s = session()
        s.setSelectionRange(0, 2)
        s.addCaret(TextRange(4, 6))
        s.commitText("Z")
        assertEquals("Za\nZb\nccc\n", s.doc.text)
    }

    @Test
    fun columnSelectionSelectsTheSameSpanOnEachLine() {
        val s = session("abcd\nxy\nabcd\n")
        s.setColumnSelection(anchorLine = 0, anchorCol = 1, focusLine = 2, focusCol = 3)
        assertEquals(3, s.allSelections.size)
        s.commitText("-")
        // The short middle line clamps to its end: its segment is the caret after "xy".
        assertEquals("a-d\nxy-\na-d\n", s.doc.text)
    }

    @Test
    fun escapeCollapsesAndPlainMoveCollapses() {
        val s = session()
        s.setCaret(1); s.addCaretAt(5)
        assertTrue(s.collapseToPrimaryCaret())
        assertFalse(s.hasMultipleCarets)
        assertFalse(s.collapseToPrimaryCaret())
        s.addCaretAt(5)
        s.setCaret(2)
        assertFalse(s.hasMultipleCarets, "a plain caret move collapses to one caret")
    }

    @Test
    fun duplicateAndOverlappingCaretsMerge() {
        val s = session()
        s.setCaret(1)
        assertTrue(s.addCaretAt(5))
        assertFalse(s.addCaretAt(5), "the same caret twice is one caret")
        s.addCaret(TextRange(4, 7))
        assertEquals(listOf(TextRange(4, 7)), s.secondarySelections)
    }

    @Test
    fun toggleCaretAtAddsThenRemoves() {
        val s = session()
        s.setCaret(0)
        assertTrue(s.toggleCaretAt(5))
        assertTrue(s.hasMultipleCarets)
        assertTrue(s.toggleCaretAt(5))
        assertFalse(s.hasMultipleCarets)
    }
}
