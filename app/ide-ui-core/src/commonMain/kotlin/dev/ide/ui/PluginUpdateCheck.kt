package dev.ide.ui

/**
 * When the downloadable-plugin catalog is checked for updates: at most once a day, whether the
 * trigger is app launch or opening the Plugins screen. The last check's epoch millis persist in
 * [PREF] (an app-global preference), so the cadence survives relaunches and either trigger
 * satisfies the other for the next [INTERVAL_MS].
 *
 * Pure, so the cadence is testable without a clock or a backend.
 */
object PluginUpdateCheck {

    /** App-global preference holding when the plugin catalog was last checked (epoch millis). */
    const val PREF = "plugins.updateCheck.lastAt"

    /** A day between plugin update checks. */
    const val INTERVAL_MS = 24L * 60 * 60 * 1000

    /**
     * Whether a check is due at [nowMs] given the persisted [lastAtMs] (null/unparseable/never
     * checked arrives as null or a non-positive value). A stamp in the future — the device clock
     * was set back after a check — is due again rather than suppressing checks until the clock
     * catches up, which could be arbitrarily long.
     */
    fun isDue(lastAtMs: Long?, nowMs: Long): Boolean =
        lastAtMs == null || lastAtMs <= 0L || lastAtMs > nowMs || nowMs - lastAtMs >= INTERVAL_MS
}
