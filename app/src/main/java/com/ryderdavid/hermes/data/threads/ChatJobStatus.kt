package com.ryderdavid.hermes.data.threads

import com.ryderdavid.hermes.core.network.HttpException
import com.ryderdavid.hermes.data.devloop.DevRequest
import com.ryderdavid.hermes.data.kanban.KanbanTask

/**
 * Where a chat's Kanban jobs stand (kanban-jobs-in-chat). A dev-loop card is read from the
 * plugin's `GET /requests` (status, board, bead, hand-off); any other card, or every card when
 * dev-loop is absent, from the stock Kanban plugin by id.
 *
 * A card missing from the board it was named on is Closed. A card no one named a board for is
 * looked for on the chat's project board, then the current board; missing from both, it is
 * Unknown with no board, so no card screen is offered for a board it is not on. A card whose
 * board could not be read keeps no status.
 */
class ChatJobStatusReader(
    /** dev-loop's requests; null when the plugin is absent or the read failed. */
    private val devLoopRequests: suspend () -> List<DevRequest>?,
    private val kanbanTask: suspend (board: String, taskId: String) -> KanbanTask,
    /** The board a dev-loop card with none named is on (the Kanban plugin's current). */
    private val defaultBoard: suspend () -> String?,
    /** The board of the project the chat is in; null outside a project or when it has none. */
    private val projectBoard: suspend () -> String? = { null },
) {
    /**
     * dev-loop's last answer. A failed read (a timeout, a dropped connection) reuses it rather
     * than guessing a board: one bad poll must not turn a known running card into a missing one.
     */
    @Volatile private var lastRequests: List<DevRequest>? = null

    suspend fun read(jobs: List<ChatJob>): List<ChatJobView> {
        if (jobs.isEmpty()) return emptyList()
        val requests = if (jobs.any { it.requestId != null }) {
            (attempt { devLoopRequests() }?.also { lastRequests = it }) ?: lastRequests
        } else null
        val cards = requests.orEmpty().flatMap { r -> r.cards.map { it.card to it } }.toMap()
        val current = Lazily { attempt { defaultBoard() } }
        val project = Lazily { attempt { projectBoard() } }
        return jobs.map { job ->
            val dev = cards[job.card]
            if (dev != null) {
                val status = ChatJobs.status(dev.status)
                // dev-loop's null board is its current board (cards filed before boards were recorded).
                val board = dev.board ?: job.board ?: current.get()
                // dev-loop's `result` is the task's, often empty: the hand-off ("merged into
                // main; …") is the newest run's summary, which the Kanban plugin serves.
                val result = dev.result ?: if (status.finished && board != null) attempt { kanbanTask(board, job.card).latestSummary } else null
                return@map ChatJobView(
                    job = job,
                    title = ChatJobs.displayTitle(dev.title),
                    status = status,
                    board = board,
                    bead = dev.bead ?: job.bead,
                    result = result,
                )
            }
            job.board?.let { return@map readNamed(job, it) }
            readGuessed(job, listOfNotNull(project.get(), current.get()).distinct())
        }
    }

    /** A card on the board it was named on: a 404 there means the board no longer has it. */
    private suspend fun readNamed(job: ChatJob, board: String): ChatJobView = try {
        view(job, board, kanbanTask(board, job.card))
    } catch (e: HttpException) {
        ChatJobView(job, job.card, if (e.code == 404) KanbanThreadStatus.Closed else KanbanThreadStatus.Unknown, board)
    } catch (e: Exception) {
        if (e is kotlinx.coroutines.CancellationException) throw e
        ChatJobView(job, job.card, KanbanThreadStatus.Unknown, board)
    }

    /** A card no one named a board for: the first of [boards] that has it, else Unknown and no board. */
    private suspend fun readGuessed(job: ChatJob, boards: List<String>): ChatJobView {
        for (board in boards) {
            val task = attempt { kanbanTask(board, job.card) } ?: continue
            return view(job, board, task)
        }
        return ChatJobView(job, job.card, KanbanThreadStatus.Unknown, null)
    }

    private fun view(job: ChatJob, board: String, task: KanbanTask) =
        ChatJobView(job, ChatJobs.displayTitle(task.title), ChatJobs.status(task.status), board, job.bead, task.latestSummary)

    /** One read per [read] call, made only when a job needs it. */
    private class Lazily(private val load: suspend () -> String?) {
        private var done = false
        private var value: String? = null
        suspend fun get(): String? {
            if (!done) { value = load(); done = true }
            return value
        }
    }

    private suspend fun <T> attempt(block: suspend () -> T): T? = try {
        block()
    } catch (e: Exception) {
        if (e is kotlinx.coroutines.CancellationException) throw e
        null
    }
}

/**
 * The Threads sheet's Kanban rows: what `kanban.threads` gave (a fork gateway), else on stock
 * Hermes this chat's jobs, running first then blocked, in review, queued and finished, each kept
 * in the order the chat started them.
 */
fun ThreadsState.withChatJobs(jobs: List<ChatJobView>): ThreadsState {
    if (kanban.isNotEmpty() || jobs.isEmpty()) return this
    return copy(kanban = jobs.map { it.asKanbanThread() }.sortedBy { AgentThreadsController.kanbanRank(it.status) })
}
