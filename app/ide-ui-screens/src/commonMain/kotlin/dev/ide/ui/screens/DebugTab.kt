package dev.ide.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.ide.ui.backend.IdeBackend
import dev.ide.ui.backend.UiDebugFrame
import dev.ide.ui.backend.UiDebugSession
import dev.ide.ui.backend.UiDebugVariable
import dev.ide.ui.generated.resources.Res
import dev.ide.ui.generated.resources.debug_breakpoints
import dev.ide.ui.generated.resources.debug_clear_breakpoints
import dev.ide.ui.generated.resources.debug_continue
import dev.ide.ui.generated.resources.debug_detach
import dev.ide.ui.generated.resources.debug_location
import dev.ide.ui.generated.resources.debug_no_session
import dev.ide.ui.generated.resources.debug_pause
import dev.ide.ui.generated.resources.debug_paused
import dev.ide.ui.generated.resources.debug_running
import dev.ide.ui.generated.resources.debug_stack
import dev.ide.ui.generated.resources.debug_step_into
import dev.ide.ui.generated.resources.debug_step_out
import dev.ide.ui.generated.resources.debug_step_over
import dev.ide.ui.generated.resources.debug_variables
import dev.ide.ui.icons.CaIcons
import dev.ide.ui.theme.Ca
import org.jetbrains.compose.resources.stringResource

/**
 * The Debug tab (B28/B44): every live debug session — a console program launched from the Debug marker, a
 * plugin's Run task, a plugin bytecode session — with continue/step/pause/detach, the paused location and
 * call stack, and the selected frame's variables as an expandable tree. Breakpoints are listed (and can be
 * cleared) here too; they are set by tapping the editor gutter.
 */
@Composable
internal fun DebugTab(backend: IdeBackend, modifier: Modifier = Modifier) {
    val debug by backend.debug.state.collectAsState()
    var selectedId by remember { mutableStateOf<String?>(null) }
    val session = debug.sessions.firstOrNull { it.id == selectedId } ?: debug.activeSession
    var frameIndex by remember(session?.id, session?.location) { mutableStateOf(0) }

    Column(modifier.fillMaxSize()) {
        if (debug.sessions.size > 1) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                for (s in debug.sessions) {
                    val on = s.id == session?.id
                    Box(
                        Modifier
                            .background(
                                if (on) MaterialTheme.colorScheme.secondaryContainer
                                else MaterialTheme.colorScheme.surfaceContainerHigh,
                                RoundedCornerShape(Ca.radius.pill),
                            )
                            .clickable { selectedId = s.id }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Text(
                            s.label + if (s.paused) " •" else "",
                            style = MaterialTheme.typography.labelLarge,
                            color = if (on) MaterialTheme.colorScheme.onSecondaryContainer
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        if (session == null) {
            Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) {
                Text(
                    stringResource(Res.string.debug_no_session),
                    color = MaterialTheme.colorScheme.outline,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        } else {
            DebugControls(backend, session)
            Spacer(Modifier.size(10.dp))
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                item { DebugSessionHeader(session) }
                val frames = session.frames
                if (frames.isNotEmpty()) {
                    item { DebugSectionTitle(stringResource(Res.string.debug_stack)) }
                    items(frames.indices.toList()) { i ->
                        DebugFrameRow(frames[i], selected = i == frameIndex) { frameIndex = i }
                    }
                    val frame = frames.getOrNull(frameIndex) ?: frames.first()
                    item { DebugSectionTitle(stringResource(Res.string.debug_variables)) }
                    if (frame.variables.isEmpty()) {
                        item {
                            Text(
                                "—",
                                color = MaterialTheme.colorScheme.outline,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(vertical = 4.dp),
                            )
                        }
                    }
                    items(frame.variables) { variable -> DebugVariableRow(variable, depth = 0) }
                }
            }
        }
        if (debug.breakpoints.isNotEmpty()) {
            Spacer(Modifier.size(10.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(Res.string.debug_breakpoints, debug.breakpoints.size),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    stringResource(Res.string.debug_clear_breakpoints),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.clickable { backend.debug.clearBreakpoints() }.padding(6.dp),
                )
            }
            for (bp in debug.breakpoints) {
                Row(
                    Modifier.fillMaxWidth().clickable { backend.debug.toggleBreakpoint(bp.path, bp.line) }
                        .padding(vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(9.dp).background(Color(0xFFE5484D), RoundedCornerShape(50)))
                    Spacer(Modifier.size(8.dp))
                    Text(
                        "${bp.path.substringAfterLast('/').substringAfterLast('\\')}:${bp.line}",
                        style = MaterialTheme.typography.bodyMedium,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun DebugControls(backend: IdeBackend, session: UiDebugSession) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        DebugButton(CaIcons.play, stringResource(Res.string.debug_continue), session.paused) {
            backend.debug.continueExecution(session.id)
        }
        DebugButton(CaIcons.chevronRight, stringResource(Res.string.debug_step_over), session.paused) {
            backend.debug.step("over", session.id)
        }
        DebugButton(CaIcons.chevronDown, stringResource(Res.string.debug_step_into), session.paused) {
            backend.debug.step("into", session.id)
        }
        DebugButton(CaIcons.chevronUp, stringResource(Res.string.debug_step_out), session.paused) {
            backend.debug.step("out", session.id)
        }
        DebugButton(CaIcons.pause, stringResource(Res.string.debug_pause), !session.paused) {
            backend.debug.pause(session.id)
        }
        DebugButton(CaIcons.close, stringResource(Res.string.debug_detach), true) {
            backend.debug.detach(session.id)
        }
    }
}

@Composable
private fun DebugButton(icon: ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .alpha(if (enabled) 1f else 0.38f)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(Ca.radius.pill))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(icon, contentDescription = label, modifier = Modifier.size(16.dp))
        Text(label, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun DebugSessionHeader(session: UiDebugSession) {
    Column(Modifier.padding(vertical = 4.dp)) {
        Text(session.label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        val state = if (session.paused) {
            stringResource(Res.string.debug_paused) +
                (session.pauseReason?.let { " · $it" } ?: "") +
                (session.threadName?.let { " · $it" } ?: "")
        } else {
            stringResource(Res.string.debug_running)
        }
        Text(state, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        session.location?.let { loc ->
            Text(
                stringResource(
                    Res.string.debug_location,
                    loc.path?.substringAfterLast('/')?.substringAfterLast('\\') ?: loc.sourceFile ?: loc.className,
                    loc.line,
                ) + " · ${loc.className}.${loc.methodName}",
                style = MaterialTheme.typography.bodyMedium,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
private fun DebugSectionTitle(title: String) {
    Text(
        title,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
    )
}

@Composable
private fun DebugFrameRow(frame: UiDebugFrame, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .background(
                if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
                RoundedCornerShape(8.dp),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "${frame.className.substringAfterLast('.')}.${frame.methodName}",
            style = MaterialTheme.typography.bodyMedium,
            fontFamily = FontFamily.Monospace,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(
            (frame.sourceFile ?: "") + if (frame.line > 0) ":${frame.line}" else "",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** One variable, expandable into its children (fields, elements, entries) to any depth the VM sent. */
@Composable
private fun DebugVariableRow(variable: UiDebugVariable, depth: Int) {
    var expanded by remember(variable.name, variable.display) { mutableStateOf(depth == 0 && variable.children.isNotEmpty()) }
    Column(Modifier.padding(start = (depth * 18).dp)) {
        Row(
            Modifier.fillMaxWidth()
                .clickable(enabled = variable.children.isNotEmpty()) { expanded = !expanded }
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (variable.children.isNotEmpty()) {
                Icon(
                    if (expanded) CaIcons.chevronDown else CaIcons.chevronRight,
                    contentDescription = null,
                    modifier = Modifier.size(15.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Spacer(Modifier.size(15.dp))
            }
            Text(
                variable.name,
                style = MaterialTheme.typography.bodyMedium,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.size(8.dp))
            Text(
                variable.display,
                style = MaterialTheme.typography.bodyMedium,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (variable.type.isNotEmpty()) {
                Text(
                    variable.type.substringAfterLast('.'),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.outline,
                    maxLines = 1,
                )
            }
        }
        if (expanded) {
            for (child in variable.children) DebugVariableRow(child, depth + 1)
        }
    }
}
