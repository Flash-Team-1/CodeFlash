package dev.ide.store.impl

import dev.ide.platform.JsonReader
import dev.ide.platform.JsonWriter
import dev.ide.store.PreviewMatch
import dev.ide.store.PreviewMatchGhost
import dev.ide.store.PreviewMatchInvite
import dev.ide.store.PreviewMatchMode
import dev.ide.store.PreviewMatchProfile
import dev.ide.store.PreviewMatchQueueState
import dev.ide.store.PreviewMatchSample
import dev.ide.store.PreviewMatchService
import dev.ide.store.PreviewMatchStatus
import dev.ide.store.StoreResult
import dev.ide.store.impl.SupabaseAiCreditsService.Companion.aiCreditsSession
import dev.ide.store.impl.platform.StoreHttp

/**
 * The Preview Match transport: the `preview_match_*` RPCs
 * (supabase/migrations/023_preview_match.sql), which are `security definer`
 * and decide pairing, finishes and ratings in their own bodies, so a client
 * can only ever report its own progress inside the bounds they check.
 *
 * Everything is POST, matching the rest of the store. Live opponent progress
 * is polled through [state] rather than a realtime socket: the store has no
 * websocket client, and a 1-2s poll is what the daily challenge's surfaces
 * already live with. The migration authorises the per-match realtime topic
 * for participants, so a socket can replace the poll without a schema change.
 *
 * Until the migration is applied to the live project these RPCs answer 404;
 * that is reported as [StoreResult.Unavailable] with a plain reason, never as
 * a lost match, so the screen can say the server half is not up yet and offer
 * solo practice instead.
 */
class SupabasePreviewMatchService(
    url: String,
    private val apiKey: String,
    /** The session's owner, for the signed-in user's access token. */
    private val accounts: AiCreditsSession,
    connectTimeoutMs: Int = 10_000,
    readTimeoutMs: Int = 15_000,
) : PreviewMatchService {

    /** Over the account service in this process, which owns the session. */
    constructor(
        url: String,
        apiKey: String,
        accounts: SupabaseAccountService,
        connectTimeoutMs: Int = 10_000,
        readTimeoutMs: Int = 15_000,
    ) : this(url, apiKey, accounts.aiCreditsSession(), connectTimeoutMs, readTimeoutMs)

    private val http = StoreHttp(connectTimeoutMs, readTimeoutMs)
    private val base = url.trimEnd('/')
    private val configured = url.isNotBlank() && apiKey.isNotBlank()

    override fun previewMatchAvailable(): Boolean = configured

    override fun me(): StoreResult<PreviewMatchProfile> =
        rpc("preview_match_me", "{}").flatMap { root ->
            if (!JsonReader.bool(root, "ok")) return@flatMap refused(root)
            StoreResult.Ok(
                PreviewMatchProfile(
                    rating = JsonReader.int(root, "rating", 1200),
                    rank = JsonReader.str(root, "rank") ?: "bronze",
                    wins = JsonReader.int(root, "wins"),
                    losses = JsonReader.int(root, "losses"),
                    draws = JsonReader.int(root, "draws"),
                    matches = JsonReader.int(root, "matches"),
                ),
            )
        }

    override fun enqueue(difficulty: Int): StoreResult<PreviewMatchQueueState> =
        rpc("preview_match_enqueue", JsonWriter.obj("p_difficulty" to difficulty.coerceIn(1, 3)))
            .flatMap { queueState(it) }

    override fun poll(): StoreResult<PreviewMatchQueueState> =
        rpc("preview_match_poll", "{}").flatMap { queueState(it) }

    override fun cancelQueue(): StoreResult<Unit> =
        rpc("preview_match_cancel_queue", "{}").map { }

    override fun startGhost(difficulty: Int): StoreResult<PreviewMatch> =
        rpc("preview_match_start_ghost", JsonWriter.obj("p_difficulty" to difficulty.coerceIn(1, 3)))
            .flatMap { matchOf(it) }

    override fun createFriend(): StoreResult<PreviewMatchInvite> =
        rpc("preview_match_create_friend", "{}").flatMap { root ->
            val code = JsonReader.str(root, "code")
            val match = parseMatch(JsonReader.obj(root)?.get("match"))
            if (!JsonReader.bool(root, "ok") || code == null || match == null) refused(root)
            else StoreResult.Ok(PreviewMatchInvite(code, match))
        }

    override fun joinFriend(code: String): StoreResult<PreviewMatch> =
        rpc("preview_match_join_friend", JsonWriter.obj("p_code" to code.trim().uppercase()))
            .flatMap { matchOf(it) }

    override fun state(matchId: String): StoreResult<PreviewMatch> =
        rpc("preview_match_state", JsonWriter.obj("p_match" to matchId)).flatMap { matchOf(it) }

    override fun progress(matchId: String, pct: Double): StoreResult<PreviewMatch> =
        rpc(
            "preview_match_progress",
            JsonWriter.obj("p_match" to matchId, "p_pct" to pct.coerceIn(0.0, 100.0)),
        ).flatMap { matchOf(it) }

    override fun finish(
        matchId: String,
        pct: Double,
        samples: List<PreviewMatchSample>,
    ): StoreResult<PreviewMatch> =
        rpc(
            "preview_match_finish",
            JsonWriter.obj(
                "p_match" to matchId,
                "p_pct" to pct.coerceIn(0.0, 100.0),
                "p_samples" to samples.map { mapOf("t" to it.tMs, "pct" to it.pct) },
            ),
        ).flatMap { matchOf(it) }

    override fun rematch(matchId: String, round: Int): StoreResult<PreviewMatch> =
        rpc(
            "preview_match_rematch",
            JsonWriter.obj("p_match" to matchId, "p_round" to round),
        ).flatMap { matchOf(it) }

    override fun leave(matchId: String): StoreResult<Unit> =
        rpc("preview_match_leave", JsonWriter.obj("p_match" to matchId)).map { }

    // -------------------------------------------------------------------------------------------------

    private fun queueState(root: Any?): StoreResult<PreviewMatchQueueState> {
        if (!JsonReader.bool(root, "ok")) return refused(root)
        return StoreResult.Ok(
            PreviewMatchQueueState(
                state = JsonReader.str(root, "state") ?: "idle",
                waitedSeconds = JsonReader.int(root, "waitedSeconds"),
                ghostAvailable = JsonReader.bool(root, "ghostAvailable"),
                match = parseMatch(JsonReader.obj(root)?.get("match")),
            ),
        )
    }

    private fun matchOf(root: Any?): StoreResult<PreviewMatch> {
        val match = parseMatch(JsonReader.obj(root)?.get("match"))
        return if (JsonReader.bool(root, "ok") && match != null) {
            StoreResult.Ok(match)
        } else if (match != null) {
            // A refusal that still carries the match (a finish claim below the
            // line) is the match, not an error: the race is still running.
            StoreResult.Ok(match)
        } else {
            refused(root)
        }
    }

    /** The server's refusal reasons, as sentences a player can act on. */
    private fun <T> refused(root: Any?): StoreResult<T> = StoreResult.Failed(
        when (JsonReader.str(root, "reason")) {
            "auth" -> "Sign in with your store account to play Preview Match."
            "bad_code" -> "That code did not match a waiting friend match."
            "own_code" -> "That is your own code. Share it with a friend instead."
            "already_started" -> "That match has already started."
            "no_recording" -> "No recorded run is available for this difficulty yet."
            "too_fast" -> "That finish was faster than a real run can be, so it was not recorded."
            "bad_samples", "bad_pct" -> "That result could not be verified, so it was not recorded."
            "not_found" -> "That match is no longer available."
            "not_finished" -> "The round is still running."
            else -> "Preview Match could not do that just now."
        },
    )

    private fun parseMatch(root: Any?): PreviewMatch? {
        val id = JsonReader.str(root, "id") ?: return null
        return PreviewMatch(
            id = id,
            mode = PreviewMatchMode.of(JsonReader.str(root, "mode")),
            status = PreviewMatchStatus.of(JsonReader.str(root, "status")),
            difficulty = JsonReader.int(root, "difficulty", 1),
            round = JsonReader.int(root, "round", 1),
            targetId = JsonReader.str(root, "targetId").orEmpty(),
            youAreHost = JsonReader.bool(root, "youAreHost", true),
            opponentHandle = JsonReader.str(root, "opponentHandle"),
            yourPct = JsonReader.float(root, "yourPct")?.toDouble() ?: 0.0,
            opponentPct = JsonReader.float(root, "opponentPct")?.toDouble() ?: 0.0,
            winner = JsonReader.str(root, "winner"),
            finishReason = JsonReader.str(root, "finishReason"),
            ratingDelta = JsonReader.obj(root)?.get("ratingDelta")?.let { JsonReader.int(root, "ratingDelta") },
            startedAt = JsonReader.str(root, "startedAt"),
            endsAt = JsonReader.str(root, "endsAt"),
            serverNow = JsonReader.str(root, "serverNow"),
            ghost = parseGhost(JsonReader.obj(root)?.get("ghost")),
        )
    }

    private fun parseGhost(root: Any?): PreviewMatchGhost? {
        if (JsonReader.obj(root) == null) return null
        return PreviewMatchGhost(
            samples = JsonReader.arr(JsonReader.obj(root)?.get("samples")).map {
                PreviewMatchSample(
                    tMs = JsonReader.long(it, "t"),
                    pct = JsonReader.float(it, "pct")?.toDouble() ?: 0.0,
                )
            },
            durationMs = JsonReader.long(root, "durationMs"),
            finalPct = JsonReader.float(root, "finalPct")?.toDouble() ?: 0.0,
        )
    }

    private fun rpc(name: String, body: String): StoreResult<Any?> {
        if (!configured) return StoreResult.Unavailable("Preview Match is not configured in this build")
        val token = accounts.bearer()
            ?: return StoreResult.Failed("Sign in with your store account to play Preview Match.")
        val first = send(name, body, token)
        // A race outlives an access token often enough that one refresh-and-retry
        // is the difference between a result and a spurious sign-in prompt.
        if (first is StoreResult.Failed && first.status == 401) {
            val fresh = accounts.reauthorize(token) ?: return first
            return send(name, body, fresh)
        }
        return first
    }

    private fun send(name: String, body: String, token: String): StoreResult<Any?> {
        val r = http.request(
            method = "POST",
            url = "$base/rest/v1/rpc/$name",
            headers = mapOf(
                "Content-Type" to "application/json",
                "apikey" to apiKey,
                "Authorization" to "Bearer $token",
            ),
            body = body,
        )
        if (r.error != null) return StoreResult.Unavailable(r.error)
        // 404 is PostgREST for "no such function": the migration has not been
        // applied to this project yet. That is an unavailable server half, not
        // a failure of the player's, and the screen says so.
        if (r.status == 404) {
            return StoreResult.Unavailable("Preview Match is not available on the server yet")
        }
        if (r.status !in 200..299) return StoreResult.Failed("$name failed", r.status)
        return StoreResult.Ok(JsonReader.parseOrNull(r.body))
    }
}

private inline fun <T, R> StoreResult<T>.map(transform: (T) -> R): StoreResult<R> = when (this) {
    is StoreResult.Ok -> StoreResult.Ok(transform(value))
    is StoreResult.Unavailable -> StoreResult.Unavailable(reason)
    is StoreResult.Failed -> StoreResult.Failed(message, status)
}

private inline fun <T, R> StoreResult<T>.flatMap(transform: (T) -> StoreResult<R>): StoreResult<R> = when (this) {
    is StoreResult.Ok -> transform(value)
    is StoreResult.Unavailable -> StoreResult.Unavailable(reason)
    is StoreResult.Failed -> StoreResult.Failed(message, status)
}
