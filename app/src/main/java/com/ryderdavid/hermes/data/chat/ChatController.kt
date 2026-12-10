package com.ryderdavid.hermes.data.chat

import com.ryderdavid.hermes.core.model.ModelOption
import com.ryderdavid.hermes.core.model.PendingRequest
import com.ryderdavid.hermes.core.model.Role
import com.ryderdavid.hermes.core.model.ToolState
import com.ryderdavid.hermes.core.model.TranscriptItem
import com.ryderdavid.hermes.core.network.GatewayApi
import com.ryderdavid.hermes.core.network.friendlyMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

data class ChatState(
    val sessionId: String? = null,
    val title: String? = null,
    val items: List<TranscriptItem> = emptyList(),
    val loadingHistory: Boolean = false,
    val connecting: Boolean = false,
    val running: Boolean = false,
    val turnStartedAt: Long? = null,
    val status: String? = null,
    val error: String? = null,
    val contextUsed: Long? = null,
    val contextMax: Long? = null,
    val model: ModelOption? = null,
    val canAnswerRequests: Boolean = true,
    /** A turn sent from here is being settled after a dropped socket, an unanswered send or a restart. */
    val recovering: Boolean = false,
) {
    /** The chat's title, or its first message until the gateway has named it. */
    val displayTitle: String?
        get() = title?.takeIf { it.isNotBlank() }
            ?: items.firstNotNullOfOrNull { (it as? TranscriptItem.Message)?.takeIf { m -> m.role == Role.User }?.text }
                ?.lineSequence()?.firstOrNull()?.trim()?.take(60)?.takeIf { it.isNotBlank() }

    val pendingRequests: List<TranscriptItem.Request>
        get() = items.filterIsInstance<TranscriptItem.Request>().filter { it.answered == null }
}

/** What a finished turn reports, for notifications. */
data class TurnOutcome(val chatKey: String, val sessionId: String?, val title: String?, val preview: String?, val error: String?)

/** Unsent composer draft held in [ChatController] so rotation and navigation never lose it. */
data class DraftState(
    val text: String = "",
    val selectionStart: Int = 0,
    val selectionEnd: Int = 0,
)

/**
 * One chat's live state. Lives in the workspace scope, not the screen, so a
 * turn keeps streaming when the person leaves the chat.
 */
class ChatController(
    val key: String,
    initialSessionId: String?,
    private val api: GatewayApi,
    private val transport: ChatTransport,
    private val scope: CoroutineScope,
    private val onTurnFinished: (TurnOutcome) -> Unit,
    private val onRequest: (ChatController, PendingRequest) -> Unit,
    supportsRequests: Boolean,
    // Turn recovery (TurnRecovery.kt); off when no journal or connection is given.
    private val journal: TurnJournal? = null,
    private val connectionId: String? = null,
    private val historySource: ChatHistorySource = ApiHistorySource(api),
    /** A new chat's project: its session is created inside it. */
    /** The project a draft chat was started in, if any. */
    val projectId: String? = null,
    private val clock: () -> Long = System::currentTimeMillis,
    /**
     * True for a message the gateway files as a self-build request instead of answering
     * (docs/self-build-protocol.md §1): it starts no turn here and interrupts none.
     */
    private val isSelfBuildTag: (String) -> Boolean = { false },
) {
    private val _state = MutableStateFlow(ChatState(sessionId = initialSessionId, canAnswerRequests = supportsRequests))
    val state: StateFlow<ChatState> = _state.asStateFlow()

    private val _draft = MutableStateFlow(DraftState())
    val draft: StateFlow<DraftState> = _draft.asStateFlow()

    fun updateDraft(text: String, selectionStart: Int = text.length, selectionEnd: Int = text.length) {
        val start = selectionStart.coerceIn(0, text.length)
        val end = selectionEnd.coerceIn(0, text.length)
        _draft.value = DraftState(text, start, end)
    }

    fun initDraftIfEmpty(prefill: String) {
        if (prefill.isNotEmpty() && _draft.value.text.isEmpty()) {
            _draft.value = DraftState(prefill, prefill.length, prefill.length)
        }
    }

    private val _threadSignals = kotlinx.coroutines.flow.MutableSharedFlow<ChatEvent.ThreadSignal>(extraBufferCapacity = 256)
    /** This chat's thread events (`subagent.*`, `session.info`), for the threads controller. */
    val threadSignals: kotlinx.coroutines.flow.SharedFlow<ChatEvent.ThreadSignal> = _threadSignals

    private val _gatewayBinding = MutableStateFlow<GatewayBinding?>(null)
    /** The chat's latest gateway bind (socket transport only); a new value after every bind or resume. */
    val gatewayBinding: StateFlow<GatewayBinding?> = _gatewayBinding.asStateFlow()

    private var currentMessageKey: String? = null
    private var currentToolsKey: String? = null
    private var started = false
    private var sendJob: Job? = null

    // Turn recovery state. [activeTurn] is the journaled turn sent from here;
    // [pending] is set while it is being settled from stored history.
    private val recoveryEnabled get() = journal != null && connectionId != null && transport.supportsRecovery
    private var lastRows: List<kotlinx.serialization.json.JsonObject> = emptyList()
    private var activeTurn: JournaledTurn? = null
    private var pending: JournaledTurn? = null
    private var connected = true
    private var resyncJob: Job? = null
    /** This chat's UI surfaces (cards, charts, canvases, MCP apps), read and acted on over [surfaceRpc]. */
    val surfaces = com.ryderdavid.hermes.data.surfaces.SurfaceStore(scope) { id ->
        val result = surfaceRpc(com.ryderdavid.hermes.data.surfaces.SurfaceRpc.GET, kotlinx.serialization.json.buildJsonObject { put("surface_id", kotlinx.serialization.json.JsonPrimitive(id)) })
        com.ryderdavid.hermes.data.surfaces.SurfaceEnvelope.parse((result as? kotlinx.serialization.json.JsonObject)?.get("surface"))
            ?: throw com.ryderdavid.hermes.core.network.RpcException(-1, "Gateway returned no surface")
    }

    /** A session-scoped gateway call for surfaces; fails when the transport has no socket. */
    suspend fun surfaceRpc(method: String, params: kotlinx.serialization.json.JsonObject): kotlinx.serialization.json.JsonElement =
        transport.rpc(method, params) ?: throw com.ryderdavid.hermes.core.network.RpcException(-32601, "Interactive cards need the desktop gateway connection")

    fun start() {
        if (started) return
        started = true
        scope.launch { transport.events().collect(::reduce) }
        scope.launch {
            val sid = _state.value.sessionId
            if (sid != null) loadHistory(sid)
            if (sid != null) restoreJournaledTurn(sid)
            connect()
            opened.complete(Unit)
        }
    }

    /** Completes once the chat has read its history and made its first attempt to connect. */
    private val opened = kotlinx.coroutines.CompletableDeferred<Unit>()

    /**
     * Sends [text] as soon as the chat has opened: for a prompt handed to a chat that is
     * still loading (a follow-up asked in a new branch), which a plain [send] would lose.
     */
    fun sendWhenOpen(text: String, model: ModelOption? = null) {
        scope.launch {
            kotlinx.coroutines.withTimeoutOrNull(20_000) { opened.await() }
            // The model is set before the first message, so the first reply already uses it.
            if (model != null) applyModel(model)
            if (!_state.value.running) send(text)
        }
    }

    /** Sets [model] once the chat has connected, for a chat opened with a draft to edit. */
    fun setModelWhenOpen(model: ModelOption) {
        scope.launch {
            kotlinx.coroutines.withTimeoutOrNull(20_000) { opened.await() }
            applyModel(model)
        }
    }

    private suspend fun applyModel(model: ModelOption) {
        _state.update { it.copy(model = model) }
        runCatching { transport.setModel(model.provider, model.id) }
            .onFailure { e -> _state.update { it.copy(error = e.friendlyMessage()) } }
    }

    private suspend fun connect() {
        _state.update { it.copy(connecting = true, error = null) }
        try {
            val bound = transport.bind(_state.value.sessionId, _state.value.model?.id, projectId)
            _state.update { it.copy(sessionId = bound ?: it.sessionId, connecting = false) }
            surfaces.setReady(true)
        } catch (e: Throwable) {
            _state.update { it.copy(connecting = false, error = e.friendlyMessage()) }
        }
    }

    fun retryConnect() {
        scope.launch { connect() }
    }

    private suspend fun loadHistory(sessionId: String) {
        _state.update { it.copy(loadingHistory = true) }
        try {
            val rows = historySource.rows(sessionId)
            lastRows = rows
            val items = HistoryMapper.map(rows)
            HistoryMapper.surfaceRows(rows).forEach(surfaces::seedFromRow)
            val title = runCatching { historySource.title(sessionId) }.getOrNull()
            _state.update { s ->
                // Keep anything live that arrived while history loaded.
                val live = s.items.filter { item -> items.none { it.key == item.key } }
                s.copy(items = items + live, loadingHistory = false, title = title ?: s.title)
            }
        } catch (e: Throwable) {
            _state.update { it.copy(loadingHistory = false, error = e.friendlyMessage()) }
        }
    }

    fun refresh() {
        val sid = _state.value.sessionId ?: return
        if (_state.value.running) return
        scope.launch { loadHistory(sid) }
    }

    fun send(text: String, attachments: List<Attachment> = emptyList()) {
        val trimmed = text.trim()
        if (trimmed.isEmpty() && attachments.isEmpty()) return
        _draft.value = DraftState()
        val history = _state.value.items.filterIsInstance<TranscriptItem.Message>()
            .filter { it.text.isNotBlank() && !it.failed }
            .map { (if (it.role == Role.User) "user" else "assistant") to it.text }
        val userItem = TranscriptItem.Message(
            key = "local-${UUID.randomUUID()}",
            role = Role.User,
            text = trimmed,
            timestamp = System.currentTimeMillis(),
            imageUris = attachments.mapNotNull { it.previewUri },
        )
        if (isSelfBuildTag(trimmed)) {
            sendTagged(userItem, history, attachments)
            return
        }
        currentMessageKey = null
        currentToolsKey = null
        _state.update {
            it.copy(items = it.items + userItem, running = true, turnStartedAt = System.currentTimeMillis(), status = null, error = null)
        }
        sendJob = scope.launch {
            try {
                if (_state.value.sessionId == null || _state.value.connecting) connect()
                journalTurn()
                transport.send(trimmed, history, attachments, _state.value.model?.id)
            } catch (e: PromptOutcomeUnknown) {
                holdUnconfirmedSend()
            } catch (e: Throwable) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                dropJournaledTurn()
                _state.update { s ->
                    s.copy(items = s.items.map { if (it.key == userItem.key) userItem.copy(failed = true) else it })
                }
                reduce(ChatEvent.TurnError(e.friendlyMessage()))
            }
        }
    }

    /**
     * Sends a self-build request. The message joins the transcript, but the chat does not start
     * waiting for a reply and a running turn is left alone: the run reports through
     * `selfbuild.run`, not through this chat's turn events. Nothing is journaled for recovery.
     */
    private fun sendTagged(userItem: TranscriptItem.Message, history: List<Pair<String, String>>, attachments: List<Attachment>) {
        _state.update { it.copy(items = it.items + userItem, error = null) }
        scope.launch {
            try {
                if (_state.value.sessionId == null || _state.value.connecting) connect()
                transport.send(userItem.text, history, attachments, _state.value.model?.id)
            } catch (e: PromptOutcomeUnknown) {
                // Written but unanswered: the run event, or the next list, says whether it was filed.
            } catch (e: Throwable) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                _state.update { s ->
                    s.copy(
                        items = s.items.map { if (it.key == userItem.key) userItem.copy(failed = true) else it },
                        error = e.friendlyMessage(),
                    )
                }
            }
        }
    }

    fun stop() {
        scope.launch {
            runCatching { transport.interrupt() }
                .onFailure { _state.update { s -> s.copy(error = it.friendlyMessage()) } }
        }
    }

    fun answer(item: TranscriptItem.Request, answer: RequestAnswer, label: String) {
        scope.launch {
            try {
                transport.answer(item.request, answer)
                _state.update { s ->
                    s.copy(items = s.items.map { if (it.key == item.key) item.copy(answered = label) else it })
                }
            } catch (e: Throwable) {
                _state.update { it.copy(error = e.friendlyMessage()) }
            }
        }
    }

    fun setModel(option: ModelOption) {
        _state.update { it.copy(model = option) }
        scope.launch {
            runCatching { transport.setModel(option.provider, option.id) }
                .onFailure { e -> _state.update { it.copy(error = e.friendlyMessage()) } }
        }
    }

    fun rename(title: String) {
        val sid = _state.value.sessionId ?: return
        _state.update { it.copy(title = title) }
        scope.launch {
            runCatching { api.rename(sid, title) }.onFailure { e -> _state.update { it.copy(error = e.friendlyMessage()) } }
        }
    }

    fun dismissError() = _state.update { it.copy(error = null) }

    /** Whether this chat can be branched: it is saved, idle and on the desktop gateway connection. */
    val canBranch: Boolean get() = transport.supportsBranching && _state.value.sessionId != null

    /**
     * Makes a new chat holding this one's history up to and including [item] (the whole chat
     * when [item] is null or its last reply). The gateway copies the history; this chat is
     * left as it is. Throws with a message the UI can show.
     */
    suspend fun branch(item: TranscriptItem.Message?): BranchResult {
        val sid = _state.value.sessionId ?: throw IllegalStateException("Send a message before branching.")
        var cutoff = branchCutoff(_state.value.items, item)
        if (cutoff == BranchCutoff.NeedsRefresh && item != null) {
            // A reply that streamed in this session has no stored id yet: find its row in saved history.
            val saved = HistoryMapper.map(historySource.rows(sid))
            val row = saved.lastOrNull { it is TranscriptItem.Message && it.role == Role.Assistant && it.text == item.text }?.key?.toLongOrNull()
            cutoff = row?.let { BranchCutoff.Through(it) } ?: throw IllegalStateException("This reply is not saved yet. Try again in a moment.")
        }
        val params = kotlinx.serialization.json.buildJsonObject {
            put("idempotency_key", kotlinx.serialization.json.JsonPrimitive(UUID.randomUUID().toString()))
            (cutoff as? BranchCutoff.Through)?.let { put("through_message_id", kotlinx.serialization.json.JsonPrimitive(it.rowId)) }
        }
        val result = try {
            transport.rpc("session.branch_whole", params)
        } catch (e: com.ryderdavid.hermes.core.network.RpcException) {
            // An older gateway has only the form that echoes the copied history back.
            if (e.code == -32601) transport.rpc("session.branch", params) else throw e
        }
        val o = result as? kotlinx.serialization.json.JsonObject
            ?: throw IllegalStateException("Branching needs the desktop gateway connection.")
        val child = (o["stored_session_id"] as? kotlinx.serialization.json.JsonPrimitive)?.content?.takeIf { it.isNotBlank() }
            ?: (o["session_id"] as? kotlinx.serialization.json.JsonPrimitive)?.content?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("The gateway did not return the new chat.")
        return BranchResult(child, (o["title"] as? kotlinx.serialization.json.JsonPrimitive)?.takeIf { it.isString }?.content)
    }

    private fun reduce(event: ChatEvent) {
        when (event) {
            ChatEvent.MessageStart -> _state.update { it.copy(running = true, turnStartedAt = it.turnStartedAt ?: System.currentTimeMillis()) }
            is ChatEvent.TextDelta -> appendText(event.text)
            is ChatEvent.Interim -> {
                event.text?.let { replaceCurrentText(it) }
                sealMessage()
            }
            is ChatEvent.MessageComplete -> {
                if (!event.text.isNullOrBlank()) replaceCurrentText(event.text)
                sealMessage()
            }
            ChatEvent.TurnEnd -> finishTurnAfterRecovery(null)
            is ChatEvent.TurnError -> finishTurnAfterRecovery(event.message)
            is ChatEvent.Status -> _state.update { it.copy(status = event.text) }
            is ChatEvent.Reasoning -> updateCurrent { m ->
                m.copy(reasoning = if (event.replace) event.text else (m.reasoning.orEmpty() + event.text))
            }
            is ChatEvent.ToolStarted -> {
                sealMessage()
                val toolsKey = currentToolsKey ?: "live-tools-${UUID.randomUUID()}".also {
                    currentToolsKey = it
                    _state.update { s -> s.copy(items = s.items + TranscriptItem.Tools(it, emptyList())) }
                }
                updateTools(toolsKey) { tools ->
                    if (tools.any { it.id == event.tool.id }) tools.map { if (it.id == event.tool.id) event.tool else it }
                    else tools + event.tool
                }
                _state.update { it.copy(status = null) }
            }
            is ChatEvent.ToolUpdated -> updateAnyTool(event.id) { t ->
                t.copy(preview = event.preview ?: t.preview, purpose = event.purpose ?: t.purpose)
            }
            is ChatEvent.ToolFinished -> updateAnyTool(event.id) { t ->
                t.copy(
                    summary = event.summary ?: t.summary,
                    error = event.error,
                    durationSeconds = event.durationSeconds,
                    state = if (event.error.isNullOrBlank()) ToolState.Done else ToolState.Failed,
                )
            }
            is ChatEvent.Title -> _state.update { it.copy(title = event.title) }
            is ChatEvent.Usage -> _state.update { it.copy(contextUsed = event.used ?: it.contextUsed, contextMax = event.max ?: it.contextMax) }
            is ChatEvent.Request -> {
                val exists = _state.value.items.any { it is TranscriptItem.Request && it.request.requestId == event.request.requestId }
                if (!exists) {
                    sealMessage()
                    currentToolsKey = null
                    _state.update { it.copy(items = it.items + TranscriptItem.Request("req-${event.request.requestId}", event.request)) }
                    onRequest(this, event.request)
                }
            }
            is ChatEvent.RequestCancelled -> _state.update { s ->
                s.copy(items = s.items.map {
                    if (it is TranscriptItem.Request && it.answered == null && (it.request.wireId == event.wireId || it.request.requestId == event.wireId)) {
                        it.copy(answered = "Handled elsewhere")
                    } else it
                })
            }
            is ChatEvent.Notice -> _state.update { it.copy(items = it.items + TranscriptItem.Notice("notice-${UUID.randomUUID()}", event.text, event.isError)) }
            is ChatEvent.Bound -> _state.update { it.copy(sessionId = event.storedSessionId) }
            ChatEvent.Detached -> onDetached()
            is ChatEvent.Reattached -> onReattached(event)
            is ChatEvent.ThreadSignal -> if (event.type == ChatEvent.ThreadSignal.SESSION_BOUND) {
                val sid = (event.payload["session_id"] as? kotlinx.serialization.json.JsonPrimitive)?.content
                _gatewayBinding.update { GatewayBinding(sid, event.payload["info"], (it?.generation ?: 0) + 1) }
            } else {
                _threadSignals.tryEmit(event)
            }
            is ChatEvent.Surface -> {
                // A new surface takes its place after what the turn has shown so far.
                val id = surfaces.apply(event.type, event.payload) ?: return
                if (_state.value.items.none { it is TranscriptItem.Surface && it.surfaceId == id }) {
                    sealMessage()
                    currentToolsKey = null
                    _state.update { it.copy(items = it.items + TranscriptItem.Surface("surface-$id", id)) }
                }
            }
        }
    }

    private fun appendText(text: String) {
        currentToolsKey = null
        val key = currentMessageKey
        if (key == null) {
            val newKey = "live-${UUID.randomUUID()}"
            currentMessageKey = newKey
            _state.update {
                it.copy(
                    items = it.items + TranscriptItem.Message(newKey, Role.Assistant, text, streaming = true, timestamp = System.currentTimeMillis()),
                    status = null,
                )
            }
        } else {
            updateCurrent { it.copy(text = it.text + text) }
        }
    }

    private fun replaceCurrentText(text: String) {
        if (currentMessageKey == null) appendText(text) else updateCurrent { it.copy(text = text) }
    }

    private fun updateCurrent(block: (TranscriptItem.Message) -> TranscriptItem.Message) {
        val key = currentMessageKey ?: run {
            appendText("")
            currentMessageKey!!
        }
        _state.update { s ->
            s.copy(items = s.items.map { if (it.key == key && it is TranscriptItem.Message) block(it) else it })
        }
    }

    private fun sealMessage() {
        val key = currentMessageKey ?: return
        currentMessageKey = null
        _state.update { s ->
            s.copy(items = s.items.mapNotNull {
                if (it.key == key && it is TranscriptItem.Message) {
                    if (it.text.isBlank() && it.reasoning.isNullOrBlank()) null else it.copy(streaming = false)
                } else it
            })
        }
    }

    private fun updateTools(key: String, block: (List<com.ryderdavid.hermes.core.model.ToolActivity>) -> List<com.ryderdavid.hermes.core.model.ToolActivity>) {
        _state.update { s -> s.copy(items = s.items.map { if (it.key == key && it is TranscriptItem.Tools) it.copy(tools = block(it.tools)) else it }) }
    }

    private fun updateAnyTool(id: String, block: (com.ryderdavid.hermes.core.model.ToolActivity) -> com.ryderdavid.hermes.core.model.ToolActivity) {
        _state.update { s ->
            s.copy(items = s.items.map { item ->
                if (item is TranscriptItem.Tools && item.tools.any { it.id == id }) {
                    item.copy(tools = item.tools.map { if (it.id == id) block(it) else it })
                } else item
            })
        }
    }

    private fun finishTurn(error: String?) {
        sealMessage()
        currentToolsKey = null
        settleRecovery()
        val wasRunning = _state.value.running
        _state.update { s ->
            val items = s.items.map { item ->
                when (item) {
                    is TranscriptItem.Tools -> item.copy(tools = item.tools.map {
                        if (it.state == ToolState.Running) it.copy(state = if (error == null) ToolState.Done else ToolState.Failed) else it
                    })
                    is TranscriptItem.Message -> if (item.streaming) item.copy(streaming = false) else item
                    else -> item
                }
            }
            val withError = if (error != null) {
                items + TranscriptItem.Notice("notice-${UUID.randomUUID()}", if (error == "Stopped") "Stopped" else error, isError = error != "Stopped")
            } else items
            s.copy(items = withError, running = false, status = null, turnStartedAt = null, recovering = false)
        }
        if (wasRunning) {
            val s = _state.value
            val preview = s.items.lastOrNull { it is TranscriptItem.Message && it.role == Role.Assistant }
                ?.let { (it as TranscriptItem.Message).text.take(200) }
            onTurnFinished(TurnOutcome(key, s.sessionId, s.title, preview, error))
            // The gateway names new chats after the first turn.
            val sid = s.sessionId
            if (sid != null && s.title.isNullOrBlank()) {
                scope.launch {
                    runCatching { historySource.title(sid) }.getOrNull()?.let { t -> _state.update { it.copy(title = t) } }
                }
            }
            // Keep the recovery watermark current without touching the transcript.
            if (sid != null && recoveryEnabled) scope.launch { runCatching { historySource.rows(sid) }.onSuccess { lastRows = it } }
        }
    }

    fun close() {
        resyncJob?.cancel()
        transport.close()
    }

    // ---- Turn recovery ----

    /** Write-ahead: record the turn before the prompt leaves, so a crash mid-send can still settle it. */
    private suspend fun journalTurn() {
        if (!recoveryEnabled) return
        val sid = _state.value.sessionId ?: return
        val turn = JournaledTurn(
            connectionId = connectionId!!,
            sessionId = sid,
            submittedAt = clock(),
            watermark = TurnRecovery.highestRowId(lastRows),
            legacyTerminalCount = TurnRecovery.legacyTerminalCount(lastRows),
        )
        activeTurn = turn
        runCatching { journal!!.put(turn) }
    }

    private fun dropJournaledTurn() {
        val turn = activeTurn ?: pending ?: return
        activeTurn = null
        pending = null
        scope.launch { runCatching { journal?.remove(turn.connectionId, turn.sessionId) } }
    }

    /** A restarted app finds a turn it sent before it died: show it running and settle it once resumed. */
    private suspend fun restoreJournaledTurn(sessionId: String) {
        if (!recoveryEnabled) return
        val turn = runCatching { journal!!.find(connectionId!!, sessionId) }.getOrNull() ?: return
        activeTurn = turn
        pending = turn
        _state.update {
            it.copy(running = true, recovering = true, turnStartedAt = turn.submittedAt, status = "Recovering the reply")
        }
    }

    /** The send was written but never answered (Flutter `_holdUnconfirmedSend`): keep the bubble, settle from history. */
    private fun holdUnconfirmedSend() {
        val turn = (activeTurn ?: return).copy(awaitingUserTurn = true)
        activeTurn = turn
        val alreadyRecovering = pending != null
        pending = turn
        scope.launch { runCatching { journal?.put(turn) } }
        _state.update { s ->
            val withNotice = if (alreadyRecovering) s.items
            else s.items + TranscriptItem.Notice("notice-${UUID.randomUUID()}", "Sent. Waiting for Hermes to confirm.")
            s.copy(items = withNotice, running = true, recovering = true, status = "Waiting for Hermes to confirm")
        }
        requestResync()
    }

    private fun onDetached() {
        connected = false
        resyncJob?.cancel()
        val turn = activeTurn ?: return
        if (!_state.value.running) return
        val newlyPending = pending == null
        pending = pending ?: turn
        _state.update { s ->
            val withNotice = if (newlyPending) {
                s.items + TranscriptItem.Notice(
                    "notice-${UUID.randomUUID()}",
                    "Connection lost. The reply continues on the server and appears here when Hermes reconnects.",
                )
            } else s.items
            s.copy(items = withNotice, recovering = true, status = "Reconnecting")
        }
    }

    private fun onReattached(event: ChatEvent.Reattached) {
        connected = true
        if (pending == null) return
        // An inflight error was already reported as TurnError, which settled the turn.
        if (event.error != null) return
        _state.update { it.copy(status = if (event.running) "Reconnected, still working" else "Fetching the reply") }
        requestResync()
    }

    /** Terminal events: while recovering, a success means history now holds the reply, so it replaces the transcript. */
    private fun finishTurnAfterRecovery(error: String?) {
        val wasPending = pending
        if (wasPending == null) {
            finishTurn(error)
            return
        }
        if (error != null) {
            finishTurn(if (error == "Stopped") error else "The detached reply failed: $error")
            return
        }
        finishTurn(null)
        val sid = _state.value.sessionId ?: return
        scope.launch {
            val rows = runCatching { historySource.rows(sid) }.getOrNull() ?: return@launch
            if (TurnRecovery.hasTerminalAssistantAfter(rows, wasPending.watermark, wasPending.legacyTerminalCount) && !_state.value.running) {
                lastRows = rows
                _state.update { it.copy(items = HistoryMapper.map(rows)) }
            }
        }
    }

    /** Clears recovery bookkeeping when a turn ends, however it ends. */
    private fun settleRecovery() {
        resyncJob?.cancel()
        resyncJob = null
        dropJournaledTurn()
    }

    private fun requestResync() {
        if (!connected || pending == null) return
        resyncJob?.cancel()
        resyncJob = scope.launch {
            var attempt = 0
            while (pending != null && connected) {
                if (resyncOnce()) return@launch
                kotlinx.coroutines.delay(TurnRecovery.retryDelayMs(attempt++))
            }
        }
    }

    /** One look at stored history; true when the turn settled. Failures and gaps retry; nothing is resent. */
    private suspend fun resyncOnce(): Boolean {
        var turn = pending ?: return true
        val sid = _state.value.sessionId ?: turn.sessionId
        val rows = try {
            historySource.rows(sid)
        } catch (e: Throwable) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            return false // A 404 or network blip is not an empty transcript.
        }
        if (pending == null) return true
        if (turn.awaitingUserTurn) {
            // The gateway has not recorded the unconfirmed prompt (yet): keep the bubble and look again.
            if (!TurnRecovery.hasUserTurnAfter(rows, turn.watermark)) return false
            turn = turn.copy(awaitingUserTurn = false)
            pending = turn
            activeTurn = turn
            runCatching { journal?.put(turn) }
            _state.update { it.copy(status = "Hermes is working") }
        }
        if (!TurnRecovery.hasTerminalAssistantAfter(rows, turn.watermark, turn.legacyTerminalCount)) return false
        lastRows = rows
        currentMessageKey = null
        currentToolsKey = null
        _state.update { it.copy(items = HistoryMapper.map(rows)) }
        resyncJob = null // finishTurn must not cancel the coroutine running it
        finishTurn(null)
        return true
    }
}

