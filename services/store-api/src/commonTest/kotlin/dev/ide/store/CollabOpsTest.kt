package dev.ide.store

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CollabOpsTest {

    private fun op(
        id: String,
        author: String,
        start: Int,
        end: Int,
        inserted: String,
        lamport: Long = 1,
        file: String = "Main.kt",
        atMs: Long = 0,
    ) = CollabTextOp(
        opId = id, projectId = "p1", filePath = file, authorId = author,
        lamport = lamport, rangeStart = start, rangeEnd = end, inserted = inserted,
        createdAtMs = atMs,
    )

    /** The convergence property: both application orders reach the same document. */
    private fun assertConverges(base: String, a: CollabTextOp, b: CollabTextOp): String {
        val ab = CollabOps.apply(CollabOps.apply(base, a), CollabOps.transform(b, a))
        val ba = CollabOps.apply(CollabOps.apply(base, b), CollabOps.transform(a, b))
        assertEquals(ab, ba, "ops must converge: A=$a B=$b")
        return ab
    }

    @Test
    fun concurrentInsertsAtSameOffsetBothSurvive() {
        val base = "hello world"
        val a = op("a1", "alice", 5, 5, " beautiful", lamport = 1)
        val b = op("b1", "bob", 5, 5, " brave", lamport = 1)
        val result = assertConverges(base, a, b)
        assertTrue(result.contains("beautiful") && result.contains("brave"), result)
    }

    @Test
    fun insertInsideConcurrentDeleteLandsBesideReplacement() {
        val base = "0123456789"
        val delete = op("a1", "alice", 2, 8, "XX")
        val insert = op("b1", "bob", 5, 5, "YY")
        val result = assertConverges(base, delete, insert)
        assertTrue(result.contains("XX") && result.contains("YY"), result)
    }

    @Test
    fun disjointEditsDoNotShiftEachOtherWrongly() {
        val base = "fun main() { println(1) }"
        val a = op("a1", "alice", 0, 3, "suspend fun")
        val b = op("b1", "bob", 21, 22, "2")
        assertEquals("suspend fun main() { println(2) }", assertConverges(base, a, b))
    }

    @Test
    fun overlappingReplacementsConverge() {
        val base = "the quick brown fox"
        val a = op("a1", "alice", 4, 9, "slow")
        val b = op("b1", "bob", 10, 15, "red")
        assertEquals("the slow red fox", assertConverges(base, a, b))
    }

    @Test
    fun differentFilesPassThrough() {
        val a = op("a1", "alice", 0, 0, "x", file = "A.kt")
        val b = op("b1", "bob", 0, 0, "y", file = "B.kt")
        assertEquals(a, CollabOps.transform(a, b))
    }

    @Test
    fun applyClampsOutOfRangeOps() {
        assertEquals("abc!", CollabOps.apply("abc", op("a1", "alice", 99, 120, "!")))
        assertEquals("!abc", CollabOps.apply("abc", op("a1", "alice", -5, -1, "!")))
    }

    @Test
    fun twoClientsTypingConcurrentlyConverge() {
        // Simulated session: both start from the same base, type a word each at the end,
        // then exchange ops. Neither word is lost and both clients agree byte-for-byte.
        var aliceDoc = "val x = "
        var bobDoc = "val x = "
        val aliceOp = op("a1", "alice", 8, 8, "42", lamport = 2)
        val bobOp = op("b1", "bob", 8, 8, "7", lamport = 2)
        aliceDoc = CollabOps.apply(aliceDoc, aliceOp)
        bobDoc = CollabOps.apply(bobDoc, bobOp)
        aliceDoc = CollabOps.apply(aliceDoc, CollabOps.transform(bobOp, aliceOp))
        bobDoc = CollabOps.apply(bobDoc, CollabOps.transform(aliceOp, bobOp))
        assertEquals(aliceDoc, bobDoc)
        assertTrue(aliceDoc.contains("42") && aliceDoc.contains("7"), aliceDoc)
    }

    @Test
    fun historyCoalescingGroupsBurstsByAuthor() {
        val ops = listOf(
            op("1", "alice", 0, 0, "a", atMs = 0),
            op("2", "alice", 1, 1, "b", atMs = 5_000),
            op("3", "bob", 2, 2, "c", atMs = 6_000),
            op("4", "alice", 3, 3, "d", atMs = 500_000),
        )
        val merged = CollabOps.coalesceForHistory(ops, windowMs = 60_000)
        assertEquals(3, merged.size)
        assertEquals("alice", merged[0].authorId)
        assertEquals(5_000, merged[0].createdAtMs)
        assertEquals("bob", merged[1].authorId)
    }

    @Test
    fun colorIndexIsStableAndInRange() {
        repeat(50) { i ->
            val idx = CollabOps.colorIndexFor("user-$i")
            assertTrue(idx in 0..7)
            assertEquals(idx, CollabOps.colorIndexFor("user-$i"))
        }
    }
}
