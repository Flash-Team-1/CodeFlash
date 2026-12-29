package dev.ide.ui.editor

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.matchParentSize
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import dev.ide.ui.backend.IdeBackend
import dev.ide.ui.backend.UiUsageCount
import dev.ide.ui.editor.core.EditorSession
import dev.ide.ui.generated.resources.Res
import dev.ide.ui.generated.resources.usage_count_label
import dev.ide.ui.generated.resources.usage_count_one
import dev.ide.ui.theme.Ide
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

/**
 * Code-vision marks over the editor, both opt-in from Settings → Editor:
 *
 * - **Usage counts** ([usageCounts]): "3 usages" faded after the end of each declaration's line, from
 *   [dev.ide.ui.backend.EditorService.usageCounts]. The caret's own line is skipped — the inline-blame
 *   label owns that spot.
 * - **Method separators** ([methodSeparators]): a faint rule above each method/function/constructor
 *   declaration line, from the file structure outline.
 *
 * Both are fetched together, debounced after edits settle, and dropped when the buffer moves on while
 * the backend answers, so a label never sits on a line that no longer declares anything.
 */
@Composable
internal fun BoxScope.DeclarationMarksLayer(
    path: String,
    session: EditorSession,
    backend: IdeBackend,
    usageCounts: Boolean,
    methodSeparators: Boolean,
    caretOffset: Int,
    caretGeometry: (Int) -> Triple<Int, Float, Float>,
    metrics: EditorMetrics,
    gutterWidthPx: Float,
    largeFile: Boolean,
) {
    if (largeFile || (!usageCounts && !methodSeparators)) return
    var counts by remember(path) { mutableStateOf<List<UiUsageCount>>(emptyList()) }
    var separatorOffsets by remember(path) { mutableStateOf<List<Int>>(emptyList()) }
    val revision = session.textRevision
    LaunchedEffect(path, revision, usageCounts, methodSeparators) {
        delay(600)
        if (session.textRevision != revision) return@LaunchedEffect
        val text = session.doc.awaitText()
        if (methodSeparators) {
            val structure = runCatching { backend.editor.fileStructure(path, text) }.getOrDefault(emptyList())
            if (session.textRevision == revision) {
                separatorOffsets = structure
                    .filter { it.kind == "method" || it.kind == "constructor" }
                    .map { it.nameOffset }
            }
        } else {
            separatorOffsets = emptyList()
        }
        if (usageCounts) {
            val found = runCatching { backend.editor.usageCounts(path, text) }.getOrDefault(emptyList())
            if (session.textRevision == revision) counts = found
        } else {
            counts = emptyList()
        }
    }

    if (methodSeparators && separatorOffsets.isNotEmpty()) {
        val color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
        val doc = session.doc
        Spacer(
            Modifier.matchParentSize().drawBehind {
                for (offset in separatorOffsets) {
                    if (offset !in 0..doc.length) continue
                    val (line, _, top) = caretGeometry(offset)
                    if (line <= 0) continue
                    drawLine(
                        color = color,
                        start = Offset(gutterWidthPx, top),
                        end = Offset(size.width, top),
                        strokeWidth = 1f,
                    )
                }
            },
        )
    }

    if (usageCounts && counts.isNotEmpty()) {
        val doc = session.doc
        val caretLine = doc.lineForOffset(caretOffset.coerceIn(0, doc.length))
        val gap = with(LocalDensity.current) { 24.dp.toPx() }
        for (entry in counts) {
            if (entry.offset !in 0..doc.length) continue
            val line = doc.lineForOffset(entry.offset)
            if (line == caretLine) continue
            Text(
                if (entry.count == 1) stringResource(Res.string.usage_count_one)
                else stringResource(Res.string.usage_count_label, entry.count),
                modifier = Modifier.offset {
                    val (_, endX, top) = caretGeometry(doc.lineEnd(line))
                    IntOffset((endX + gap).roundToInt(), (top + (metrics.lineHeight - 15.dp.toPx()) / 2f).roundToInt())
                },
                style = Ide.type.codeSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                maxLines = 1,
                overflow = TextOverflow.Clip,
                softWrap = false,
            )
        }
    }
}
