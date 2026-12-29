package dev.ide.store

/**
 * The Preview Match contract: two players race to rebuild the same Compose
 * screen, first to a 95% match wins.
 *
 * These types mirror what the `preview_match_*` RPCs return
 * (supabase/migrations/023_preview_match.sql). One json document per call, so
 * a screen is one round trip, exactly like the daily challenge beside it: it
 * shares the store's session, the same Supabase project and the same sign-in,
 * which is why it lives in this module rather than its own.
 *
 * Nothing here knows about Supabase. `store-impl` supplies the transport.
 */

/** How a race is being played. Only [RANKED] moves a rating. */
enum class PreviewMatchMode(val wire: String) {
    RANKED("ranked"), FRIEND("friend"), GHOST("ghost");

    companion object {
        fun of(raw: String?): PreviewMatchMode = entries.firstOrNull { it.wire == raw } ?: RANKED
    }
}

enum class PreviewMatchStatus(val wire: String) {
    WAITING("waiting"), ACTIVE("active"), FINISHED("finished"),
    ABANDONED("abandoned"), CANCELLED("cancelled");

    companion object {
        fun of(raw: String?): PreviewMatchStatus = entries.firstOrNull { it.wire == raw } ?: WAITING
    }
}

/** One point of a recorded run: [pct] match at [tMs] into the round. */
data class PreviewMatchSample(val tMs: Long, val pct: Double)

/** A recorded real-player run, raced when nobody is queueing. */
data class PreviewMatchGhost(
    val samples: List<PreviewMatchSample> = emptyList(),
    val durationMs: Long = 0,
    val finalPct: Double = 0.0,
) {
    /** The recorded match percentage [elapsedMs] into the race. */
    fun pctAt(elapsedMs: Long): Double {
        if (samples.isEmpty()) return 0.0
        if (elapsedMs <= samples.first().tMs) return samples.first().pct
        if (elapsedMs >= samples.last().tMs) return samples.last().pct
        val next = samples.first { it.tMs >= elapsedMs }
        val prev = samples.last { it.tMs < elapsedMs }
        val span = (next.tMs - prev.tMs).coerceAtLeast(1)
        return prev.pct + (next.pct - prev.pct) * (elapsedMs - prev.tMs).toDouble() / span
    }
}

/** The signed-in player's rating and record. [rank] is the server's band name. */
data class PreviewMatchProfile(
    val rating: Int = 1200,
    val rank: String = "bronze",
    val wins: Int = 0,
    val losses: Int = 0,
    val draws: Int = 0,
    val matches: Int = 0,
)

/**
 * One race as the server sees it, from the caller's side: [yourPct] is always
 * the caller's, whoever hosts. [winner] is "you", "opponent" or "draw" once
 * [status] is finished, and null before. Times are ISO strings as sent;
 * [serverNow] lets the client correct its clock against [endsAt].
 */
data class PreviewMatch(
    val id: String,
    val mode: PreviewMatchMode = PreviewMatchMode.RANKED,
    val status: PreviewMatchStatus = PreviewMatchStatus.WAITING,
    val difficulty: Int = 1,
    val round: Int = 1,
    val targetId: String = "",
    val youAreHost: Boolean = true,
    val opponentHandle: String? = null,
    val yourPct: Double = 0.0,
    val opponentPct: Double = 0.0,
    val winner: String? = null,
    val finishReason: String? = null,
    val ratingDelta: Int? = null,
    val startedAt: String? = null,
    val endsAt: String? = null,
    val serverNow: String? = null,
    val ghost: PreviewMatchGhost? = null,
)

/** Where matchmaking stands: still searching, paired, or not queueing. */
data class PreviewMatchQueueState(
    val state: String = "idle",
    val waitedSeconds: Int = 0,
    val ghostAvailable: Boolean = false,
    val match: PreviewMatch? = null,
)

/** A friend invitation: the 6-character [code] to share, and its waiting room. */
data class PreviewMatchInvite(val code: String, val match: PreviewMatch)

/**
 * The Preview Match port. Every call needs the store account: the server
 * refuses anonymous play, so a signed-out caller is told to sign in rather
 * than shown a race that cannot be recorded. Solo practice is local and does
 * not come through here.
 */
interface PreviewMatchService {
    fun previewMatchAvailable(): Boolean = false

    fun me(): StoreResult<PreviewMatchProfile> =
        StoreResult.Unavailable("Preview Match is not configured in this build")

    /** Joins the ranked queue at [difficulty] (1..3), or pairs at once. */
    fun enqueue(difficulty: Int): StoreResult<PreviewMatchQueueState> =
        StoreResult.Unavailable("Preview Match is not configured in this build")

    /**
     * Polled while searching. After a short wait with no opponent the server
     * starts a race against a recorded run instead, when one exists.
     */
    fun poll(): StoreResult<PreviewMatchQueueState> =
        StoreResult.Unavailable("Preview Match is not configured in this build")

    fun cancelQueue(): StoreResult<Unit> =
        StoreResult.Unavailable("Preview Match is not configured in this build")

    /** Starts a ghost race now, without queueing first. */
    fun startGhost(difficulty: Int): StoreResult<PreviewMatch> =
        StoreResult.Unavailable("Preview Match is not configured in this build")

    fun createFriend(): StoreResult<PreviewMatchInvite> =
        StoreResult.Unavailable("Preview Match is not configured in this build")

    fun joinFriend(code: String): StoreResult<PreviewMatch> =
        StoreResult.Unavailable("Preview Match is not configured in this build")

    /** The match as it stands; also the heartbeat that keeps a player present. */
    fun state(matchId: String): StoreResult<PreviewMatch> =
        StoreResult.Unavailable("Preview Match is not configured in this build")

    /** Reports the caller's live match percentage; reaching 95 finishes. */
    fun progress(matchId: String, pct: Double): StoreResult<PreviewMatch> =
        StoreResult.Unavailable("Preview Match is not configured in this build")

    /**
     * The explicit finish claim, with the run's [samples] so a win against a
     * person can be kept as a ghost for whoever queues next.
     */
    fun finish(matchId: String, pct: Double, samples: List<PreviewMatchSample>): StoreResult<PreviewMatch> =
        StoreResult.Unavailable("Preview Match is not configured in this build")

    /** The next friend round; difficulty steps up as rounds accumulate. */
    fun rematch(matchId: String, round: Int): StoreResult<PreviewMatch> =
        StoreResult.Unavailable("Preview Match is not configured in this build")

    fun leave(matchId: String): StoreResult<Unit> =
        StoreResult.Unavailable("Preview Match is not configured in this build")

    object Unsupported : PreviewMatchService
}
