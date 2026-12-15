package com.ryderdavid.hermes.data.kanban

import androidx.compose.runtime.Immutable

/** Why a card stopped, as the owner reads it. */
enum class BlockedKind {
    /** The worker asked the owner something (`needs_input`). */
    NeedsYou,

    /** The run could not go on: `capability`, `transient`, or the failure breaker (crashed, timed out). */
    Failed,

    /** The card waits in `todo` on parent cards (`dependency`); it resumes by itself. */
    Waiting,
}

/** What the owner can do about a stopped card. */
sealed interface BlockedAction {
    /** Unblock (`status: ready`). With a note it is "Send & resume": the note is a comment first. */
    data object Resume : BlockedAction

    /** Unblock for another run on the same model. */
    data object Retry : BlockedAction

    /** Unblock with a model override for the next run. */
    data object RetryOnOpus : BlockedAction {
        const val model = "claude-opus-5-5"
        const val provider = "anthropic"
        const val label = "Retry on Opus 5.5"
    }

    /** Archive the card (`status: archived`). */
    data object Close : BlockedAction
}

/** The card screen's Blocked panel: a headline, the full reason, the actions and the cards waited on. */
@Immutable
data class BlockedPanel(
    val kind: BlockedKind,
    val headline: String,
    val reason: String?,
    val actions: List<BlockedAction>,
    val waitingOn: List<KanbanLinkedTask> = emptyList(),
)

private val FAILED_ACTIONS = listOf(BlockedAction.Retry, BlockedAction.RetryOnOpus, BlockedAction.Close)

/**
 * The Blocked panel for [detail], or null when nothing holds the card. Stock Kanban sends
 * `dependency` blocks to `todo` (never `blocked`), keeps `block_kind` across an unblock, and the
 * failure breaker parks crashed / timed-out cards `blocked` with no kind.
 */
fun blockedPanelOf(detail: KanbanTaskDetail): BlockedPanel? {
    val task = detail.task
    val reason = detail.blockReason ?: task.latestSummary ?: task.lastFailureError ?: detail.runs.firstOrNull()?.error
    return when (task.status) {
        "todo" -> {
            if (task.blockKind != "dependency") return null
            val open = detail.openParents
            if (open.isEmpty()) return null
            BlockedPanel(
                BlockedKind.Waiting,
                if (open.size == 1) "Waiting on another card" else "Waiting on ${open.size} cards",
                reason,
                emptyList(),
                open,
            )
        }
        "blocked" -> when (task.blockKind) {
            "needs_input" -> needsYou(reason)
            "dependency" -> {
                val open = detail.openParents
                if (open.isEmpty()) needsYou(reason)
                else BlockedPanel(BlockedKind.Waiting, "Waiting on another card", reason, emptyList(), open)
            }
            "capability" -> BlockedPanel(BlockedKind.Failed, "The worker can't do this as set up", reason, FAILED_ACTIONS)
            "transient" -> BlockedPanel(BlockedKind.Failed, "A run hit a temporary problem", reason, FAILED_ACTIONS)
            else -> BlockedPanel(
                BlockedKind.Failed,
                failureHeadline(detail.runs.firstOrNull()?.outcome),
                task.lastFailureError ?: detail.runs.firstOrNull()?.error ?: reason,
                FAILED_ACTIONS,
            )
        }
        else -> null
    }
}

private fun needsYou(reason: String?) = BlockedPanel(BlockedKind.NeedsYou, "Needs you", reason, listOf(BlockedAction.Resume))

private fun failureHeadline(outcome: String?) = when (outcome) {
    "crashed" -> "The worker crashed"
    "timed_out" -> "The run timed out"
    "spawn_failed" -> "The worker didn't start"
    "rate_limited" -> "The run hit a rate limit"
    "stale" -> "The worker stopped responding"
    else -> "The card stopped after failed runs"
}
