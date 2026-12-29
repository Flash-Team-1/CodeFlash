package dev.ide.jvm


/**
 * The bytecode VM's debugger (B28): breakpoints by source file + line, stepping, and a paused-thread
 * snapshot of every frame's variables, nested.
 *
 * A host attaches one [VmDebugger] to a [Vm] before the run starts ([Vm.debugger]); the interpreter
 * then keeps the class files' debug tables (line numbers, local-variable names) instead of skipping
 * them, and reports each source-line arrival to [VmDebugger.onLine]. A breakpoint hit, a completed
 * step, or a [VmDebugger.pause] request blocks THAT thread inside the interpreter loop until the
 * host resumes it; other program threads keep running, as in a real JVM debugger's default
 * (suspend-thread) policy. Cancellation is honored while paused: the wait polls the VM's cancel
 * flag, so Stop still unwinds a paused program.
 *
 * Breakpoints match on the class file's `SourceFile` name and line, optionally narrowed to a class
 * (its inner/lambda classes included). Two same-named files in different packages therefore share a
 * breakpoint unless the host supplies the class name; the IDE does so when it knows the file's
 * package. A line with no code (blank, comment, a declaration the compiler mapped elsewhere) never
 * pauses: the breakpoint simply never fires, which the UI shows as unverified.
 */
data class VmBreakpoint(
    /** Source file name as the class file records it (`Main.kt`), not a path. */
    val sourceFile: String,
    /** 1-based source line. */
    val line: Int,
    /** Internal or dotted class name to narrow to (inner classes included); null matches any class
     *  compiled from [sourceFile]. */
    val className: String? = null,
)

enum class VmDebugStep { OVER, INTO, OUT }

/** One inspectable value: [display] is the one-line rendering, [children] its nested fields/elements. */
data class VmDebugVariable(
    val name: String,
    val type: String,
    val display: String,
    val children: List<VmDebugVariable> = emptyList(),
)

/** One paused frame, innermost first in [VmDebugPause.frames]. [line] is 1-based, 0 when unknown. */
data class VmDebugFrame(
    val className: String,
    val methodName: String,
    val sourceFile: String?,
    val line: Int,
    val variables: List<VmDebugVariable>,
)

/** A thread stopped in the debugger. [reason] is `breakpoint`, `step`, or `pause`. */
data class VmDebugPause(
    val threadName: String,
    val reason: String,
    val frames: List<VmDebugFrame>,
) {
    val location: VmDebugFrame? get() = frames.firstOrNull()
}

class VmDebugger(
    initialBreakpoints: Collection<VmBreakpoint> = emptyList(),
    /** Called on the paused program thread; must not block (post to the UI and return). */
    private val onPause: (VmDebugPause) -> Unit = {},
    /** Called on the program thread as it resumes. */
    private val onResume: () -> Unit = {},
) {
    private val lock = Object()
    @Volatile private var breakpoints: Set<VmBreakpoint> = initialBreakpoints.toSet()
    @Volatile private var detached = false
    @Volatile private var pauseRequested = false

    // The pending step, armed by step() while paused and consumed by the next qualifying line
    // arrival on the same thread. Guarded by lock; the thread identity matters because another
    // thread reaching a line must not complete this thread's step (it can still hit a breakpoint).
    private var stepMode: VmDebugStep? = null
    private var stepThread: Thread? = null
    private var stepDepth: Int = 0

    // The thread currently blocked in onLine, if any. One paused thread at a time is what the UI
    // drives; a second thread hitting a breakpoint while one is paused also blocks and replaces
    // the reported pause when the first resumes (its snapshot is taken when it blocks).
    private var pausedThread: Thread? = null
    private var resumeGeneration = 0

    val currentBreakpoints: Set<VmBreakpoint> get() = breakpoints
    val isPaused: Boolean get() = synchronized(lock) { pausedThread != null }

    fun setBreakpoints(next: Collection<VmBreakpoint>) {
        breakpoints = next.toSet()
    }

    fun addBreakpoint(breakpoint: VmBreakpoint) {
        breakpoints = breakpoints + breakpoint
    }

    fun removeBreakpoint(breakpoint: VmBreakpoint) {
        breakpoints = breakpoints - breakpoint
    }

    /** Resume the paused thread until the next breakpoint. */
    fun continueExecution() = resume(step = null)

    /** Resume and pause again per [mode]: OVER = next line at this depth or shallower (a call on
     *  the line runs to completion, breakpoints inside it still fire), INTO = next line anywhere,
     *  OUT = first line in the caller. */
    fun step(mode: VmDebugStep) = resume(step = mode)

    /** Pause at the next source line any program thread reaches. */
    fun pause() {
        if (!detached) pauseRequested = true
    }

    /** Detach: resume anything paused and never pause again (the run continues undebugged). */
    fun detach() {
        synchronized(lock) {
            detached = true
            pauseRequested = false
            stepMode = null
            resumeGeneration++
            lock.notifyAll()
        }
    }

    private fun resume(step: VmDebugStep?) {
        synchronized(lock) {
            stepMode = step
            stepThread = pausedThread
            // stepDepth is captured by the paused thread itself when it wakes (it knows its depth).
            resumeGeneration++
            lock.notifyAll()
        }
    }

    /**
     * A source line was reached. [depth] is the interpreted call depth, [snapshot] builds the
     * paused frames (only called when actually pausing), [cancelled] polls the VM's cancel flag.
     * Blocks while paused. Called by the interpreter only; not host API.
     */
    internal fun onLine(
        className: String,
        sourceFile: String?,
        line: Int,
        depth: Int,
        snapshot: () -> List<VmDebugFrame>,
        cancelled: () -> Boolean,
    ) {
        if (detached || line <= 0) return
        val thread = Thread.currentThread()
        val reason: String
        synchronized(lock) {
            val step = stepMode
            val stepHit = step != null && stepThread === thread && when (step) {
                VmDebugStep.INTO -> true
                VmDebugStep.OVER -> depth <= stepDepth
                VmDebugStep.OUT -> depth < stepDepth
            }
            val breakpointHit = sourceFile != null && breakpoints.any { bp ->
                bp.line == line && bp.sourceFile == sourceFile &&
                    (bp.className == null || classMatches(className, bp.className))
            }
            val pauseHit = pauseRequested
            if (!stepHit && !breakpointHit && !pauseHit) return
            if (stepHit) stepMode = null
            if (pauseHit) pauseRequested = false
            reason = when {
                breakpointHit -> "breakpoint"
                stepHit -> "step"
                else -> "pause"
            }
            pausedThread = thread
        }
        val pause = VmDebugPause(thread.name, reason, snapshot())
        runCatching { onPause(pause) }
        synchronized(lock) {
            val generation = resumeGeneration
            while (resumeGeneration == generation && !detached) {
                if (cancelled()) break
                lock.wait(50)
            }
            if (pausedThread === thread) pausedThread = null
            // Arm the step depth from here: the next line this thread reaches is judged against
            // the depth it paused at.
            if (stepMode != null && stepThread === thread) stepDepth = depth
        }
        runCatching { onResume() }
    }

    private fun classMatches(actualInternal: String, wanted: String): Boolean {
        val wantedInternal = wanted.replace('.', '/')
        return actualInternal == wantedInternal || actualInternal.startsWith("$wantedInternal\$")
    }
}

/** Renders paused values into [VmDebugVariable] trees: interpreted objects by their fields,
 *  arrays/collections/maps by their elements, host objects by reflective fields (bounded). */
internal object VmDebugValues {
    private const val MAX_DEPTH = 4
    private const val MAX_CHILDREN = 100

    fun variable(name: String, type: String, value: Any?): VmDebugVariable =
        build(name, type, value, 0, java.util.Collections.newSetFromMap(java.util.IdentityHashMap()))

    private fun build(name: String, type: String, value: Any?, depth: Int, path: MutableSet<Any>): VmDebugVariable {
        val unwrapped = (value as? java.util.concurrent.atomic.AtomicReference<*>)?.get() ?: value
        val display = display(unwrapped)
        if (unwrapped == null || depth >= MAX_DEPTH || isLeaf(unwrapped)) {
            return VmDebugVariable(name, type, display)
        }
        if (!path.add(unwrapped)) return VmDebugVariable(name, type, "$display (cycle)")
        try {
            val children = childrenOf(unwrapped, depth, path)
            return VmDebugVariable(name, type, display, children)
        } finally {
            path.remove(unwrapped)
        }
    }

    private fun isLeaf(v: Any): Boolean = v is Number || v is Boolean || v is Char || v is String ||
        v is Enum<*> || v is Class<*>

    private fun display(v: Any?): String = when (v) {
        null -> "null"
        is String -> "\"" + v.take(120) + if (v.length > 120) "…\"" else "\""
        is Char -> "'$v'"
        is VmObject -> "${v.vmClass.name.replace('/', '.')}@${System.identityHashCode(v).toString(16)}"
        is VmArray -> "${typeName(v.elementDescriptor)}[${v.length}]"
        is Array<*> -> "${v.javaClass.componentType.simpleName}[${v.size}]"
        is Collection<*> -> "${v.javaClass.simpleName}(size=${v.size})"
        is Map<*, *> -> "${v.javaClass.simpleName}(size=${v.size})"
        else -> runCatching { v.toString() }.getOrDefault(v.javaClass.name).take(160)
    }

    private fun childrenOf(v: Any, depth: Int, path: MutableSet<Any>): List<VmDebugVariable> = when (v) {
        is VmObject -> {
            val layout = v.layout
            val descs = ArrayList<String>()
            for (cls in layout.chain) {
                cls.fieldNodes.filter { it.access and org.objectweb.asm.Opcodes.ACC_STATIC == 0 }
                    .forEach { descs += it.desc }
            }
            layout.names.indices.take(MAX_CHILDREN).map { f ->
                val slot = layout.slots[f]
                val raw: Any? = when (layout.kinds[f]) {
                    FieldKinds.INT -> v.prims[slot].toInt()
                    FieldKinds.LONG -> v.prims[slot]
                    FieldKinds.FLOAT -> Float.fromBits(v.prims[slot].toInt())
                    FieldKinds.DOUBLE -> Double.fromBits(v.prims[slot])
                    else -> v.refs.getOrNull(slot)
                }
                build(layout.names[f], typeName(descs.getOrNull(f) ?: "Ljava/lang/Object;"), raw, depth + 1, path)
            }
        }
        is VmArray -> v.data.take(MAX_CHILDREN).mapIndexed { i, e ->
            build("[$i]", typeName(v.elementDescriptor), e, depth + 1, path)
        }
        is Array<*> -> v.take(MAX_CHILDREN).mapIndexed { i, e ->
            build("[$i]", e?.javaClass?.simpleName ?: "Object", e, depth + 1, path)
        }
        is Map<*, *> -> v.entries.take(MAX_CHILDREN).map { (k, value) ->
            build(display(k), value?.javaClass?.simpleName ?: "Object", value, depth + 1, path)
        }
        is Collection<*> -> v.take(MAX_CHILDREN).mapIndexed { i, e ->
            build("[$i]", e?.javaClass?.simpleName ?: "Object", e, depth + 1, path)
        }
        else -> reflectiveChildren(v, depth, path)
    }

    /** Host-object fields, walking superclasses; inaccessible or synthetic fields are skipped. */
    private fun reflectiveChildren(v: Any, depth: Int, path: MutableSet<Any>): List<VmDebugVariable> {
        val out = ArrayList<VmDebugVariable>()
        var cls: Class<*>? = v.javaClass
        while (cls != null && cls != Any::class.java && out.size < MAX_CHILDREN) {
            for (f in cls.declaredFields) {
                if (java.lang.reflect.Modifier.isStatic(f.modifiers) || f.isSynthetic) continue
                val raw = runCatching {
                    f.isAccessible = true
                    f.get(v)
                }.getOrNull() ?: continue
                out += build(f.name, f.type.simpleName, raw, depth + 1, path)
                if (out.size >= MAX_CHILDREN) break
            }
            cls = cls.superclass
        }
        return out
    }

    /** A JVM descriptor as a readable type name (`Ljava/lang/String;` → `String`, `[I` → `int[]`). */
    fun typeName(desc: String): String = when (desc.firstOrNull()) {
        'Z' -> "boolean"; 'B' -> "byte"; 'C' -> "char"; 'S' -> "short"
        'I' -> "int"; 'J' -> "long"; 'F' -> "float"; 'D' -> "double"; 'V' -> "void"
        '[' -> typeName(desc.substring(1)) + "[]"
        'L' -> desc.removePrefix("L").removeSuffix(";").replace('/', '.')
            .substringAfterLast('.')
        else -> desc
    }
}

