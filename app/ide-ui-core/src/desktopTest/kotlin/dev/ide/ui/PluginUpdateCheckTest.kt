package dev.ide.ui

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The once-a-day plugin update check cadence ([PluginUpdateCheck.isDue]). */
class PluginUpdateCheckTest {

    private val day = PluginUpdateCheck.INTERVAL_MS
    private val now = 1_800_000_000_000L

    @Test
    fun `never checked is due`() {
        assertTrue(PluginUpdateCheck.isDue(null, now))
        assertTrue(PluginUpdateCheck.isDue(0L, now))
        assertTrue(PluginUpdateCheck.isDue(-1L, now))
    }

    @Test
    fun `checked within the day is not due, at a day it is`() {
        assertFalse(PluginUpdateCheck.isDue(now, now))
        assertFalse(PluginUpdateCheck.isDue(now - day + 1, now))
        assertTrue(PluginUpdateCheck.isDue(now - day, now))
        assertTrue(PluginUpdateCheck.isDue(now - 7 * day, now))
    }

    @Test
    fun `a stamp in the future does not suppress checks`() {
        // The device clock was set back after a check; waiting for it to catch up could
        // suppress the daily check for as long as the clock was wrong.
        assertTrue(PluginUpdateCheck.isDue(now + day, now))
    }
}
