package dev.ide.jvm

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The VM debugger against [dev.ide.jvm.fixtures.DebugFixture] (line numbers in that file):
 * breakpoint pause with nested variables, step over/into/out, and pause-on-next-line.
 * The program runs on a worker thread; pauses arrive through a queue, as a UI would receive them.
 */
@Timeout(60, unit = TimeUnit.SECONDS)
class DebuggerTest {

    private class Harness(breakpoints: List<VmBreakpoint>) {
        val pauses = LinkedBlockingQueue<VmDebugPause>()
        val debugger = VmDebugger(breakpoints, onPause = { pauses.put(it) })
        val vm = Vm().also { it.debugger = debugger }
        @Volatile var result: Any? = null
        @Volatile var failure: Throwable? = null
        val worker = Thread {
            try {
                result = vm.invokeStatic("dev/ide/jvm/fixtures/DebugFixture", "compute", "(I)I", listOf(21))
            } catch (t: Throwable) {
                failure = t
            }
        }

        fun start(): Harness { worker.start(); return this }
        fun nextPause(): VmDebugPause = pauses.poll(20, TimeUnit.SECONDS)
            ?: error("no pause arrived (failure=$failure, result=$result)")
        fun join() {
            worker.join(20_000)
            assertTrue(!worker.isAlive, "program thread did not finish")
            assertEquals(null, failure)
        }
    }

    @Test
    fun breakpointPausesWithNestedVariables() {
        val h = Harness(listOf(VmBreakpoint("DebugFixture.java", 20))).start()
        val pause = h.nextPause()
        assertEquals("breakpoint", pause.reason)
        val frame = pause.location!!
        assertEquals("compute", frame.methodName)
        assertEquals(20, frame.line)
        val vars = frame.variables.associateBy { it.name }
        assertEquals("21", vars.getValue("n").display)
        assertEquals("42", vars.getValue("doubled").display)
        // box is nested: its field is inspectable without another round trip.
        val box = vars.getValue("box")
        assertEquals("21", box.children.single { it.name == "value" }.display)
        h.debugger.continueExecution()
        h.join()
        assertEquals(43, h.result)
    }

    @Test
    fun stepOverIntoAndOut() {
        val h = Harness(listOf(VmBreakpoint("DebugFixture.java", 19))).start()
        assertEquals(19, h.nextPause().location!!.line)
        // Step INTO enters add() at its first line.
        h.debugger.step(VmDebugStep.INTO)
        val into = h.nextPause()
        assertEquals("step", into.reason)
        assertEquals("add", into.location!!.methodName)
        assertEquals(13, into.location!!.line)
        assertEquals(2, into.frames.size, "caller frame is in the snapshot")
        // Step OUT returns to compute's next line.
        h.debugger.step(VmDebugStep.OUT)
        val out = h.nextPause()
        assertEquals("compute", out.location!!.methodName)
        assertEquals(20, out.location!!.line)
        // Step OVER moves one line in the same frame.
        h.debugger.step(VmDebugStep.OVER)
        assertEquals(21, h.nextPause().location!!.line)
        h.debugger.continueExecution()
        h.join()
        assertEquals(43, h.result)
    }

    @Test
    fun stepOverDoesNotEnterCalls() {
        val h = Harness(listOf(VmBreakpoint("DebugFixture.java", 19))).start()
        h.nextPause()
        h.debugger.step(VmDebugStep.OVER)
        val pause = h.nextPause()
        assertEquals("compute", pause.location!!.methodName)
        assertEquals(20, pause.location!!.line)
        h.debugger.continueExecution()
        h.join()
    }

    @Test
    fun pauseRequestStopsAtNextLineAndDetachResumes() {
        val h = Harness(emptyList())
        h.debugger.pause()
        h.start()
        val pause = h.nextPause()
        assertEquals("pause", pause.reason)
        h.debugger.detach()
        h.join()
        assertEquals(43, h.result)
    }
}
