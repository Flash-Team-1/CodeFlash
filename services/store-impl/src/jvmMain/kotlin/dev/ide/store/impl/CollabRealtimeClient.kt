package dev.ide.store.impl

import dev.ide.platform.JsonReader
import dev.ide.platform.JsonWriter
import dev.ide.store.CollabFileEvent
import dev.ide.store.CollabFileEventKind
import dev.ide.store.CollabPresence
import dev.ide.store.CollabRealtimeSession
import dev.ide.store.CollabTextOp
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

/**
 * Live collaboration transport: one Supabase Realtime private channel per shared project
 * (`collab:<project_id>`, authorized by the realtime.messages policies in migration 020).
 *
 * Broadcast carries document ops, cursor moves and file events; Presence carries who is in
 * the project/file. Durability is not this client's job: every op is also appended to the
 * server op log through [SupabaseCollabService.appendOp], and reconnect resync reads
 * `opsSince`. Ops sent while offline queue here (bounded) and flush on reconnect; the
 * session layer dedupes by opId, so a flushed echo never double-applies.
 *
 * Phoenix protocol vsn 1.0.0 (object frames). JVM + ART (OkHttp); iOS reports unavailable.
 */
class CollabRealtimeClient(
    supabaseUrl: String,
    private val apiKey: String,
    private val projectId: String,
    private val selfUserId: String,
    private val token: () -> String?,
    private val onOp: (CollabTextOp) -> Unit = {},
    private val onCursor: (CollabPresence) -> Unit = {},
    private val onPresence: (List<CollabPresence>) -> Unit = {},
    private val onFileEvent: (CollabFileEvent) -> Unit = {},
    private val onState: (State) -> Unit = {},
    private val http: OkHttpClient = OkHttpClient.Builder()
        .pingInterval(25, TimeUnit.SECONDS)
        .build(),
) : CollabRealtimeSession {

    enum class State { CONNECTING, CONNECTED, OFFLINE, CLOSED }

    private val base = supabaseUrl.trimEnd('/')
    private val topic = "realtime:collab:$projectId"
    private val scheduler = Executors.newSingleThreadScheduledExecutor { r ->
        Thread(r, "collab-realtime").apply { isDaemon = true }
    }
    private val refSeq = AtomicLong(0)
    private val offlineQueue = ConcurrentLinkedQueue<String>()
    private val presenceByUser = LinkedHashMap<String, CollabPresence>()

    @Volatile private var socket: WebSocket? = null
    @Volatile private var joined = false
    @Volatile private var closed = false
    @Volatile private var retry: ScheduledFuture<*>? = null
    @Volatile private var heartbeat: ScheduledFuture<*>? = null
    private var retryDelayMs = FIRST_RETRY_MS
    private var myPresence: CollabPresence? = null

    @Volatile var state: State = State.OFFLINE
        private set

    fun start(): CollabRealtimeClient {
        scheduler.execute(::connect)
        return this
    }

    override fun close() {
        closed = true
        retry?.cancel(false)
        heartbeat?.cancel(false)
        runCatching {
            socket?.send(frame(topic, "phx_leave", emptyMap()))
            socket?.close(1000, "closed")
        }
        socket = null
        joined = false
        scheduler.shutdownNow()
        publish(State.CLOSED)
    }

    /** Broadcast one document op to the room (echo-suppressed server-side with self=false). */
    override fun sendOp(op: CollabTextOp) {
        broadcast("op", opPayload(op))
    }

    override fun sendCursor(presence: CollabPresence) {
        broadcast("cursor", presencePayload(presence))
    }

    override fun sendFileEvent(event: CollabFileEvent) {
        broadcast(
            "file_event",
            mapOf(
                "id" to event.id, "kind" to event.kind.wire, "file_path" to event.filePath,
                "new_path" to event.newPath, "author_id" to event.authorId,
                "author_handle" to event.authorHandle, "author_name" to event.authorName,
                "author_avatar_url" to event.authorAvatarUrl, "created_at_ms" to event.createdAtMs,
            ),
        )
    }

    /** Publish/refresh my presence (file + cursor). Re-sent automatically after reconnect. */
    override fun trackPresence(presence: CollabPresence) {
        myPresence = presence
        val ws = socket
        if (ws == null || !joined) return
        ws.send(
            frame(
                topic, "presence",
                mapOf("type" to "presence", "event" to "track", "payload" to presencePayload(presence)),
            ),
        )
    }

    private fun broadcast(event: String, payload: Map<String, Any?>) {
        val text = frame(
            topic, "broadcast",
            mapOf("type" to "broadcast", "event" to event, "payload" to payload),
        )
        val ws = socket
        if (ws == null || !joined || !ws.send(text)) {
            // Bounded offline queue: typing through a dropout still syncs on reconnect,
            // and the op log append (separate path) remains the durable record.
            if (offlineQueue.size < MAX_OFFLINE_FRAMES) offlineQueue += text
        }
    }

    private fun publish(next: State) {
        if (state == next) return
        state = next
        runCatching { onState(next) }
    }

    private fun connect() {
        if (closed) return
        val accessToken = token()
        if (accessToken.isNullOrBlank()) {
            publish(State.OFFLINE)
            scheduleRetry(SLOW_RETRY_MS)
            return
        }
        publish(State.CONNECTING)
        val wsBase = base.replaceFirst("https://", "wss://").replaceFirst("http://", "ws://")
        val request = Request.Builder()
            .url("$wsBase/realtime/v1/websocket?apikey=$apiKey&vsn=1.0.0")
            .header("Authorization", "Bearer $accessToken")
            .build()
        socket = http.newWebSocket(request, Listener(accessToken))
    }

    private fun scheduleRetry(afterMs: Long) {
        if (closed) return
        retry?.cancel(false)
        retry = runCatching { scheduler.schedule(::connect, afterMs, TimeUnit.MILLISECONDS) }.getOrNull()
    }

    private fun frame(topic: String, event: String, payload: Map<String, Any?>): String =
        JsonWriter.obj(
            "topic" to topic,
            "event" to event,
            "payload" to payload,
            "ref" to refSeq.incrementAndGet().toString(),
        )

    private inner class Listener(private val accessToken: String) : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            webSocket.send(
                frame(
                    topic, "phx_join",
                    mapOf(
                        "config" to mapOf(
                            "broadcast" to mapOf("self" to false, "ack" to false),
                            "presence" to mapOf("key" to selfUserId),
                            "private" to true,
                        ),
                        "access_token" to accessToken,
                    ),
                ),
            )
            heartbeat?.cancel(false)
            heartbeat = scheduler.scheduleWithFixedDelay({
                runCatching { webSocket.send(frame("phoenix", "heartbeat", emptyMap())) }
            }, 25, 25, TimeUnit.SECONDS)
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            val root = JsonReader.parseOrNull(text) ?: return
            val event = JsonReader.str(root, "event") ?: return
            val payload = JsonReader.obj(root)?.get("payload")
            when (event) {
                "phx_reply" -> {
                    val status = JsonReader.str(payload, "status")
                    if (status == "ok" && !joined) {
                        joined = true
                        retryDelayMs = FIRST_RETRY_MS
                        publish(State.CONNECTED)
                        // Flush offline ops, then re-announce presence.
                        while (true) {
                            val queued = offlineQueue.poll() ?: break
                            if (!webSocket.send(queued)) {
                                offlineQueue += queued
                                break
                            }
                        }
                        myPresence?.let { trackPresence(it) }
                    } else if (status == "error") {
                        // Join refused (not a member, or realtime authorization not deployed):
                        // stay offline and retry slowly; durable sync still works over REST.
                        publish(State.OFFLINE)
                        runCatching { webSocket.close(1000, "join refused") }
                    }
                }
                "broadcast" -> handleBroadcast(payload)
                "presence_state" -> handlePresenceState(payload)
                "presence_diff" -> handlePresenceDiff(payload)
                "phx_error", "phx_close" -> dropped(webSocket)
            }
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) = dropped(webSocket)

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) = dropped(webSocket)

        private fun dropped(webSocket: WebSocket) {
            if (socket !== webSocket) return
            socket = null
            joined = false
            heartbeat?.cancel(false)
            if (closed) return
            publish(State.OFFLINE)
            scheduleRetry(retryDelayMs)
            retryDelayMs = (retryDelayMs * 2).coerceAtMost(MAX_RETRY_MS)
        }
    }

    private fun handleBroadcast(payload: Any?) {
        val event = JsonReader.str(payload, "event") ?: return
        val body = JsonReader.obj(payload)?.get("payload") ?: return
        when (event) {
            "op" -> parseOp(body)?.let { runCatching { onOp(it) } }
            "cursor" -> parsePresence(body)?.let { presence ->
                synchronized(presenceByUser) { presenceByUser[presence.userId] = presence }
                runCatching { onCursor(presence) }
            }
            "file_event" -> parseFileEvent(body)?.let { runCatching { onFileEvent(it) } }
        }
    }

    private fun handlePresenceState(payload: Any?) {
        // Phoenix presence_state: { key: { metas: [ {...}, ... ] }, ... }
        val state = JsonReader.obj(payload) ?: return
        synchronized(presenceByUser) {
            presenceByUser.clear()
            for ((key, value) in state) {
                val metas = JsonReader.arr(JsonReader.obj(value)?.get("metas"))
                val meta = metas.firstOrNull() ?: continue
                parsePresence(meta, fallbackUserId = key)?.let { presenceByUser[it.userId] = it }
            }
            runCatching { onPresence(presenceByUser.values.toList()) }
        }
    }

    private fun handlePresenceDiff(payload: Any?) {
        val joins = JsonReader.obj(JsonReader.obj(payload)?.get("joins")).orEmpty()
        val leaves = JsonReader.obj(JsonReader.obj(payload)?.get("leaves")).orEmpty()
        synchronized(presenceByUser) {
            for ((key, value) in joins) {
                val metas = JsonReader.arr(JsonReader.obj(value)?.get("metas"))
                val meta = metas.firstOrNull() ?: continue
                parsePresence(meta, fallbackUserId = key)?.let { presenceByUser[it.userId] = it }
            }
            for (key in leaves.keys) presenceByUser.remove(key)
            runCatching { onPresence(presenceByUser.values.toList()) }
        }
    }

    private fun opPayload(op: CollabTextOp): Map<String, Any?> = mapOf(
        "op_id" to op.opId, "project_id" to op.projectId, "file_path" to op.filePath,
        "author_id" to op.authorId, "author_handle" to op.authorHandle,
        "author_name" to op.authorName, "author_avatar_url" to op.authorAvatarUrl,
        "author_verified" to op.authorVerified, "base_version" to op.baseVersion,
        "version" to op.version, "lamport" to op.lamport,
        "range_start" to op.rangeStart, "range_end" to op.rangeEnd,
        "inserted" to op.inserted, "created_at_ms" to op.createdAtMs,
    )

    private fun presencePayload(p: CollabPresence): Map<String, Any?> = mapOf(
        "user_id" to p.userId, "handle" to p.handle, "display_name" to p.displayName,
        "avatar_url" to p.avatarUrl, "verified" to p.verified, "file_path" to p.filePath,
        "cursor" to p.cursor, "selection_start" to p.selectionStart,
        "selection_end" to p.selectionEnd, "color_index" to p.colorIndex,
        "online_at_ms" to p.onlineAtMs,
    )

    private fun parseOp(body: Any?): CollabTextOp? {
        val obj = JsonReader.obj(body) ?: return null
        return CollabTextOp(
            opId = JsonReader.str(body, "op_id") ?: return null,
            projectId = JsonReader.str(body, "project_id") ?: projectId,
            filePath = JsonReader.str(body, "file_path") ?: return null,
            authorId = JsonReader.str(body, "author_id") ?: "",
            authorHandle = JsonReader.str(body, "author_handle"),
            authorName = JsonReader.str(body, "author_name"),
            authorAvatarUrl = JsonReader.str(body, "author_avatar_url"),
            authorVerified = obj["author_verified"] == true,
            baseVersion = (obj["base_version"] as? Number)?.toLong() ?: 0,
            version = (obj["version"] as? Number)?.toLong() ?: 0,
            lamport = (obj["lamport"] as? Number)?.toLong() ?: 0,
            rangeStart = (obj["range_start"] as? Number)?.toInt() ?: 0,
            rangeEnd = (obj["range_end"] as? Number)?.toInt() ?: 0,
            inserted = JsonReader.str(body, "inserted") ?: "",
            createdAtMs = (obj["created_at_ms"] as? Number)?.toLong() ?: 0,
        )
    }

    private fun parsePresence(body: Any?, fallbackUserId: String? = null): CollabPresence? {
        val obj = JsonReader.obj(body) ?: return null
        val userId = JsonReader.str(body, "user_id") ?: fallbackUserId ?: return null
        return CollabPresence(
            userId = userId,
            handle = JsonReader.str(body, "handle"),
            displayName = JsonReader.str(body, "display_name"),
            avatarUrl = JsonReader.str(body, "avatar_url"),
            verified = obj["verified"] == true,
            filePath = JsonReader.str(body, "file_path"),
            cursor = (obj["cursor"] as? Number)?.toInt() ?: -1,
            selectionStart = (obj["selection_start"] as? Number)?.toInt() ?: -1,
            selectionEnd = (obj["selection_end"] as? Number)?.toInt() ?: -1,
            colorIndex = (obj["color_index"] as? Number)?.toInt()
                ?: dev.ide.store.CollabOps.colorIndexFor(userId),
            onlineAtMs = (obj["online_at_ms"] as? Number)?.toLong() ?: 0,
        )
    }

    private fun parseFileEvent(body: Any?): CollabFileEvent? {
        val obj = JsonReader.obj(body) ?: return null
        return CollabFileEvent(
            id = JsonReader.str(body, "id") ?: return null,
            projectId = projectId,
            kind = CollabFileEventKind.fromWire(JsonReader.str(body, "kind")),
            filePath = JsonReader.str(body, "file_path") ?: return null,
            newPath = JsonReader.str(body, "new_path"),
            authorId = JsonReader.str(body, "author_id") ?: "",
            authorHandle = JsonReader.str(body, "author_handle"),
            authorName = JsonReader.str(body, "author_name"),
            authorAvatarUrl = JsonReader.str(body, "author_avatar_url"),
            createdAtMs = (obj["created_at_ms"] as? Number)?.toLong() ?: 0,
        )
    }

    companion object {
        private const val FIRST_RETRY_MS = 2_000L
        private const val MAX_RETRY_MS = 60_000L
        private const val SLOW_RETRY_MS = 30_000L
        private const val MAX_OFFLINE_FRAMES = 500
    }
}
