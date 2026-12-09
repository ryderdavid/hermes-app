package com.ryderdavid.hermes.data.threads

import com.ryderdavid.hermes.core.json.obj
import com.ryderdavid.hermes.core.network.GatewaySocket
import com.ryderdavid.hermes.core.network.RpcException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** The gateway calls the thread UI makes for one chat. Tests pass a fake. */
interface ThreadsGateway {
    suspend fun listThreads(): ThreadRosterSnapshot
    suspend fun delegationStatus(): DelegationStatusSnapshot
    /** Pauses or resumes new threads gateway-wide; returns the new flag. */
    suspend fun setPaused(paused: Boolean): Boolean
    suspend fun tail(subagentId: String): ThreadTailSnapshot
    suspend fun transcript(subagentId: String): ThreadTranscriptSnapshot
    /** True when the gateway queued the text. */
    suspend fun steer(subagentId: String, text: String): Boolean
    /** False when the thread had already finished. */
    suspend fun interrupt(subagentId: String): Boolean
    suspend fun reply(subagentId: String, questionId: String, text: String)
    suspend fun continueThread(subagentId: String, text: String): ThreadContinueResult
    /** The coordinator flag the gateway now holds. */
    suspend fun setCoordinatorMode(coordinator: Boolean): Boolean
    /** The Kanban cards this chat launched, or null when the gateway has no `kanban.threads`. */
    suspend fun listKanbanThreads(): List<KanbanThread>?
    suspend fun kanbanTranscript(board: String, taskId: String, runId: Int?): KanbanTranscriptSnapshot
}

/** A method the gateway does not know (JSON-RPC -32601). */
fun RpcException.isUnknownMethod(): Boolean = code == -32601

/**
 * [ThreadsGateway] over the workspace's shared [GatewaySocket]. Thread RPCs
 * take the chat's runtime session id (valid on this socket), which
 * [sessionId] reads at call time so a reconnect's new id is used.
 */
class SocketThreadsGateway(
    private val socket: GatewaySocket,
    private val sessionId: () -> String?,
) : ThreadsGateway {
    private var kanbanUnsupported = false

    private fun sid(): String = sessionId() ?: throw RpcException(-1, "The chat has no gateway session yet", "transport_closed")

    private suspend fun call(method: String, params: JsonObject, timeoutMs: Long = 30_000): JsonObject =
        socket.call(method, params, timeoutMs).obj ?: JsonObject(emptyMap())

    private fun scoped(extra: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit = {}) = buildJsonObject {
        put("session_id", sid())
        extra()
    }

    override suspend fun listThreads() = ThreadRosterSnapshot.parse(call(ThreadRpc.LIST, scoped()))

    override suspend fun delegationStatus() = DelegationStatusSnapshot.parse(call(ThreadRpc.DELEGATION_STATUS, JsonObject(emptyMap())))

    override suspend fun setPaused(paused: Boolean): Boolean {
        val r = call(ThreadRpc.DELEGATION_PAUSE, buildJsonObject { put("paused", paused) })
        return r["paused"].isTrue()
    }

    override suspend fun tail(subagentId: String) =
        ThreadTailSnapshot.parse(call(ThreadRpc.TAIL, scoped { put("subagent_id", subagentId) }))

    override suspend fun transcript(subagentId: String) =
        ThreadTranscriptSnapshot.parse(call(ThreadRpc.TRANSCRIPT, scoped { put("subagent_id", subagentId) }))

    override suspend fun steer(subagentId: String, text: String): Boolean =
        call(ThreadRpc.STEER, scoped { put("subagent_id", subagentId); put("text", text) })["status"].text(40) == "queued"

    override suspend fun interrupt(subagentId: String): Boolean =
        call(ThreadRpc.INTERRUPT, scoped { put("subagent_id", subagentId) })["found"].isTrue()

    override suspend fun reply(subagentId: String, questionId: String, text: String) {
        call(
            ThreadRpc.REPLY,
            scoped {
                put("subagent_id", subagentId); put("question_id", questionId); put("text", text)
                put("answered_by", ThreadAnsweredBy.User.wire)
            },
        )
    }

    override suspend fun continueThread(subagentId: String, text: String) =
        ThreadContinueResult.parse(call(ThreadRpc.CONTINUE, scoped { put("subagent_id", subagentId); put("text", text) }, timeoutMs = 60_000))

    override suspend fun setCoordinatorMode(coordinator: Boolean): Boolean =
        call(ThreadRpc.SESSION_MODE_SET, scoped { put("coordinator", coordinator) })["coordinator"].isTrue()

    override suspend fun listKanbanThreads(): List<KanbanThread>? {
        if (kanbanUnsupported) return null
        val all = mutableListOf<KanbanThread>()
        var cursor: String? = null
        try {
            repeat(MAX_KANBAN_PAGES) {
                val page = KanbanThreadsPage.parse(call(ThreadRpc.KANBAN_THREADS, scoped { cursor?.let { put("cursor", it) } }))
                all += page.threads
                cursor = page.nextCursor ?: return all
            }
        } catch (e: RpcException) {
            if (e.isUnknownMethod()) {
                kanbanUnsupported = true
                return null
            }
            throw e
        }
        return all
    }

    override suspend fun kanbanTranscript(board: String, taskId: String, runId: Int?) = KanbanTranscriptSnapshot.parse(
        call(ThreadRpc.KANBAN_TRANSCRIPT, scoped { put("board", board); put("task_id", taskId); runId?.let { put("run_id", it) } }),
    )

    private companion object {
        const val MAX_KANBAN_PAGES = 5
    }
}
