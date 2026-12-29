package dev.ide.ui.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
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
    // Paused line in the theme's primary (teal in the original palette), matching the Debug
    // tab's status chip; the breakpoint dot keeps its universal red, ringed in the page
    // background so it stays crisp on the navy gutter.
    val pausedColor = MaterialTheme.colorScheme.primary
    val ringColor = MaterialTheme.colorScheme.background
    Canvas(Modifier.fillMaxSize()) {
        val doc = session.doc
        val shift = gutterShift()
        fun topOf(line: Int): Float =
            metrics.padTop + vlayout.topRow(line) * metrics.lineHeight - vOffset.floatValue
        // The paused line first, under everything: a band across gutter and code.
        if (pausedLine != null && pausedLine in 0 until doc.lineCount && !session.foldModel.isHidden(pausedLine)) {
            val top = topOf(pausedLine)
            if (top + metrics.lineHeight >= 0f && top <= size.height) {
                drawRect(pausedColor.copy(alpha = 0.14f), Offset(0f, top), Size(size.width, metrics.lineHeight))
                drawRect(pausedColor, Offset(0f, top), Size(3.dp.toPx(), metrics.lineHeight))
            }
        }
        clipRect(right = gutterWidthPx - shift) {
            val r = 4.5.dp.toPx()
            for (line in lines) {
                if (line !in 0 until doc.lineCount || session.foldModel.isHidden(line)) continue
                val top = topOf(line)
                if (top + metrics.lineHeight < 0f || top > size.height) continue
                val center = Offset(9.dp.toPx() - shift, top + metrics.lineHeight / 2f)
                drawCircle(ringColor, radius = r + 1.5.dp.toPx(), center = center)
                drawCircle(dotColor, radius = r, center = center)
            }
        }
    }
}
