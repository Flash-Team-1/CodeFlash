package dev.ide.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.ide.ui.IdeUiState
import dev.ide.ui.LtrContent
import dev.ide.ui.NavPlace
import dev.ide.ui.backend.UiNavKind
import dev.ide.ui.bidiIsolated
import dev.ide.ui.components.ToolWindowHeaderActions
import dev.ide.ui.generated.resources.Res
import dev.ide.ui.generated.resources.hierarchy_call
import dev.ide.ui.generated.resources.hierarchy_callers
import dev.ide.ui.generated.resources.hierarchy_empty
import dev.ide.ui.generated.resources.hierarchy_none
import dev.ide.ui.generated.resources.hierarchy_refresh
import dev.ide.ui.generated.resources.hierarchy_subtypes
import dev.ide.ui.generated.resources.hierarchy_supertypes
import dev.ide.ui.generated.resources.hierarchy_title
import dev.ide.ui.generated.resources.hierarchy_type
import dev.ide.ui.generated.resources.recent_locations_empty
import dev.ide.ui.generated.resources.recent_locations_line
import dev.ide.ui.generated.resources.recent_locations_title
import dev.ide.ui.icons.CaIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource

/** One node of the hierarchy tree: a declaration (or a usage of one) the user can open and expand. */
private data class HierarchyNode(val label: String, val path: String, val offset: Int, val kind: String) {
    val key: String get() = "$path:$offset"
}

private enum class HierarchyMode { CALL, TYPE }

/** A flattened tree row: a section header ("Supertypes") or a node at [depth]. */
private sealed interface HierarchyRow {
    data class Section(val title: String, val depth: Int) : HierarchyRow
    data class Node(val node: HierarchyNode, val depth: Int, val expanded: Boolean, val loading: Boolean) : HierarchyRow
    data class Empty(val depth: Int) : HierarchyRow
}

/**
 * Call hierarchy + type hierarchy, as a sidebar panel mirroring Structure. The root is the symbol at the
 * caret when the panel opens (or when Refresh is tapped); expanding a node asks the backend for its
 * callers (call mode, the existing Usages search) or its supertypes and subtypes (type mode, the existing
 * Super / Implementations navigation), so the tree is only as deep as the user opens it. Tapping a node
 * opens it in the editor.
 */
@Composable
internal fun HierarchyPanel(state: IdeUiState, onNavigated: () -> Unit = {}, modifier: Modifier = Modifier) {
    var mode by remember { mutableStateOf(HierarchyMode.CALL) }
    var root by remember { mutableStateOf<HierarchyNode?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    val expanded = remember { mutableStateMapOf<String, Boolean>() }
    // Children per node key + mode: a node's callers and its supertypes are different lists.
    val children = remember { mutableStateMapOf<String, List<HierarchyRow>>() }
    val loading = remember { mutableStateMapOf<String, Boolean>() }
    val scope = rememberCoroutineScope()

    fun textOf(path: String): String? = state.openFiles.firstOrNull { it.path == path }?.text

    suspend fun loadChildren(node: HierarchyNode, forMode: HierarchyMode): List<HierarchyRow> {
        if (node.path.startsWith("library://")) return listOf(HierarchyRow.Empty(0))
        val text = textOf(node.path) ?: withContext(Dispatchers.Default) {
            runCatching { state.backend.files.readFile(node.path) }.getOrNull()
        } ?: return listOf(HierarchyRow.Empty(0))
        suspend fun targets(kind: UiNavKind, offset: Int = node.offset): List<HierarchyNode> =
            runCatching { state.backend.editor.navigationTargets(node.path, text, offset, kind) }
                .getOrDefault(emptyList())
                .map { HierarchyNode(it.label, it.path, it.offset, it.kind) }
                .distinctBy { it.key }
        // The declaration a usage sits inside (its enclosing method/constructor), so expanding a caller
        // asks for THAT method's callers instead of re-asking for the original symbol's usages.
        suspend fun enclosingDeclaration(path: String, offset: Int): Pair<String, Int>? {
            val fileText = textOf(path) ?: withContext(Dispatchers.Default) {
                runCatching { state.backend.files.readFile(path) }.getOrNull()
            } ?: return null
            val structure = runCatching { state.backend.editor.fileStructure(path, fileText) }
                .getOrDefault(emptyList())
            val enclosing = structure
                .filter { (it.kind == "method" || it.kind == "constructor") && offset in it.nameOffset..it.endOffset }
                .minByOrNull { it.endOffset - it.nameOffset }
            return enclosing?.let { it.name to it.nameOffset }
        }
        return when (forMode) {
            HierarchyMode.CALL -> {
                val targetOffset = enclosingDeclaration(node.path, node.offset)?.second ?: node.offset
                val callers = targets(UiNavKind.USAGES, targetOffset)
                    .filterNot { it.path == node.path && it.offset == targetOffset }
                    .map { caller ->
                        val enclosing = enclosingDeclaration(caller.path, caller.offset)
                        if (enclosing == null) caller else caller.copy(label = enclosing.first)
                    }
                if (callers.isEmpty()) listOf(HierarchyRow.Empty(0))
                else callers.map { HierarchyRow.Node(it, 0, expanded = false, loading = false) }
            }
            HierarchyMode.TYPE -> {
                val supers = targets(UiNavKind.SUPER)
                val subs = targets(UiNavKind.IMPLEMENTATION)
                buildList {
                    if (supers.isNotEmpty()) {
                        add(HierarchyRow.Section("super", 0))
                        supers.forEach { add(HierarchyRow.Node(it, 0, expanded = false, loading = false)) }
                    }
                    if (subs.isNotEmpty()) {
                        add(HierarchyRow.Section("sub", 0))
                        subs.forEach { add(HierarchyRow.Node(it, 0, expanded = false, loading = false)) }
                    }
                    if (isEmpty()) add(HierarchyRow.Empty(0))
                }
            }
        }
    }

    fun toggle(node: HierarchyNode, depth: Int) {
        val cacheKey = "${mode.name}:${node.key}"
        if (expanded[cacheKey] == true) {
            expanded[cacheKey] = false
            return
        }
        expanded[cacheKey] = true
        if (children[cacheKey] == null && loading[cacheKey] != true) {
            loading[cacheKey] = true
            val forMode = mode
            scope.launch {
                children[cacheKey] = loadChildren(node, forMode)
                loading[cacheKey] = false
            }
        }
    }

    // (Re)root at the caret symbol: on open, on Refresh, and when the mode flips the same root re-expands.
    LaunchedEffect(refresh) {
        val active = state.active ?: run { root = null; return@LaunchedEffect }
        val offset = active.session.selection.start.coerceIn(0, active.text.length)
        val label = wordAt(active.text, offset) ?: active.name
        val node = HierarchyNode(label, active.path, offset, "symbol")
        root = node
        expanded.clear()
        children.clear()
        toggle(node, 0)
    }
    LaunchedEffect(mode) {
        val node = root ?: return@LaunchedEffect
        if (expanded["${mode.name}:${node.key}"] != true) toggle(node, 0)
    }

    fun rows(): List<HierarchyRow> {
        val node = root ?: return emptyList()
        val out = ArrayList<HierarchyRow>()
        fun walk(n: HierarchyNode, depth: Int) {
            val cacheKey = "${mode.name}:${n.key}"
            val isOpen = expanded[cacheKey] == true
            out += HierarchyRow.Node(n, depth, isOpen, loading[cacheKey] == true)
            if (!isOpen) return
            for (child in children[cacheKey].orEmpty()) {
                when (child) {
                    is HierarchyRow.Section -> out += child.copy(depth = depth + 1)
                    is HierarchyRow.Empty -> out += child.copy(depth = depth + 1)
                    is HierarchyRow.Node -> walk(child.node, depth + 1)
                }
            }
        }
        walk(node, 0)
        return out
    }

    Column(modifier.fillMaxSize()) {
        if (!ToolWindowHeaderActions()) {
            Text(
                stringResource(Res.string.hierarchy_title),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 8.dp),
            )
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ModeChip(stringResource(Res.string.hierarchy_call), mode == HierarchyMode.CALL) { mode = HierarchyMode.CALL }
            ModeChip(stringResource(Res.string.hierarchy_type), mode == HierarchyMode.TYPE) { mode = HierarchyMode.TYPE }
            Spacer(Modifier.weight(1f))
            Box(
                Modifier.size(36.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .clickable { refresh++ },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    CaIcons.refresh,
                    stringResource(Res.string.hierarchy_refresh),
                    Modifier.size(17.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        }
        val currentRoot = root
        if (currentRoot == null) {
            Box(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .padding(horizontal = 20.dp, vertical = 22.dp),
            ) {
                Text(
                    stringResource(Res.string.hierarchy_empty),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
            return@Column
        }
        if (mode == HierarchyMode.CALL) {
            Text(
                stringResource(Res.string.hierarchy_callers),
                color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = 16.dp, top = 8.dp, bottom = 4.dp),
            )
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
            items(rows()) { row ->
                when (row) {
                    is HierarchyRow.Section -> Text(
                        stringResource(
                            if (row.title == "super") Res.string.hierarchy_supertypes
                            else Res.string.hierarchy_subtypes
                        ),
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(start = (16 + row.depth * 16).dp, top = 12.dp, bottom = 4.dp),
                    )
                    is HierarchyRow.Empty -> Text(
                        stringResource(Res.string.hierarchy_none),
                        color = MaterialTheme.colorScheme.outline,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(start = (16 + row.depth * 16).dp, top = 4.dp, bottom = 4.dp),
                    )
                    is HierarchyRow.Node -> Row(
                        Modifier.fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(
                                if (row.depth == 0) MaterialTheme.colorScheme.surfaceContainerHigh
                                else androidx.compose.ui.graphics.Color.Transparent,
                            )
                            .clickable {
                                state.openAt(row.node.path, row.node.offset)
                                onNavigated()
                            }
                            .padding(start = (4 + row.depth * 16).dp, end = 12.dp, top = 9.dp, bottom = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Box(
                            Modifier.size(24.dp).clickable { toggle(row.node, row.depth) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                if (row.expanded) CaIcons.chevronDown else CaIcons.chevronRight,
                                null,
                                Modifier.size(15.dp),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                        Box(Modifier.weight(1f)) {
                            LtrContent {
                                Text(
                                    row.node.label.bidiIsolated(),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = if (row.depth == 0) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        if (row.loading) {
                            Text(
                                "…",
                                color = MaterialTheme.colorScheme.outline,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ModeChip(label: String, selected: Boolean, onClick: () -> Unit) {
    // The home screen's pill chip: teal-tinted container with bold teal-family text when
    // selected, quiet slate when not — a full pill, not a squared control.
    Box(
        Modifier
            .clip(CircleShape)
            .background(
                if (selected) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surfaceContainerHigh,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 9.dp),
    ) {
        Text(
            label,
            color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
            else MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
        )
    }
}

/** The identifier at [offset] in [text], or null when the caret is not on one. */
private fun wordAt(text: String, offset: Int): String? {
    if (text.isEmpty()) return null
    var start = offset.coerceIn(0, text.length)
    var end = start
    while (start > 0 && (text[start - 1].isLetterOrDigit() || text[start - 1] == '_')) start--
    while (end < text.length && (text[end].isLetterOrDigit() || text[end] == '_')) end++
    return if (end > start) text.substring(start, end) else null
}

/**
 * Recent locations: where jumps have taken the user, newest first (the current place at the head). Tap
 * one to go back to it; Back still returns from there. Mirrors the Structure panel's rows.
 */
@Composable
internal fun RecentLocationsPanel(state: IdeUiState, onNavigated: () -> Unit = {}, modifier: Modifier = Modifier) {
    val places: List<NavPlace> = state.recentPlaces()
    Column(modifier.fillMaxSize()) {
        if (!ToolWindowHeaderActions()) {
            Text(
                stringResource(Res.string.recent_locations_title),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 8.dp),
            )
        }
        if (places.isEmpty()) {
            Box(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .padding(horizontal = 20.dp, vertical = 22.dp),
            ) {
                Text(
                    stringResource(Res.string.recent_locations_empty),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
            return@Column
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
            items(places) { place ->
                val name = place.path.substringAfterLast('/').substringAfterLast('\\')
                val open = state.openFiles.firstOrNull { it.path == place.path }
                val snippet = open?.session?.doc
                    ?.takeIf { place.line in 0 until it.lineCount }
                    ?.let { it.substring(it.lineStart(place.line), it.lineEnd(place.line)).trim() }
                Row(
                    Modifier.fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { state.openPlace(place); onNavigated() }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        Modifier.size(38.dp)
                            .background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(13.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(CaIcons.clock, null, Modifier.size(19.dp), tint = MaterialTheme.colorScheme.primary)
                    }
                    Column(Modifier.weight(1f)) {
                        LtrContent {
                            Text(
                                "$name · ${stringResource(Res.string.recent_locations_line, place.line + 1)}".bidiIsolated(),
                                color = MaterialTheme.colorScheme.onSurface,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (!snippet.isNullOrEmpty()) {
                            LtrContent {
                                Text(
                                    snippet.bidiIsolated(),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
