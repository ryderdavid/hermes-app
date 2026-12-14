package com.ryderdavid.hermes.data.kanban

import androidx.compose.runtime.Immutable
import com.ryderdavid.hermes.core.network.HttpException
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

/** What the board can say about its data. */
enum class KanbanLoad {
    Loading,
    Ready,

    /** The project has no Kanban board (and no cards on the active one): the page's empty state. */
    NoBoard,

    /** This server has no Kanban plugin (its routes answer 404). */
    Unavailable,
    Failed,
}

/** How the board hears about changes. */
enum class KanbanLiveMode { Off, Connecting, Streaming, Polling }

/** One snapshot of a project's Kanban board. */
@Immutable
data class KanbanBoardState(
    val load: KanbanLoad = KanbanLoad.Loading,
    val target: ProjectBoardTarget? = null,
    /** The project's cards (filtered to it when the board is not its own). */
    val tasks: List<KanbanTask> = emptyList(),
    /** Live workers by card id. */
    val workers: Map<String, KanbanWorker> = emptyMap(),
    val beads: BoardBeads = BoardBeads.Absent,
    /** Project backlog beads (Ready, Blocked, Closed) from beads-bridge. */
    val projectBeads: List<ProjectBead> = emptyList(),
    val latestEventId: Long = 0,
    /** When the shown board was read (epoch ms). */
    val readAt: Long? = null,
    /** Set while the last refresh failed and an older board is still shown. */
    val staleSince: Long? = null,
    val error: String? = null,
    val refreshing: Boolean = false,
    val live: KanbanLiveMode = KanbanLiveMode.Off,
) {
    fun cards(column: KanbanColumn): List<KanbanTask> = tasks.filter { it.column == column }
    fun beads(bucket: BeadBucket, includeInProgressInReady: Boolean = false): List<ProjectBead> =
        if (includeInProgressInReady && bucket == BeadBucket.Ready) {
            projectBeads.filter { it.bucket == BeadBucket.InProgress } +
                projectBeads.filter { it.bucket == BeadBucket.Ready }
        } else {
            projectBeads.filter { it.bucket == bucket }
        }

    val openCount: Int get() = tasks.count { it.column != KanbanColumn.Done }
    val openBeadCount: Int get() = projectBeads.count { it.bucket != BeadBucket.Closed }
    val runningCount: Int get() = tasks.count { it.running }

    fun bead(taskId: String): BeadLink? = beads.forTask(taskId)
    fun worker(taskId: String): KanbanWorker? = workers[taskId]
}

/**
 * A project's Kanban board: its cards, their live workers and beads, and how fresh they are.
 *
 * While the board is on screen ([setVisible]) it listens to the plugin's events stream and
 * re-reads the board shortly after any change; when the stream is refused or down it polls
 * every [pollMs] instead. Nothing runs in the background. A failed refresh keeps what is shown
 * and records `staleSince`.
 */
class KanbanBoardController(
    private val source: KanbanSource,
    private val beads: BeadsSource,
    private val events: (board: String, since: Long?) -> Flow<KanbanLive>,
    private val resolve: suspend () -> ProjectBoardTarget?,
    private val scope: CoroutineScope,
    private val pollMs: Long = 10_000,
    private val debounceMs: Long = 400,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val _state = MutableStateFlow(KanbanBoardState())
    val state: StateFlow<KanbanBoardState> = _state.asStateFlow()

    private var visible = false
    private var busy = false
    private var again = false
    private var liveJob: Job? = null
    private var pollJob: Job? = null
    private var soonJob: Job? = null

    fun setVisible(visible: Boolean) {
        this.visible = visible
        if (visible) ensureLive() else stopLive()
    }

    suspend fun refresh() {
        if (busy) {
            again = true
            return
        }
        busy = true
        _state.update { it.copy(refreshing = it.load == KanbanLoad.Ready) }
        try {
            read()
        } finally {
            busy = false
            _state.update { it.copy(refreshing = false) }
        }
        ensureLive()
        if (again) {
            again = false
            refresh()
        }
    }

    private suspend fun read() {
        val target = try {
            _state.value.target ?: resolve()
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            fail(e)
            return
        }
        if (target == null) {
            _state.update { it.copy(load = KanbanLoad.NoBoard, target = null, tasks = emptyList(), error = null, staleSince = null, readAt = clock()) }
            return
        }
        try {
            // One structured read: a failure of any part ends here, in the catch below.
            val (snapshot, w, b, pb) = coroutineScope {
                val board = async { source.board(target.slug) }
                val workers = async { runCatching { source.activeWorkers(target.slug) }.getOrDefault(emptyMap()) }
                val links = async { beads.boardBeads(target.slug) }
                val projBeads = async { runCatching { beads.projectBeads(target.slug) }.getOrDefault(emptyList()) }
                Quad(board.await(), workers.await(), links.await(), projBeads.await())
            }
            val tasks = target.cardsOfProject?.let { p -> snapshot.tasks.filter { it.projectId == p } } ?: snapshot.tasks
            if (target.cardsOfProject != null && tasks.isEmpty()) {
                // Not this project's board after all: look again next time (a board may be made for it).
                _state.update { it.copy(load = KanbanLoad.NoBoard, target = null, tasks = emptyList(), projectBeads = emptyList(), error = null, staleSince = null, readAt = clock()) }
                return
            }
            _state.update {
                it.copy(
                    load = KanbanLoad.Ready,
                    target = target,
                    tasks = tasks,
                    workers = w,
                    beads = b,
                    projectBeads = pb,
                    latestEventId = maxOf(it.latestEventId, snapshot.latestEventId),
                    readAt = clock(),
                    staleSince = null,
                    error = null,
                )
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            fail(e)
        }
    }

    private fun fail(e: Exception) {
        val unavailable = e is HttpException && e.code == 404 && _state.value.load != KanbanLoad.Ready
        _state.update { s ->
            when {
                unavailable -> s.copy(load = KanbanLoad.Unavailable, error = null)
                s.load == KanbanLoad.Ready -> s.copy(error = e.friendlyMessage(), staleSince = s.staleSince ?: clock())
                else -> s.copy(load = KanbanLoad.Failed, error = e.friendlyMessage())
            }
        }
    }

    private fun ensureLive() {
        val target = _state.value.target
        if (!visible || target == null || _state.value.load != KanbanLoad.Ready || liveJob != null) return
        _state.update { it.copy(live = KanbanLiveMode.Connecting) }
        liveJob = scope.launch {
            events(target.slug, _state.value.latestEventId).collect { signal ->
                when (signal) {
                    KanbanLive.Connected -> {
                        pollJob?.cancel()
                        pollJob = null
                        _state.update { it.copy(live = KanbanLiveMode.Streaming) }
                        // Anything that changed while the socket was down.
                        refreshSoon()
                    }
                    is KanbanLive.Events -> {
                        _state.update { it.copy(latestEventId = maxOf(it.latestEventId, signal.frame.cursor)) }
                        refreshSoon()
                    }
                    KanbanLive.Disconnected, KanbanLive.Refused -> {
                        _state.update { it.copy(live = KanbanLiveMode.Polling) }
                        startPolling()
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

    private fun startPolling() {
        if (pollJob != null) return
        pollJob = scope.launch {
            while (true) {
                delay(pollMs)
                refresh()
            }
        }
    }

    private fun stopLive() {
        liveJob?.cancel()
        liveJob = null
        pollJob?.cancel()
        pollJob = null
        soonJob?.cancel()
        soonJob = null
        _state.update { it.copy(live = KanbanLiveMode.Off) }
    }

    fun close() {
        visible = false
        stopLive()
    }
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
