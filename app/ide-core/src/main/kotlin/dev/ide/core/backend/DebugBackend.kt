package dev.ide.core.backend

import dev.ide.build.DebugBreakpoint
import dev.ide.build.DebugPause
import dev.ide.build.DebugStepMode
import dev.ide.build.ProgramDebugSession
import dev.ide.build.SimpleProgramDebugSession
import dev.ide.interp.api.PluginDebugSessions
import dev.ide.ui.backend.DebugService
import dev.ide.ui.backend.UiBreakpoint
import dev.ide.ui.backend.UiDebugFrame
import dev.ide.ui.backend.UiDebugSession
import dev.ide.ui.backend.UiDebugState
import dev.ide.ui.backend.UiDebugVariable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * The debugger's shared state (B28/B44): editor breakpoints, the one-shot "next run debugs" arm,
 * and every live debug session — the built-in console run's, a plugin Run task's (created through
 * [sessionFactory], which the build context hands plugins), and plugin bytecode sessions
 * (registered in [PluginDebugSessions] by interp-impl).
 *
 * A process-wide hub rather than per-backend state because its producers sit in different tiers
 * that share no instance: the build service launching the console run, the plugin interpreter
 * opening a bytecode session, and the UI backend the editor talks to. Breakpoints are keyed by
 * absolute path, so projects sharing the process do not collide; sessions carry their own ids.
 */
internal object DebugHub {
    private val _state = MutableStateFlow(UiDebugState())
    val state: StateFlow<UiDebugState> = _state.asStateFlow()

    // Live sessions by id: the build-tier session objects the controls drive. Plugin bytecode
    // sessions are driven through their registry handles instead (see control()).
    private val sessions = LinkedHashMap<String, SimpleProgramDebugSession>()
    private var nextId = 0

    init {
        PluginDebugSessions.addListener { publish() }
    }

    fun toggleBreakpoint(path: String, line: Int) {
        _state.update { s ->
            val bp = UiBreakpoint(path, line)
            s.copy(breakpoints = if (bp in s.breakpoints) s.breakpoints - bp else (s.breakpoints + bp).sortedWith(compareBy({ it.path }, { it.line })))
        }
        pushBreakpointsToSessions()
    }

    fun clearBreakpoints() {
        _state.update { it.copy(breakpoints = emptyList()) }
        pushBreakpointsToSessions()
    }

    fun armNextRun() {
        _state.update { it.copy(armed = true) }
    }

    /**
     * The debug session for a console run about to launch, or null for a plain run. Consumes the
     * arm: only a Debug launch (the gutter bug mark, the agent's debug tool) debugs; a plain Run
     * ignores breakpoints and pays no debug-table cost.
     */
    @Synchronized
    fun sessionForConsoleRun(label: String): ProgramDebugSession? {
        if (!_state.value.armed) return null
        _state.update { it.copy(armed = false) }
        return createSession(label, editorBreakpoints())
    }

    /** The factory handed to plugins through the build context (B44): their Run task's session
     *  shows in the Debug tab like the console run's. */
    fun sessionFactory(label: String, breakpoints: List<DebugBreakpoint>): ProgramDebugSession =
        createSession(label, breakpoints)

    /** [sessionFactory] with the session's id, for the agent's debug tool to follow its own run. */
    fun sessionFactoryWithId(label: String, breakpoints: List<DebugBreakpoint>): Pair<String, ProgramDebugSession> {
        val session = createSession(label, breakpoints)
        val id = synchronized(this) { sessions.entries.firstOrNull { it.value === session }?.key }
            ?: _state.value.sessions.lastOrNull { it.label == label }?.id
            ?: label
        return id to session
    }

    @Synchronized
    private fun createSession(label: String, breakpoints: List<DebugBreakpoint>): SimpleProgramDebugSession {
        val id = "run-${++nextId}"
        lateinit var session: SimpleProgramDebugSession
        session = SimpleProgramDebugSession(
            label = label,
            initialBreakpoints = breakpoints,
            pauseListener = { pause ->
                _state.update { s ->
                    s.copy(sessions = s.sessions.map {
                        if (it.id == id) it.copy(
                            paused = true, pauseReason = pause.reason,
                            threadName = pause.threadName, frames = pause.frames.map { f -> f.toUi() },
                        ) else it
                    })
                }
            },
            resumeListener = {
                _state.update { s ->
                    s.copy(sessions = s.sessions.map {
                        if (it.id == id) it.copy(paused = false, pauseReason = null) else it
                    })
                }
            },
            finishedListener = {
                synchronized(this) { sessions.remove(id) }
                _state.update { s -> s.copy(sessions = s.sessions.filter { it.id != id }) }
            },
        )
        sessions[id] = session
        _state.update { it.copy(sessions = it.sessions + UiDebugSession(id = id, label = label)) }
        return session
    }

    /** Editor breakpoints as VM breakpoints: source file name + line, path kept for resolution.
     *  The class name is left unset (the file's package is not known here), so two same-named
     *  files in different packages share a breakpoint — see VmDebugger. */
    private fun editorBreakpoints(): List<DebugBreakpoint> =
        _state.value.breakpoints.map { bp ->
            DebugBreakpoint(
                sourceFile = bp.path.substringAfterLast('/').substringAfterLast('\\'),
                line = bp.line,
                path = bp.path,
            )
        }

    private fun pushBreakpointsToSessions() {
        val bps = editorBreakpoints()
        synchronized(this) { sessions.values.toList() }.forEach { it.updateBreakpoints(bps) }
    }

    fun control(sessionId: String?, action: (ProgramDebugSession) -> Unit, pluginAction: (dev.ide.interp.api.PluginDebugHandle) -> Unit) {
        val pluginSessions = PluginDebugSessions.sessions
        val id = sessionId ?: _state.value.activeSession?.id ?: return
        sessions[id]?.let { action(it); return }
        pluginSessions[id]?.let { pluginAction(it) }
    }

    /** Re-publish plugin bytecode sessions into the UI state (registry listener). */
    private fun publish() {
        val plugin = PluginDebugSessions.sessions.map { (id, handle) ->
            val pause = handle.pause
            UiDebugSession(
                id = id,
                label = handle.label,
                paused = pause != null,
                pauseReason = pause?.reason,
                threadName = pause?.threadName,
                frames = pause?.frames?.map { f ->
                    UiDebugFrame(
                        className = f.className, methodName = f.methodName, sourceFile = f.sourceFile,
                        path = resolvePath(f.sourceFile), line = f.line,
                        variables = f.variables.map { it.toUi() },
                    )
                } ?: emptyList(),
            )
        }
        _state.update { s ->
            val own = s.sessions.filter { it.id in sessions }
            s.copy(sessions = own + plugin)
        }
    }

    /** The editor path for a paused frame's source file: the breakpoint that names it, if any. */
    private fun resolvePath(sourceFile: String?): String? {
        if (sourceFile == null) return null
        return _state.value.breakpoints.firstOrNull {
            it.path.substringAfterLast('/').substringAfterLast('\\') == sourceFile
        }?.path
    }

    private fun dev.ide.build.DebugFrame.toUi(): UiDebugFrame = UiDebugFrame(
        className = className, methodName = methodName, sourceFile = sourceFile,
        path = resolvePath(sourceFile), line = line,
        variables = variables.map { it.toUi() },
    )

    private fun dev.ide.build.DebugVariable.toUi(): UiDebugVariable =
        UiDebugVariable(name, type, display, children.map { it.toUi() })

    private fun dev.ide.interp.api.PluginDebugVariable.toUi(): UiDebugVariable =
        UiDebugVariable(name, type, display, children.map { it.toUi() })

    /** Wait (polling) for a session to pause or finish; the agent's debug tool. Returns the pause. */
    fun awaitPause(timeoutMs: Long): UiDebugSession? {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            _state.value.sessions.firstOrNull { it.paused }?.let { return it }
            if (_state.value.sessions.isEmpty()) return null
            Thread.sleep(50)
        }
        return _state.value.sessions.firstOrNull { it.paused }
    }
}

/** [DebugService] over [DebugHub]; the editor and Debug tab talk to this. */
internal class DebugBackend : DebugService {
    override val state: StateFlow<UiDebugState> = DebugHub.state

    override fun toggleBreakpoint(path: String, line: Int) = DebugHub.toggleBreakpoint(path, line)
    override fun clearBreakpoints() = DebugHub.clearBreakpoints()
    override fun armNextRun() = DebugHub.armNextRun()

    override fun continueExecution(sessionId: String?) =
        DebugHub.control(sessionId, { it.continueExecution() }, { it.continueExecution() })

    override fun step(mode: String, sessionId: String?) {
        val buildMode = when (mode.lowercase()) {
            "into" -> DebugStepMode.INTO
            "out" -> DebugStepMode.OUT
            else -> DebugStepMode.OVER
        }
        val pluginMode = when (mode.lowercase()) {
            "into" -> dev.ide.interp.api.PluginDebugStep.INTO
            "out" -> dev.ide.interp.api.PluginDebugStep.OUT
            else -> dev.ide.interp.api.PluginDebugStep.OVER
        }
        DebugHub.control(sessionId, { it.step(buildMode) }, { it.step(pluginMode) })
    }

    override fun pause(sessionId: String?) =
        DebugHub.control(sessionId, { it.pause() }, { it.pause() })

    override fun detach(sessionId: String?) =
        DebugHub.control(sessionId, { it.detach() }, { it.detach() })
}
