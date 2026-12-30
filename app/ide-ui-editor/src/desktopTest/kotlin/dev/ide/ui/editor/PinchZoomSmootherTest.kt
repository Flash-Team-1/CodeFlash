package dev.ide.ui.editor

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** [PinchZoomSmoother]: coalescing, smoothing, exact settle, degenerate factors. */
class PinchZoomSmootherTest {

    @Test
    fun `events inside one frame coalesce into a single emission`() {
        val s = PinchZoomSmoother(1f)
        assertNotNull(s.onZoom(1.2f, nowMs = 0))
        // 120 Hz events: the next two land inside the same 16ms frame and emit nothing,
        // but their motion is kept in the target.
        assertNull(s.onZoom(1.2f, nowMs = 8))
        assertNull(s.onZoom(1.2f, nowMs = 15))
        assertTrue(abs(s.target - 1.728f) < 0.001f, "target=${s.target}")
        assertNotNull(s.onZoom(1f, nowMs = 16), "the coalesced motion emits on the next frame")
    }

    @Test
    fun `emissions glide toward the target instead of jumping to it`() {
        val s = PinchZoomSmoother(1f)
        val first = assertNotNull(s.onZoom(2f, nowMs = 0))
        assertTrue(first > 1f && first < 2f, "first emission $first should be part-way to 2.0")
        var last = first
        var t = 16L
        repeat(30) {
            s.onZoom(1f, nowMs = t)?.let { next ->
                assertTrue(next >= last, "emissions must not move backwards: $last -> $next")
                last = next
            }
            t += 16
        }
        assertTrue(abs(last - 2f) < 0.01f, "glide should arrive at the target, ended at $last")
    }

    @Test
    fun `finish settles on the exact pinched scale`() {
        val s = PinchZoomSmoother(1f)
        s.onZoom(1.337f, nowMs = 0)
        assertEquals(1.337f, s.finish())
        assertNull(s.finish(), "already settled: nothing more to emit")
    }

    @Test
    fun `a sub-step wobble emits nothing`() {
        val s = PinchZoomSmoother(1f)
        assertNull(s.onZoom(1.001f, nowMs = 0))
        assertEquals(1.001f, s.finish(), "the exact scale still settles on lift")
    }

    @Test
    fun `degenerate factors are ignored, not poisoning the gesture`() {
        val s = PinchZoomSmoother(1f)
        assertNull(s.onZoom(Float.NaN, nowMs = 0))
        assertNull(s.onZoom(Float.POSITIVE_INFINITY, nowMs = 16))
        assertNull(s.onZoom(0f, nowMs = 32))
        assertNull(s.onZoom(-1.5f, nowMs = 48))
        assertEquals(1f, s.target)
        assertNotNull(s.onZoom(1.5f, nowMs = 64), "a real pinch still works afterwards")
    }

    @Test
    fun `the target clamps to the font-scale range`() {
        val s = PinchZoomSmoother(1f)
        s.onZoom(100f, nowMs = 0)
        assertEquals(MAX_FONT_SCALE, s.target)
        assertEquals(MAX_FONT_SCALE, s.finish())
        val t = PinchZoomSmoother(1f)
        t.onZoom(0.001f, nowMs = 0)
        assertEquals(MIN_FONT_SCALE, t.finish())
    }
}
