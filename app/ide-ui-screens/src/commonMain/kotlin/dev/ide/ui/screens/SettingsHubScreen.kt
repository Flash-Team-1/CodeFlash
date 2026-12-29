package dev.ide.ui.screens

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlin.random.Random
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.ide.ui.backend.AdPlacement
import dev.ide.ui.components.AdSlot
import dev.ide.ui.components.IconButtonCa
import dev.ide.ui.components.LocalEmbeddedPane
import dev.ide.ui.generated.resources.Res
import dev.ide.ui.generated.resources.back
import dev.ide.ui.generated.resources.home_clear_search
import dev.ide.ui.generated.resources.settings_search_empty
import dev.ide.ui.generated.resources.settings_search_placeholder
import dev.ide.ui.generated.resources.settings_title
import dev.ide.ui.icons.CaIcons
import dev.ide.ui.joinMeta
import org.jetbrains.compose.resources.stringResource

/** Width from which the hub becomes a sidebar beside the open destination instead of a page of links. */
val HubTwoPaneBreakpoint = 840.dp

private val HubSidebarWidth = 280.dp

/**
 * Settings on a phone-width window: every destination in one grouped list, reachable from the project picker
 * (no project open) and from inside the editor. A settings page and a tool screen are both one tap away, as
 * siblings, so there is no inner "Settings" level to look through. Pure navigation: [onOpen] hands control back
 * to the host.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsHubScreen(
    sections: List<HubSection>,
    onBack: () -> Unit,
    onOpen: (HubTarget) -> Unit,
    /** The list's scroll; hoist it to keep the position across a visit to one of its destinations. */
    listScroll: ScrollState = rememberScrollState(),
    /** Starts a manual update check. Null hides the row. */
    onCheckUpdates: (() -> Unit)? = null,
    checkingUpdates: Boolean = false,
    upToDate: Boolean = false,
    checkUpdatesText: String = "Check for updates",
    checkingUpdatesText: String = "Checking for updates...",
    upToDateText: String = "You have the latest version.",
) {
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        modifier = Modifier.fillMaxSize().nestedScroll(scroll.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            LargeTopAppBar(
                title = { Text(stringResource(Res.string.settings_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(CaIcons.arrowLeft, stringResource(Res.string.back))
                    }
                },
                scrollBehavior = scroll,
            )
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding)
                .verticalScroll(listScroll),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            sections.forEachIndexed { index, section ->
                Column(
                    Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(horizontal = 16.dp)
                        .padding(top = if (index == 0) 4.dp else 20.dp),
                ) {
                    SectionHeader(section.title, Modifier.padding(start = 16.dp, bottom = 8.dp))
                    Card(
                        Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.large,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    ) {
                        // Inner vertical padding so the first/last rows don't hug the card's rounded corners.
                        Column(Modifier.padding(vertical = 6.dp)) {
                            section.entries.forEachIndexed { i, entry ->
                                if (i > 0) HorizontalDivider(
                                    Modifier.padding(start = 72.dp),
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                                )
                                HubRow(entry) { onOpen(entry.target) }
                            }
                        }
                    }
                }
            }
            // A native ad under the destinations: a pure navigation/browse surface, no workflow to interrupt.
            AdSlot(
                AdPlacement.SETTINGS,
                Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(horizontal = 16.dp).padding(top = 24.dp, bottom = 24.dp),
            )
            // Copyright line at the very bottom, in a quiet grey, with lightning that drifts across it.
            CopyrightLine("\u00A9 2026 FLASH Team. All Rights Reserved")
        }
    }
}

/** One strike lasts this long from its first flash to dark again, in milliseconds. */
private const val STRIKE_PERIOD_MS = 2000
/** One crossing of the strike from one end of the line to the other, in milliseconds. Fast, and constant. */
private const val SWEEP_MS = 1400
/** Gap between the return strokes of one strike; they all run down the same channel, the way real lightning does. */
private const val RETURN_GAP_MS = 220
private const val RETURN_STROKES = 3
/** Strikes until the bolt reaches full size. After that it stays exactly this strong. */
private const val GROW_STRIKES = 8

/** Flash brightness over the first ~300 ms of a return stroke: sharp rise, a stutter, a second brighter pulse, then dark. */
private val FLASH_KEYS = listOf(0f to 0f, 40f to 1f, 90f to 0.25f, 130f to 0.9f, 200f to 0.3f, 300f to 0f)

private fun flashEnvelope(timeMs: Float): Float {
    if (timeMs <= 0f) return 0f
    for (i in 1 until FLASH_KEYS.size) {
        val (t1, v1) = FLASH_KEYS[i]
        if (timeMs <= t1) {
            val (t0, v0) = FLASH_KEYS[i - 1]
            return v0 + (v1 - v0) * ((timeMs - t0) / (t1 - t0))
        }
    }
    return 0f
}

/** 0 for a new bolt, 1 once it is full size. Smoothed so it grows without a visible step. */
private fun growthFor(strike: Int): Float {
    val x = (strike.toFloat() / GROW_STRIKES).coerceIn(0f, 1f)
    return x * x * (3f - 2f * x)
}

/** A bolt: the main channel top to bottom, plus side branches that reach sideways toward the letters. */
private class Bolt(val main: List<Offset>, val branches: List<List<Offset>>)

private fun buildBolt(seed: Int, aimX: Float, width: Float, height: Float, growth: Float): Bolt {
    val rnd = Random(seed)
    val spread = width * (0.03f + 0.03f * growth)
    val steps = 12
    val main = ArrayList<Offset>(steps + 1)
    var x = aimX
    main += Offset(x, -4f)
    for (i in 1..steps) {
        // Pull back toward the aim point so the walk stays on the line of text.
        x = aimX + (x - aimX) * 0.55f + (rnd.nextFloat() - 0.5f) * spread
        main += Offset(x, height * i / steps)
    }
    val branches = ArrayList<List<Offset>>()
    repeat((growth * 4f).roundToInt()) {
        val from = main[rnd.nextInt(2, main.size - 1)]
        val dir = if (rnd.nextBoolean()) 1f else -1f
        val len = width * (0.03f + 0.05f * rnd.nextFloat()) * (0.5f + 0.5f * growth)
        val pts = ArrayList<Offset>()
        var bx = from.x
        var by = from.y
        pts += Offset(bx, by)
        val segs = 4
        for (s in 1..segs) {
            bx += dir * len / segs + (rnd.nextFloat() - 0.5f) * spread * 0.4f
            by = (by + height * 0.12f).coerceAtMost(height)
            pts += Offset(bx, by)
        }
        branches += pts
    }
    return Bolt(main, branches)
}

private fun DrawScope.drawChannel(points: List<Offset>, widthPx: Float, color: Color, alpha: Float) {
    val path = Path()
    points.forEachIndexed { i, p -> if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y) }
    drawPath(path, color, alpha = alpha, style = Stroke(widthPx, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

/** One return stroke, drawn as glow, then a brighter middle, then a thin white core. Thicker as the bolt grows. */
private fun DrawScope.drawBolt(bolt: Bolt, env: Float, growth: Float, glow: Color, core: Color) {
    fun layer(widthDp: Float, color: Color, alpha: Float) {
        drawChannel(bolt.main, widthDp.dp.toPx(), color, alpha)
        bolt.branches.forEach { drawChannel(it, widthDp.dp.toPx() * 0.6f, color, alpha) }
    }
    layer(8f + 8f * growth, glow, 0.16f * env)
    layer(3f + 2f * growth, glow, 0.5f * env)
    layer(1.2f + 0.6f * growth, core, env)
}

/**
 * The copyright line with lightning that travels left to right and back across the text. Each strike has a few
 * return strokes that land near the same spot and grip the letters. The bolt grows over the first strikes, then
 * stays at full strength and keeps the same speed.
 */
@Composable
private fun CopyrightLine(text: String) {
    val infinite = rememberInfiniteTransition(label = "copyright-lightning")
    val sweep by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(SWEEP_MS, easing = LinearEasing), RepeatMode.Reverse),
        label = "copyright-sweep",
    )
    // Position inside one strike, in 0..1 of STRIKE_PERIOD_MS.
    val phase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(STRIKE_PERIOD_MS, easing = LinearEasing)),
        label = "copyright-phase",
    )
    // One new strike per period: a new seed means new branches.
    var strike by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(STRIKE_PERIOD_MS.toLong())
            strike++
        }
    }
    val glow = Color(0xFF7FD4FF)
    val core = Color(0xFFF4FBFF)
    // The bolt is drawn over the text's own box, so its width is the text's width.
    Box(
        Modifier.padding(top = 8.dp, bottom = 24.dp).drawWithContent {
            drawContent()
            val growth = growthFor(strike)
            for (k in 0 until RETURN_STROKES) {
                val env = flashEnvelope(phase * STRIKE_PERIOD_MS - k * RETURN_GAP_MS)
                if (env <= 0f) continue
                // Each return stroke lands a little off the last one, so it keeps re-gripping the same letters.
                val aim = sweep * size.width + (k - 1) * size.width * 0.02f
                val bolt = buildBolt(strike * RETURN_STROKES + k, aim, size.width, size.height, growth)
                drawBolt(bolt, env, growth, glow, core)
            }
        },
    ) {
        Text(
            text,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
            style = MaterialTheme.typography.labelSmall,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun SectionHeader(title: String, modifier: Modifier = Modifier) {
    Text(
        title,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.semantics { heading() },
    )
}

@Composable
private fun HubRow(entry: HubEntry, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        leadingContent = {
            // One consistent accent tone for every destination (no per-row color).
            Surface(shape = CircleShape, color = scheme.primaryContainer, modifier = Modifier.size(40.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(entry.icon, null, Modifier.size(20.dp), tint = scheme.onPrimaryContainer)
                }
            }
        },
        headlineContent = { Text(entry.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        // A project page leads with its scope, so a change is never mistaken for one to every project.
        supportingContent = listOfNotNull(entry.scopeLabel, entry.subtitle).takeIf { it.isNotEmpty() }?.let { parts ->
            { Text(parts.joinMeta(), style = MaterialTheme.typography.bodyMedium) }
        },
        trailingContent = {
            Icon(CaIcons.chevronRight, null, Modifier.size(18.dp), tint = scheme.outline)
        },
    )
}

/**
 * Settings on a wide window (from [HubTwoPaneBreakpoint]): the same grouped destinations as a persistent,
 * searchable sidebar, and the [selected] one open beside it, the way desktop settings windows work.
 *
 * [content] renders the selected destination's own screen under [LocalEmbeddedPane], so its frame drops the
 * back arrow and the collapsing title. Back from here leaves Settings entirely ([onBack]).
 */
@Composable
fun SettingsHubPane(
    sections: List<HubSection>,
    selected: HubTarget,
    onSelect: (HubTarget) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    var query by rememberSaveable { mutableStateOf("") }
    val shown = filterHub(sections, query)
    Row(modifier.fillMaxSize().background(scheme.background)) {
        Column(Modifier.width(HubSidebarWidth).fillMaxHeight().background(scheme.surfaceContainerLow)) {
            Row(
                Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(CaIcons.arrowLeft, stringResource(Res.string.back))
                }
                Text(
                    stringResource(Res.string.settings_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = scheme.onSurface,
                    modifier = Modifier.padding(start = 4.dp),
                )
            }
            HubSearchField(query, { query = it }, Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 12.dp))
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                    .padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
            ) {
                if (shown.isEmpty()) {
                    Text(
                        stringResource(Res.string.settings_search_empty, query.trim()),
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.outline,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
                shown.forEachIndexed { index, section ->
                    SectionHeader(
                        section.title,
                        Modifier.padding(start = 12.dp, top = if (index == 0) 4.dp else 16.dp, bottom = 4.dp),
                    )
                    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        section.entries.forEach { e ->
                            HubSidebarItem(e, e.target == selected) { onSelect(e.target) }
                        }
                    }
                }
                AdSlot(AdPlacement.SETTINGS, Modifier.fillMaxWidth().padding(top = 24.dp))
            }
        }
        Box(Modifier.width(1.dp).fillMaxHeight().background(scheme.outlineVariant))
        Box(Modifier.weight(1f).fillMaxHeight()) {
            CompositionLocalProvider(LocalEmbeddedPane provides true) { content() }
        }
    }
}

@Composable
private fun HubSearchField(query: String, onQuery: (String) -> Unit, modifier: Modifier = Modifier) {
    val c = MaterialTheme.colorScheme
    Row(
        modifier.height(40.dp).clip(RoundedCornerShape(50)).background(c.surfaceContainerHigh).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(CaIcons.search, null, Modifier.size(18.dp), tint = c.onSurfaceVariant)
        BasicTextField(
            value = query,
            onValueChange = onQuery,
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyMedium.copy(color = c.onSurface),
            cursorBrush = SolidColor(c.primary),
            modifier = Modifier.weight(1f),
            decorationBox = { inner ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) {
                        Text(stringResource(Res.string.settings_search_placeholder), style = MaterialTheme.typography.bodyMedium, color = c.outline)
                    }
                    inner()
                }
            },
        )
        if (query.isNotEmpty()) {
            IconButtonCa(CaIcons.close, stringResource(Res.string.home_clear_search), { onQuery("") }, iconSize = 14, boxSize = 24)
        }
    }
}

@Composable
private fun HubSidebarItem(entry: HubEntry, selected: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        selected = selected,
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (selected) scheme.secondaryContainer else Color.Transparent,
        contentColor = if (selected) scheme.onSecondaryContainer else scheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth().heightIn(min = 40.dp).semantics { role = Role.Tab },
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(entry.icon, null, Modifier.size(20.dp))
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(entry.title, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                // Pages that change only the open project say so, so a change is never mistaken for a global one.
                if (entry.scopeLabel != null) {
                    Text(
                        entry.scopeLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (selected) scheme.onSecondaryContainer else scheme.outline,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}
