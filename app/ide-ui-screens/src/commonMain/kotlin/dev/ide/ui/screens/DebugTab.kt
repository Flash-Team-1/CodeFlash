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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.draw.clip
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
 *
 * Drawn in the app's own card language (the home / Preview Match screens): dark slate
 * `surfaceContainer` cards at the large 26 dp radius, a filled teal primary pill for Continue, the
 * purple secondary container for Detach, tonal chips for status, and bold titles over muted
 * `onSurfaceVariant` supporting text. Every colour is a theme role, so the tab follows the chosen
 * accent and light/dark instead of pinning the screenshot palette.
 */
@Composable
internal fun DebugTab(backend: IdeBackend, modifier: Modifier = Modifier) {
    val c = MaterialTheme.colorScheme
    val debug by backend.debug.state.collectAsState()
    var selectedId by remember { mutableStateOf<String?>(null) }
    val session = debug.sessions.firstOrNull { it.id == selectedId } ?: debug.activeSession
    var frameIndex by remember(session?.id, session?.location) { mutableStateOf(0) }

    Column(modifier.fillMaxSize()) {
        if (debug.sessions.size > 1) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (s in debug.sessions) {
                    val on = s.id == session?.id
                    Row(
                        Modifier
                            .clip(CircleShape)
                            .background(if (on) c.primaryContainer else c.surfaceContainerHigh)
                            .clickable { selectedId = s.id }
                            .padding(horizontal = 14.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        Box(
                            Modifier.size(7.dp).background(
                                if (s.paused) c.tertiary else c.primary,
                                CircleShape,
                            ),
                        )
                        Text(
                            s.label,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (on) FontWeight.Bold else FontWeight.Medium,
                            color = if (on) c.onPrimaryContainer else c.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
        if (session == null) {
            Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) {
                Column(
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(26.dp))
                        .background(c.surfaceContainer)
                        .padding(horizontal = 24.dp, vertical = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Box(
                        Modifier.size(56.dp).background(c.primaryContainer, RoundedCornerShape(18.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(CaIcons.bug, contentDescription = null, modifier = Modifier.size(28.dp), tint = c.primary)
                    }
                    Text(
                        stringResource(Res.string.debug_no_session),
                        color = c.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
            }
        } else {
            DebugControls(backend, session)
            Spacer(Modifier.height(12.dp))
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth()
                    .clip(RoundedCornerShape(26.dp))
                    .background(c.surfaceContainer)
                    .padding(horizontal = 16.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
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
                                color = c.outline,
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
            Spacer(Modifier.height(12.dp))
            Column(
                Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(26.dp))
                    .background(c.surfaceContainer)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(Res.string.debug_breakpoints, debug.breakpoints.size),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = c.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    Box(
                        Modifier.clip(CircleShape)
                            .background(c.primaryContainer)
                            .clickable { backend.debug.clearBreakpoints() }
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                    ) {
                        Text(
                            stringResource(Res.string.debug_clear_breakpoints),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = c.onPrimaryContainer,
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                for (bp in debug.breakpoints) {
                    Row(
                        Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { backend.debug.toggleBreakpoint(bp.path, bp.line) }
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(10.dp).background(Color(0xFFE5484D), CircleShape))
                        Spacer(Modifier.size(10.dp))
                        Text(
                            "${bp.path.substringAfterLast('/').substringAfterLast('\\')}:${bp.line}",
                            style = MaterialTheme.typography.bodyMedium,
                            fontFamily = FontFamily.Monospace,
                            color = c.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DebugControls(backend: IdeBackend, session: UiDebugSession) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        DebugButton(CaIcons.play, stringResource(Res.string.debug_continue), session.paused, primary = true) {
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
        DebugButton(CaIcons.close, stringResource(Res.string.debug_detach), true, secondary = true) {
            backend.debug.detach(session.id)
        }
    }
}

@Composable
private fun DebugButton(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    primary: Boolean = false,
    secondary: Boolean = false,
    onClick: () -> Unit,
) {
    val c = MaterialTheme.colorScheme
    val fill = when {
        primary -> c.primary
        secondary -> c.secondaryContainer
        else -> c.surfaceContainerHigh
    }
    val content = when {
        primary -> c.onPrimary
        secondary -> c.onSecondaryContainer
        else -> c.onSurface
    }
    Row(
        Modifier
            .alpha(if (enabled) 1f else 0.38f)
            .clip(RoundedCornerShape(Ca.radius.pill))
            .background(fill)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Icon(icon, contentDescription = label, modifier = Modifier.size(17.dp), tint = content)
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = content,
            maxLines = 1,
        )
    }
}

@Composable
private fun DebugSessionHeader(session: UiDebugSession) {
    val c = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                session.label,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = c.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            // Status as a tonal chip, like the home screen's count / win-rate chips: gold while
            // paused (it is waiting on the user), teal-tinted while running.
            Box(
                Modifier.clip(CircleShape)
                    .background(if (session.paused) c.tertiaryContainer else c.primaryContainer)
                    .padding(horizontal = 11.dp, vertical = 5.dp),
            ) {
                Text(
                    stringResource(if (session.paused) Res.string.debug_paused else Res.string.debug_running),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (session.paused) c.onTertiaryContainer else c.onPrimaryContainer,
                    maxLines = 1,
                )
            }
        }
        val detail = listOfNotNull(session.pauseReason, session.threadName).joinToString(" · ")
        if (detail.isNotEmpty()) {
            Text(detail, style = MaterialTheme.typography.bodyMedium, color = c.onSurfaceVariant)
        }
        session.location?.let { loc ->
            Text(
                stringResource(
                    Res.string.debug_location,
                    loc.path?.substringAfterLast('/')?.substringAfterLast('\\') ?: loc.sourceFile ?: loc.className,
                    loc.line,
                ) + " · ${loc.className}.${loc.methodName}",
                style = MaterialTheme.typography.bodyMedium,
                fontFamily = FontFamily.Monospace,
                color = c.primary,
            )
        }
    }
}

@Composable
private fun DebugSectionTitle(title: String) {
    Text(
        title,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.padding(top = 16.dp, bottom = 6.dp),
    )
}

@Composable
private fun DebugFrameRow(frame: UiDebugFrame, selected: Boolean, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(if (selected) c.primaryContainer else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            Modifier.size(8.dp).background(
                if (selected) c.primary else c.outlineVariant,
                CircleShape,
            ),
        )
        Text(
            "${frame.className.substringAfterLast('.')}.${frame.methodName}",
            style = MaterialTheme.typography.bodyMedium,
            fontFamily = FontFamily.Monospace,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            color = if (selected) c.onPrimaryContainer else c.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(
            (frame.sourceFile ?: "") + if (frame.line > 0) ":${frame.line}" else "",
            style = MaterialTheme.typography.bodySmall,
            color = if (selected) c.onPrimaryContainer.copy(alpha = 0.7f) else c.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

/** One variable, expandable into its children (fields, elements, entries) to any depth the VM sent. */
@Composable
private fun DebugVariableRow(variable: UiDebugVariable, depth: Int) {
    val c = MaterialTheme.colorScheme
    var expanded by remember(variable.name, variable.display) { mutableStateOf(depth == 0 && variable.children.isNotEmpty()) }
    Column(Modifier.padding(start = (depth * 18).dp)) {
        Row(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable(enabled = variable.children.isNotEmpty()) { expanded = !expanded }
                .padding(horizontal = 6.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (variable.children.isNotEmpty()) {
                Icon(
                    if (expanded) CaIcons.chevronDown else CaIcons.chevronRight,
                    contentDescription = null,
                    modifier = Modifier.size(15.dp),
                    tint = c.primary,
                )
            } else {
                Spacer(Modifier.size(15.dp))
            }
            Spacer(Modifier.size(4.dp))
            Text(
                variable.name,
                style = MaterialTheme.typography.bodyMedium,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                color = c.onSurface,
            )
            Spacer(Modifier.size(8.dp))
            Text(
                variable.display,
                style = MaterialTheme.typography.bodyMedium,
                fontFamily = FontFamily.Monospace,
                color = c.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (variable.type.isNotEmpty()) {
                Box(
                    Modifier.clip(CircleShape)
                        .background(c.surfaceContainerHighest)
                        .padding(horizontal = 9.dp, vertical = 3.dp),
                ) {
                    Text(
                        variable.type.substringAfterLast('.'),
                        style = MaterialTheme.typography.labelSmall,
                        color = c.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
        }
        if (expanded) {
            for (child in variable.children) DebugVariableRow(child, depth + 1)
        }
    }
}
