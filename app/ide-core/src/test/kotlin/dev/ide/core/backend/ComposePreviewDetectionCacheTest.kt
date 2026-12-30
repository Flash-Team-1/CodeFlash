package dev.ide.core.backend

import dev.ide.ui.backend.UiComposePreview
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** [ComposePreviewDetectionCache]: exact-text hits, TTL, bounded size. */
class ComposePreviewDetectionCacheTest {

    private fun preview(name: String) = UiComposePreview(
        functionName = name, offset = 0, variantId = name, label = name,
        group = null, arity = 0, hasParameter = false,
    )

    @Test
    fun sameBufferHitsAndEditedBufferMisses() {
        val cache = ComposePreviewDetectionCache()
        val previews = listOf(preview("MainPreview"))
        cache.put("/p/Main.kt", "@Preview fun MainPreview() {}", previews, nowMs = 1_000)
        assertEquals(previews, cache.get("/p/Main.kt", "@Preview fun MainPreview() {}", nowMs = 2_000))
        assertNull(cache.get("/p/Main.kt", "@Preview fun MainPreview() { /* edited */ }", nowMs = 2_000))
        assertNull(cache.get("/p/Other.kt", "@Preview fun MainPreview() {}", nowMs = 2_000))
    }

    @Test
    fun entriesExpireAfterTheTtl() {
        val cache = ComposePreviewDetectionCache()
        cache.put("/p/Main.kt", "text", listOf(preview("P")), nowMs = 0)
        assertEquals(1, cache.get("/p/Main.kt", "text", nowMs = 60_000)?.size)
        assertNull(cache.get("/p/Main.kt", "text", nowMs = 60_001))
        assertNull(cache.get("/p/Main.kt", "text", nowMs = -1), "a clock set back must not pin the entry")
    }

    @Test
    fun onlyTheMostRecentFilesAreKept() {
        val cache = ComposePreviewDetectionCache()
        for (i in 0 until 6) cache.put("/p/F$i.kt", "t$i", listOf(preview("P$i")), nowMs = i.toLong())
        assertNull(cache.get("/p/F0.kt", "t0", nowMs = 10))
        assertNull(cache.get("/p/F1.kt", "t1", nowMs = 10))
        assertEquals(1, cache.get("/p/F5.kt", "t5", nowMs = 10)?.size)
    }
}
