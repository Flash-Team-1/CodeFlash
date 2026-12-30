package dev.ide.core.backend

import dev.ide.core.BackendContext
import dev.ide.ui.backend.PreviewProgress
import dev.ide.ui.backend.PreviewService
import dev.ide.ui.backend.UiColorEntry
import dev.ide.ui.backend.UiComposePreview
import dev.ide.ui.backend.UiDrawable
import dev.ide.ui.backend.UiPreviewConfig
import dev.ide.ui.backend.UiPreviewResult
import dev.ide.lang.kotlin.interp.PreviewInfo
import dev.ide.platform.EngineCanceledException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.StateFlow
import java.nio.file.Paths

private val IDLE_PROGRESS: StateFlow<PreviewProgress?> = MutableStateFlow(null)

/** [PreviewService]: Compose `@Preview` discovery/run (interpreter, preemptible lanes) + drawable/color/image
 *  resource previews. Maps the engine's preview models onto the neutral UI DTOs. */
internal class PreviewBackend(private val ctx: BackendContext) : PreviewService {

    // The real-view layout render publishes its pipeline stage here (relink → render) for the status chip;
    // the engine owns the flow so it's the live one being updated. Idle (null) when no project is open.
    override val previewProgress: StateFlow<PreviewProgress?>
        get() = ctx.servicesOrNull?.realViewProgress ?: IDLE_PROGRESS

    /**
     * The last detection per file. Two callers ask for the same buffer within moments of each
     * other — the editor daemon (gutter markers) and the preview pane (variant list) — and each
     * uncached ask re-parses the whole file on the background lane, competing with the preview
     * lowering itself. Detection is purely syntactic over [text], so the same text has the same
     * answer; the short TTL only bounds how long a module/classpath change can go unnoticed for
     * an unchanged buffer. Cache hits log as `previews-cached` in the pass timings, so the
     * saving is visible where the cost was.
     */
    private val detectionCache = ComposePreviewDetectionCache()

    override suspend fun composePreviews(path: String, text: String): List<UiComposePreview> {
        detectionCache.get(path, text, System.currentTimeMillis())?.let { cached ->
            return timedPass("previews-cached", path, { it.size }) { cached }
        }
        // Purely syntactic (scans for @Preview @Composable) — the interpreter only runs on the Preview button,
        // never per keystroke. Preemptible so it can't block completion; re-runs on the next edit if skipped.
        return try {
            timedPass("previews", path, { it.size }) {
                ctx.background { ctx.services.composePreviews(Paths.get(path), text) }
            }.map(::toUiPreview).also { detectionCache.put(path, text, it, System.currentTimeMillis()) }
        } catch (e: EngineCanceledException) {
            // Preempted, not empty: the host retries and keeps the markers it has meanwhile.
            throw dev.ide.ui.backend.AnalysisPreempted()
        }
    }

    override suspend fun runComposePreview(
        path: String, text: String, functionName: String
    ): UiPreviewResult =
        ctx.preview { ctx.services.runComposePreview(Paths.get(path), text, functionName) }
            .let { UiPreviewResult(it.ok, it.message) }

    override suspend fun composePreviewReady(path: String): Boolean =
        ctx.background { ctx.services.composePreviewReady(Paths.get(path)) }

    // Asked on every keystroke, from the pane's effect on the UI thread: the diff against the last lowering reads
    // the whole buffer, so it runs off the caller's thread. Pure data work, no engine lane.
    override suspend fun isLiveLiteralEdit(path: String, text: String): Boolean =
        withContext(Dispatchers.Default) {
            runCatching { ctx.services.isLiveLiteralEdit(Paths.get(path), text) }.getOrDefault(false)
        }

    // These three are called from the editor's resource pane in a LaunchedEffect, i.e. on the main thread. The
    // first one builds the module's resource repository (walks the res dirs of every AAR and output dir): one
    // such build held main for 26 s on a 3.51.2 phone. They take the background lane like the layout ones.
    override suspend fun drawablePreview(path: String, text: String): UiDrawable? =
        ctx.background("drawablePreview") { ctx.services.drawablePreview(Paths.get(path), text) }
            ?.let(DrawableMapping::toUi)

    override suspend fun colorResources(path: String, text: String): List<UiColorEntry> =
        ctx.background("colorResources") { ctx.services.colorResources(Paths.get(path), text) }
            .map { UiColorEntry(it.name, it.rawValue, it.argb) }

    override suspend fun resourceImageBytes(path: String): ByteArray? =
        ctx.background("resourceImageBytes") { ctx.services.resourceBytes(Paths.get(path)) }

    private fun toUiPreview(p: PreviewInfo): UiComposePreview {
        val c = p.config
        return UiComposePreview(
            functionName = p.functionName,
            offset = p.offset,
            variantId = p.variantId,
            label = p.label,
            group = c.group,
            arity = p.arity,
            hasParameter = p.parameter != null,
            config = UiPreviewConfig(
                widthDp = c.widthDp,
                heightDp = c.heightDp,
                showBackground = c.showBackground,
                backgroundColor = c.backgroundColor,
                fontScale = c.fontScale,
                nightMode = if (c.uiMode != null) c.isNight else null,
                locale = c.locale,
                apiLevel = c.apiLevel,
                showSystemUi = c.showSystemUi,
                device = c.device,
            ),
        )
    }

}

/**
 * The last `@Preview` detection for each of a few files, keyed by path and validated by exact
 * buffer text (see [PreviewBackend.composePreviews]). Bounded to [MAX_FILES] files so split
 * panes and tab switches hit it without it growing with the project; entries older than
 * [TTL_MS] miss, so an unchanged buffer is re-detected at most a minute after a module change.
 * Thread-safe: the daemon and the pane ask from different lanes. The clock is a parameter so
 * the policy is testable without waiting.
 */
internal class ComposePreviewDetectionCache {

    private class Entry(val text: String, val previews: List<UiComposePreview>, val atMs: Long)

    // Access-ordered, eldest evicted past the cap.
    private val entries = object : LinkedHashMap<String, Entry>(MAX_FILES, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Entry>): Boolean =
            size > MAX_FILES
    }

    @Synchronized
    fun get(path: String, text: String, nowMs: Long): List<UiComposePreview>? {
        val entry = entries[path] ?: return null
        if (entry.text != text || nowMs - entry.atMs > TTL_MS || nowMs < entry.atMs) return null
        return entry.previews
    }

    @Synchronized
    fun put(path: String, text: String, previews: List<UiComposePreview>, nowMs: Long) {
        entries[path] = Entry(text, previews, nowMs)
    }

    private companion object {
        const val MAX_FILES = 4
        const val TTL_MS = 60_000L
    }
}
