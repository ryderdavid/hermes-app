package com.ryderdavid.hermes.data.kanban

import androidx.compose.runtime.Immutable
import com.ryderdavid.hermes.core.model.Role
import com.ryderdavid.hermes.core.model.ToolActivity
import com.ryderdavid.hermes.core.model.ToolState
import com.ryderdavid.hermes.core.model.TranscriptItem
import com.ryderdavid.hermes.core.network.friendlyMessage
import com.ryderdavid.hermes.data.chat.ChatEvent
import com.ryderdavid.hermes.data.chat.ChatHistorySource
import com.ryderdavid.hermes.data.chat.ChatTransport
import com.ryderdavid.hermes.data.chat.HistoryMapper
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

@Immutable
data class KanbanWorkerThreadState(
    val loading: Boolean = true,
    val detail: KanbanTaskDetail? = null,
    val sessionId: String? = null,
    val attached: Boolean = false,
    /** The worker's transcript in the chat's own item type: stored history, then what streamed live. */
    val items: List<TranscriptItem> = emptyList(),
    /** True once the session's stored history was asked for (loaded, or failed to load). */
    val historyLoaded: Boolean = false,
    val statusLine: String? = null,
    val steering: Boolean = false,
    val stopping: Boolean = false,
    val snackbarMessage: String? = null,
    val error: String? = null,
) {
    val running: Boolean get() = detail?.task?.running == true
    val terminalStatus: String? get() = detail?.task?.status?.takeIf { it != "running" }

    /** The chat's working line shows while the worker runs and no reply text is streaming. */
    val showWorking: Boolean get() = running && (items.lastOrNull() as? TranscriptItem.Message)
        ?.let { it.role == Role.Assistant && it.streaming && it.text.isNotBlank() } != true
}

/**
 * Drives the Live Worker Thread screen for a Kanban card. The worker runs in its own process, so
 * the screen reads the worker session's stored history (`GET /api/sessions/{id}/messages`, mapped by
 * [HistoryMapper] like a chat's) on open and every [historyPollMs] while the card runs, and merges
 * in whatever streams live on the bound session. Kanban events watch for terminal transitions;
 * steers go out via `session.steer`.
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
    private val historySource: ChatHistorySource? = null,
    private val historyPollMs: Long = 4_000,
) {
    private val _state = MutableStateFlow(KanbanWorkerThreadState(sessionId = initialSessionId))
    val state: StateFlow<KanbanWorkerThreadState> = _state.asStateFlow()

    private var visible = false
    private var liveJob: Job? = null
    private var pollJob: Job? = null
    private var soonJob: Job? = null
    private var historyJob: Job? = null
    private var streamJob: Job? = null
    private var transport: ChatTransport? = null
    private var boundSessionId: String? = null
    private var historySessionId: String? = null
    /** Keys of the items that came from stored history; everything else streamed live or is a steer. */
    private var historyKeys: Set<String> = emptySet()
    private var currentMessageKey: String? = null
    private var currentToolsKey: String? = null
    private var nextKey = 0

    private fun newKey(prefix: String) = "$prefix-${++nextKey}"

    suspend fun refresh() {
        val wasRunning = _state.value.running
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
            if (resolvedSession != null) {
                if (boundSessionId != resolvedSession) attachSession(resolvedSession)
                val ended = wasRunning && !detail.task.running
                if (historySessionId != resolvedSession || ended) loadHistory(resolvedSession)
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

    /** Reads the session's stored rows and merges them under the live items, without duplicates. */
    private suspend fun loadHistory(sessionId: String) {
        val src = historySource ?: return
        historySessionId = sessionId
        val history = try {
            HistoryMapper.map(src.rows(sessionId))
                .filterNot { it is TranscriptItem.Surface }
                .distinctBy { it.key }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            // Keep what is shown; the next poll tries again.
            _state.update { it.copy(historyLoaded = true) }
            return
        }
        _state.update { s ->
            val merged = mergeHistory(history, s.items.filter { it.key !in historyKeys })
            historyKeys = history.mapTo(HashSet()) { it.key }
            s.copy(items = merged, historyLoaded = true)
        }
        // A live group or reply that history absorbed is gone: the next event starts a new one.
        val keys = _state.value.items.mapTo(HashSet()) { it.key }
        if (currentToolsKey !in keys) currentToolsKey = null
        if (currentMessageKey !in keys) currentMessageKey = null
    }

    private fun handleChatEvent(ev: ChatEvent) {
        when (ev) {
            is ChatEvent.TextDelta -> appendText(ev.text)
            is ChatEvent.Reasoning -> updateCurrent { m ->
                m.copy(reasoning = if (ev.replace) ev.text else (m.reasoning.orEmpty() + ev.text))
            }
            is ChatEvent.Interim -> {
                ev.text?.let { replaceCurrentText(it) }
                sealMessage()
            }
            is ChatEvent.MessageComplete -> {
                if (!ev.text.isNullOrBlank()) replaceCurrentText(ev.text)
                sealMessage()
                _state.update { it.copy(statusLine = null) }
            }
            is ChatEvent.ToolStarted -> {
                sealMessage()
                val toolsKey = currentToolsKey ?: newKey("live-tools").also { k ->
                    currentToolsKey = k
                    _state.update { s -> s.copy(items = s.items + TranscriptItem.Tools(k, emptyList())) }
                }
                _state.update { s ->
                    s.copy(
                        items = s.items.map { item ->
                            if (item.key == toolsKey && item is TranscriptItem.Tools) {
                                val tools = item.tools
                                item.copy(
                                    tools = if (tools.any { it.id == ev.tool.id }) tools.map { if (it.id == ev.tool.id) ev.tool else it }
                                    else tools + ev.tool,
                                )
                            } else item
                        },
                        statusLine = null,
                    )
                }
            }
            is ChatEvent.ToolUpdated -> updateTool(ev.id) { t ->
                t.copy(preview = ev.preview ?: t.preview, purpose = ev.purpose ?: t.purpose)
            }
            is ChatEvent.ToolFinished -> updateTool(ev.id) { t ->
                t.copy(
                    summary = ev.summary ?: t.summary,
                    error = ev.error ?: t.error,
                    durationSeconds = ev.durationSeconds ?: t.durationSeconds,
                    state = if (ev.error.isNullOrBlank()) ToolState.Done else ToolState.Failed,
                )
            }
            is ChatEvent.Status -> _state.update { it.copy(statusLine = ev.text) }
            is ChatEvent.TurnError -> {
                endTurn()
                _state.update {
                    it.copy(items = it.items + TranscriptItem.Notice(newKey("live-err"), ev.message, isError = true))
                }
            }
            is ChatEvent.Notice -> _state.update {
                it.copy(items = it.items + TranscriptItem.Notice(newKey("live-note"), ev.text, isError = ev.isError))
            }
            ChatEvent.TurnEnd -> endTurn()
            else -> Unit
        }
    }

    private fun appendText(text: String) {
        currentToolsKey = null
        val key = currentMessageKey
        if (key == null) {
            val k = newKey("live-msg")
            currentMessageKey = k
            _state.update {
                it.copy(
                    items = it.items + TranscriptItem.Message(k, Role.Assistant, text, streaming = true, timestamp = clock()),
                    statusLine = null,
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

    /** Ends the streaming reply; a reply that never got text (or reasoning) is dropped, never drawn empty. */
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

    private fun endTurn() {
        sealMessage()
        currentToolsKey = null
        _state.update { s ->
            s.copy(
                items = s.items.map { item ->
                    if (item is TranscriptItem.Tools && item.tools.any { it.state == ToolState.Running }) {
                        item.copy(tools = item.tools.map { if (it.state == ToolState.Running) it.copy(state = ToolState.Done) else it })
                    } else item
                },
                statusLine = null,
            )
        }
    }

    private fun updateTool(toolId: String, transform: (ToolActivity) -> ToolActivity) {
        _state.update { s ->
            s.copy(items = s.items.map { item ->
                if (item is TranscriptItem.Tools && item.tools.any { it.id == toolId }) {
                    item.copy(tools = item.tools.map { if (it.id == toolId) transform(it) else it })
                } else item
            })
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
                // Shown the way the chat shows a message sent mid-turn: the person's own bubble.
                sealMessage()
                currentToolsKey = null
                _state.update {
                    it.copy(
                        items = it.items + TranscriptItem.Message(newKey("steer"), Role.User, trimmed, timestamp = clock()),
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
            listOf(liveJob, pollJob, soonJob, historyJob).forEach { it?.cancel() }
            liveJob = null; pollJob = null; soonJob = null; historyJob = null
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
        // Stored history is the worker's transcript: reload it while the card runs, stop when it ends.
        val sid = _state.value.sessionId
        if (historySource != null && sid != null && _state.value.running) {
            if (historyJob == null) {
                historyJob = scope.launch {
                    while (true) {
                        delay(historyPollMs)
                        loadHistory(_state.value.sessionId ?: sid)
                    }
                }
            }
        } else {
            historyJob?.cancel()
            historyJob = null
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

        /**
         * Stored [history] first, then the [live] items it does not already hold: a tool call whose id
         * is in history, a finished reply or a steer whose text is, is dropped. Steers keep their place
         * by time among the history rows; everything else live follows the history.
         */
        internal fun mergeHistory(history: List<TranscriptItem>, live: List<TranscriptItem>): List<TranscriptItem> {
            val toolIds = history.filterIsInstance<TranscriptItem.Tools>().flatMapTo(HashSet()) { t -> t.tools.map { it.id } }
            val messages = history.filterIsInstance<TranscriptItem.Message>()
            val replies = messages.filter { it.role == Role.Assistant }.mapTo(HashSet()) { it.text.trim() }
            val asks = messages.filter { it.role == Role.User }.mapTo(HashSet()) { it.text.trim() }
            val kept = live.mapNotNull { item ->
                when (item) {
                    is TranscriptItem.Tools -> item.tools.filterNot { it.id in toolIds }
                        .takeIf { it.isNotEmpty() }?.let { item.copy(tools = it) }
                    is TranscriptItem.Message -> when {
                        item.role == Role.User -> item.takeUnless { it.text.trim() in asks }
                        !item.streaming && item.text.trim() in replies -> null
                        else -> item
                    }
                    else -> item
                }
            }
            val (steers, rest) = kept.partition { it is TranscriptItem.Message && it.role == Role.User }
            val out = history.toMutableList()
            steers.forEach { steer ->
                val ts = (steer as TranscriptItem.Message).timestamp ?: Long.MAX_VALUE
                // Just before the first row dated after it, so an earlier turn's tool cards stay above it.
                val next = out.indexOfFirst { (it as? TranscriptItem.Message)?.timestamp?.let { t -> t > ts } == true }
                out.add(if (next < 0) out.size else next, steer)
            }
            return (out + rest).distinctBy { it.key }
        }
    }
}
