package com.ryderdavid.hermes.data.boards

import androidx.compose.runtime.Immutable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.longOrNull

/*
 * A project's Beads board and the live epic-run cards laid over it, ported
 * from the Flutter `models/project_board.dart`. Parsing is strict on the
 * fields a row cannot do without: a missing one throws [BoardFormatException].
 */

class BoardFormatException(message: String) : Exception(message)

private fun JsonObject.req(key: String): String =
    (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it.isNotEmpty() } ?: throw BoardFormatException("missing $key")

private fun JsonElement?.str(): String? = (this as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it.isNotEmpty() }

/** A JSON integer only (not a string or fraction), as Dart's `is int`. */
private fun JsonElement?.int(): Int? = (this as? JsonPrimitive)?.takeIf { !it.isString }?.let { p ->
    p.longOrNull?.toInt()
}

private fun JsonElement?.long(): Long? = (this as? JsonPrimitive)?.takeIf { !it.isString }?.longOrNull

private fun JsonElement?.isTrue(): Boolean = (this as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull == true

private fun JsonElement?.maps(): List<JsonObject> = (this as? JsonArray)?.filterIsInstance<JsonObject>().orEmpty()

private fun JsonElement?.strings(): List<String> = (this as? JsonArray)?.mapNotNull { it.str() }.orEmpty()

private fun JsonElement?.obj(): JsonObject = this as? JsonObject ?: JsonObject(emptyMap())

enum class BoardColumn { InProgress, Ready, Blocked, Done, Other }

internal fun boardColumnOf(value: String?) = when (value) {
    "in_progress" -> BoardColumn.InProgress
    "ready" -> BoardColumn.Ready
    "blocked" -> BoardColumn.Blocked
    "done" -> BoardColumn.Done
    else -> BoardColumn.Other
}

/** One Beads issue as the board lists it. */
@Immutable
data class BeadRow(
    val id: String,
    val title: String,
    val status: String,
    val column: BoardColumn,
    val priority: Int? = null,
    val issueType: String? = null,
    val labels: List<String> = emptyList(),
    val assignee: String? = null,
    /** Open issues this one waits on. */
    val waitingOn: Int = 0,
    /** Issues waiting on this one. */
    val unlocks: Int = 0,
    val updatedAt: String? = null,
) {
    companion object {
        fun parse(o: JsonObject) = BeadRow(
            id = o.req("id"),
            title = o.req("title"),
            status = o.req("status"),
            column = boardColumnOf(o["board_status"].str()),
            priority = o["priority"].int(),
            issueType = o["issue_type"].str(),
            labels = o["labels"].strings(),
            assignee = o["assignee"].str(),
            waitingOn = o["waiting_on"].int() ?: 0,
            unlocks = o["unlocks"].int() ?: 0,
            updatedAt = o["updated_at"].str(),
        )
    }
}

/** The `projects.beads` result. */
@Immutable
data class ProjectBoard(
    val projectId: String,
    val readAt: Long,
    val beadsPresent: Boolean,
    val issues: List<BeadRow>,
    /** Every closed issue, though only the newest are listed. */
    val doneTotal: Int,
    val truncated: Boolean,
) {
    fun column(column: BoardColumn) = issues.filter { it.column == column }

    companion object {
        fun parse(o: JsonObject) = ProjectBoard(
            projectId = o.req("project_id"),
            readAt = o["read_at"].long() ?: 0,
            beadsPresent = o["beads_present"].isTrue(),
            issues = o["issues"].maps().map(BeadRow::parse),
            doneTotal = o["done_total"].int() ?: 0,
            truncated = o["truncated"].isTrue(),
        )
    }
}

@Immutable
data class BeadLink(val id: String, val title: String? = null, val status: String? = null) {
    companion object {
        fun parse(o: JsonObject) = BeadLink(o.req("id"), o["title"].str(), o["status"].str())
    }
}

/** The `projects.beads.issue` result: one issue in full. */
@Immutable
data class BeadDetail(
    val row: BeadRow,
    val description: String? = null,
    val design: String? = null,
    val acceptanceItems: List<String> = emptyList(),
    val notes: String? = null,
    val createdAt: String? = null,
    val closeReason: String? = null,
    val commentCount: Int = 0,
    val waitingOnIssues: List<BeadLink> = emptyList(),
    val unlocksIssues: List<BeadLink> = emptyList(),
    val parent: BeadLink? = null,
) {
    companion object {
        fun parse(o: JsonObject): BeadDetail {
            val map = o["issue"] as? JsonObject ?: throw BoardFormatException("missing issue")
            return BeadDetail(
                row = BeadRow.parse(map),
                description = map["description"].str(),
                design = map["design"].str(),
                acceptanceItems = map["acceptance_items"].strings(),
                notes = map["notes"].str(),
                createdAt = map["created_at"].str(),
                closeReason = map["close_reason"].str(),
                commentCount = map["comment_count"].int() ?: 0,
                waitingOnIssues = map["waiting_on_issues"].maps().map(BeadLink::parse),
                unlocksIssues = map["unlocks_issues"].maps().map(BeadLink::parse),
                parent = (map["parent"] as? JsonObject)?.let(BeadLink::parse),
            )
        }
    }
}

enum class LivePhase { Queued, Working, HandedOff, Verifying, Landing, Landed, Done, NeedsYou, Other }

fun livePhaseOf(key: String) = when (key) {
    "waiting" -> LivePhase.Queued
    "running" -> LivePhase.Working
    "handed_off" -> LivePhase.HandedOff
    "verifying" -> LivePhase.Verifying
    "accepted", "integrating" -> LivePhase.Landing
    "integrated" -> LivePhase.Landed
    "done" -> LivePhase.Done
    "parked", "blocked" -> LivePhase.NeedsYou
    else -> LivePhase.Other
}

@Immutable
data class RunRoute(val provider: String, val model: String) {
    companion object {
        fun parse(value: JsonElement?): RunRoute? {
            val o = value as? JsonObject ?: return null
            val provider = o["provider"].str() ?: return null
            val model = o["model"].str() ?: return null
            return RunRoute(provider, model)
        }
    }
}

/** An epic run's view of one issue: which phase its card is in. */
@Immutable
data class LiveCard(
    val runId: String,
    val issueId: String,
    val phaseKey: String,
    val phase: LivePhase,
    val phaseLabel: String,
    val live: Boolean,
    val needsYou: Boolean,
    val taskId: String? = null,
    val detail: String? = null,
    val attempt: Int? = null,
    val route: RunRoute? = null,
    val attemptStartedAt: Long? = null,
) {
    companion object {
        fun parse(o: JsonObject): LiveCard {
            val key = o.req("phase")
            return LiveCard(
                runId = o.req("run_id"),
                issueId = o.req("issue_id"),
                taskId = o["task_id"].str(),
                phaseKey = key,
                phase = livePhaseOf(key),
                phaseLabel = o["phase_label"].str() ?: key,
                detail = o["detail"].str(),
                attempt = o["attempt"].int(),
                live = o["live"].isTrue(),
                needsYou = o["needs_you"].isTrue(),
                route = RunRoute.parse(o["route"]),
                attemptStartedAt = o["attempt_started_at"].long(),
            )
        }
    }
}

@Immutable
data class EpicRunSummary(val runId: String, val epicId: String, val status: String, val total: Int, val done: Int, val live: Int, val needsYou: Int) {
    companion object {
        fun parse(o: JsonObject) = EpicRunSummary(
            runId = o.req("run_id"),
            epicId = o.req("epic_id"),
            status = o.req("status"),
            total = o["total"].int() ?: 0,
            done = o["done"].int() ?: 0,
            live = o["live"].int() ?: 0,
            needsYou = o["needs_you"].int() ?: 0,
        )
    }
}

/** The `epic_runs.live` result: the project's epic runs and their cards, keyed by issue id. */
@Immutable
data class LiveRuns(val runs: List<EpicRunSummary>, val cards: Map<String, LiveCard>, val cursor: Long) {
    companion object {
        val EMPTY = LiveRuns(emptyList(), emptyMap(), -1)

        fun parse(o: JsonObject): LiveRuns {
            val cards = LinkedHashMap<String, LiveCard>()
            for (raw in o["cards"].maps()) {
                val card = LiveCard.parse(raw)
                cards[card.issueId] = card
            }
            return LiveRuns(o["runs"].maps().map(EpicRunSummary::parse), cards, o["cursor"].long() ?: 0)
        }
    }
}

enum class JourneyState { Done, Active, Pending, Failed, NotReported }

private fun stepOf(value: JsonElement?) = when ((value as? JsonObject)?.get("state").str()) {
    "done" -> JourneyState.Done
    "active" -> JourneyState.Active
    "failed" -> JourneyState.Failed
    "pending" -> JourneyState.Pending
    else -> JourneyState.NotReported
}

@Immutable
data class JourneyAttempt(
    val n: Int,
    val status: String,
    val outcome: String? = null,
    val startedAt: Long? = null,
    val endedAt: Long? = null,
    val error: String? = null,
    val route: RunRoute? = null,
) {
    companion object {
        fun parse(o: JsonObject) = JourneyAttempt(
            n = o["n"].int() ?: 0,
            status = o["status"].str() ?: "unknown",
            outcome = o["outcome"].str(),
            startedAt = o["started_at"].long(),
            endedAt = o["ended_at"].long(),
            error = o["error"].str(),
            route = RunRoute.parse(o["route"]),
        )
    }
}

@Immutable
data class CriterionEvidence(val criterion: String, val evidence: String)

/** The `epic_runs.card` result: how one card was worked, step by step. */
@Immutable
data class CardJourney(
    val card: LiveCard,
    val pickedUp: JourneyState,
    val pickedUpAt: Long?,
    val baseSha: String?,
    val attempts: List<JourneyAttempt>,
    val handoff: JourneyState,
    val handoffAt: Long?,
    val handoffSummary: String?,
    val evidence: List<CriterionEvidence>,
    val changedPaths: Int?,
    val verification: JourneyState,
    val checks: List<Pair<String, Boolean>>,
    /** Acceptance probes; null passed means not run. */
    val probes: List<Pair<String, Boolean?>>,
    val verificationReason: String?,
    val landing: JourneyState,
    val landedSha: String?,
    val closed: JourneyState,
    val cursor: Long,
) {
    companion object {
        fun parse(o: JsonObject): CardJourney {
            val picked = o["picked_up"].obj()
            val handoff = o["handoff"].obj()
            val verification = o["verification"].obj()
            val landing = o["landing"].obj()
            return CardJourney(
                card = LiveCard.parse(o),
                pickedUp = stepOf(o["picked_up"]),
                pickedUpAt = picked["at"].long(),
                baseSha = picked["base_sha"].str(),
                attempts = o["attempts"].maps().map(JourneyAttempt::parse),
                handoff = stepOf(o["handoff"]),
                handoffAt = handoff["at"].long(),
                handoffSummary = handoff["summary"].str(),
                evidence = handoff["evidence"].maps().mapNotNull { e -> e["criterion"].str()?.let { CriterionEvidence(it, e["evidence"].str() ?: "") } },
                changedPaths = handoff["changed_paths"].int(),
                verification = stepOf(o["verification"]),
                checks = verification["checks"].maps().mapNotNull { c -> c["name"].str()?.let { it to c["passed"].isTrue() } },
                probes = verification["probes"].maps().mapNotNull { p ->
                    p["criterion"].str()?.let { it to (p["passed"] as? JsonPrimitive)?.takeIf { v -> !v.isString }?.booleanOrNull }
                },
                verificationReason = verification["reason"].str(),
                landing = stepOf(o["landing"]),
                landedSha = landing["sha"].str(),
                closed = stepOf(o["closed_in_beads"]),
                cursor = o["cursor"].long() ?: 0,
            )
        }
    }
}
