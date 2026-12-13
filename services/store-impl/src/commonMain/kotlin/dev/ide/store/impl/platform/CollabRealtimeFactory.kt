package dev.ide.store.impl.platform

import dev.ide.store.CollabFileEvent
import dev.ide.store.CollabPresence
import dev.ide.store.CollabRealtimeSession
import dev.ide.store.CollabRealtimeState
import dev.ide.store.CollabTextOp

/** Platform realtime transport for collaboration rooms; null where unsupported (iOS). */
internal expect fun createCollabRealtimeSession(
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
): CollabRealtimeSession?
