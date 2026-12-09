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
) {
    val pendingRequests: List<TranscriptItem.Request>
        get() = items.filterIsInstance<TranscriptItem.Request>().filter { it.answered == null }
}

/** What a finished turn reports, for notifications. */
data class TurnOutcome(val chatKey: String, val sessionId: String?, val title: String?, val preview: String?, val error: String?)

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
) {
    private val _state = MutableStateFlow(ChatState(sessionId = initialSessionId, canAnswerRequests = supportsRequests))
    val state: StateFlow<ChatState> = _state.asStateFlow()

    private var currentMessageKey: String? = null
    private var currentToolsKey: String? = null
    private var started = false
    private var sendJob: Job? = null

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
            connect()
        }
    }

    private suspend fun connect() {
        _state.update { it.copy(connecting = true, error = null) }
        try {
            val bound = transport.bind(_state.value.sessionId, _state.value.model?.id)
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
            val rows = api.messages(sessionId, limit = 200)
            val items = HistoryMapper.map(rows)
            HistoryMapper.surfaceRows(rows).forEach(surfaces::seedFromRow)
            val session = runCatching { api.session(sessionId) }.getOrNull()
            _state.update { s ->
                // Keep anything live that arrived while history loaded.
                val live = s.items.filter { item -> items.none { it.key == item.key } }
                s.copy(items = items + live, loadingHistory = false, title = session?.title ?: s.title)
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
        currentMessageKey = null
        currentToolsKey = null
        _state.update {
            it.copy(items = it.items + userItem, running = true, turnStartedAt = System.currentTimeMillis(), status = null, error = null)
        }
        sendJob = scope.launch {
            try {
                if (_state.value.sessionId == null || _state.value.connecting) connect()
                transport.send(trimmed, history, attachments, _state.value.model?.id)
            } catch (e: Throwable) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                _state.update { s ->
                    s.copy(items = s.items.map { if (it.key == userItem.key) userItem.copy(failed = true) else it })
                }
                reduce(ChatEvent.TurnError(e.friendlyMessage()))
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
            ChatEvent.TurnEnd -> finishTurn(null)
            is ChatEvent.TurnError -> finishTurn(event.message)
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
            s.copy(items = withError, running = false, status = null, turnStartedAt = null)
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
                    runCatching { api.session(sid) }.getOrNull()?.title?.let { t -> _state.update { it.copy(title = t) } }
                }
            }
        }
    }

    fun close() {
        transport.close()
    }
}
