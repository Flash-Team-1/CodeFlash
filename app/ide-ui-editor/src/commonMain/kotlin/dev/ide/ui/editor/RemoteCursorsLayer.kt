package dev.ide.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.ide.ui.backend.UiTeamPresence
import dev.ide.ui.editor.core.EditorSession
import kotlin.math.roundToInt

/**
 * Colored remote cursors/selections inside the code canvas: each teammate in
 * this file gets a caret bar in their presence color, a translucent selection
 * wash, and a name flag above the caret. Geometry comes from the same
 * [caretGeometry] the blame/signature layers use, so wrapping, folds and
 * scroll all line up with the text underneath.
 */
@Composable
internal fun RemoteCursorsLayer(
    session: EditorSession,
    presence: List<UiTeamPresence>,
    caretGeometry: (Int) -> Triple<Int, Float, Float>,
    lineHeightPx: Float,
) {
    if (presence.isEmpty()) return
    val doc = session.doc
    for (person in presence) {
        val color = parsePresenceColor(person.color)
        val selStart = person.selectionStart
        val selEnd = person.selectionEnd
        if (selStart != null && selEnd != null && selEnd > selStart) {
            // Selection wash, one segment per line it spans.
            val start = selStart.coerceIn(0, doc.length)
            val end = selEnd.coerceIn(0, doc.length)
            var line = doc.lineForOffset(start)
            val lastLine = doc.lineForOffset(end)
            while (line <= lastLine) {
                val segStart = if (line == doc.lineForOffset(start)) start else doc.lineStart(line)
                val segEnd = if (line == lastLine) end else doc.lineEnd(line)
                val (_, x1, top) = caretGeometry(segStart)
                val (_, x2, _) = caretGeometry(segEnd)
                if (x2 > x1) {
                    Box(
                        Modifier
                            .offset { IntOffset(x1.roundToInt(), top.roundToInt()) }
                            .size(
                                width = with(androidx.compose.ui.platform.LocalDensity.current) {
                                    (x2 - x1).toDp()
                                },
                                height = with(androidx.compose.ui.platform.LocalDensity.current) {
                                    lineHeightPx.toDp()
                                },
                            )
                            .background(color.copy(alpha = 0.22f)),
                    )
                }
                line++
            }
        }
        val cursor = person.cursor ?: continue
        val (_, x, top) = caretGeometry(cursor.coerceIn(0, doc.length))
        // Caret bar.
        Box(
            Modifier
                .offset { IntOffset(x.roundToInt(), top.roundToInt()) }
                .size(
                    width = 2.dp,
                    height = with(androidx.compose.ui.platform.LocalDensity.current) {
                        lineHeightPx.toDp()
                    },
                )
                .background(color),
        )
        // Name flag above the caret.
        Box(
            Modifier
                .offset {
                    IntOffset(
                        x.roundToInt(),
                        (top - lineHeightPx * 0.72f).roundToInt().coerceAtLeast(0),
                    )
                }
                .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp, bottomEnd = 4.dp))
                .background(color)
                .padding(horizontal = 5.dp, vertical = 1.dp),
        ) {
            Text(
                person.label.removePrefix("@"),
                color = Color.White,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
        }
    }
}

internal fun parsePresenceColor(hex: String): Color {
    val clean = hex.removePrefix("#")
    val value = clean.toLongOrNull(16) ?: return Color(0xFF7C4DFF)
    return if (clean.length == 6) Color(0xFF000000 or value) else Color(value)
}
