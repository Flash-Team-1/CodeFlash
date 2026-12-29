package dev.ide.store

/**
 * Operational transformation for team co-editing: the convergence core.
 *
 * An operation is a list of components over the base document — retain n,
 * insert text, delete n (the ot-text model). Component ops compose and
 * transform correctly where a list of independent insert/delete points does
 * not: sequential point-ops carry coordinates that already include their own
 * predecessors, and transforming them one-by-one against a concurrent list
 * diverges. A component op describes the whole edit against one base version,
 * which is exactly the unit the server sequences.
 *
 * The server (025_team_collaboration.sql) is the single sequencer: it applies
 * ops in one total order and rejects a submission whose base version is
 * stale, returning the intervening ops. The client transforms its pending op
 * against those with [transform] and resubmits. Total order + a transform
 * satisfying TP1 (apply(apply(base,a), b') == apply(apply(base,b), a')) is
 * what makes every replica converge, including same-line concurrent edits
 * and offline-queue replay. The randomized test in TeamOtTest is the proof
 * obligation; the named cases pin the visible semantics.
 *
 * Same-position inserts order by author id, so every replica breaks the tie
 * identically with no round trip. Text inserted inside a range another user
 * concurrently deleted SURVIVES (the inserter typed it deliberately; the
 * deleter never saw it) — that falls out of the component walk: an insert
 * component is never consumed by the other side's delete.
 */
sealed interface TeamOpComponent {
    data class Retain(val count: Int) : TeamOpComponent
    data class Insert(val text: String) : TeamOpComponent
    data class Delete(val count: Int) : TeamOpComponent
}

/** One edit against one base version of one file. */
data class TeamTextOp(
    val author: String,
    val components: List<TeamOpComponent>,
) {
    val isEmpty: Boolean get() = components.all { it is TeamOpComponent.Retain }
}

object TeamOt {

    private fun lengthOf(c: TeamOpComponent): Int = when (c) {
        is TeamOpComponent.Retain -> c.count
        is TeamOpComponent.Delete -> c.count
        is TeamOpComponent.Insert -> c.text.length
    }

    /** Merge adjacent same-kind components, drop empties and trailing retain. */
    fun normalize(components: List<TeamOpComponent>): List<TeamOpComponent> {
        val out = mutableListOf<TeamOpComponent>()
        for (c in components) {
            if (lengthOf(c) == 0) continue
            val last = out.lastOrNull()
            when {
                last is TeamOpComponent.Retain && c is TeamOpComponent.Retain ->
                    out[out.lastIndex] = TeamOpComponent.Retain(last.count + c.count)
                last is TeamOpComponent.Delete && c is TeamOpComponent.Delete ->
                    out[out.lastIndex] = TeamOpComponent.Delete(last.count + c.count)
                last is TeamOpComponent.Insert && c is TeamOpComponent.Insert ->
                    out[out.lastIndex] = TeamOpComponent.Insert(last.text + c.text)
                else -> out += c
            }
        }
        while (out.lastOrNull() is TeamOpComponent.Retain) out.removeAt(out.lastIndex)
        return out
    }

    fun op(author: String, components: List<TeamOpComponent>): TeamTextOp =
        TeamTextOp(author, normalize(components))

    /** Apply [op] to [text]. The implicit trailing retain keeps the rest. */
    fun apply(text: String, op: TeamTextOp): String {
        val out = StringBuilder()
        var pos = 0
        for (c in op.components) {
            when (c) {
                is TeamOpComponent.Retain -> {
                    val end = (pos + c.count).coerceAtMost(text.length)
                    if (end > pos) out.append(text, pos, end)
                    pos = end
                }
                is TeamOpComponent.Insert -> out.append(c.text)
                is TeamOpComponent.Delete -> pos = (pos + c.count).coerceAtMost(text.length)
            }
        }
        if (pos < text.length) out.append(text, pos, text.length)
        return out.toString()
    }

    /**
     * Transform concurrent [a] and [b] (same base) into (a-after-b, b-after-a).
     * The component walk: inserts pass through (the other side retains over
     * them), retain/delete pairs consume each other, delete/delete consumes
     * both and emits nothing (the text is gone either way, once).
     */
    fun transform(a: TeamTextOp, b: TeamTextOp): Pair<TeamTextOp, TeamTextOp> {
        val aOut = mutableListOf<TeamOpComponent>()
        val bOut = mutableListOf<TeamOpComponent>()
        var ia = 0; var ib = 0
        var offA = 0; var offB = 0

        fun remaining(comps: List<TeamOpComponent>, i: Int, off: Int): TeamOpComponent? {
            if (i >= comps.size) return null
            return when (val c = comps[i]) {
                is TeamOpComponent.Retain -> TeamOpComponent.Retain(c.count - off)
                is TeamOpComponent.Delete -> TeamOpComponent.Delete(c.count - off)
                is TeamOpComponent.Insert -> TeamOpComponent.Insert(c.text.substring(off))
            }
        }

        while (ia < a.components.size || ib < b.components.size) {
            val ca = remaining(a.components, ia, offA)
            val cb = remaining(b.components, ib, offB)
            val aInsert = ca as? TeamOpComponent.Insert
            val bInsert = cb as? TeamOpComponent.Insert
            when {
                aInsert != null && (bInsert == null || a.author <= b.author) -> {
                    aOut += aInsert
                    bOut += TeamOpComponent.Retain(aInsert.text.length)
                    ia++; offA = 0
                }
                bInsert != null -> {
                    bOut += bInsert
                    aOut += TeamOpComponent.Retain(bInsert.text.length)
                    ib++; offB = 0
                }
                ca == null -> {
                    // a exhausted: b's retain/delete runs over a's implicit retain.
                    when (cb) {
                        is TeamOpComponent.Retain -> { aOut += cb; bOut += cb }
                        is TeamOpComponent.Delete -> bOut += cb
                        else -> Unit
                    }
                    ib++; offB = 0
                }
                cb == null -> {
                    when (ca) {
                        is TeamOpComponent.Retain -> { aOut += ca; bOut += ca }
                        is TeamOpComponent.Delete -> aOut += ca
                        else -> Unit
                    }
                    ia++; offA = 0
                }
                else -> {
                    val n = minOf(lengthOf(ca), lengthOf(cb))
                    when {
                        ca is TeamOpComponent.Retain && cb is TeamOpComponent.Retain -> {
                            aOut += TeamOpComponent.Retain(n); bOut += TeamOpComponent.Retain(n)
                        }
                        ca is TeamOpComponent.Delete && cb is TeamOpComponent.Retain ->
                            aOut += TeamOpComponent.Delete(n)
                        ca is TeamOpComponent.Retain && cb is TeamOpComponent.Delete ->
                            bOut += TeamOpComponent.Delete(n)
                        else -> Unit // delete/delete: gone once, emit nothing
                    }
                    offA += n; offB += n
                    if (offA >= lengthOf(a.components[ia])) { ia++; offA = 0 }
                    if (offB >= lengthOf(b.components[ib])) { ib++; offB = 0 }
                }
            }
        }
        return op(a.author, aOut) to op(b.author, bOut)
    }

    /**
     * Rebase a pending (unacknowledged / offline) op over remote ops that
     * landed first, in server order. Returns (pending rebased onto the newest
     * base, remote ops transformed for immediate local application).
     */
    fun rebase(pending: TeamTextOp, remote: List<TeamTextOp>): Pair<TeamTextOp, List<TeamTextOp>> {
        var p = pending
        val forLocal = mutableListOf<TeamTextOp>()
        for (r in remote) {
            val (pAfterR, rAfterP) = transform(p, r)
            p = pAfterR
            forLocal += rAfterP
        }
        return p to forLocal
    }

    /**
     * The edit that turns [old] into [new], as one op (common prefix/suffix).
     * A typing burst, a paste and a format all arrive as one document change,
     * so one region is the honest unit; the offline queue re-diffs its base
     * snapshot against the current text instead of accumulating point-ops.
     */
    fun diff(old: String, new: String, author: String): TeamTextOp {
        if (old == new) return TeamTextOp(author, emptyList())
        var prefix = 0
        val maxPrefix = minOf(old.length, new.length)
        while (prefix < maxPrefix && old[prefix] == new[prefix]) prefix++
        var suffix = 0
        while (suffix < minOf(old.length, new.length) - prefix &&
            old[old.length - 1 - suffix] == new[new.length - 1 - suffix]
        ) suffix++
        val comps = mutableListOf<TeamOpComponent>()
        if (prefix > 0) comps += TeamOpComponent.Retain(prefix)
        val deleted = old.length - prefix - suffix
        if (deleted > 0) comps += TeamOpComponent.Delete(deleted)
        val inserted = new.substring(prefix, new.length - suffix)
        if (inserted.isNotEmpty()) comps += TeamOpComponent.Insert(inserted)
        return op(author, comps)
    }

    /** Stable presence color per account, same on every device. */
    fun colorFor(userId: String): String {
        val palette = listOf(
            "#7C4DFF", "#00BFA5", "#FF6D00", "#2962FF",
            "#C51162", "#00B8D4", "#64DD17", "#FFD600",
            "#AA00FF", "#0091EA", "#FF3D00", "#00C853",
        )
        var hash = 0
        for (ch in userId) hash = hash * 31 + ch.code
        return palette[((hash % palette.size) + palette.size) % palette.size]
    }
}

/**
 * One file's offline queue. While disconnected the local text keeps changing;
 * the queue holds the base snapshot it diverged from, so the pending op is
 * always `diff(base, current)` — one op, however many edits happened offline.
 * On reconnect, remote ops rebase that pending op (merge), and the result
 * submits against the new base version. Pure state; persistence is the host's.
 */
class TeamOfflineQueue(
    var baseVersion: Long,
    var baseText: String,
) {
    /** The pending op for [currentText], or null when nothing diverged. */
    fun pendingOp(currentText: String, author: String): TeamTextOp? =
        TeamOt.diff(baseText, currentText, author).takeUnless { it.isEmpty }

    /**
     * Remote ops landed while offline. Returns (merged local text, rebased
     * pending op to submit against [newBaseVersion] — null if the merge
     * already contains everything local).
     */
    fun onReconnect(
        currentText: String,
        remote: List<TeamTextOp>,
        newBaseVersion: Long,
        author: String,
    ): Pair<String, TeamTextOp?> {
        val pending = TeamOt.diff(baseText, currentText, author)
        val (rebased, forLocal) = TeamOt.rebase(pending, remote)
        var merged = currentText
        for (op in forLocal) merged = TeamOt.apply(merged, op)
        // The new base is the server text: base + remote, before our pending.
        var serverText = baseText
        for (op in remote) serverText = TeamOt.apply(serverText, op)
        baseText = serverText
        baseVersion = newBaseVersion
        return merged to rebased.takeUnless { it.isEmpty }
    }

    /** The server accepted our op; [acceptedText] at [newVersion] is the base. */
    fun onAccepted(acceptedText: String, newVersion: Long) {
        baseText = acceptedText
        baseVersion = newVersion
    }
}
