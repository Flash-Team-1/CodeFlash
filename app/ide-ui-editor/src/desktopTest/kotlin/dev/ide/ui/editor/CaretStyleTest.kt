package dev.ide.ui.editor

import kotlin.test.Test
import kotlin.test.assertEquals

class CaretStyleTest {

    @Test
    fun idsMatchWhatTheSettingsStorePersists() {
        // The store's allow-list (IdeSettings.CARET_*) is in ide-core, which this module cannot see, so the
        // literal ids are pinned here instead.
        assertEquals(listOf("line", "block", "underline"), CaretStyle.entries.map { it.id })
    }

    @Test
    fun anUnknownOrMissingIdIsTheLine() {
        assertEquals(CaretStyle.Line, CaretStyle.fromId(null))
        assertEquals(CaretStyle.Line, CaretStyle.fromId("broomstick"))
        // A stored "candle" from an older build migrates to the line.
        assertEquals(CaretStyle.Line, CaretStyle.fromId("candle"))
    }
}
