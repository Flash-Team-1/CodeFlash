package dev.ide.ui.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.unit.dp
import dev.ide.ui.backend.IdeBackend
import dev.ide.ui.editor.core.EditorSession

/**
 * Debugger marks for this file (B28): a red dot beside the line number for every breakpoint, and a
 * full-width band on the line execution is paused on. One canvas reading scroll in the draw phase, like
 * [BookmarksGutterLayer]; taps are handled by the input layer's gutter handling, not here.
 */
@Composable
internal fun BreakpointsGutterLayer(
    /** The editor's original current-line highlight, for the paused line. */
    pausedColor: Color,
    backend: IdeBackend,
    path: String,
    session: EditorSession,
    metrics: EditorMetrics,
    vlayout: VLayout,
    vOffset: MutableFloatState,
    gutterWidthPx: Float,
    /** How far the gutter has scrolled off the left edge (0 while pinned). */
    gutterShift: () -> Float = { 0f },
) {
    val debug by backend.debug.state.collectAsState()
    val lines = debug.breakpoints.filter { it.path == path }.map { it.line - 1 }
    val paused = debug.activeSession?.takeIf { it.paused }?.location
    val pausedLine = paused?.takeIf { it.path == path }?.line?.minus(1)
    if (lines.isEmpty() && pausedLine == null) return
    val dotColor = Color(0xFFE5484D)
    Canvas(Modifier.fillMaxSize()) {
        val doc = session.doc
        val shift = gutterShift()
        fun topOf(line: Int): Float =
            metrics.padTop + vlayout.topRow(line) * metrics.lineHeight - vOffset.floatValue
        // The paused line first, under everything: the original current-line highlight
        // across gutter and code, nothing added.
        if (pausedLine != null && pausedLine in 0 until doc.lineCount && !session.foldModel.isHidden(pausedLine)) {
            val top = topOf(pausedLine)
            if (top + metrics.lineHeight >= 0f && top <= size.height) {
                drawRect(pausedColor, Offset(0f, top), Size(size.width, metrics.lineHeight))
            }
        }
        clipRect(right = gutterWidthPx - shift) {
            // A standard small red dot, centred where the original gutter marks sit
            // (their 20dp box starts at 1dp, so its centre is 11dp), only on lines
            // where a breakpoint is actually set.
            val r = 4.dp.toPx()
            for (line in lines) {
                if (line !in 0 until doc.lineCount || session.foldModel.isHidden(line)) continue
                val top = topOf(line)
                if (top + metrics.lineHeight < 0f || top > size.height) continue
                val center = Offset(11.dp.toPx() - shift, top + metrics.lineHeight / 2f)
                drawCircle(dotColor, radius = r, center = center)
            }
        }
    }
}
