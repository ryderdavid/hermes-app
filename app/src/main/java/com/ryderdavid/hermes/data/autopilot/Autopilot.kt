package com.ryderdavid.hermes.data.autopilot

import androidx.compose.runtime.Immutable
import com.ryderdavid.hermes.data.devloop.DevOffer
import com.ryderdavid.hermes.data.devloop.OfferState
import com.ryderdavid.hermes.data.kanban.KanbanBoards
import com.ryderdavid.hermes.data.kanban.KanbanTaskDetail
import com.ryderdavid.hermes.data.kanban.ProjectKanbanBoard

/*
 * Project chat Autopilot (openspec change project-chat-autopilot): with the composer's Autopilot
 * pill on, a new project chat's first message becomes a goal-mode Kanban card on the project's
 * board instead of a chat turn. The chat then follows that card: later messages are steer
 * comments, and the chat shows Needs you when the worker offers a test build or asks a question.
 */

/** Where a send goes. */
enum class AutopilotRoute { Chat, CreateCard, Comment }

/** Where an autopilot card stands, as the chat shows it. */
@Immutable
sealed interface AutopilotPhase {
    /** True when the chat (and its row in Chats) shows Needs you. */
    val needsYou: Boolean get() = false

    data object Queued : AutopilotPhase
    /** [step] indexes [Autopilot.STEPS]: the step the worker is on. */
    data class Working(val step: Int) : AutopilotPhase
    data class NeedsInput(val question: String) : AutopilotPhase {
        override val needsYou get() = true
    }
    /** The worker offered a build; [stillOffered] while the offer waits for the owner. */
    data class ReadyToTest(val offerId: String, val version: String?, val calls: List<String>, val stillOffered: Boolean) : AutopilotPhase {
        override val needsYou get() = stillOffered
    }
    /** Blocked for another reason (a failed check, a missing capability). */
    data class Blocked(val reason: String?) : AutopilotPhase
    /** The owner pressed Stop. */
    data object Stopped : AutopilotPhase
    data class Done(val summary: String?) : AutopilotPhase
}

object Autopilot {
    /** The process skills every autopilot card pins (the worker still brainstorms, specs, files a bead, builds and tests). */
    /** The Hermes profile that runs autopilot cards. */
    const val WORKER = com.ryderdavid.hermes.data.kanban.WorkerCards.ASSIGNEE

    val SKILLS = listOf("superpowers:brainstorming", "openspec:openspec-propose", com.ryderdavid.hermes.data.kanban.WorkerCards.SKILL)

    /** The live card's steps, in order (the approved mock). */
    val STEPS = listOf("Brainstorm and make the calls", "OpenSpec change", "Bead", "Build and tests", "Test build")

    /** The block reason Stop writes, so the chat can tell a stop from a question. */
    const val STOP_REASON = "Stopped from the Hermes app chat"

    const val TITLE_MAX = 80

    /** Whether the composer shows the Autopilot pill: a new project chat whose project has a board. */
    fun offered(projectId: String?, board: String?, hasMessages: Boolean, linkedTask: String?): Boolean =
        projectId != null && board != null && !hasMessages && linkedTask == null

    fun route(armed: Boolean, linkedTask: String?, hasMessages: Boolean, board: String?): AutopilotRoute = when {
        linkedTask != null -> AutopilotRoute.Comment
        armed && !hasMessages && board != null -> AutopilotRoute.CreateCard
        else -> AutopilotRoute.Chat
    }

    /**
     * Where a kickoff (a message sent from the project page's box, which opens a new project chat)
     * goes: a card when it was sent with Autopilot on and the chat can make one, else a chat turn,
     * so the message is never lost.
     */
    fun kickoffRoute(autopilot: Boolean, board: String?, sessionId: String?, prompt: String): AutopilotRoute =
        if (autopilot && board != null && sessionId != null && prompt.isNotBlank()) AutopilotRoute.CreateCard else AutopilotRoute.Chat

    /**
     * The project's own board: one scoped to it, or one whose default folder is its folder. The
     * active-board fallback ([ProjectKanbanBoard] step 3) does not count; a worker there would not
     * work in the project.
     */
    fun boardFor(projectId: String, projectFolder: String?, boards: KanbanBoards): String? =
        ProjectKanbanBoard.target(projectId, projectFolder, boards)?.takeIf { it.cardsOfProject == null }?.slug

    fun cardTitle(text: String): String {
        val first = text.trim().lineSequence().firstOrNull()?.trim().orEmpty().ifEmpty { "Autopilot request" }
        return if (first.length <= TITLE_MAX) first else first.take(TITLE_MAX - 1).trimEnd() + "…"
    }

    /** `[autopilot]`, what the owner expects of the worker, then the owner's words as typed. */
    fun cardBody(text: String, project: String?): String = buildString {
        append("[autopilot] Sent from ")
        append(project?.let { "the $it project chat" } ?: "a project chat")
        append(" in the Hermes app with Autopilot on. Run the whole process yourself: brainstorm, write the OpenSpec change, ")
        append("file and claim a bead, build test-first and pass the checks. Do not ask the owner to start or approve anything; ")
        append("make the small design calls yourself and record them. Land the work on main through the merge queue, as your worker skill says. ")
        append("Block with kind needs_input only for one question neither the request nor the repository can answer.\n\n")
        append("The owner's words:\n\n")
        append(text.trim())
    }

    /** The furthest step any of [notes] (worker heartbeats, run summaries) shows. */
    fun step(notes: List<String>): Int = notes.maxOfOrNull { stepOf(it.lowercase()) } ?: 0

    private fun stepOf(t: String): Int = when {
        "offer" in t || "test build" in t -> 4
        listOf("gradle", "build", "test", "commit", "implement", "lint").any { it in t } -> 3
        "bead" in t -> 2
        listOf("openspec", "spec", "proposal", "design.md").any { it in t } -> 1
        else -> 0
    }

    /** [detail]'s phase; [offers] are the dev-loop plugin's offers, to tell a waiting offer from an answered one. */
    fun phase(detail: KanbanTaskDetail, offers: List<DevOffer>): AutopilotPhase {
        val task = detail.task
        return when (task.status) {
            "blocked" -> {
                val event = detail.events.filter { it.kind == "blocked" }.maxByOrNull { it.id }
                val reason = event?.payload?.get("reason")?.let { (it as? kotlinx.serialization.json.JsonPrimitive)?.takeIf { p -> p.isString }?.content }
                    ?: detail.runs.firstOrNull()?.summary ?: task.latestSummary
                val kind = task.blockKind ?: event?.payload?.get("kind")?.let { (it as? kotlinx.serialization.json.JsonPrimitive)?.content }
                when {
                    reason == STOP_REASON -> AutopilotPhase.Stopped
                    kind == "needs_input" -> AutopilotPhase.NeedsInput(reason ?: "The worker needs your answer.")
                    else -> AutopilotPhase.Blocked(reason)
                }
            }
            "done", "archived" -> {
                val run = detail.runs.firstOrNull { it.offerId != null }
                if (run?.offerId == null) AutopilotPhase.Done(task.latestSummary ?: detail.runs.firstOrNull()?.summary)
                else {
                    val offer = offers.firstOrNull { it.id == run.offerId }
                    AutopilotPhase.ReadyToTest(
                        offerId = run.offerId,
                        version = run.version ?: offer?.version,
                        calls = run.calls.ifEmpty { callsFromSummary(run.summary ?: task.latestSummary) },
                        stillOffered = offer?.state == OfferState.Offered,
                    )
                }
            }
            "running", "review" -> {
                val notes = detail.events.filter { it.kind == "heartbeat" }.mapNotNull { it.note } + detail.runs.mapNotNull { it.summary }
                AutopilotPhase.Working(step(notes).coerceAtMost(STEPS.lastIndex))
            }
            else -> AutopilotPhase.Queued
        }
    }

    /** `... Calls: a; b; c` in an autopilot worker's hand-off summary. */
    internal fun callsFromSummary(summary: String?): List<String> {
        val tail = summary?.substringAfter("Calls:", "")?.trim().orEmpty()
        return tail.split(';').map { it.trim().trimEnd('.').trim() }.filter { it.isNotEmpty() }
    }
}
