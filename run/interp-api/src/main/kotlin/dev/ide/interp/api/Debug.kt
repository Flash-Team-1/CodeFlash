package dev.ide.interp.api

/**
 * Debugging a plugin's Run inputs (B44): a [BytecodeConfig] carrying a [PluginDebugConfig] runs
 * its compiled classes with the VM debugger attached — breakpoints, stepping, and nested variable
 * inspection, the same engine the built-in console debugger uses.
 *
 * The session is driven through [BytecodeSession.debug] and, unless
 * [PluginDebugConfig.showInDebugTab] is off, registered in [PluginDebugSessions] so the IDE's
 * Debug tab shows it beside the console run's session and the user can step it from there.
 * Pauses also reach [PluginDebugConfig.onPause] on the program thread (do not block there).
 *
 * Breakpoints name a source file (`Main.kt`) and a 1-based line as the class file records them,
 * optionally narrowed to a class (inner/lambda classes included).
 */
data class PluginBreakpoint(
    val sourceFile: String,
    val line: Int,
    val className: String? = null,
)

enum class PluginDebugStep { OVER, INTO, OUT }

/** One inspectable value at a pause; [children] are nested fields/elements, already expanded. */
data class PluginDebugVariable(
    val name: String,
    val type: String,
    val display: String,
    val children: List<PluginDebugVariable> = emptyList(),
)

data class PluginDebugFrame(
    val className: String,
    val methodName: String,
    val sourceFile: String?,
    /** 1-based, 0 when unknown. */
    val line: Int,
    val variables: List<PluginDebugVariable> = emptyList(),
)

/** A program thread stopped in the debugger. [reason]: `breakpoint`, `step`, or `pause`. */
data class PluginDebugPause(
    val threadName: String,
    val reason: String,
    val frames: List<PluginDebugFrame>,
) {
    val location: PluginDebugFrame? get() = frames.firstOrNull()
}

/** How a bytecode session debugs: its label in the Debug tab, its breakpoints, and its listener. */
class PluginDebugConfig(
    /** Shown in the Debug tab (the plugin's Run row / framework name). */
    val label: String,
    val breakpoints: List<PluginBreakpoint> = emptyList(),
    /** Register in [PluginDebugSessions] so the IDE's Debug tab shows and can drive this session. */
    val showInDebugTab: Boolean = true,
    /** Called on the paused program thread; must not block. */
    val onPause: (PluginDebugPause) -> Unit = {},
    val onResume: () -> Unit = {},
)

/** The live debugger of a [BytecodeSession] opened with a [PluginDebugConfig]. */
interface PluginDebugHandle {
    val label: String
    val breakpoints: List<PluginBreakpoint>
    val isPaused: Boolean
    /** The current pause, while [isPaused]. */
    val pause: PluginDebugPause?

    fun setBreakpoints(breakpoints: List<PluginBreakpoint>)
    fun continueExecution()
    fun step(mode: PluginDebugStep)
    /** Pause at the next source line any program thread reaches. */
    fun pause()
    /** Resume and never pause again; the session runs on undebugged. */
    fun detach()
}

/**
 * The plugin debug sessions currently registered for the IDE's Debug tab. The host subscribes with
 * [addListener] (notified on any registration, pause, resume, or disposal, on the calling thread)
 * and reads [sessions] for the snapshot. A session registers when opened with
 * [PluginDebugConfig.showInDebugTab] and unregisters when disposed.
 */
object PluginDebugSessions {
    private val lock = Any()
    private val registered = LinkedHashMap<String, PluginDebugHandle>()
    private val listeners = ArrayList<() -> Unit>()
    private var nextId = 0

    /** Registered sessions by id, in registration order. */
    val sessions: Map<String, PluginDebugHandle>
        get() = synchronized(lock) { LinkedHashMap(registered) }

    fun addListener(listener: () -> Unit) {
        synchronized(lock) { listeners += listener }
    }

    fun removeListener(listener: () -> Unit) {
        synchronized(lock) { listeners -= listener }
    }

    /** Register [handle]; returns its Debug-tab id. Host/session-implementation use. */
    fun register(handle: PluginDebugHandle): String {
        val id = synchronized(lock) {
            val newId = "plugin-${++nextId}"
            registered[newId] = handle
            newId
        }
        notifyListeners()
        return id
    }

    fun unregister(id: String) {
        synchronized(lock) { registered.remove(id) }
        notifyListeners()
    }

    /** Tell subscribers something changed (a pause/resume the registry itself cannot see). */
    fun notifyChanged() = notifyListeners()

    private fun notifyListeners() {
        val snapshot = synchronized(lock) { listeners.toList() }
        snapshot.forEach { runCatching { it() } }
    }
}
