package dev.ide.store.impl

import com.sun.net.httpserver.HttpServer
import dev.ide.store.PreviewMatchMode
import dev.ide.store.PreviewMatchSample
import dev.ide.store.PreviewMatchStatus
import dev.ide.store.StoreResult
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.Collections
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The Preview Match transport against a stub PostgREST: the RPC names and
 * bodies the migration defines, the match document parsed back, a refusal
 * reason turned into words, and a 404 (migration not applied yet) reported
 * as unavailable rather than as a lost match.
 */
class SupabasePreviewMatchServiceTest {

    private lateinit var server: HttpServer
    private val paths = Collections.synchronizedList(mutableListOf<String>())
    private val bodies = Collections.synchronizedList(mutableListOf<String>())
    @Volatile private var answer: Pair<Int, String> = 200 to "{}"

    @BeforeTest
    fun start() {
        server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
        server.createContext("/rest/v1/rpc/") { ex ->
            paths += ex.requestURI.path
            bodies += ex.requestBody.use { String(it.readBytes()) }
            val bytes = answer.second.toByteArray()
            ex.sendResponseHeaders(answer.first, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        server.start()
    }

    @AfterTest
    fun stop() = server.stop(0)

    private fun service() = SupabasePreviewMatchService(
        url = "http://${server.address.hostString}:${server.address.port}",
        apiKey = "k",
        accounts = SignedIn,
    )

    @Test
    fun enqueuePairsAndParsesTheMatch() {
        answer = 200 to """
            {"ok":true,"state":"matched","match":{
              "id":"m-1","mode":"ranked","status":"active","difficulty":2,"round":1,
              "targetId":"pm-flight-card","youAreHost":false,"opponentHandle":"nour",
              "yourPct":12.5,"opponentPct":30,"winner":null,"finishReason":null,
              "ratingDelta":null,"startedAt":"2026-12-29T00:00:00Z",
              "endsAt":"2026-12-29T00:06:00Z","serverNow":"2026-12-29T00:00:05Z","ghost":null}}
        """.trimIndent()
        val result = service().enqueue(2)
        assertTrue(result is StoreResult.Ok)
        val match = (result as StoreResult.Ok).value.match!!
        assertEquals("pm-flight-card", match.targetId)
        assertEquals(PreviewMatchMode.RANKED, match.mode)
        assertEquals(PreviewMatchStatus.ACTIVE, match.status)
        assertEquals(12.5, match.yourPct)
        assertEquals(listOf("/rest/v1/rpc/preview_match_enqueue"), paths.toList())
        assertEquals(listOf("""{"p_difficulty":2}"""), bodies.toList())
    }

    @Test
    fun finishSendsTheRunSamples() {
        answer = 200 to """
            {"ok":true,"match":{"id":"m-1","mode":"friend","status":"finished",
              "difficulty":1,"round":1,"targetId":"pm-profile-card","youAreHost":true,
              "yourPct":96,"opponentPct":70,"winner":"you","finishReason":"reached_95"}}
        """.trimIndent()
        val result = service().finish(
            "m-1", 96.0,
            listOf(PreviewMatchSample(0, 0.0), PreviewMatchSample(30_000, 96.0)),
        )
        assertTrue(result is StoreResult.Ok)
        assertEquals("you", (result as StoreResult.Ok).value.winner)
        assertEquals(
            listOf("""{"p_match":"m-1","p_pct":96,"p_samples":[{"t":0,"pct":0},{"t":30000,"pct":96}]}"""),
            bodies.toList(),
        )
    }

    @Test
    fun aRefusalReasonBecomesWords() {
        answer = 200 to """{"ok":false,"reason":"bad_code"}"""
        val result = service().joinFriend("abc123")
        assertTrue(result is StoreResult.Failed)
        assertTrue((result as StoreResult.Failed).message.contains("code"))
        assertEquals(listOf("""{"p_code":"ABC123"}"""), bodies.toList())
    }

    @Test
    fun aMissingMigrationIsUnavailableNotAFailure() {
        answer = 404 to """{"code":"PGRST202","message":"function not found"}"""
        val result = service().me()
        assertTrue(result is StoreResult.Unavailable)
    }

    @Test
    fun signedOutNeverReachesTheServer() {
        val signedOut = SupabasePreviewMatchService(
            url = "http://${server.address.hostString}:${server.address.port}",
            apiKey = "k",
            accounts = SignedOut,
        )
        val result = signedOut.me()
        assertTrue(result is StoreResult.Failed)
        assertTrue(paths.isEmpty())
    }

    private object SignedIn : AiCreditsSession {
        override fun authAvailable(): Boolean = true
        override fun hasStoredSession(): Boolean = true
        override fun bearer(): String = "token"
        override fun reauthorize(stale: String?): String? = null
    }

    private object SignedOut : AiCreditsSession {
        override fun authAvailable(): Boolean = true
        override fun hasStoredSession(): Boolean = false
        override fun bearer(): String? = null
        override fun reauthorize(stale: String?): String? = null
    }
}
