package com.ryderdavid.hermes.data.chat

import com.ryderdavid.hermes.core.model.PendingRequest
import com.ryderdavid.hermes.core.model.ToolActivity

/** Transport-neutral turn events; both the socket and SSE paths produce these. */
sealed interface ChatEvent {
    data object MessageStart : ChatEvent
    data class TextDelta(val text: String) : ChatEvent
    /** Seals the current bubble; [text] is its final content if given. */
    data class Interim(val text: String?) : ChatEvent
    data class MessageComplete(val text: String?) : ChatEvent
    data object TurnEnd : ChatEvent
    data class TurnError(val message: String) : ChatEvent
    data class Status(val text: String?) : ChatEvent
    data class Reasoning(val text: String, val replace: Boolean) : ChatEvent
    data class ToolStarted(val tool: ToolActivity) : ChatEvent
    data class ToolUpdated(val id: String, val preview: String?, val purpose: String?) : ChatEvent
    data class ToolFinished(val id: String, val summary: String?, val error: String?, val durationSeconds: Double?) : ChatEvent
    data class Title(val title: String) : ChatEvent
    data class Usage(val used: Long?, val max: Long?) : ChatEvent
    data class Request(val request: PendingRequest) : ChatEvent
    data class RequestCancelled(val wireId: String) : ChatEvent
    data class Notice(val text: String, val isError: Boolean = false) : ChatEvent
    /** The gateway assigned or confirmed the durable session id. */
    data class Bound(val storedSessionId: String) : ChatEvent
    /** A `ui.surface.*` (or `ui.canvas.facts`/`hint`) event, for the chat's surface store. */
    data class Surface(val type: String, val payload: kotlinx.serialization.json.JsonObject) : ChatEvent
}

/** What the person chose on a request card. */
sealed interface RequestAnswer {
    /** once | session | always | deny */
    data class Approval(val choice: String) : RequestAnswer
    data class Clarify(val answers: Map<String, String>) : RequestAnswer
    data class Secret(val value: String?) : RequestAnswer
}

/** A file staged for the next message. */
data class Attachment(val name: String, val mimeType: String, val dataUrl: String, val previewUri: String?)

interface ChatTransport {
    /** Binds to [storedSessionId] (or a new chat) and returns the durable id, if known yet. */
    suspend fun bind(storedSessionId: String?, model: String?): String?
    suspend fun send(text: String, history: List<Pair<String, String>>, attachments: List<Attachment>, model: String?)
    suspend fun interrupt()
    suspend fun answer(request: PendingRequest, answer: RequestAnswer)
    suspend fun setModel(provider: String?, model: String)
    fun events(): kotlinx.coroutines.flow.Flow<ChatEvent>
    /** A session-scoped gateway call (`session_id` added); null when the transport has none (SSE). */
    suspend fun rpc(method: String, params: kotlinx.serialization.json.JsonObject): kotlinx.serialization.json.JsonElement? = null
    fun close()
}
