package dev.ide.store

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Convergence is the contract (TP1): for concurrent ops a and b over one
 * base, apply(apply(base, a), b') == apply(apply(base, b), a'). The
 * randomized test is the proof; named cases pin visible semantics.
 */
class TeamOtTest {

    private fun converge(base: String, aText: String, bText: String): String {
        val a = TeamOt.diff(base, aText, "alice")
        val b = TeamOt.diff(base, bText, "bob")
        val (aAfterB, bAfterA) = TeamOt.transform(a, b)
        val left = TeamOt.apply(aText, bAfterA)
        val right = TeamOt.apply(bText, aAfterB)
        assertEquals(left, right, "diverged: base='$base' a='$aText' b='$bText'")
        return left
    }

    @Test
    fun samePositionInsertsOrderByAuthor() {
        assertEquals("helloAB", converge("hello", "helloA", "helloB"))
    }

    @Test
    fun sameLineConcurrentEditsMerge() {
        // alice: 1 -> 10 ; bob: x -> y, same line.
        assertEquals("val y = 10", converge("val x = 1", "val x = 10", "val y = 1"))
    }

    @Test
    fun insertInsideConcurrentDeleteSurvives() {
        // alice deletes bcde; bob inserts XY inside that range.
        assertEquals("aXYf", converge("abcdef", "af", "abcXYdef"))
    }

    @Test
    fun overlappingDeletesDeleteUnionOnce() {
        assertEquals("0189", converge("0123456789", "016789", "012389"))
    }

    @Test
    fun identicalDeletesConverge() {
        assertEquals("ae", converge("abcde", "ae", "ae"))
    }

    @Test
    fun diffRoundTrips() {
        val cases = listOf(
            "" to "hello", "hello" to "", "hello world" to "hello brave world",
            "abc" to "xyz", "same" to "same",
        )
        for ((old, new) in cases) {
            assertEquals(new, TeamOt.apply(old, TeamOt.diff(old, new, "alice")))
        }
    }

    @Test
    fun offlineQueueMergesOnReconnect() {
        val queue = TeamOfflineQueue(baseVersion = 3, baseText = "hello")
        // Offline alice: "hello!". Meanwhile bob prepended ">> " (version 4).
        val remote = listOf(TeamOt.diff("hello", ">> hello", "bob"))
        val (merged, pending) = queue.onReconnect("hello!", remote, 4, "alice")
        assertEquals(">> hello!", merged)
        assertEquals(4L, queue.baseVersion)
        assertEquals(">> hello", queue.baseText)
        // Submitting the rebased pending op over the server text converges.
        assertEquals(merged, TeamOt.apply(queue.baseText, pending!!))
        queue.onAccepted(merged, 5)
        assertNull(queue.pendingOp(merged, "alice"))
    }

    @Test
    fun rebaseOverMultipleRemoteOps() {
        val base = "fun main() {}"
        val pending = TeamOt.diff(base, "fun main() { run() }", "alice")
        val remote = listOf(
            TeamOt.diff(base, "// header\nfun main() {}", "bob"),
        )
        val (rebased, forLocal) = TeamOt.rebase(pending, remote)
        var local = TeamOt.apply(base, pending)
        for (op in forLocal) local = TeamOt.apply(local, op)
        val server = TeamOt.apply("// header\nfun main() {}", rebased)
        assertEquals(local, server)
        assertTrue(local.contains("run()") && local.contains("header"))
    }

    @Test
    fun randomizedConvergence() {
        val random = Random(20261229)
        repeat(6000) { round ->
            val base = buildString {
                repeat(random.nextInt(0, 24)) { append('a' + random.nextInt(6)) }
            }
            fun edit(): String {
                var text = base
                repeat(random.nextInt(1, 5)) {
                    if (text.isEmpty() || random.nextBoolean()) {
                        val pos = random.nextInt(0, text.length + 1)
                        val ins = buildString {
                            repeat(random.nextInt(1, 4)) { append('A' + random.nextInt(6)) }
                        }
                        text = text.substring(0, pos) + ins + text.substring(pos)
                    } else {
                        val pos = random.nextInt(0, text.length)
                        val len = random.nextInt(1, text.length - pos + 1)
                        text = text.substring(0, pos) + text.substring(pos + len)
                    }
                }
                return text
            }
            try {
                converge(base, edit(), edit())
            } catch (e: AssertionError) {
                throw AssertionError("round $round: ${e.message}")
            }
        }
    }
}
