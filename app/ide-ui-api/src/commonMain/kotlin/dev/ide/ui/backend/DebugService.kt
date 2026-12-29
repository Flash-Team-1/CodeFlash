package dev.ide.ui.backend

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * The debugger surface (B28/B44): editor breakpoints, the Debug tab's state, and the controls.
 *
 * A breakpoint is set by tapping the gutter beside a line number (or the toggle command); it is
 * stored against the file [UiBreakpoint.path] at a 1-based [UiBreakpoint.line]. Launching with
 * Debug (the bug mark beside a `main` run mark, or [armNextRun] then Run) runs the console
 * program on the bytecode VM with the debugger attached; a plain Run stays undebugged. When the
 * program pauses, [state] carries the location and every frame's variables, nested, and the
 * editor highlights the paused line. Plugin Run inputs that asked to debug (a bytecode session
 * with a debug config, or a Run task given a session from the host factory) appear as additional
 * sessions in the same state, driven by the same controls via their session id.
 */
interface DebugService {
    val state: StateFlow<UiDebugState> get() = MutableStateFlow(UiDebugState())

    /** Toggle the breakpoint at 1-based [line] of [path]. */
    fun toggleBreakpoint(path: String, line: Int) {}

    fun clearBreakpoints() {}

    /** The next console run launches debugged with the current breakpoints (one-shot). */
    fun armNextRun() {}

    /** Continue the paused session [sessionId] (the active one when null) to the next breakpoint. */
    fun continueExecution(sessionId: String? = null) {}

    /** Step: [mode] is `over`, `into`, or `out`. */
    fun step(mode: String, sessionId: String? = null) {}

    /** Pause the running debugged program at its next source line. */
    fun pause(sessionId: String? = null) {}

    /** Detach the debugger; the program keeps running undebugged. */
    fun detach(sessionId: String? = null) {}

    object Unsupported : DebugService
}

data class UiBreakpoint(
    val path: String,
    /** 1-based. */
    val line: Int,
)

/** One inspectable value; [children] are nested fields/elements, already expanded by the backend. */
data class UiDebugVariable(
    val name: String,
    val type: String,
    val display: String,
    val children: List<UiDebugVariable> = emptyList(),
)

data class UiDebugFrame(
    val className: String,
    val methodName: String,
    val sourceFile: String?,
    /** Resolved editor path for [sourceFile], when the backend could place it. */
    val path: String?,
    /** 1-based, 0 when unknown. */
    val line: Int,
    val variables: List<UiDebugVariable> = emptyList(),
)

/** One debugged run (the console program, or a plugin's Run input). */
data class UiDebugSession(
    val id: String,
    val label: String,
    /** True while the program thread is stopped in the debugger. */
    val paused: Boolean = false,
    /** `breakpoint`, `step`, or `pause` while [paused]. */
    val pauseReason: String? = null,
    val threadName: String? = null,
    val frames: List<UiDebugFrame> = emptyList(),
) {
    val location: UiDebugFrame? get() = frames.firstOrNull()
}

data class UiDebugState(
    val breakpoints: List<UiBreakpoint> = emptyList(),
    /** The next console run will launch debugged. */
    val armed: Boolean = false,
    val sessions: List<UiDebugSession> = emptyList(),
) {
    val activeSession: UiDebugSession? get() = sessions.firstOrNull { it.paused } ?: sessions.firstOrNull()
}
