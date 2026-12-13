package dev.ide.store.impl.platform

import dev.ide.store.CollabFileEvent
import dev.ide.store.CollabPresence
import dev.ide.store.CollabRealtimeSession
import dev.ide.store.CollabRealtimeState
import dev.ide.store.CollabTextOp
import dev.ide.store.impl.CollabRealtimeClient

internal actual fun createCollabRealtimeSession(
    supabaseUrl: String,
    apiKey: String,
    projectId: String,
    selfUserId: String,
    token: () -> String?,
    onOp: (CollabTextOp) -> Unit,
    onCursor: (CollabPresence) -> Unit,
    onPresence: (List<CollabPresence>) -> Unit,
    onFileEvent: (CollabFileEvent) -> Unit,
    onState: (CollabRealtimeState) -> Unit,
): CollabRealtimeSession? = CollabRealtimeClient(
    supabaseUrl = supabaseUrl,
    apiKey = apiKey,
    projectId = projectId,
    selfUserId = selfUserId,
    token = token,
    onOp = onOp,
    onCursor = onCursor,
    onPresence = onPresence,
    onFileEvent = onFileEvent,
    onState = { state ->
        onState(
            when (state) {
                CollabRealtimeClient.State.CONNECTING -> CollabRealtimeState.CONNECTING
                CollabRealtimeClient.State.CONNECTED -> CollabRealtimeState.CONNECTED
                CollabRealtimeClient.State.OFFLINE -> CollabRealtimeState.OFFLINE
                CollabRealtimeClient.State.CLOSED -> CollabRealtimeState.CLOSED
            },
        )
    },
).start()
