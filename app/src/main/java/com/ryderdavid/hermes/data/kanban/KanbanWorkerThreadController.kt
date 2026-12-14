package com.ryderdavid.hermes.data.kanban

import androidx.compose.runtime.Immutable
import com.ryderdavid.hermes.core.model.ToolActivity
import com.ryderdavid.hermes.core.model.ToolState
import com.ryderdavid.hermes.core.network.friendlyMessage
import com.ryderdavid.hermes.data.chat.ChatEvent
import com.ryderdavid.hermes.data.chat.ChatTransport
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** One item in the live Kanban worker thread transcript. */
@Immutable
sealed interface WorkerThreadItem {
    val key: String

    @Immutable
    data class Assistant(
        override val key: String,
        val text: String,
        val streaming: Boolean = false,
    ) : WorkerThreadItem

    @Immutable
    data class Tools(
        override val key: String,
        val tools: List<ToolActivity>,
    ) : WorkerThreadItem

    @Immutable
    data class Steer(
        override val key: String,
        val text: String,
        val timestampMs: Long,
    ) : WorkerThreadItem

    @Immutable
    data class Notice(
        override val key: String,
        val text: String,
        val isError: Boolean = false,
    ) : WorkerThreadItem
}

@Immutable
data class KanbanWorkerThreadState(
    val loading: Boolean = true,
    val detail: KanbanTaskDetail? = null,
    val sessionId: String? = null,
    val attached: Boolean = false,
    val items: List<WorkerThreadItem> = emptyList(),
    val statusLine: String? = null,
    val steering: Boolean = false,
    val stopping: Boolean = false,
    val snackbarMessage: String? = null,
    val error: String? = null,
) {
    val running: Boolean get() = detail?.task?.running == true
    val terminalStatus: String? get() = detail?.task?.status?.takeIf { it != "running" }
}

/**
 * Drives the Live Worker Thread screen for a Kanban card: resolves the worker's gateway
 * `session_id` from `owner_admitted` events, attaches via [ChatTransport] to stream assistant text
 * and tool-call cards live, watches Kanban events for terminal transitions, and dispatches
 * mid-turn steers via `session.steer`.
 */
class KanbanWorkerThreadController(
    private val source: KanbanSource,
    private val events: (board: String, since: Long?) -> Flow<KanbanLive>,
    private val transportFactory: () -> ChatTransport?,
    val board: String,
    val taskId: String,
    private val initialSessionId: String? = null,
    private val scope: CoroutineScope,
    private val pollMs: Long = 5_000,
    private val debounceMs: Long = 300,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val _state = MutableStateFlow(KanbanWorkerThreadState(sessionId = initialSessionId))
    val state: StateFlow<KanbanWorkerThreadState> = _state.asStateFlow()

    private var visible = false
    private var liveJob: Job? = null
    private var pollJob: Job? = null
    private var soonJob: Job? = null
    private var streamJob: Job? = null
    private var transport: ChatTransport? = null
    private var boundSessionId: String? = null
    private var nextKey = 0

    private fun newKey(prefix: String) = "$prefix-${++nextKey}"

    suspend fun refresh() {
        try {
            val detail = source.task(board, taskId)
            val resolvedSession = initialSessionId ?: detail.activeSessionId ?: _state.value.sessionId
            _state.update {
                it.copy(
                    loading = false,
                    detail = detail,
                    sessionId = resolvedSession,
                    error = null,
                )
            }
            if (resolvedSession != null && boundSessionId != resolvedSession) {
                attachSession(resolvedSession)
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            _state.update { it.copy(loading = false, error = e.friendlyMessage()) }
        }
        syncJobs()
    }

    private suspend fun attachSession(sessionId: String) {
        val t = transport ?: transportFactory()?.also { transport = it } ?: return
        boundSessionId = sessionId
        streamJob?.cancel()
        streamJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            t.events().collect { ev -> handleChatEvent(ev) }
        }
        try {
            t.bind(sessionId, model = null, projectId = null)
            _state.update { it.copy(attached = true) }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            _state.update {
                it.copy(
                    attached = false,
                    snackbarMessage = "Couldn't attach live stream: ${e.friendlyMessage()}",
                )
            }
        }
    }

    private fun handleChatEvent(ev: ChatEvent) {
        when (ev) {
            is ChatEvent.MessageStart -> {
                _state.update { s ->
                    val last = s.items.lastOrNull()
                    if (last is WorkerThreadItem.Assistant && last.streaming) s
                    else s.copy(items = s.items + WorkerThreadItem.Assistant(newKey("asst"), "", streaming = true))
                }
            }
            is ChatEvent.TextDelta -> {
                _state.update { s ->
                    val list = s.items.toMutableList()
                    val last = list.lastOrNull()
                    if (last is WorkerThreadItem.Assistant && last.streaming) {
                        list[list.lastIndex] = last.copy(text = last.text + ev.text)
                    } else {
                        list += WorkerThreadItem.Assistant(newKey("asst"), ev.text, streaming = true)
                    }
                    s.copy(items = list)
                }
            }
            is ChatEvent.Interim -> {
                _state.update { s ->
                    val list = s.items.toMutableList()
                    val last = list.lastOrNull()
                    if (last is WorkerThreadItem.Assistant && last.streaming) {
                        val finalText = ev.text ?: last.text
                        if (finalText.isBlank()) list.removeAt(list.lastIndex)
                        else list[list.lastIndex] = last.copy(text = finalText, streaming = false)
                    } else if (!ev.text.isNullOrBlank()) {
                        list += WorkerThreadItem.Assistant(newKey("asst"), ev.text, streaming = false)
                    }
                    s.copy(items = list)
                }
            }
            is ChatEvent.MessageComplete -> {
                _state.update { s ->
                    val list = s.items.toMutableList()
                    val last = list.lastOrNull()
                    if (last is WorkerThreadItem.Assistant && last.streaming) {
                        val finalText = ev.text ?: last.text
                        if (finalText.isBlank()) list.removeAt(list.lastIndex)
                        else list[list.lastIndex] = last.copy(text = finalText, streaming = false)
                    } else if (!ev.text.isNullOrBlank()) {
                        list += WorkerThreadItem.Assistant(newKey("asst"), ev.text, streaming = false)
                    }
                    s.copy(items = list, statusLine = null)
                }
            }
            is ChatEvent.ToolStarted -> {
                _state.update { s ->
                    val list = s.items.toMutableList()
                    val last = list.lastOrNull()
                    if (last is WorkerThreadItem.Tools) {
                        list[list.lastIndex] = last.copy(tools = last.tools + ev.tool)
                    } else {
                        list += WorkerThreadItem.Tools(newKey("tools"), listOf(ev.tool))
                    }
                    s.copy(items = list, statusLine = ev.tool.headline)
                }
            }
            is ChatEvent.ToolUpdated -> {
                updateTool(ev.id) { t ->
                    t.copy(
                        preview = ev.preview ?: t.preview,
                        purpose = ev.purpose ?: t.purpose,
                    )
                }
            }
            is ChatEvent.ToolFinished -> {
                updateTool(ev.id) { t ->
                    t.copy(
                        summary = ev.summary ?: t.summary,
                        error = ev.error ?: t.error,
                        durationSeconds = ev.durationSeconds ?: t.durationSeconds,
                        state = if (ev.error != null) ToolState.Failed else ToolState.Done,
                    )
                }
            }
            is ChatEvent.Status -> _state.update { it.copy(statusLine = ev.text) }
            is ChatEvent.TurnError -> _state.update {
                it.copy(items = it.items + WorkerThreadItem.Notice(newKey("err"), ev.message, isError = true), statusLine = null)
            }
            is ChatEvent.Notice -> _state.update {
                it.copy(items = it.items + WorkerThreadItem.Notice(newKey("note"), ev.text, isError = ev.isError))
            }
            is ChatEvent.TurnEnd -> _state.update { it.copy(statusLine = null) }
            else -> Unit
        }
    }

    private fun updateTool(toolId: String, transform: (ToolActivity) -> ToolActivity) {
        _state.update { s ->
            val list = s.items.map { item ->
                if (item is WorkerThreadItem.Tools && item.tools.any { it.id == toolId }) {
                    item.copy(tools = item.tools.map { if (it.id == toolId) transform(it) else it })
                } else {
                    item
                }
            }
            s.copy(items = list)
        }
    }

    /** Sends mid-turn steer guidance without interrupting the worker. */
    suspend fun steer(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.isEmpty() || !_state.value.running) return false
        _state.update { it.copy(steering = true) }
        return try {
            val t = transport
            val queued = if (t != null && boundSessionId != null) {
                t.steer(trimmed)
            } else {
                source.comment(board, taskId, trimmed)
                true
            }
            if (queued) {
                _state.update {
                    it.copy(
                        items = it.items + WorkerThreadItem.Steer(newKey("steer"), trimmed, clock()),
                        snackbarMessage = STEER_QUEUED_SNACKBAR,
                    )
                }
                true
            } else {
                _state.update { it.copy(snackbarMessage = "Steer rejected — worker is not accepting steers") }
                false
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            _state.update { it.copy(snackbarMessage = "Couldn't send steer: ${e.friendlyMessage()}") }
            false
        } finally {
            _state.update { it.copy(steering = false) }
        }
    }

    /** Terminates the active worker run via the Kanban plugin. */
    suspend fun stop(): Boolean {
        val run = _state.value.detail?.activeRun ?: _state.value.detail?.task?.currentRunId?.let { id ->
            _state.value.detail?.runs?.firstOrNull { it.id == id }
        }
        if (run == null) {
            _state.update { it.copy(snackbarMessage = "This card has no running worker.") }
            return false
        }
        _state.update { it.copy(stopping = true) }
        return try {
            source.terminateRun(board, run.id, KanbanCardController.STOP_REASON)
            refresh()
            true
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            _state.update { it.copy(snackbarMessage = "Couldn't stop the run: ${e.friendlyMessage()}") }
            false
        } finally {
            _state.update { it.copy(stopping = false) }
        }
    }

    fun clearSnackbar() = _state.update { it.copy(snackbarMessage = null) }

    fun setVisible(visible: Boolean) {
        this.visible = visible
        syncJobs()
    }

    private fun syncJobs() {
        if (!visible) {
            listOf(liveJob, pollJob, soonJob).forEach { it?.cancel() }
            liveJob = null; pollJob = null; soonJob = null
            return
        }
        if (liveJob == null && _state.value.detail != null) {
            val since = _state.value.detail?.events?.maxOfOrNull { it.id }
            liveJob = scope.launch {
                events(board, since).collect { signal ->
                    when (signal) {
                        KanbanLive.Connected -> {
                            pollJob?.cancel()
                            pollJob = null
                        }
                        is KanbanLive.Events -> if (signal.frame.events.any { it.taskId == taskId }) refreshSoon()
                        KanbanLive.Disconnected, KanbanLive.Refused -> {
                            if (pollJob == null) {
                                pollJob = scope.launch {
                                    while (true) {
                                        delay(pollMs)
                                        refresh()
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun refreshSoon() {
        soonJob?.cancel()
        soonJob = scope.launch {
            delay(debounceMs)
            refresh()
        }
    }

    fun close() {
        setVisible(false)
        streamJob?.cancel()
        streamJob = null
        transport?.close()
        transport = null
    }

    companion object {
        const val STEER_QUEUED_SNACKBAR = "Steer queued — applies after next tool call"
    }
}
