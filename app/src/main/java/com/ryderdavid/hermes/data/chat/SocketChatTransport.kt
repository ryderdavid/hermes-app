package com.ryderdavid.hermes.data.chat

import com.ryderdavid.hermes.core.json.bool
import com.ryderdavid.hermes.core.json.long
import com.ryderdavid.hermes.core.json.obj
import com.ryderdavid.hermes.core.json.objAt
import com.ryderdavid.hermes.core.json.str
import com.ryderdavid.hermes.core.model.PendingRequest
import com.ryderdavid.hermes.core.network.GatewaySocket
import com.ryderdavid.hermes.core.network.RpcException
import com.ryderdavid.hermes.core.network.SocketState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Chat over the shared [GatewaySocket]. The gateway gives a runtime session
 * id (valid on this socket) and a stored id (durable); after a reconnect the
 * stored id is resumed and the runtime id remapped.
 */
class SocketChatTransport(private val socket: GatewaySocket) : ChatTransport {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val binding = SessionBinding()
    private val runtimeId: String? get() = binding.runtimeId
    private val storedId: String? get() = binding.storedId
    private var sink: ((ChatEvent) -> Unit)? = null

    init {
        scope.launch {
            socket.reconnects.drop(1).collect {
                // A blank draft waits for its first use (hc-ydb): resuming it now saves an empty chat.
                val stored = binding.onReconnect() ?: return@collect
                runCatching { resume(stored) }
            }
        }
        // Turn recovery: tell the chat when the socket under it drops.
        scope.launch {
            var wasReady = false
            socket.state.collect { st ->
                if (st == SocketState.Ready) wasReady = true
                else if (wasReady) {
                    wasReady = false
                    sink?.invoke(ChatEvent.Detached)
                }
            }
        }
    }

    override val supportsRecovery: Boolean get() = true

    override fun events(): Flow<ChatEvent> = callbackFlow {
        sink = { trySend(it) }
        val events = launch {
            socket.events.collect { e ->
                val mine = e.sessionId != null && (e.sessionId == runtimeId || e.sessionId == storedId)
                if (mine) mapGatewayEvent(e.type, e.payload).forEach { trySend(it) }
            }
        }
        val requests = launch {
            socket.requests.collect { r ->
                val sid = r.sessionId
                if (sid == null || sid == runtimeId || sid == storedId) {
                    parseServerRequest(r.id, r.method, r.params)?.let { trySend(ChatEvent.Request(it)) }
                }
            }
        }
        awaitClose {
            sink = null
            events.cancel(); requests.cancel()
        }
    }

    override suspend fun bind(storedSessionId: String?, model: String?, projectId: String?): String? {
        socket.awaitReady()
        if (storedSessionId != null) {
            try {
                resume(storedSessionId)
                return storedId
            } catch (e: RpcException) {
                if (!e.sessionGone) throw e
            }
        }
        val result = socket.call(
            "session.create",
            buildJsonObject {
                if (model != null) put("model", model)
                // Without a project the session is unscoped: the gateway asks before every path
                // outside its scratch folder and sandboxes the shell away from the project.
                if (projectId != null) put("project_id", projectId)
            },
        ).obj
            ?: throw RpcException(-1, "Gateway did not create a session")
        binding.created(result.str("session_id"), result.str("stored_session_id"), result.long("message_count"))
        storedId?.let { sink?.invoke(ChatEvent.Bound(it)) }
        signalBound(result)
        return storedId
    }

    private suspend fun resume(stored: String) {
        val r = socket.call(
            "session.resume",
            buildJsonObject {
                put("session_id", stored); put("omit_messages", true); put("defer_history", true); put("inline_images", false)
            },
        ).obj ?: JsonObject(emptyMap())
        binding.resumed(r.str("session_id") ?: stored, r.str("stored_session_id") ?: stored, r.long("message_count"), r.bool("running") == true)
        // Requests the gateway still holds open come back as new server requests.
        r["open_requests"]?.let { it as? kotlinx.serialization.json.JsonArray }?.forEach { item ->
            val o = item.obj ?: return@forEach
            val id = o.str("id") ?: return@forEach
            parseServerRequest(id, o.str("method") ?: return@forEach, o.objAt("params") ?: JsonObject(emptyMap()))
                ?.let { sink?.invoke(ChatEvent.Request(it)) }
        }
        val inflight = r.objAt("inflight")
        if (r.bool("running") == true) {
            sink?.invoke(ChatEvent.MessageStart)
            inflight?.str("assistant")?.let { sink?.invoke(ChatEvent.Interim(it)) }
        } else if (inflight?.str("error") != null) {
            sink?.invoke(ChatEvent.TurnError(inflight.str("error")!!))
        }
        sink?.invoke(ChatEvent.Reattached(running = r.bool("running") == true, error = inflight?.str("error")))
        signalBound(r)
    }

    /** Tells the threads layer the runtime session id thread calls must use, with the gateway's `session.info`. */
    private fun signalBound(result: JsonObject) {
        val payload = buildJsonObject {
            runtimeId?.let { put("session_id", it) }
            result["info"]?.let { put("info", it) }
        }
        sink?.invoke(ChatEvent.ThreadSignal(ChatEvent.ThreadSignal.SESSION_BOUND, payload))
    }

    private suspend fun <T> withSession(block: suspend (String) -> T): T {
        binding.pendingRebind()?.let { resume(it) }
        val id = runtimeId ?: throw RpcException(-1, "Chat is not connected yet")
        return try {
            block(id)
        } catch (e: RpcException) {
            val stored = storedId
            if (e.sessionGone && stored != null) {
                resume(stored)
                block(runtimeId!!)
            } else {
                throw e
            }
        }
    }

    override suspend fun send(text: String, history: List<Pair<String, String>>, attachments: List<Attachment>, model: String?) =
        send(text, history, attachments, model, null)

    override suspend fun send(text: String, history: List<Pair<String, String>>, attachments: List<Attachment>, model: String?, route: String?) {
        binding.markUsed()
        withSession { sid ->
            val refs = attachments.mapNotNull { a ->
                socket.call(
                    "file.attach",
                    buildJsonObject { put("session_id", sid); put("name", a.name); put("path", ""); put("data_url", a.dataUrl) },
                    timeoutMs = 120_000,
                ).obj?.str("ref_text")
            }
            val full = if (refs.isEmpty()) text else text + "\n\n" + refs.joinToString("\n")
            try {
                // The gateway requires an id per prompt (its idempotency key) and refuses one without it.
                val submissionId = "android-" + java.util.UUID.randomUUID()
                socket.call("prompt.submit", buildJsonObject { put("session_id", sid); put("text", full); put("submission_id", submissionId); route?.let { put("route", it) } }, timeoutMs = 120_000)
            } catch (e: RpcException) {
                // Written, then the socket closed before the answer: outcome unknown, never resend.
                if (e.reason == "connection_closed") throw PromptOutcomeUnknown(e) else throw e
            } catch (e: TimeoutCancellationException) {
                throw PromptOutcomeUnknown(e)
            }
        }
    }

    override suspend fun interrupt() {
        withSession { sid -> socket.call("session.interrupt", buildJsonObject { put("session_id", sid) }) }
    }

    override suspend fun answer(request: PendingRequest, answer: RequestAnswer) {
        val wire = request.wireId
        when (answer) {
            is RequestAnswer.Approval -> if (wire != null) {
                socket.respond(wire, buildJsonObject { put("choice", answer.choice) })
            } else {
                withSession { sid -> socket.call("approval.respond", buildJsonObject { put("session_id", sid); put("choice", answer.choice) }) }
            }
            is RequestAnswer.Secret -> if (wire != null) {
                socket.respond(wire, buildJsonObject { if (answer.value != null) put("value", answer.value) else put("error", "declined") })
            } else {
                socket.call("secret.respond", buildJsonObject { put("request_id", request.requestId); put("value", answer.value.orEmpty()) })
            }
            is RequestAnswer.Scope -> {
                val payload = buildJsonObject {
                    put("request_id", request.requestId); put("decision", answer.decision)
                    (request as? PendingRequest.Scope)?.revision?.let { put("revision", it) }
                    answer.chosenProjectId?.let { put("chosen_project_id", it) }
                }
                if (wire != null && wire != request.requestId) {
                    // The live server request the tool call is blocked on.
                    socket.respond(wire, payload)
                } else {
                    // A consent restored by id: answer it by RPC, which also releases the tool call.
                    withSession { sid -> socket.call("scope.decision.respond", JsonObject(payload + ("session_id" to kotlinx.serialization.json.JsonPrimitive(sid)))) }
                }
            }
            is RequestAnswer.Clarify -> if (wire != null) {
                // Current gateways ask with a server request and take one reply carrying every
                // answer (null = that question skipped); an empty result is Skip for the batch.
                val skipped = answer.answers.values.all { it.isBlank() }
                socket.respond(wire, buildJsonObject {
                    if (!skipped) put("answers", buildJsonObject {
                        answer.answers.forEach { (qid, text) -> if (text.isBlank()) put(qid, JsonNull) else put(qid, text) }
                    })
                })
            } else {
                // Older gateways: a clarify.request event answered through clarify.respond.
                val entries = answer.answers.entries.toList()
                entries.forEach { (qid, text) ->
                    socket.call(
                        "clarify.respond",
                        buildJsonObject {
                            put("request_id", request.requestId); put("answer", text)
                            if (entries.size > 1) put("question_id", qid)
                        },
                    )
                }
            }
        }
    }

    override suspend fun setModel(provider: String?, model: String) {
        val value = if (provider.isNullOrBlank() || provider == "custom") "$model --session" else "$model --provider $provider --session"
        withSession { sid ->
            val r = socket.call("config.set", buildJsonObject { put("session_id", sid); put("key", "model"); put("value", value) }).obj
            if (r?.bool("confirm_required") == true) throw RpcException(-1, r.str("confirm_message") ?: "The gateway asked to confirm the model change")
        }
    }

    override fun close() {
        scope.cancel()
    }

    override val supportsBranching: Boolean get() = true

    override suspend fun rpc(method: String, params: JsonObject): kotlinx.serialization.json.JsonElement? = rpc(method, params, 30_000)

    override suspend fun rpc(method: String, params: JsonObject, timeoutMs: Long): kotlinx.serialization.json.JsonElement? =
        withSession { sid -> socket.call(method, JsonObject(params + ("session_id" to kotlinx.serialization.json.JsonPrimitive(sid))), timeoutMs = timeoutMs) }
}
