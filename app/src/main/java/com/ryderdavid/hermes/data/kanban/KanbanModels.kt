package com.ryderdavid.hermes.data.kanban

import androidx.compose.runtime.Immutable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull

/*
 * The stock Hermes Kanban plugin's REST shapes (`plugins/kanban/dashboard/plugin_api.py`, served
 * under `/api/plugins/kanban/` on the dashboard origin). Parsing is lenient: a card needs only an
 * id; every other field is optional, so a newer Hermes that adds or drops a field still reads.
 * Times are epoch seconds, as the plugin sends them.
 */

class KanbanFormatException(message: String) : Exception(message)

private fun JsonElement?.text(): String? =
    (this as? JsonPrimitive)?.takeIf { it !is JsonNull && it.isString }?.content?.takeIf { it.isNotBlank() }

private fun JsonElement?.num(): Long? = (this as? JsonPrimitive)?.takeIf { it !is JsonNull && !it.isString }?.let { p ->
    p.longOrNull ?: p.doubleOrNull?.toLong()
}

private fun JsonElement?.flag(): Boolean = (this as? JsonPrimitive)?.takeIf { it !is JsonNull && !it.isString }?.booleanOrNull == true

private fun JsonElement?.maps(): List<JsonObject> = (this as? JsonArray)?.filterIsInstance<JsonObject>().orEmpty()

private fun JsonElement?.texts(): List<String> = (this as? JsonArray)?.mapNotNull { it.text() }.orEmpty()

/** The board's columns as the app shows them, in lane order. Kanban has more statuses; the rest are "Other open". */
enum class KanbanColumn { InProgress, Ready, Blocked, Other, Done }

/** Kanban statuses: triage, todo, scheduled, ready, running, blocked, review, done, archived. */
fun kanbanColumnOf(status: String?): KanbanColumn = when (status) {
    "running" -> KanbanColumn.InProgress
    "ready" -> KanbanColumn.Ready
    "blocked" -> KanbanColumn.Blocked
    "done", "archived" -> KanbanColumn.Done
    else -> KanbanColumn.Other
}

/** One board from `GET /boards`. */
@Immutable
data class KanbanBoardInfo(
    val slug: String,
    val name: String,
    val projectId: String? = null,
    val projectName: String? = null,
    val defaultWorkdir: String? = null,
    val archived: Boolean = false,
    val isCurrent: Boolean = false,
    /** Live (non-archived) cards. */
    val total: Int = 0,
) {
    companion object {
        fun parse(o: JsonObject): KanbanBoardInfo? {
            val slug = o["slug"].text() ?: return null
            return KanbanBoardInfo(
                slug = slug,
                name = o["name"].text() ?: slug,
                projectId = o["project_id"].text(),
                projectName = o["project_name"].text(),
                defaultWorkdir = o["default_workdir"].text(),
                archived = o["archived"].flag(),
                isCurrent = o["is_current"].flag(),
                total = o["total"].num()?.toInt() ?: 0,
            )
        }
    }
}

/** `GET /boards`: every board and which one is active. */
@Immutable
data class KanbanBoards(val boards: List<KanbanBoardInfo>, val current: String?) {
    companion object {
        fun parse(o: JsonObject) = KanbanBoards(o["boards"].maps().mapNotNull(KanbanBoardInfo::parse), o["current"].text())
    }
}

/** One card (a Kanban task), as `GET /board` and `GET /tasks/{id}` send it. */
@Immutable
data class KanbanTask(
    val id: String,
    val title: String,
    val status: String,
    val body: String? = null,
    val assignee: String? = null,
    val priority: Int = 0,
    val createdBy: String? = null,
    val createdAt: Long? = null,
    val startedAt: Long? = null,
    val completedAt: Long? = null,
    val projectId: String? = null,
    val workspacePath: String? = null,
    val idempotencyKey: String? = null,
    val currentRunId: Long? = null,
    val currentRunStartedAt: Long? = null,
    val workerPid: Long? = null,
    val lastHeartbeatAt: Long? = null,
    /** The newest run's summary: the block reason while blocked, the hand-off when done (a 200-character preview on the board). */
    val latestSummary: String? = null,
    val blockKind: String? = null,
    val consecutiveFailures: Int = 0,
    val lastFailureError: String? = null,
    val commentCount: Int = 0,
    val parents: Int = 0,
    val children: Int = 0,
    /**
     * The board this card lives on when it is not the shown board (a dev-loop card on the shared
     * default board); null for the shown board's own cards. Set by the app, not the plugin.
     */
    val board: String? = null,
) {
    val column: KanbanColumn get() = kanbanColumnOf(status)
    val running: Boolean get() = status == "running"

    companion object {
        fun parse(o: JsonObject): KanbanTask {
            val id = o["id"].text() ?: throw KanbanFormatException("card without an id")
            val links = o["link_counts"] as? JsonObject
            return KanbanTask(
                id = id,
                title = o["title"].text() ?: id,
                status = o["status"].text() ?: "todo",
                body = o["body"].text(),
                assignee = o["assignee"].text(),
                priority = o["priority"].num()?.toInt() ?: 0,
                createdBy = o["created_by"].text(),
                createdAt = o["created_at"].num(),
                startedAt = o["started_at"].num(),
                completedAt = o["completed_at"].num(),
                projectId = o["project_id"].text(),
                workspacePath = o["workspace_path"].text(),
                idempotencyKey = o["idempotency_key"].text(),
                currentRunId = o["current_run_id"].num(),
                currentRunStartedAt = o["current_run_started_at"].num(),
                workerPid = o["worker_pid"].num(),
                lastHeartbeatAt = o["last_heartbeat_at"].num(),
                latestSummary = o["latest_summary"].text(),
                blockKind = o["block_kind"].text(),
                consecutiveFailures = o["consecutive_failures"].num()?.toInt() ?: 0,
                lastFailureError = o["last_failure_error"].text(),
                commentCount = o["comment_count"].num()?.toInt() ?: 0,
                parents = links?.get("parents").num()?.toInt() ?: 0,
                children = links?.get("children").num()?.toInt() ?: 0,
            )
        }
    }
}

/** `GET /board?board=…`: every live card grouped by status, and the newest event id (the live stream's cursor). */
@Immutable
data class KanbanBoardSnapshot(
    val tasks: List<KanbanTask>,
    val latestEventId: Long,
    /** The server's clock (epoch seconds) when it answered. */
    val now: Long?,
    val assignees: List<String> = emptyList(),
) {
    fun column(column: KanbanColumn) = tasks.filter { it.column == column }

    companion object {
        fun parse(o: JsonObject): KanbanBoardSnapshot {
            val columns = o["columns"] as? JsonArray ?: throw KanbanFormatException("board without columns")
            val tasks = columns.filterIsInstance<JsonObject>().flatMap { c -> c["tasks"].maps().map(KanbanTask::parse) }
            return KanbanBoardSnapshot(tasks, o["latest_event_id"].num() ?: 0, o["now"].num(), o["assignees"].texts())
        }
    }
}

@Immutable
data class KanbanComment(val id: Long?, val author: String?, val body: String, val createdAt: Long?) {
    companion object {
        fun parse(o: JsonObject): KanbanComment? {
            val body = o["body"].text() ?: return null
            return KanbanComment(o["id"].num(), o["author"].text(), body, o["created_at"].num())
        }
    }
}

/** One `task_events` row: from `GET /tasks/{id}` and the live events stream. */
@Immutable
data class KanbanEvent(
    val id: Long,
    val taskId: String?,
    val runId: Long?,
    val kind: String,
    val payload: JsonObject?,
    val createdAt: Long?,
) {
    /** Gateway session id carried by `owner_admitted` events. */
    val sessionId: String? get() = payload?.get("session_id").text()
    /** Optional progress note carried by `heartbeat` events. */
    val note: String? get() = payload?.get("note").text()

    companion object {
        fun parse(o: JsonObject): KanbanEvent? {
            val id = o["id"].num() ?: return null
            return KanbanEvent(id, o["task_id"].text(), o["run_id"].num(), o["kind"].text() ?: "event", o["payload"] as? JsonObject, o["created_at"].num())
        }
    }
}

/** One worker run of a card (`task_runs`). */
@Immutable
data class KanbanRun(
    val id: Long,
    val taskId: String?,
    val profile: String?,
    val status: String?,
    val outcome: String?,
    val summary: String?,
    val error: String?,
    val startedAt: Long?,
    val endedAt: Long?,
    val workerPid: Long?,
    val lastHeartbeatAt: Long?,
    val maxRuntimeSeconds: Long?,
    val changedFiles: List<String> = emptyList(),
    val commit: String? = null,
    /** A dev-loop app worker's build offer (`metadata.offer`), its version, and the calls an autopilot worker made. */
    val offerId: String? = null,
    val version: String? = null,
    val calls: List<String> = emptyList(),
) {
    /** Still going: no end recorded. */
    val active: Boolean get() = endedAt == null

    companion object {
        fun parse(o: JsonObject): KanbanRun? {
            val id = o["id"].num() ?: return null
            val meta = o["metadata"] as? JsonObject
            return KanbanRun(
                id = id,
                taskId = o["task_id"].text(),
                profile = o["profile"].text(),
                status = o["status"].text(),
                outcome = o["outcome"].text(),
                summary = o["summary"].text(),
                error = o["error"].text(),
                startedAt = o["started_at"].num(),
                endedAt = o["ended_at"].num(),
                workerPid = o["worker_pid"].num(),
                lastHeartbeatAt = o["last_heartbeat_at"].num(),
                maxRuntimeSeconds = o["max_runtime_seconds"].num(),
                changedFiles = meta?.get("changed_files").texts(),
                commit = meta?.get("commit").text(),
                offerId = meta?.get("offer").text(),
                version = meta?.get("version").text(),
                calls = meta?.get("calls").texts(),
            )
        }
    }
}

/** A parent or child card as `GET /tasks/{id}` names it in `link_tasks`. */
@Immutable
data class KanbanLinkedTask(val id: String, val title: String, val status: String) {
    /** Not finished: a child waiting on it still waits. */
    val open: Boolean get() = status != "done" && status != "archived"

    companion object {
        fun parse(o: JsonObject): KanbanLinkedTask? {
            val id = o["id"].text() ?: return null
            return KanbanLinkedTask(id, o["title"].text() ?: id, o["status"].text() ?: "todo")
        }
    }
}

/** `GET /tasks/{id}`: one card in full. Runs are newest first. */
@Immutable
data class KanbanTaskDetail(
    val task: KanbanTask,
    val comments: List<KanbanComment>,
    val events: List<KanbanEvent>,
    val runs: List<KanbanRun>,
    val parentIds: List<String> = emptyList(),
    val childIds: List<String> = emptyList(),
    /** Titles and statuses of the parents and children. */
    val linkTasks: List<KanbanLinkedTask> = emptyList(),
) {
    /** The open parent cards this one waits on. */
    val openParents: List<KanbanLinkedTask>
        get() = parentIds.mapNotNull { id -> linkTasks.firstOrNull { it.id == id } ?: KanbanLinkedTask(id, id, "todo").takeIf { linkTasks.isEmpty() } }
            .filter { it.open }

    /** Why the card stopped, as its newest `blocked` / `dependency_wait` event says. */
    val blockReason: String?
        get() = events.asSequence()
            .filter { it.kind == "blocked" || it.kind == "dependency_wait" }
            .maxByOrNull { it.id }
            ?.payload?.get("reason").text()

    /** The run a Stop ends: the card's current run while it has not ended. */
    val activeRun: KanbanRun? get() = runs.firstOrNull { it.active && (task.currentRunId == null || it.id == task.currentRunId) }

    /**
     * The active worker's gateway `session_id`, extracted from the newest `owner_admitted` event
     * for the current run. Null when no `owner_admitted` event exists for the current run.
     */
    val activeSessionId: String?
        get() {
            val runId = task.currentRunId ?: activeRun?.id
            return events
                .asSequence()
                .filter { it.kind == "owner_admitted" && (runId == null || it.runId == runId) }
                .maxByOrNull { it.id }
                ?.sessionId
        }

    /** Latest heartbeat note for the current run, falling back to the task's latest summary. */
    val latestActivity: String?
        get() {
            val runId = task.currentRunId ?: activeRun?.id
            val note = events
                .asSequence()
                .filter { it.kind == "heartbeat" && (runId == null || it.runId == runId) && it.note != null }
                .maxByOrNull { it.id }
                ?.note
            return note ?: task.latestSummary
        }

    companion object {
        fun parse(o: JsonObject): KanbanTaskDetail {
            val task = KanbanTask.parse(o["task"] as? JsonObject ?: throw KanbanFormatException("no task"))
            val links = o["links"] as? JsonObject
            return KanbanTaskDetail(
                task = task,
                comments = o["comments"].maps().mapNotNull(KanbanComment::parse),
                events = o["events"].maps().mapNotNull(KanbanEvent::parse),
                runs = o["runs"].maps().mapNotNull(KanbanRun::parse).sortedByDescending { it.id },
                parentIds = links?.get("parents").texts(),
                childIds = links?.get("children").texts(),
                linkTasks = o["link_tasks"].maps().mapNotNull(KanbanLinkedTask::parse),
            )
        }
    }
}

/** `GET /tasks/{id}/log`: the worker's stdout/stderr. */
@Immutable
data class KanbanLog(val exists: Boolean, val content: String, val sizeBytes: Long, val truncated: Boolean) {
    companion object {
        val NONE = KanbanLog(false, "", 0, false)

        fun parse(o: JsonObject) = KanbanLog(
            exists = o["exists"].flag(),
            content = (o["content"] as? JsonPrimitive)?.takeIf { it.isString }?.content.orEmpty(),
            sizeBytes = o["size_bytes"].num() ?: 0,
            truncated = o["truncated"].flag(),
        )
    }
}

/** One entry of `GET /workers/active`: a running card's live worker. */
@Immutable
data class KanbanWorker(
    val runId: Long,
    val taskId: String,
    val profile: String?,
    val workerPid: Long?,
    val startedAt: Long?,
    val lastHeartbeatAt: Long?,
    val sessionId: String? = null,
) {
    companion object {
        fun parse(o: JsonObject): KanbanWorker? {
            val run = o["run_id"].num() ?: return null
            val task = o["task_id"].text() ?: return null
            return KanbanWorker(
                run,
                task,
                o["profile"].text(),
                o["worker_pid"].num(),
                o["started_at"].num(),
                o["last_heartbeat_at"].num(),
                o["session_id"].text(),
            )
        }

        /** Keyed by card id. */
        fun parseList(o: JsonObject): Map<String, KanbanWorker> = o["workers"].maps().mapNotNull(::parse).associateBy { it.taskId }
    }
}

/** One frame of the live events WebSocket: `{events:[…], cursor:N}`. */
@Immutable
data class KanbanEventsFrame(val events: List<KanbanEvent>, val cursor: Long) {
    companion object {
        fun parse(o: JsonObject): KanbanEventsFrame {
            val events = o["events"].maps().mapNotNull(KanbanEvent::parse)
            return KanbanEventsFrame(events, o["cursor"].num() ?: events.maxOfOrNull { it.id } ?: 0)
        }
    }
}
