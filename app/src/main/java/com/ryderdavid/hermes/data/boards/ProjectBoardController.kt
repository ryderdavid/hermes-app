package com.ryderdavid.hermes.data.boards

import androidx.compose.runtime.Immutable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** What the board can say about its data. */
enum class BoardLoad { Loading, Ready, NoBeads, Unsupported, Failed }

/** One snapshot of a project board. */
@Immutable
data class BoardState(
    val load: BoardLoad = BoardLoad.Loading,
    val board: ProjectBoard? = null,
    val live: LiveRuns = LiveRuns.EMPTY,
    /** When the shown board was read (epoch ms). */
    val readAt: Long? = null,
    /** Set while the last refresh failed and an older board is still shown. */
    val staleSince: Long? = null,
    val error: String? = null,
    /** Show only this run's issues (null: every issue). */
    val runFilter: String? = null,
    val refreshing: Boolean = false,
) {
    fun cardFor(issueId: String): LiveCard? = live.cards[issueId]

    val hasLiveCards: Boolean get() = live.cards.values.any { it.live }

    /** The issues to show in [column], filtered to [runFilter] when set. */
    fun issues(column: BoardColumn): List<BeadRow> {
        val rows = board?.column(column).orEmpty()
        val run = runFilter ?: return rows
        return rows.filter { live.cards[it.id]?.runId == run }
    }
}

/**
 * A project's board: the Beads issues, the live epic-run cards laid over them,
 * and how fresh both are. Ported from the Flutter `ProjectBoardController`.
 *
 * Refreshes every [intervalMs] while the board is on screen ([setVisible]) and
 * a live card shows; never in the background. A failed refresh keeps what is
 * shown and records `staleSince`. A live reply with an older cursor than the
 * one shown is dropped, so a card never steps back a phase.
 */
class ProjectBoardController(
    private val source: ProjectBoardSource,
    private val projectId: String,
    private val scope: CoroutineScope,
    private val intervalMs: Long = 15_000,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val _state = MutableStateFlow(BoardState())
    val state: StateFlow<BoardState> = _state.asStateFlow()

    private var visible = false
    private var busy = false
    private var timer: Job? = null

    fun setRunFilter(runId: String?) {
        _state.value = _state.value.copy(runFilter = runId)
    }

    /** The board is on screen (true) or not; refreshing only runs while shown. */
    fun setVisible(visible: Boolean) {
        this.visible = visible
        schedule()
    }

    suspend fun refresh() {
        if (busy) return
        busy = true
        _state.value = _state.value.copy(refreshing = _state.value.board != null)
        try {
            val board = scope.async { guard { source.board(projectId) } }
            val live = scope.async { guard { source.live(projectId) } }
            var s = applyBoard(_state.value, board.await())
            s = applyLive(s, live.await())
            _state.value = s.copy(refreshing = false)
        } finally {
            busy = false
            if (_state.value.refreshing) _state.value = _state.value.copy(refreshing = false)
            schedule()
        }
    }

    private suspend fun guard(read: suspend () -> Any): Any = try {
        read()
    } catch (e: Exception) {
        if (e is kotlinx.coroutines.CancellationException) throw e
        e
    }

    private fun applyBoard(s: BoardState, result: Any): BoardState = when (result) {
        is ProjectBoard -> s.copy(
            board = result,
            readAt = clock(),
            staleSince = null,
            error = null,
            load = if (result.beadsPresent) BoardLoad.Ready else BoardLoad.NoBeads,
        )
        is ProjectBoardUnsupported -> s.copy(board = null, load = BoardLoad.Unsupported)
        else -> {
            val error = (result as? ProjectBoardError)?.message
            if (s.board != null) s.copy(error = error, staleSince = s.staleSince ?: clock()) else s.copy(error = error, load = BoardLoad.Failed)
        }
    }

    private fun applyLive(s: BoardState, result: Any): BoardState {
        if (result is LiveRuns) {
            val live = if (result.cursor >= s.live.cursor) result else s.live
            val filter = s.runFilter?.takeIf { f -> live.runs.any { it.runId == f } }
            return s.copy(live = live, runFilter = filter)
        }
        return if (s.board != null) s.copy(staleSince = s.staleSince ?: clock()) else s
    }

    private fun schedule() {
        timer?.cancel()
        timer = null
        if (!visible || !_state.value.hasLiveCards) return
        timer = scope.launch {
            delay(intervalMs)
            refresh()
        }
    }

    fun close() {
        visible = false
        timer?.cancel()
    }
}
