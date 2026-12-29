package dev.ide.build

/**
 * Debugging a console program run (B28), and a plugin's own Run inputs (B44).
 *
 * A [ProgramDebugSession] rides on [InterpretRunRequest.debugSession]: the interpreter attaches a
 * debugger to the VM before the program starts, reports pauses to the session, and hands it a
 * [DebugController] for continue/step/pause. The built-in console run creates its session from the
 * editor's breakpoints; a plugin contributing a Run row obtains one from
 * [BuildContext.debugSessionFactory] (so the pause shows in the IDE's Debug tab, beside the
 * built-in run's) or constructs a [SimpleProgramDebugSession] of its own and passes it to
 * [InterpretExecTask] — in which case pauses reach only its listener.
 *
 * Breakpoints name a source FILE (`Main.kt`) and a 1-based line, as the class file records them,
 * optionally narrowed to a class. [DebugBreakpoint.path] is the host's own resolution of that file
 * (for opening it in the editor); the VM never reads it.
 */
data class DebugBreakpoint(
    val sourceFile: String,
    val line: Int,
    val className: String? = null,
    val path: String? = null,
)

enum class DebugStepMode { OVER, INTO, OUT }

/** One inspectable value at a pause; [children] are its nested fields/elements, already expanded. */
data class DebugVariable(
    val name: String,
    val type: String,
    val display: String,
    val children: List<DebugVariable> = emptyList(),
)

/** One paused frame; [line] is 1-based, 0 when the class carries no line table. */
data class DebugFrame(
    val className: String,
    val methodName: String,
    val sourceFile: String?,
    val line: Int,
    val variables: List<DebugVariable> = emptyList(),
)

/** A program thread stopped in the debugger. [reason]: `breakpoint`, `step`, or `pause`. */
data class DebugPause(
    val threadName: String,
    val reason: String,
    val frames: List<DebugFrame>,
) {
    val location: DebugFrame? get() = frames.firstOrNull()
}

/** Drives a running program's debugger; installed by the interpreter for the run's duration. */
interface DebugController {
    fun continueExecution()
    fun step(mode: DebugStepMode)
    /** Pause at the next source line any program thread reaches. */
    fun pause()
    /** Resume and never pause again; the program runs on undebugged. */
    fun detach()
    fun setBreakpoints(breakpoints: List<DebugBreakpoint>)
}

/**
 * One debugged run: its breakpoints, the pause/resume callbacks, and the command surface the UI
 * (or a plugin, or the agent) drives. Callbacks arrive on the program thread and must not block.
 */
interface ProgramDebugSession {
    /** What this session is debugging, for the Debug tab (`app`, a plugin's Run row label). */
    val label: String
    val breakpoints: List<DebugBreakpoint>

    /** Installed by the interpreter while the program runs; null before/after. */
    var controller: DebugController?

    fun onPause(pause: DebugPause) {}
    fun onResume() {}
    fun onFinished() {}

    fun continueExecution() { controller?.continueExecution() }
    fun step(mode: DebugStepMode) { controller?.step(mode) }
    fun pause() { controller?.pause() }
    fun detach() { controller?.detach() }
}

/** A [ProgramDebugSession] over plain callbacks; what the host and plugins construct. */
class SimpleProgramDebugSession(
    override val label: String,
    initialBreakpoints: List<DebugBreakpoint> = emptyList(),
    private val pauseListener: (DebugPause) -> Unit = {},
    private val resumeListener: () -> Unit = {},
    private val finishedListener: () -> Unit = {},
) : ProgramDebugSession {
    @Volatile
    override var breakpoints: List<DebugBreakpoint> = initialBreakpoints
        private set

    @Volatile
    override var controller: DebugController? = null

    /** Replace the breakpoints, live if the program is already running. */
    fun updateBreakpoints(next: List<DebugBreakpoint>) {
        breakpoints = next
        controller?.setBreakpoints(next)
    }

    override fun onPause(pause: DebugPause) = pauseListener(pause)
    override fun onResume() = resumeListener()
    override fun onFinished() = finishedListener()
}
