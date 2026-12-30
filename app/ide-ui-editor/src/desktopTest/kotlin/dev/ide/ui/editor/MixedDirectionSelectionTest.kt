package dev.ide.ui.editor

import androidx.compose.ui.geometry.Offset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Mixed-direction selection geometry: in a right-to-left segment the logical end measures LEFT
 * of the logical start. Drawing that span must neither hand a negative size to the canvas (the
 * crash) nor skip it (the invisible selection/underline/box), and dragging a selection handle
 * through such a segment must follow the finger without collapsing or throwing.
 */
class MixedDirectionSelectionTest {

    @Test
    fun `a left-to-right span is unchanged`() {
        assertEquals(10f to 40f, horizontalSpan(10f, 50f))
    }

    @Test
    fun `a right-to-left span draws between its edges, never negative`() {
        // Logical start at x=50, logical end at x=10 (RTL segment).
        assertEquals(10f to 40f, horizontalSpan(50f, 10f))
    }

    @Test
    fun `empty and non-finite spans draw nothing`() {
        assertNull(horizontalSpan(30f, 30f))
        assertNull(horizontalSpan(Float.NaN, 30f))
        assertNull(horizontalSpan(30f, Float.POSITIVE_INFINITY))
    }

    /**
     * A fake mixed-direction line: offsets 0..10 are LTR at x = offset*10; offsets 10..20 are an
     * RTL segment whose caret x runs back leftwards, x = 100 - (offset-10)*10, so logical order
     * and visual order disagree exactly as they do inside Arabic/Hebrew text in a code line.
     */
    private fun caretAt(offset: Int) = SelectionHandleDrag.CaretPoint(
        x = if (offset <= 10) offset * 10f else 300f - (offset - 10) * 10f,
        rowTop = 0f,
    )

    private fun offsetAt(p: Offset): Int {
        // Nearest caret position on the fake line (ties keep the smaller offset).
        return (0..20).minByOrNull { kotlin.math.abs(caretAt(it).x - p.x) } ?: 0
    }

    @Test
    fun `dragging a handle left through an RTL segment extends the selection logically`() {
        // Selection 10..12 inside the RTL segment; drag its end handle (offset 12, x=280) left.
        val start = caretAt(12)
        val drag = SelectionHandleDrag(
            fixedEnd = 10,
            start = 12,
            grab = Offset(start.x, 10f),
            hotspot = Offset(start.x, 10f),
            lineHeight = 20f,
            deadZone = 0f,
            resistX = 5f,
            resistY = 6f,
        )
        // Finger moves 30px left: three characters further into the RTL segment.
        drag.moveTo(Offset(start.x - 30f, 10f), ::offsetAt, ::caretAt)
        assertEquals(15, drag.moving)
        assertEquals(10 to 15, drag.selection)
        // And back right to where it started: the far end never moved.
        drag.moveTo(Offset(start.x, 10f), ::offsetAt, ::caretAt)
        assertEquals(10 to 12, drag.selection)
    }

    @Test
    fun `handle drag resistance works when logical and visual order disagree`() {
        val start = caretAt(12) // x = 280; offset 13 sits at x = 270
        val drag = SelectionHandleDrag(
            fixedEnd = 10,
            start = 12,
            grab = Offset(start.x, 10f),
            hotspot = Offset(start.x, 10f),
            lineHeight = 20f,
            deadZone = 0f,
            resistX = 5f,
            resistY = 6f,
        )
        // Just past the midpoint (x=275) toward offset 13: not far enough yet, no flicker.
        drag.moveTo(Offset(274f, 10f), ::offsetAt, ::caretAt)
        assertEquals(12, drag.moving)
        // Clearly past it: the handle takes offset 13.
        drag.moveTo(Offset(271f, 10f), ::offsetAt, ::caretAt)
        assertEquals(13, drag.moving)
    }
}
