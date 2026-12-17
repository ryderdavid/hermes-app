package com.ryderdavid.hermes.data.chat

import com.ryderdavid.hermes.core.model.PendingRequest
import com.ryderdavid.hermes.core.model.ToolActivity

/** Transport-neutral turn events; both the socket and SSE paths produce these. */
sealed interface ChatEvent {
    data object MessageStart : ChatEvent
    data class TextDelta(val text: String) : ChatEvent
    /** Seals the current bubble; [text] is its final content if given. */
    data class Interim(val text: String?) : ChatEvent
    data class MessageComplete(val text: String?, val answeredBy: com.ryderdavid.hermes.core.model.AnsweredBy? = null) : ChatEvent
    data object TurnEnd : ChatEvent
    data class TurnError(val message: String) : ChatEvent
    data class Status(val text: String?) : ChatEvent
    data class Reasoning(val text: String, val replace: Boolean) : ChatEvent
    data class ToolStarted(val tool: ToolActivity) : ChatEvent
    data class ToolUpdated(val id: String, val preview: String?, val purpose: String?) : ChatEvent
    data class ToolFinished(val id: String, val summary: String?, val error: String?, val durationSeconds: Double?, val result: String? = null) : ChatEvent
    data class Title(val title: String) : ChatEvent
    data class Usage(val used: Long?, val max: Long?) : ChatEvent
    data class Request(val request: PendingRequest) : ChatEvent
    data class RequestCancelled(val wireId: String) : ChatEvent
    data class Notice(val text: String, val isError: Boolean = false) : ChatEvent
    /** The gateway assigned or confirmed the durable session id. */
    data class Bound(val storedSessionId: String) : ChatEvent
    /** The socket under this chat dropped; a running turn continues on the server. */
    data object Detached : ChatEvent
    /** The chat's session was resumed on a (new) socket: whether a turn still runs there, or how it failed. */
    data class Reattached(val running: Boolean, val error: String?) : ChatEvent
    /**
     * What the gateway's snapshot says about a lost turn: [lost] when the chat is paused behind one
     * (`unknown_execution`), null when it is not. The gateway sends no event when it pauses, so the
     * transport reads this from `session.resume` on every bind and reconnect, and after each send.
     */
    data class Paused(val lost: LostTurn?) : ChatEvent
    /**
     * A thread (background subagent) event of this chat (`subagent.*`, `session.info`), or
     * [SESSION_BOUND] after a bind or resume, carrying the runtime `session_id` and its `info`.
     * The transcript ignores these; the threads controller consumes them.
     */
    data class ThreadSignal(val type: String, val payload: kotlinx.serialization.json.JsonObject) : ChatEvent {
        companion object {
            const val SESSION_BOUND = "client.session_bound"
        }
    }
    /** A `ui.surface.*` (or `ui.canvas.facts`/`hint`) event, for the chat's surface store. */
    data class Surface(val type: String, val payload: kotlinx.serialization.json.JsonObject) : ChatEvent
}

/** The chat's latest gateway bind: its runtime session id (valid on this socket) and `session.info`. */
data class GatewayBinding(val sessionId: String?, val info: kotlinx.serialization.json.JsonElement?, val generation: Int)

/** What the person chose on a request card. */
sealed interface RequestAnswer {
    /** once | session | always | deny */
    data class Approval(val choice: String) : RequestAnswer
    data class Clarify(val answers: Map<String, String>) : RequestAnswer
    data class Secret(val value: String?) : RequestAnswer
    /** bind | switch | allow_once | deny; [chosenProjectId] for bind and switch. */
    data class Scope(val decision: String, val chosenProjectId: String?) : RequestAnswer
}

/** A file staged for the next message. */
data class Attachment(val name: String, val mimeType: String, val dataUrl: String, val previewUri: String?)

interface ChatTransport {
    /** Binds to [storedSessionId] (or a new chat) and returns the durable id, if known yet. */
    suspend fun bind(storedSessionId: String?, model: String?, projectId: String? = null): String?
    suspend fun send(text: String, history: List<Pair<String, String>>, attachments: List<Attachment>, model: String?)
    /** [route] is `quick` or `delegate` for a turn auto-route sends elsewhere; transports without routing ignore it. */
    suspend fun send(text: String, history: List<Pair<String, String>>, attachments: List<Attachment>, model: String?, route: String?) =
        send(text, history, attachments, model)
    suspend fun interrupt()
    /** Injects mid-turn steer guidance without interrupting the running turn (`session.steer`). */
    suspend fun steer(text: String): Boolean = false
    /**
     * Drops [lost] (`prompt.resolve_unknown`, never re-running it); the messages held behind it then
     * run. Throws when the gateway refuses or the transport cannot.
     */
    suspend fun resolveLostTurn(lost: LostTurn): Unit = throw UnsupportedOperationException("This connection cannot discard a lost turn")
    suspend fun answer(request: PendingRequest, answer: RequestAnswer)
    suspend fun setModel(provider: String?, model: String)
    /**
     * As [setModel], re-sent with the gateway's [confirm] token after the owner confirmed a guarded
     * switch (stock `session.mutate` answers `status: confirmation_required` and writes nothing).
     */
    suspend fun setModel(provider: String?, model: String, confirm: kotlinx.serialization.json.JsonElement?) = setModel(provider, model)
    fun events(): kotlinx.coroutines.flow.Flow<ChatEvent>
    /** A session-scoped gateway call (`session_id` added); null when the transport has none (SSE). */
    suspend fun rpc(method: String, params: kotlinx.serialization.json.JsonObject): kotlinx.serialization.json.JsonElement? = null
    /** As [rpc], waiting up to [timeoutMs] for calls that run a model. */
    suspend fun rpc(method: String, params: kotlinx.serialization.json.JsonObject, timeoutMs: Long): kotlinx.serialization.json.JsonElement? = rpc(method, params)
    /** True when the transport can copy a chat into a new one ([branch]). */
    val supportsBranching: Boolean get() = false
    /**
     * Copies this chat into a new one, through stored message [throughMessageId] or whole when null.
     * Returns the new chat's id; null when the transport cannot branch.
     */
    suspend fun branch(throughMessageId: Long?): String? = null
    /** True when the transport can file the chat under a project ([setProjectMembership]). */
    val supportsProjects: Boolean get() = false
    /**
     * Files this chat under project [projectId], or under no project when null (stock's sidebar
     * `project_membership`). Throws when the transport cannot or the gateway refuses.
     */
    suspend fun setProjectMembership(projectId: String?): Unit = throw UnsupportedOperationException("Projects need the desktop gateway")
    fun close()
    /** Whether a turn can outlive its connection and be resumed (the socket gateway); see TurnRecovery. */
    val supportsRecovery: Boolean get() = false
}

/**
 * The gateway will not switch this chat's model until the owner confirms (an expensive model, or a
 * large cached context that the switch re-sends). Nothing changed on the server.
 */
class ModelSwitchNeedsConfirmation(
    val title: String,
    override val message: String,
    val token: kotlinx.serialization.json.JsonElement?,
) : Exception(message)
