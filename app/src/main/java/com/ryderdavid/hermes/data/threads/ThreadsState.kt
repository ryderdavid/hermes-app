package com.ryderdavid.hermes.data.threads

import androidx.compose.runtime.Immutable

/** Where a steer the user sent stands. */
enum class ThreadSteerStatus {
    Sending,
    /** Queued by the gateway for the thread's next step. */
    Sent,
    /** The thread took another step after the steer was queued. */
    Acknowledged,
    /** The thread finished, or refused, before the steer could apply. */
    DidNotLand,
}

data class ThreadSteerRecord(val text: String, val status: ThreadSteerStatus)

/** How a thread question stands, as far as this device knows. */
enum class ThreadQuestionState {
    Pending,
    /** "Let coordinator decide" was sent; no answer yet. */
    Deciding,
    Answered,
    Expired,
    /** The thread stopped waiting: it was stopped, or it finished. */
    Cancelled,
    /** No longer open, and this device did not see how it ended. */
    Closed,
}

data class ThreadQuestionRecord(
    val subagentId: String,
    val state: ThreadQuestionState,
    val answer: String? = null,
    val answeredBy: ThreadAnsweredBy? = null,
    /** When the owner's reply from this device was delivered. */
    val answeredAt: Long? = null,
) {
    val isOpen: Boolean get() = state == ThreadQuestionState.Pending || state == ThreadQuestionState.Deciding
}

/** The reply could not be delivered because the question is no longer open. */
class ThreadQuestionClosedException(message: String) : Exception(message)

/** One chat's threads, as one immutable snapshot. */
@Immutable
data class ThreadsState(
    val support: ThreadSupport = ThreadSupport.NONE,
    /** In first-seen order. */
    val threads: Map<String, AgentThread> = emptyMap(),
    val questions: Map<String, ThreadQuestionRecord> = emptyMap(),
    /** Updates and questions delivered live that stored history may not show yet. */
    val liveMessages: List<ThreadMessageAnnotation> = emptyList(),
    val steers: Map<String, ThreadSteerRecord> = emptyMap(),
    val queuePositions: Map<String, Int> = emptyMap(),
    /** New threads are paused for every chat on this gateway. */
    val paused: Boolean = false,
    val slotsInUse: Int? = null,
    val slotLimit: Int? = null,
    val slotModel: String? = null,
    /** Kanban cards this chat launched, read only, sorted for display. */
    val kanban: List<KanbanThread> = emptyList(),
    /** The last roster read failed: rows may be stale. */
    val rosterStale: Boolean = false,
    /** The session's coordinator flag, when known. */
    val coordinatorMode: Boolean? = null,
) {
    fun thread(id: String): AgentThread? = threads[id]

    val hasThreads: Boolean get() = threads.isNotEmpty()

    /** Needs-you first, then running, queued, and finished threads newest first. */
    val sorted: List<AgentThread>
        get() {
            val order = threads.keys.withIndex().associate { (i, id) -> id to i }
            return threads.values.sortedWith { a, b ->
                val rank = rank(a.state).compareTo(rank(b.state))
                when {
                    rank != 0 -> rank
                    a.state.isFinished -> {
                        val aEnd = a.endedAt
                        val bEnd = b.endedAt
                        if (aEnd != null && bEnd != null && aEnd != bEnd) bEnd.compareTo(aEnd)
                        else order.getValue(b.id).compareTo(order.getValue(a.id))
                    }
                    else -> order.getValue(a.id).compareTo(order.getValue(b.id))
                }
            }
        }

    val active: List<AgentThread> get() = sorted.filter { it.state.isActive }
    val finished: List<AgentThread> get() = sorted.filter { it.state.isFinished }

    /** Threads in the order they were started; ones only known from a failure record are left out. */
    val inStartOrder: List<AgentThread> get() = threads.values.filter { it.spawnedAt != null }

    val runningCount: Int get() = threads.values.count { it.state == AgentThreadState.Running } +
        kanban.count { it.status == KanbanThreadStatus.Running }
    val needsYouCount: Int get() = threads.values.count { it.state == AgentThreadState.NeedsYou }

    /**
     * How [questionId] of thread [subagentId] stands. A question this device has no record
     * of is open only while the roster says that thread still waits on it.
     */
    fun questionRecord(subagentId: String, questionId: String): ThreadQuestionRecord =
        questions[questionId] ?: ThreadQuestionRecord(
            subagentId,
            if (threads[subagentId]?.pendingQuestion?.questionId == questionId) ThreadQuestionState.Pending else ThreadQuestionState.Closed,
        )

    private fun rank(state: AgentThreadState) = when (state) {
        AgentThreadState.NeedsYou -> 0
        AgentThreadState.Running -> 1
        AgentThreadState.Queued -> 2
        else -> 3
    }
}
