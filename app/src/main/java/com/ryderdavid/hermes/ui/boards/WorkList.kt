package com.ryderdavid.hermes.ui.boards

import androidx.compose.runtime.Immutable
import com.ryderdavid.hermes.data.kanban.BeadState
import com.ryderdavid.hermes.data.kanban.KanbanBoardState
import com.ryderdavid.hermes.data.kanban.KanbanLiveMode
import com.ryderdavid.hermes.data.kanban.KanbanLoad
import com.ryderdavid.hermes.data.kanban.KanbanTask
import com.ryderdavid.hermes.data.kanban.KanbanWorker
import com.ryderdavid.hermes.data.kanban.ProjectBead

/*
 * The Project page's one Work list (openspec: unified-work-list). A bead is the row and the
 * Kanban card made for it is the row's state, so nothing is listed twice. Cards that came from
 * no bead are rows of their own.
 */

/** The four pills, in the order work moves through them. */
enum class WorkStage { Active, UpNext, Blocked, Done }

val WorkStageOrder = listOf(WorkStage.Active, WorkStage.UpNext, WorkStage.Blocked, WorkStage.Done)

fun workStageLabel(stage: WorkStage) = when (stage) {
    WorkStage.Active -> "Active"
    WorkStage.UpNext -> "Up next"
    WorkStage.Blocked -> "Blocked"
    WorkStage.Done -> "Done"
}

/** Where one row stands. Declared in the order Active shows them. */
enum class WorkPhase {
    /** A worker is on its card. */
    Running,

    /** Its card waits for the owner's review. */
    Review,

    /** The bead is in progress with no card: someone is on it in a chat. */
    InChat,

    /** Its card waits for a worker. */
    Queued,
    UpNext,
    Blocked,
    Done,
}

/** One row: a bead, the card that carries it, or both. Never neither. */
@Immutable
data class WorkItem(val bead: ProjectBead?, val task: KanbanTask?, val phase: WorkPhase) {
    val stage: WorkStage
        get() = when (phase) {
            WorkPhase.Running, WorkPhase.Review, WorkPhase.InChat, WorkPhase.Queued -> WorkStage.Active
            WorkPhase.UpNext -> WorkStage.UpNext
            WorkPhase.Blocked -> WorkStage.Blocked
            WorkPhase.Done -> WorkStage.Done
        }

    /** Stable across refreshes: the bead when there is one, so a row keeps its place when its card changes. */
    val key: String get() = bead?.let { "bead-${it.id}" } ?: "card-${task?.id}"
    val isEpic: Boolean get() = bead?.isEpic == true

    /** The card is what blocks this row (it needs the owner), not the bead's own dependencies. */
    val cardBlocked: Boolean get() = phase == WorkPhase.Blocked && task?.status == "blocked"
}

private val TITLE_BEAD = Regex("""^\[([^\]\s]+)]\s""")
private const val BODY_BEAD = "Bead: "

/**
 * The project bead a card was made for: the bridge's link, the bead's own linked task, then the
 * marks "Hand to a worker" leaves (`[bead-id] ` title prefix, `Bead: <id>` first body line).
 */
private fun beadIdOf(task: KanbanTask, state: KanbanBoardState, byLinkedTask: Map<String, String>, known: Set<String>): String? {
    val candidates = sequenceOf(
        state.bead(task.id)?.beadId,
        byLinkedTask[task.id],
        TITLE_BEAD.find(task.title)?.groupValues?.get(1),
        task.body?.lineSequence()?.firstOrNull()?.takeIf { it.startsWith(BODY_BEAD) }?.removePrefix(BODY_BEAD)?.trim(),
    )
    return candidates.firstOrNull { it != null && it in known }
}

/** Lower is more alive: the card a bead with several shows. */
private fun aliveRank(status: String) = when (status) {
    "running" -> 0
    "review" -> 1
    "blocked" -> 2
    "done", "archived" -> 4
    else -> 3
}

private fun cardPhase(status: String): WorkPhase = when (status) {
    "running" -> WorkPhase.Running
    "review" -> WorkPhase.Review
    "blocked" -> WorkPhase.Blocked
    "done", "archived" -> WorkPhase.Done
    else -> WorkPhase.Queued
}

private fun beadPhase(bead: ProjectBead): WorkPhase = when (bead.state) {
    BeadState.Closed -> WorkPhase.Done
    BeadState.Blocked -> WorkPhase.Blocked
    BeadState.InProgress -> WorkPhase.InChat
    else -> WorkPhase.UpNext
}

/** Every row of the Work list: beads in the bridge's order, then the cards that have no bead. */
fun workItems(state: KanbanBoardState): List<WorkItem> {
    val known = state.projectBeads.mapTo(HashSet()) { it.id }
    val byLinkedTask = state.projectBeads.mapNotNull { b -> b.linkedTaskId?.let { it to b.id } }.toMap()
    val cardsByBead = HashMap<String, MutableList<KanbanTask>>()
    val loose = ArrayList<KanbanTask>()
    for (task in state.tasks) {
        val beadId = beadIdOf(task, state, byLinkedTask, known)
        if (beadId == null) loose += task else cardsByBead.getOrPut(beadId) { ArrayList() } += task
    }
    val mostAlive = compareBy<KanbanTask> { aliveRank(it.status) }.thenByDescending { it.createdAt ?: 0L }
    val beadRows = state.projectBeads.map { bead ->
        val card = cardsByBead[bead.id]?.minWithOrNull(mostAlive)
        val own = beadPhase(bead)
        val fromCard = card?.let { cardPhase(it.status) }
        val phase = when {
            // A closed bead is done whatever its card says.
            own == WorkPhase.Done -> WorkPhase.Done
            // A finished card on a bead that is still open: the bead speaks for itself.
            fromCard == null || fromCard == WorkPhase.Done -> own
            else -> fromCard
        }
        WorkItem(bead, card, phase)
    }
    return beadRows + loose.map { WorkItem(null, it, cardPhase(it.status)) }
}

/** One stage's rows for the chosen kind. Cards with no bead count as tickets. */
fun List<WorkItem>.inStage(stage: WorkStage, kind: BeadKindFilter): List<WorkItem> {
    val rows = filter { it.stage == stage && it.isEpic == (kind == BeadKindFilter.Epics) }
    return if (stage == WorkStage.Active) rows.sortedWith(compareBy({ it.phase.ordinal }, { it.bead?.priority ?: 2 })) else rows
}

/** The chosen stage, else the first with rows. */
fun defaultWorkStage(items: List<WorkItem>, chosen: WorkStage?, kind: BeadKindFilter): WorkStage =
    chosen ?: WorkStageOrder.firstOrNull { items.inStage(it, kind).isNotEmpty() } ?: WorkStage.Active

/** "board · 9 open · 1 running · live", or "… · updated 2 min ago" when the board is polled. */
fun workSubtitle(state: KanbanBoardState?, now: Long): String? {
    if (state?.load != KanbanLoad.Ready) return null
    val items = workItems(state)
    val open = items.count { it.stage != WorkStage.Done }
    val running = items.count { it.phase == WorkPhase.Running }
    val fresh = if (state.live == KanbanLiveMode.Streaming && state.staleSince == null) "live" else updatedLabel(state.readAt, now)
    return listOfNotNull(state.target?.name, "$open open", "$running running".takeIf { running > 0 }, fresh).joinToString(" · ")
}

/** What a row's card is doing, in one line; null when the row's own badges say it all. [nowMs] is the phone's clock. */
fun workerLine(item: WorkItem, worker: KanbanWorker?, nowMs: Long): String? {
    val task = item.task
    return when (item.phase) {
        WorkPhase.Running -> {
            val started = worker?.startedAt ?: task?.currentRunStartedAt
            listOfNotNull(
                started?.let { "Running ${durationLabel(nowMs / 1000 - it)}" } ?: "Running",
                (worker?.profile ?: task?.assignee)?.let { "worker $it" },
            ).joinToString(" · ")
        }
        WorkPhase.Review -> "Needs your review"
        WorkPhase.InChat -> "In progress in a chat"
        WorkPhase.Queued -> when (val waits = task?.parents ?: 0) {
            0 -> "Queued · waiting for a worker"
            1 -> "Queued · waits on 1 card"
            else -> "Queued · waits on $waits cards"
        }
        WorkPhase.Blocked -> if (task?.status == "blocked") runLine(task, worker, nowMs) ?: "Blocked · open the card to see why" else null
        WorkPhase.UpNext, WorkPhase.Done -> null
    }
}
