package com.ryderdavid.hermes.data.kanban

import androidx.compose.runtime.Immutable
import com.ryderdavid.hermes.core.network.friendlyMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** One card, its worker log and its bead. */
@Immutable
data class KanbanCardState(
    val loading: Boolean = true,
    val detail: KanbanTaskDetail? = null,
    val log: KanbanLog = KanbanLog.NONE,
    val bead: CardBeadLookup = CardBeadLookup.Absent,
    val error: String? = null,
    val refreshing: Boolean = false,
    val readAt: Long? = null,
    val live: KanbanLiveMode = KanbanLiveMode.Off,
    val sending: Boolean = false,
    val stopping: Boolean = false,
    /** A Resume, Retry, Mark done or Close in flight. */
    val acting: Boolean = false,
    /** A comment or Stop that failed, for a snackbar. */
    val actionError: String? = null,
) {
    val running: Boolean get() = detail?.task?.running == true
}

/**
 * A card's detail screen: the card, comments, runs and the worker's log, kept current while
 * shown. Changes to the card come from the events stream (any event for this card re-reads it);
 * the log has no events, so while the card runs it is re-read every [logPollMs]. With the stream
 * refused or down the card is re-read every [pollMs] instead.
 */
class KanbanCardController(
    private val source: KanbanSource,
    private val beads: BeadsSource,
    private val events: (board: String, since: Long?) -> Flow<KanbanLive>,
    val board: String,
    val taskId: String,
    private val scope: CoroutineScope,
    private val logPollMs: Long = 3_000,
    private val pollMs: Long = 5_000,
    private val debounceMs: Long = 300,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val _state = MutableStateFlow(KanbanCardState())
    val state: StateFlow<KanbanCardState> = _state.asStateFlow()

    private var visible = false
    private var liveJob: Job? = null
    private var logJob: Job? = null
    private var pollJob: Job? = null
    private var soonJob: Job? = null

    suspend fun refresh() {
        _state.update { it.copy(refreshing = it.detail != null) }
        try {
            val (d, l, b) = coroutineScope {
                val detail = async { source.task(board, taskId) }
                val log = async { runCatching { source.log(board, taskId) }.getOrNull() }
                val bead = async { beads.cardBead(taskId) }
                Triple(detail.await(), log.await(), bead.await())
            }
            _state.update { it.copy(loading = false, detail = d, log = l ?: it.log, bead = b, error = null, readAt = clock()) }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            _state.update { it.copy(loading = false, error = e.friendlyMessage()) }
        } finally {
            _state.update { it.copy(refreshing = false) }
        }
        syncJobs()
    }

    private suspend fun refreshLog() {
        val log = runCatching { source.log(board, taskId) }.getOrNull() ?: return
        _state.update { it.copy(log = log) }
    }

    fun setVisible(visible: Boolean) {
        this.visible = visible
        syncJobs()
    }

    /** Starts or stops the live jobs to match what is on screen and whether the card runs. */
    private fun syncJobs() {
        if (!visible) {
            listOf(liveJob, logJob, pollJob, soonJob).forEach { it?.cancel() }
            liveJob = null; logJob = null; pollJob = null; soonJob = null
            _state.update { it.copy(live = KanbanLiveMode.Off) }
            return
        }
        if (liveJob == null && _state.value.detail != null) {
            val since = _state.value.detail?.events?.maxOfOrNull { it.id }
            _state.update { it.copy(live = KanbanLiveMode.Connecting) }
            liveJob = scope.launch {
                events(board, since).collect { signal ->
                    when (signal) {
                        KanbanLive.Connected -> {
                            pollJob?.cancel()
                            pollJob = null
                            _state.update { it.copy(live = KanbanLiveMode.Streaming) }
                        }
                        is KanbanLive.Events -> if (signal.frame.events.any { it.taskId == taskId }) refreshSoon()
                        KanbanLive.Disconnected, KanbanLive.Refused -> {
                            _state.update { it.copy(live = KanbanLiveMode.Polling) }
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
        val running = _state.value.running
        if (running && logJob == null) {
            logJob = scope.launch {
                while (true) {
                    delay(logPollMs)
                    refreshLog()
                }
            }
        } else if (!running) {
            logJob?.cancel()
            logJob = null
        }
    }

    private fun refreshSoon() {
        soonJob?.cancel()
        soonJob = scope.launch {
            delay(debounceMs)
            refresh()
        }
    }

    /** Posts a comment (the worker reads them: this is how a run is steered). True when it was posted. */
    suspend fun comment(text: String): Boolean {
        val body = text.trim()
        if (body.isEmpty()) return false
        _state.update { it.copy(sending = true, actionError = null) }
        return try {
            source.comment(board, taskId, body)
            refresh()
            true
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            _state.update { it.copy(actionError = "Couldn't post the comment: ${e.friendlyMessage()}") }
            false
        } finally {
            _state.update { it.copy(sending = false) }
        }
    }

    /** Stops the card's running worker (the plugin reclaims the card). */
    suspend fun stop(): Boolean {
        val run = _state.value.detail?.activeRun ?: _state.value.detail?.task?.currentRunId?.let { id ->
            _state.value.detail?.runs?.firstOrNull { it.id == id }
        }
        if (run == null) {
            _state.update { it.copy(actionError = "This card has no running worker.") }
            return false
        }
        _state.update { it.copy(stopping = true, actionError = null) }
        return try {
            source.terminateRun(board, run.id, STOP_REASON)
            refresh()
            true
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            _state.update { it.copy(actionError = "Couldn't stop the run: ${e.friendlyMessage()}") }
            false
        } finally {
            _state.update { it.copy(stopping = false) }
        }
    }

    fun clearActionError() = _state.update { it.copy(actionError = null) }

    /**
     * Unblocks the card. A [note] is posted as a comment first, and the card is unblocked only
     * once it posted, so the next run reads it ("Send & resume").
     */
    suspend fun resume(note: String? = null): Boolean = act {
        val body = note?.trim().orEmpty()
        if (body.isNotEmpty()) {
            try {
                source.comment(board, taskId, body)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                throw ActionFailed("Couldn't post the note, so the card was not resumed: ${e.friendlyMessage()}")
            }
        }
        update(KanbanTaskUpdate(status = "ready"), "Couldn't resume the card")
    }

    /** Unblocks the card for another run; [model]/[provider] override the model of that run. */
    suspend fun retry(model: String? = null, provider: String? = null): Boolean = act {
        update(KanbanTaskUpdate(status = "ready", modelOverride = model, providerOverride = model?.let { provider }), "Couldn't retry the card")
    }

    suspend fun markDone(): Boolean = act {
        update(KanbanTaskUpdate(status = "done", summary = DONE_SUMMARY), "Couldn't mark the card done")
    }

    /** Archives the card: it leaves the board. */
    suspend fun closeCard(): Boolean = act { update(KanbanTaskUpdate(status = "archived"), "Couldn't close the card") }

    private class ActionFailed(message: String) : Exception(message)

    private suspend fun update(update: KanbanTaskUpdate, failure: String) {
        try {
            source.updateTask(board, taskId, update)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            throw ActionFailed("$failure: ${e.friendlyMessage()}")
        }
    }

    private suspend fun act(block: suspend () -> Unit): Boolean {
        if (_state.value.acting) return false
        _state.update { it.copy(acting = true, actionError = null) }
        return try {
            block()
            refresh()
            true
        } catch (e: ActionFailed) {
            _state.update { it.copy(actionError = e.message) }
            false
        } finally {
            _state.update { it.copy(acting = false) }
        }
    }

    fun close() = setVisible(false)

    companion object {
        const val STOP_REASON = "Stopped from the Hermes app"
        const val DONE_SUMMARY = "Marked done from the Hermes app"
    }
}
