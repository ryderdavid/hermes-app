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
import kotlinx.serialization.json.JsonElement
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
    /** The bound session's revision and execution generation, which its controls must name. */
    @Volatile private var fences = SessionFences()
    private val runtimeId: String? get() = binding.runtimeId
    private val storedId: String? get() = binding.storedId
    private var sink: ((ChatEvent) -> Unit)? = null
    /** Turns that started on this chat (`message.start`): a send followed by none may be held by a pause. */
    @Volatile private var turnStarts = 0L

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
                if (mine) {
                    if (e.type == "message.start") turnStarts++
                    fences.adoptEvent(e.type, e.generation, e.payload)
                    mapGatewayEvent(e.type, e.payload).forEach { trySend(it) }
                }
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
        fences = SessionFences().also { it.adoptSnapshot(result) }
        binding.created(result.str("session_id"), result.str("stored_session_id"), result.long("message_count"))
        storedId?.let { sink?.invoke(ChatEvent.Bound(it)) }
        signalBound(result)
        return storedId
    }

    private suspend fun resume(stored: String) {
        val r = socket.call(
            "session.resume",
            buildJsonObject {
                put("session_id", stored); put("omit_messages", true); put("defer_history", true)
            },
        ).obj ?: JsonObject(emptyMap())
        if (stored != storedId) fences = SessionFences()
        fences.adoptSnapshot(r)
        binding.resumed(r.str("session_id") ?: stored, r.str("stored_session_id") ?: stored, r.long("message_count"), r.bool("running") == true)
        // Requests the gateway still holds open come back as new server requests.
        r["open_requests"]?.let { it as? kotlinx.serialization.json.JsonArray }?.forEach { item ->
            val o = item.obj ?: return@forEach
            val id = o.str("id") ?: return@forEach
            parseServerRequest(id, o.str("method") ?: return@forEach, o.objAt("params") ?: JsonObject(emptyMap()))
                ?.let { sink?.invoke(ChatEvent.Request(it)) }
        }
        // Approval and clarify prompts still open (stock's canonical prompts), answered by prompt id.
        r["prompts"]?.let { it as? kotlinx.serialization.json.JsonArray }?.forEach { item ->
            val o = item.obj ?: return@forEach
            val prompt = parsePrompt(o) ?: return@forEach
            fences.adoptPrompt(prompt.requestId, o.long("execution_generation"))
            sink?.invoke(ChatEvent.Request(prompt))
        }
        val inflight = r.objAt("inflight")
        if (r.bool("running") == true) {
            sink?.invoke(ChatEvent.MessageStart)
            inflight?.str("assistant")?.let { sink?.invoke(ChatEvent.Interim(it)) }
        } else if (inflight?.str("error") != null) {
            sink?.invoke(ChatEvent.TurnError(inflight.str("error")!!))
        }
        sink?.invoke(ChatEvent.Reattached(running = r.bool("running") == true, error = inflight?.str("error")))
        // A turn lost across a restart pauses the chat; the gateway sends no event for it (hermes-app-awg).
        sink?.invoke(ChatEvent.Paused(parseLostTurn(r)))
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
                // `clarify_batch`: this chat answers the clarify tool's questions in one `clarify` server
                // request (one card for the batch). Auto-route's `route` has no stock equivalent and is
                // not sent: stock refuses a prompt that carries an unknown key.
                socket.call("prompt.submit", buildJsonObject { put("session_id", sid); put("text", full); put("submission_id", submissionId); put("clarify_batch", true) }, timeoutMs = 120_000)
            } catch (e: RpcException) {
                // Written, then the socket closed before the answer: outcome unknown, never resend.
                if (e.reason == "connection_closed") throw PromptOutcomeUnknown(e) else throw e
            } catch (e: TimeoutCancellationException) {
                throw PromptOutcomeUnknown(e)
            }
            // A paused chat admits the message and holds it behind the lost turn: no agent runs and no
            // event says so. When no turn starts shortly after the submit, read the snapshot; only an
            // unknown row is reported, so a message queued behind a running turn changes nothing.
            val startsBefore = turnStarts
            scope.launch {
                kotlinx.coroutines.delay(PAUSE_CHECK_DELAY_MS)
                if (turnStarts == startsBefore) checkPaused(sid)
            }
        }
    }

    /** Reads the session's snapshot and reports a lost turn, if there is one. A failed read reports nothing. */
    private suspend fun checkPaused(sid: String) {
        val r = try {
            socket.call(
                "session.resume",
                buildJsonObject { put("session_id", storedId ?: sid); put("omit_messages", true); put("defer_history", true) },
            ).obj ?: return
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            return
        }
        fences.adoptSnapshot(r)
        parseLostTurn(r)?.let { sink?.invoke(ChatEvent.Paused(it)) }
    }

    /** `prompt.resolve_unknown`: Desktop's Discard. The lost input is never re-run; the held messages then run. */
    override suspend fun resolveLostTurn(lost: LostTurn) {
        withSession { sid ->
            socket.call(
                "prompt.resolve_unknown",
                buildJsonObject {
                    put("session_id", sid); put("admission_id", lost.admissionId); put("execution_generation", lost.generation)
                },
            )
        }
    }

    /**
     * Stops the running turn. Stock fences it on the turn's execution generation. The queue is not
     * held (`hold_queue`): this app has no control to release held input, so a message queued
     * while the turn ran (a steer) still runs after the stop, as before.
     */
    override suspend fun interrupt() {
        withSession { sid ->
            ensureFences(sid)
            fenced(sid) { socket.call("session.interrupt", buildJsonObject { put("session_id", sid); put("execution_generation", fences.generation ?: 0L) }) }
        }
    }

    /**
     * Injects mid-turn steer guidance into the running turn without interrupting it (`session.steer`).
     * Returns true when queued/accepted, false when rejected.
     */
    override suspend fun steer(text: String): Boolean = withSession { sid ->
        ensureFences(sid)
        val r = fenced(sid) {
            socket.call(
                "session.steer",
                buildJsonObject {
                    put("session_id", sid)
                    put("execution_generation", fences.generation ?: 0L)
                    put("text", text)
                },
            ).obj
        }
        r?.str("status") != "rejected"
    }

    /** Reads the session's fences from a resume when a control needs them and none arrived yet. */
    private suspend fun ensureFences(sid: String) {
        if (fences.generation == null || fences.revision == null) refreshFences(sid)
    }

    /**
     * Reads the session's current fences from a `session.resume` snapshot, without replaying its
     * requests or turn state into the chat (the chat already has them).
     */
    private suspend fun refreshFences(sid: String) {
        val r = socket.call(
            "session.resume",
            buildJsonObject { put("session_id", storedId ?: sid); put("omit_messages", true); put("defer_history", true) },
        ).obj ?: return
        fences.adoptSnapshot(r)
    }

    /**
     * Runs a fenced control. A fence refusal (`revision_conflict`, `stale_generation`) wrote nothing,
     * so it is retried once: at the fences the refusal named, or (a refused interrupt names none)
     * at the ones a fresh snapshot gives.
     */
    private suspend fun <T> fenced(sid: String, block: suspend () -> T): T = try {
        block()
    } catch (e: RpcException) {
        if (e.reason !in SessionFences.FENCE_REASONS) throw e
        if (e.data?.long("revision") != null || e.data?.long("execution_generation") != null) fences.adoptRefusal(e.data) else refreshFences(sid)
        block()
    }

    /**
     * A `session.mutate` on the bound session (model, branch, workspace), fenced on its revision and
     * generation. Returns the receipt.
     */
    private suspend fun mutate(operation: String, payload: JsonObject): JsonObject = withSession { sid ->
        ensureFences(sid)
        val receipt = fenced(sid) {
            socket.call(
                "session.mutate",
                buildJsonObject {
                    put("session_id", sid); put("request_id", java.util.UUID.randomUUID().toString())
                    put("expected_revision", fences.revision ?: 0L); put("expected_generation", fences.generation ?: 0L)
                    put("operation", operation); put("payload", payload)
                },
            ).obj ?: JsonObject(emptyMap())
        }
        fences.adoptReceipt(receipt)
        receipt
    }

    override suspend fun answer(request: PendingRequest, answer: RequestAnswer) {
        val wire = request.wireId
        when (answer) {
            is RequestAnswer.Approval -> if (wire != null) {
                socket.respond(wire, buildJsonObject { put("choice", answer.choice) })
            } else {
                // A stock prompt: answered by its prompt id, fenced on the generation it was asked in.
                val promptId = request.requestId
                withSession { sid ->
                    socket.call(
                        "approval.respond",
                        buildJsonObject {
                            put("session_id", sid); put("execution_generation", fences.promptGeneration(promptId) ?: 0L)
                            put("prompt_id", promptId); put("choice", answer.choice)
                        },
                    )
                }
            }
            // Stock asks for a secret (or sudo password) only with a server request; its answer is
            // `{value}`, and an empty value declines.
            is RequestAnswer.Secret -> if (wire != null) {
                socket.respond(wire, buildJsonObject { put("value", answer.value.orEmpty()) })
            } else {
                throw IllegalStateException("This request can no longer be answered.")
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
                // A stock clarify prompt (a viewer's card, or one restored by a resume): one question per
                // prompt, whose id is the prompt id; an empty answer skips it.
                withSession { sid ->
                    answer.answers.forEach { (promptId, text) ->
                        socket.call(
                            "clarify.respond",
                            buildJsonObject {
                                put("session_id", sid); put("execution_generation", fences.promptGeneration(promptId) ?: 0L)
                                put("prompt_id", promptId); put("answer", text)
                            },
                        )
                    }
                }
            }
        }
    }

    /**
     * Changes this chat's model: stock's `session.mutate` operation `model` (as the desktop picker's
     * `pickerModelMutation`). A pick during a turn is recorded for the next one (`deferred`).
     */
    override suspend fun setModel(provider: String?, model: String) = setModel(provider, model, null)

    override suspend fun setModel(provider: String?, model: String, confirm: JsonElement?) {
        val r = mutate("model", buildJsonObject {
            put("model", model)
            if (!provider.isNullOrBlank() && provider != "custom") put("provider", provider)
            if (confirm != null) put("confirm", confirm)
        })
        if (r.str("status") == "confirmation_required" || r.bool("confirm_required") == true) {
            val message = r.str("confirm_message", "warning") ?: "Hermes asks you to confirm this model change."
            // A confirmed send refused again means the chat changed first: report it, never re-ask.
            if (confirm != null) throw RpcException(-1, "$message\n\nModel not switched: the chat changed before the confirmation landed. Pick the model again.")
            val warnings = r["warnings"] as? kotlinx.serialization.json.JsonArray
            val title = warnings?.singleOrNull()?.obj?.str("title") ?: "Switch model?"
            throw ModelSwitchNeedsConfirmation(title, message, r["confirm"])
        }
    }

    /**
     * Copies this chat into a new one (`session.mutate` operation `branch`): through stored message
     * [throughMessageId], or the whole chat. Returns the new chat's id (`branched_session_id`).
     */
    override suspend fun branch(throughMessageId: Long?): String? {
        val r = mutate("branch", buildJsonObject { throughMessageId?.let { put("through_message_id", it) } })
        return r.str("branched_session_id")?.takeIf { it.isNotBlank() }
    }

    override val supportsProjects: Boolean get() = true

    /**
     * Files this chat under a project: stock's `session.mutate` operation `sidebar` with
     * `project_membership` (`assigned` + `project_id`, or `detached`), the edit the desktop
     * sidebar and `PATCH /api/sessions/{id}` make. An unknown or archived project is refused
     * (`invalid_project`).
     */
    override suspend fun setProjectMembership(projectId: String?) {
        mutate("sidebar", buildJsonObject {
            put("project_membership", buildJsonObject {
                if (projectId != null) { put("state", "assigned"); put("project_id", projectId) } else put("state", "detached")
            })
        })
    }

    override fun close() {
        scope.cancel()
    }

    override val supportsBranching: Boolean get() = true

    override suspend fun rpc(method: String, params: JsonObject): kotlinx.serialization.json.JsonElement? = rpc(method, params, 30_000)

    override suspend fun rpc(method: String, params: JsonObject, timeoutMs: Long): kotlinx.serialization.json.JsonElement? =
        withSession { sid -> socket.call(method, JsonObject(params + ("session_id" to kotlinx.serialization.json.JsonPrimitive(sid))), timeoutMs = timeoutMs) }

    companion object {
        /** How long a send waits for its turn to start before it checks whether the chat is paused. */
        const val PAUSE_CHECK_DELAY_MS = 2_500L
    }
}
