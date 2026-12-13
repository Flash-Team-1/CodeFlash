package dev.ide.store

/**
 * Operation transform for concurrent range-replace edits, plus the small pure helpers the
 * collaboration UI needs (author colours, history coalescing).
 *
 * The model is deliberately small: every edit is "replace [start, end) with text" against a
 * document version. When two members type in the same file at once, each op is transformed
 * against the other before applying, so both texts survive — the property the tests pin down:
 * applying A then transform(B, A) and B then transform(A, B) converge to the same document.
 * Ties (inserts at the same offset) break by (lamport, authorId, opId) so every client orders
 * them identically without a coordinator.
 */
object CollabOps {

    /** Apply [op] to [text]. Out-of-range offsets clamp instead of throwing: a stale op must
     *  degrade to a best-effort edit, never crash the editor or silently drop the whole change. */
    fun apply(text: String, op: CollabTextOp): String {
        val start = op.rangeStart.coerceIn(0, text.length)
        val end = op.rangeEnd.coerceIn(start, text.length)
        return text.substring(0, start) + op.inserted + text.substring(end)
    }

    /** Deterministic ordering key: earlier sorts first at a shared insertion point. */
    private fun orderKey(op: CollabTextOp): Triple<Long, String, String> =
        Triple(op.lamport, op.authorId, op.opId)

    /**
     * Transform [op] so it can be applied after [other], assuming both were authored against
     * the same base document. Ops on different files pass through unchanged.
     */
    fun transform(op: CollabTextOp, other: CollabTextOp): CollabTextOp {
        if (op.filePath != other.filePath || op.opId == other.opId) return op
        val a = orderKey(op); val b = orderKey(other)
        val opFirst = a.first < b.first ||
            (a.first == b.first && (a.second < b.second ||
                (a.second == b.second && a.third < b.third)))
        val start = transformPosition(op.rangeStart, other, isStart = true, opFirst = opFirst)
        val end = transformPosition(op.rangeEnd, other, isStart = false, opFirst = opFirst)
        return op.copy(rangeStart = start, rangeEnd = end.coerceAtLeast(start))
    }

    /** Transform [op] against a sequence of already-applied concurrent ops, oldest first. */
    fun transformAgainst(op: CollabTextOp, others: List<CollabTextOp>): CollabTextOp =
        others.fold(op) { acc, other -> transform(acc, other) }

    private fun transformPosition(pos: Int, other: CollabTextOp, isStart: Boolean, opFirst: Boolean): Int {
        val oStart = other.rangeStart
        val oEnd = other.rangeEnd.coerceAtLeast(oStart)
        val inserted = other.inserted.length
        return when {
            pos < oStart -> pos
            pos > oEnd -> pos + other.delta
            // Same insertion point (both pure inserts at pos == oStart == oEnd): the op that
            // sorts first keeps the spot, the other shifts past its text.
            pos == oStart && oStart == oEnd -> if (opFirst) pos else pos + inserted
            // At the very start of the other's replaced range: a start boundary stays before
            // the replacement, an end boundary moves past it (the range it closed is gone).
            pos == oStart -> if (isStart) pos else pos + inserted
            // Inside (or at the end of) the other's replaced range: clamp to just after the
            // replacement text so the edit lands beside it instead of resurrecting deleted text.
            else -> oStart + inserted
        }
    }

    /** Stable cursor/avatar colour slot for a user, same on every client. */
    fun colorIndexFor(userId: String): Int =
        (userId.hashCode() and Int.MAX_VALUE) % 8

    /**
     * Coalesce consecutive ops by the same author in the same file within [windowMs] into one
     * history entry, so Local History shows "Sara edited Main.kt" once per burst instead of
     * one row per keystroke. The merged op keeps the first op's identity/author and the last
     * op's timestamp; ranges are the union span (history only needs attribution + timing).
     */
    fun coalesceForHistory(ops: List<CollabTextOp>, windowMs: Long = 60_000): List<CollabTextOp> {
        if (ops.isEmpty()) return emptyList()
        val sorted = ops.sortedBy { it.createdAtMs }
        val out = mutableListOf<CollabTextOp>()
        for (op in sorted) {
            val last = out.lastOrNull()
            if (last != null && last.authorId == op.authorId && last.filePath == op.filePath &&
                op.createdAtMs - last.createdAtMs in 0..windowMs
            ) {
                out[out.lastIndex] = last.copy(
                    rangeStart = minOf(last.rangeStart, op.rangeStart),
                    rangeEnd = maxOf(last.rangeEnd, op.rangeEnd),
                    inserted = op.inserted,
                    createdAtMs = op.createdAtMs,
                    version = op.version,
                )
            } else {
                out += op
            }
        }
        return out
    }
}
