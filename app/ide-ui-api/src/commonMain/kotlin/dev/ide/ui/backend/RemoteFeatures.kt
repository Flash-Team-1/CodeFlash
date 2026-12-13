package dev.ide.ui.backend

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Feature switches the server turned on for this install or account, read once when the app starts.
 * A feature missing from the map is off. Only the server turns a feature on, never the app itself.
 */
object RemoteFeatures {
    private val mutableFlags = MutableStateFlow<Map<String, Boolean>>(emptyMap())
    private val flags = mutableFlags.asStateFlow()

    /** Replaces every switch with what the server just said. */
    fun replace(values: Map<String, Boolean>) {
        mutableFlags.value = values.toMap()
    }

    /** Whether [key] is on. Off when the server has not said so. */
    fun isOn(key: String): Boolean = flags.value[key] == true
}
