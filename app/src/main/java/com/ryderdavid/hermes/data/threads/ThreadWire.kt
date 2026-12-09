package com.ryderdavid.hermes.data.threads

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/*
 * Wire shapes of the gateway's thread (background subagent) surface, ported
 * from the Flutter `services/thread_wire.dart`. Every field name the app
 * reads from, or sends to, the gateway for threads lives here.
 */

/** RPC method names. */
object ThreadRpc {
    /** Per-chat roster; params `session_id`. Its first answer is also the support probe. */
    const val LIST = "subagent.list"
    const val TAIL = "subagent.tail"
    /** A worker's stored rows in the chat's history projection plus its live calls. */
    const val TRANSCRIPT = "subagent.transcript"
    const val STEER = "subagent.steer"
    const val INTERRUPT = "subagent.interrupt"
    const val REPLY = "subagent.reply"
    const val CONTINUE = "subagent.continue"
    const val DELEGATION_STATUS = "delegation.status"
    const val DELEGATION_PAUSE = "delegation.pause"
    const val SESSION_MODE_SET = "session.mode.set"
    /** The Kanban cards this chat's agent launched, read only. */
    const val KANBAN_THREADS = "kanban.threads"
    const val KANBAN_TRANSCRIPT = "kanban.thread.transcript"
}

/** Capability keys advertised in `session.info.capabilities`. */
object ThreadCapabilityKey {
    const val ROSTER = "threads.roster"
    const val STEER = "threads.steer"
    const val MESSAGES = "threads.messages"
    const val CONTINUE = "threads.continue"
    const val APPROVALS = "threads.approvals"
    const val COORDINATOR_MODE = "coordinator_mode"
    const val TRANSCRIPT = "threads.transcript"
}

/** Async event types the thread UI consumes. */
object ThreadEventType {
    const val SESSION_INFO = "session.info"
    const val SPAWN_REQUESTED = "subagent.spawn_requested"
    const val START = "subagent.start"
    const val THINKING = "subagent.thinking"
    const val TOOL = "subagent.tool"
    const val PROGRESS = "subagent.progress"
    const val COMPLETE = "subagent.complete"
    /** A thread update or question was delivered as a parent turn. */
    const val MESSAGE = "subagent.message"
    /** Question lifecycle: pending, answered, expired, cancelled. */
    const val QUESTION = "subagent.question"

    val PROGRESS_TYPES = setOf(SPAWN_REQUESTED, START, THINKING, TOOL, PROGRESS, COMPLETE)
}

/** `display_kind` values of the parent turns threads create. */
object ThreadDisplayKind {
    const val MESSAGE = "async_delegation_message"
    const val COMPLETE = "async_delegation_complete"
}

/** Which thread features the connected gateway offers. */
data class ThreadSupport(
    val roster: Boolean = false,
    val steer: Boolean = false,
    val messages: Boolean = false,
    val continueThreads: Boolean = false,
    val approvals: Boolean = false,
    val coordinatorMode: Boolean = false,
    val transcript: Boolean = false,
    /** The gateway has said what it offers. */
    val known: Boolean = false,
) {
    fun merge(other: ThreadSupport) = ThreadSupport(
        roster = roster || other.roster,
        steer = steer || other.steer,
        messages = messages || other.messages,
        continueThreads = continueThreads || other.continueThreads,
        approvals = approvals || other.approvals,
        coordinatorMode = coordinatorMode || other.coordinatorMode,
        transcript = transcript || other.transcript,
        known = known || other.known,
    )

    companion object {
        val NONE = ThreadSupport()
        /** A stock gateway that passed the roster probe. */
        val STOCK = ThreadSupport(roster = true, steer = true, known = true)

        fun fromCapabilities(keys: Set<String>) = ThreadSupport(
            roster = ThreadCapabilityKey.ROSTER in keys,
            steer = ThreadCapabilityKey.STEER in keys,
            messages = ThreadCapabilityKey.MESSAGES in keys,
            continueThreads = ThreadCapabilityKey.CONTINUE in keys,
            approvals = ThreadCapabilityKey.APPROVALS in keys,
            coordinatorMode = ThreadCapabilityKey.COORDINATOR_MODE in keys,
            transcript = ThreadCapabilityKey.TRANSCRIPT in keys,
            known = true,
        )
    }
}

/** A thread's `step` object, or null. */
fun parseThreadStep(value: JsonElement?): AgentThreadStep? {
    val map = value as? JsonObject ?: return null
    val id = (map["id"] as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it.isNotBlank() } ?: return null
    val calls = map["calls"].strictInt()
    return AgentThreadStep(id = id, text = map["text"].text(200), calls = if (calls != null && calls > 0) calls else 0, at = map["at"].epochMs())
}

/** A result line without any `MEDIA:` attachment line a worker left in it. */
internal fun resultLine(value: JsonElement?): String? {
    val text = value.text(2000) ?: return null
    val kept = text.split('\n').filterNot { it.trimStart().startsWith("MEDIA:") }.joinToString("\n").trim()
    return JsonPrimitive(kept).text(200)
}

/** One `model_runs` row, or null when it lacks the CLI or requested model. */
fun parseModelRun(value: JsonElement?): ModelRun? {
    val map = value.map() ?: return null
    val cli = map["cli"].text(40) ?: return null
    val requested = map["requested"].text(200) ?: return null
    val served = (map["served"] as? JsonArray)?.mapNotNull { it.text(200) }
    val hasServed = !served.isNullOrEmpty()
    val startedAt = map["started_at"].epochMs()
    return ModelRun(
        runId = map["run_id"].text(200) ?: "$cli:$requested:${startedAt ?: ""}",
        cli = cli,
        requested = requested,
        served = if (hasServed) served else null,
        servedLabel = if (hasServed) map["served_label"].text(200) else null,
        source = map["source"].text(40),
        mismatch = if (hasServed) map["mismatch"].boolOrNull() else null,
        ok = map["ok"].boolOrNull(),
        startedAt = startedAt,
        durationSeconds = map["duration_seconds"].dbl(),
        warnings = map["warnings"].strings().take(8),
    )
}

/** The `model_runs` list, or null when absent (so a frame without it keeps what is known). */
fun parseModelRuns(value: JsonElement?): List<ModelRun>? {
    val list = value as? JsonArray ?: return null
    return ModelRun.merge(emptyList(), list.mapNotNull(::parseModelRun))
}

private fun runtimeSetting(value: JsonElement?): AgentThreadRuntimeSetting? {
    val map = value.map() ?: return null
    val setting = AgentThreadRuntimeSetting(
        requested = map["requested"].text(200),
        value = map["value"].text(200),
        source = map["source"].text(60)?.lowercase(),
        confirmed = map["confirmed"].boolOrNull(),
        state = map["state"].text(60)?.lowercase(),
    )
    return if (setting.requested == null && setting.value == null && setting.state == null) null else setting
}

/** A roster row's (or event's) `runtime` object; null when absent or without a `kind`. */
fun parseThreadRuntime(value: JsonElement?): AgentThreadRuntime? {
    val map = value.map() ?: return null
    val kind = map["kind"].text(40)?.lowercase() ?: return null
    return AgentThreadRuntime(
        kind = kind,
        agent = map["agent"].text(60)?.lowercase(),
        agentVersion = map["agent_version"].text(60),
        model = runtimeSetting(map["model"]),
        effort = runtimeSetting(map["effort"]),
        terminalReason = map["terminal_reason"].text(500),
    )
}

/** The `capabilities` and `coordinator_mode` fields of a `session.info` object. */
data class ThreadSessionInfo(val capabilities: Set<String>, val coordinatorMode: Boolean?) {
    companion object {
        fun parse(info: JsonElement?): ThreadSessionInfo? {
            val map = info.map() ?: return null
            val caps = (map["capabilities"] as? JsonArray)
                ?.mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content?.takeIf { s -> s.isNotEmpty() } }
                ?.toSet().orEmpty()
            return ThreadSessionInfo(caps, map["coordinator_mode"].boolOrNull())
        }
    }
}

/** A question a thread is waiting on (`pending_question`, or a pending `subagent.question`). */
data class ThreadQuestionWire(
    val questionId: String,
    val text: String,
    val options: List<String> = emptyList(),
    val askedAt: Long? = null,
    val expiresAt: Long? = null,
) {
    fun toQuestion() = AgentThreadQuestion(questionId, text, options, askedAt, expiresAt)

    companion object {
        fun parse(value: JsonElement?): ThreadQuestionWire? {
            val map = value.map() ?: return null
            val id = map["question_id"].text(200) ?: return null
            return ThreadQuestionWire(id, map["text"].text() ?: "", map["options"].strings(), map["asked_at"].epochMs(), map["expires_at"].epochMs())
        }
    }
}

/** One row of `subagent.list` → `subagents` (also a `delegation.status` `active` row). */
data class ThreadRosterRow(
    val subagentId: String,
    val parentId: String? = null,
    val depth: Int? = null,
    val goal: String? = null,
    val delegationId: String? = null,
    val model: String? = null,
    val runtime: AgentThreadRuntime? = null,
    val workerState: String? = null,
    val startedAt: Long? = null,
    val status: String? = null,
    val toolCount: Int? = null,
    val lastTool: String? = null,
    val acceptingSteer: Boolean? = null,
    val childSessionId: String? = null,
    val pendingQuestion: ThreadQuestionWire? = null,
    val title: String? = null,
    val step: AgentThreadStep? = null,
    val runningPurpose: String? = null,
    val modelRuns: List<ModelRun>? = null,
) {
    companion object {
        fun parse(value: JsonElement?): ThreadRosterRow? {
            val map = value.map() ?: return null
            val id = map["subagent_id"].text(200) ?: return null
            return ThreadRosterRow(
                subagentId = id,
                parentId = map["parent_id"].text(200),
                depth = map["depth"].int(),
                goal = map["goal"].text(500),
                delegationId = map["delegation_id"].text(200),
                model = map["model"].text(200),
                runtime = parseThreadRuntime(map["runtime"]),
                workerState = map["worker_state"].text(40)?.lowercase(),
                startedAt = map["started_at"].epochMs(),
                status = map["status"].text(40)?.lowercase(),
                toolCount = map["tool_count"].int(),
                lastTool = map["last_tool"].text(120),
                acceptingSteer = map["accepting_steer"].boolOrNull(),
                childSessionId = map["child_session_id"].text(200),
                pendingQuestion = ThreadQuestionWire.parse(map["pending_question"]),
                title = map["title"].text(200),
                step = parseThreadStep(map["step"]),
                runningPurpose = map["running_purpose"].text(200),
                modelRuns = parseModelRuns(map["model_runs"]),
            )
        }
    }
}

/** One row of `subagent.list` → `delegations`: a recently failed task. */
data class ThreadFailedDelegation(
    val delegationId: String,
    val taskIndex: Int,
    val status: String,
    val goal: String? = null,
    val error: String? = null,
    val completedAt: Long? = null,
    val subagentId: String? = null,
    val childSessionId: String? = null,
) {
    companion object {
        fun parse(value: JsonElement?): ThreadFailedDelegation? {
            val map = value.map() ?: return null
            val id = map["delegation_id"].text(200) ?: return null
            return ThreadFailedDelegation(
                delegationId = id,
                taskIndex = map["task_index"].int() ?: 0,
                status = map["status"].text(40)?.lowercase() ?: "failed",
                goal = map["goal"].text(500),
                error = map["error"].text(1000),
                completedAt = map["completed_at"].epochMs(),
                subagentId = map["subagent_id"].text(200),
                childSessionId = map["child_session_id"].text(200),
            )
        }
    }
}

/** One row of `subagent.list` → `finished`: a worker of this chat that has ended. */
data class ThreadFinishedRow(
    val subagentId: String,
    val status: String,
    val delegationId: String? = null,
    val goal: String? = null,
    val toolCount: Int? = null,
    val durationSeconds: Double? = null,
    val model: String? = null,
    val startedAt: Long? = null,
    val completedAt: Long? = null,
    val childSessionId: String? = null,
    val title: String? = null,
    val resultLine: String? = null,
    val modelRuns: List<ModelRun>? = null,
) {
    companion object {
        fun parse(value: JsonElement?): ThreadFinishedRow? {
            val map = value.map() ?: return null
            val id = map["subagent_id"].text(200) ?: return null
            return ThreadFinishedRow(
                subagentId = id,
                status = map["status"].text(40)?.lowercase() ?: "completed",
                delegationId = map["delegation_id"].text(200),
                goal = map["goal"].text(500),
                toolCount = map["tool_count"].int(),
                durationSeconds = map["duration_seconds"].dbl(),
                model = map["model"].text(200),
                startedAt = map["started_at"].epochMs(),
                completedAt = map["completed_at"].epochMs(),
                childSessionId = map["child_session_id"].text(200),
                title = map["title"].text(200),
                resultLine = resultLine(map["result_line"]),
                modelRuns = parseModelRuns(map["model_runs"]),
            )
        }
    }
}

/** One row of `subagent.list` → `queued`: a follow-up waiting for a slot. */
data class ThreadQueuedRow(val subagentId: String, val goal: String? = null, val queuedAt: Long? = null) {
    companion object {
        fun parse(value: JsonElement?): ThreadQueuedRow? {
            val map = value.map() ?: return null
            val id = map["subagent_id"].text(200) ?: return null
            return ThreadQueuedRow(id, map["goal"].text(500), map["queued_at"].epochMs())
        }
    }
}

/** The `subagent.list` result. */
data class ThreadRosterSnapshot(
    val threads: List<ThreadRosterRow> = emptyList(),
    val failed: List<ThreadFailedDelegation> = emptyList(),
    val queued: List<ThreadQueuedRow> = emptyList(),
    val finished: List<ThreadFinishedRow> = emptyList(),
) {
    companion object {
        fun parse(result: JsonObject) = ThreadRosterSnapshot(
            threads = result["subagents"].maps().mapNotNull(ThreadRosterRow::parse),
            failed = result["delegations"].maps().mapNotNull(ThreadFailedDelegation::parse),
            queued = result["queued"].maps().mapNotNull(ThreadQueuedRow::parse),
            finished = result["finished"].maps().mapNotNull(ThreadFinishedRow::parse),
        )
    }
}

/** The `delegation.status` result. Gateway-wide, not per chat. */
data class DelegationStatusSnapshot(val activeCount: Int, val paused: Boolean, val maxConcurrent: Int? = null, val model: String? = null) {
    companion object {
        fun parse(result: JsonObject): DelegationStatusSnapshot {
            val topLevel = result["active"].maps().mapNotNull(ThreadRosterRow::parse).filter { (it.depth ?: 0) == 0 }
            return DelegationStatusSnapshot(
                activeCount = topLevel.size,
                paused = result["paused"].isTrue(),
                maxConcurrent = result["max_concurrent_children"].int(),
                model = topLevel.firstOrNull()?.model,
            )
        }
    }
}

/** The `subagent.tail` result: the last part of a live thread's transcript. */
data class ThreadTailSnapshot(val available: Boolean, val text: String = "", val truncated: Boolean = false) {
    companion object {
        fun parse(result: JsonObject) = ThreadTailSnapshot(
            available = result["available"].isTrue(),
            text = (result["text"] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: "",
            truncated = result["truncated"].isTrue(),
        )
    }
}

/** A `subagent.transcript` reply: stored rows in the chat's history projection and the live calls. */
data class ThreadTranscriptSnapshot(
    val available: Boolean,
    val messages: List<JsonObject> = emptyList(),
    val liveStep: AgentThreadStep? = null,
    val liveTools: List<JsonObject> = emptyList(),
    val title: String? = null,
    val modelRuns: List<ModelRun>? = null,
) {
    companion object {
        fun parse(result: JsonObject): ThreadTranscriptSnapshot {
            val live = result["live"].map()
            return ThreadTranscriptSnapshot(
                available = result["available"].isTrue(),
                messages = result["messages"].maps(),
                liveStep = parseThreadStep(live?.get("step")),
                liveTools = live?.get("tools").maps(),
                title = result["title"].text(200),
                modelRuns = parseModelRuns(result["model_runs"]),
            )
        }
    }
}

/** One line of a live transcript: `HH:MM:SS role     | text`. */
data class ThreadTailLine(val role: String, val text: String, val time: String? = null) {
    /** For a `tool` line: the tool name and its argument preview. */
    val toolStart: Pair<String, String>?
        get() = TOOL_START.find(text)?.let { it.groupValues[1] to it.groupValues[2].trim() }

    /** For a `result` line: tool name, error flag, seconds and result text. */
    val toolResult: ToolResult?
        get() = TOOL_RESULT.find(text)?.let { m ->
            ToolResult(m.groupValues[1], m.groupValues[2] == "ERROR", m.groupValues[3].toDoubleOrNull(), m.groupValues[4].trim())
        }

    data class ToolResult(val name: String, val isError: Boolean, val seconds: Double?, val result: String)

    companion object {
        private val LINE = Regex("""^(\d{2}:\d{2}:\d{2}) (\S+)\s*\| ?(.*)$""")
        private val TOOL_START = Regex("""^->\s*([^\s(]+)\((.*)\)$""", RegexOption.DOT_MATCHES_ALL)
        private val TOOL_RESULT = Regex("""^(\S+) (ok|ERROR)(?: (\d+(?:\.\d+)?)s)?: ?(.*)$""", RegexOption.DOT_MATCHES_ALL)

        /** Parses a tail. Header lines and a first line cut by the window are dropped. */
        fun parseAll(text: String): List<ThreadTailLine> = text.lines().mapNotNull { raw ->
            LINE.find(raw.trimEnd('\r'))?.let { m -> ThreadTailLine(m.groupValues[2].lowercase(), m.groupValues[3].trim(), m.groupValues[1]) }
        }
    }
}

enum class ThreadContinueStatus { Dispatched, Queued, Rejected }

/** The `subagent.continue` result. */
data class ThreadContinueResult(
    val status: ThreadContinueStatus,
    val delegationId: String? = null,
    val childSessionId: String? = null,
    val position: Int? = null,
    val error: String? = null,
) {
    companion object {
        fun parse(result: JsonObject) = ThreadContinueResult(
            status = when (result["status"].text(40)) {
                "dispatched" -> ThreadContinueStatus.Dispatched
                "queued" -> ThreadContinueStatus.Queued
                else -> ThreadContinueStatus.Rejected
            },
            delegationId = result["delegation_id"].text(200),
            childSessionId = result["child_session_id"].text(200),
            position = result["position"].int(),
            error = result["error"].text(1000),
        )
    }
}

/** Who answered a thread question. */
enum class ThreadAnsweredBy(val wire: String) {
    User("user"),
    Coordinator("coordinator");

    companion object {
        fun parse(value: JsonElement?): ThreadAnsweredBy? = entries.firstOrNull { it.wire == value.text(40) }
    }
}

/** `subagent.reply` constants. */
object ThreadReplyWire {
    /** JSON-RPC error code: the question was already answered, expired or cancelled. */
    const val CLOSED_CODE = 4090

    /** The prompt sent for "Let coordinator decide": an ordinary user prompt. */
    fun coordinatorDecidePrompt(subagentId: String) = "Answer thread $subagentId's question yourself."
}

/** The payload of a `subagent.*` progress event. */
data class ThreadProgressEvent(
    val type: String,
    val subagentId: String,
    val goal: String? = null,
    val model: String? = null,
    val runtime: AgentThreadRuntime? = null,
    val delegationId: String? = null,
    val childSessionId: String? = null,
    val depth: Int? = null,
    val taskIndex: Int? = null,
    val taskCount: Int? = null,
    val toolCount: Int? = null,
    val toolName: String? = null,
    val toolPreview: String? = null,
    val text: String? = null,
    val status: String? = null,
    val summary: String? = null,
    val durationSeconds: Double? = null,
    val title: String? = null,
    val step: AgentThreadStep? = null,
    val runningPurpose: String? = null,
    val resultLine: String? = null,
    val modelRuns: List<ModelRun>? = null,
) {
    val isComplete: Boolean get() = type == ThreadEventType.COMPLETE

    companion object {
        /** Null for an event that is not thread progress. Older emitters without `subagent_id` fall back to the task index. */
        fun parse(type: String, data: JsonObject): ThreadProgressEvent? {
            if (type !in ThreadEventType.PROGRESS_TYPES) return null
            return ThreadProgressEvent(
                type = type,
                subagentId = data["subagent_id"].text(200) ?: "task-${data["task_index"].int() ?: 0}",
                goal = data["goal"].text(500),
                model = data["model"].text(200),
                runtime = parseThreadRuntime(data["runtime"]),
                delegationId = data["delegation_id"].text(200),
                childSessionId = data["child_session_id"].text(200),
                depth = data["depth"].int(),
                taskIndex = data["task_index"].int(),
                taskCount = data["task_count"].int(),
                toolCount = data["tool_count"].int(),
                toolName = data["tool_name"].text(120),
                toolPreview = data["tool_preview"].text(500),
                text = data["text"].text(1000),
                status = data["status"].text(40)?.lowercase(),
                summary = data["summary"].text(),
                durationSeconds = data["duration_seconds"].dbl(),
                title = data["title"].text(200),
                step = parseThreadStep(data["step"]),
                runningPurpose = data["running_purpose"].text(200),
                resultLine = resultLine(data["result_line"]),
                modelRuns = parseModelRuns(data["model_runs"]),
            )
        }
    }
}

/** Outcome statuses a thread can end with. */
object ThreadOutcome {
    private val SUCCEEDED = setOf("completed", "success")
    private val STOPPED = setOf("interrupted", "cancelled", "canceled")

    fun succeeded(status: String?) = status == null || status in SUCCEEDED
    fun stopped(status: String?) = status in STOPPED

    fun finishedState(status: String?): AgentThreadState = when {
        succeeded(status) -> AgentThreadState.Done
        stopped(status) -> AgentThreadState.Stopped
        else -> AgentThreadState.Failed
    }
}

enum class ThreadQuestionStatus { Pending, Answered, Expired, Cancelled }

/** The payload of a `subagent.question` lifecycle event. */
data class ThreadQuestionEvent(
    val subagentId: String,
    val questionId: String,
    val status: ThreadQuestionStatus,
    val goal: String? = null,
    val question: ThreadQuestionWire? = null,
    val answeredBy: ThreadAnsweredBy? = null,
    val answer: String? = null,
) {
    companion object {
        fun parse(data: JsonObject): ThreadQuestionEvent? {
            val subagentId = data["subagent_id"].text(200) ?: return null
            val questionId = data["question_id"].text(200) ?: return null
            val status = when (data["status"].text(40)) {
                "pending" -> ThreadQuestionStatus.Pending
                "answered" -> ThreadQuestionStatus.Answered
                "expired" -> ThreadQuestionStatus.Expired
                "cancelled" -> ThreadQuestionStatus.Cancelled
                else -> return null
            }
            return ThreadQuestionEvent(
                subagentId = subagentId,
                questionId = questionId,
                status = status,
                goal = data["goal"].text(500),
                question = if (status == ThreadQuestionStatus.Pending) ThreadQuestionWire.parse(data) else null,
                answeredBy = ThreadAnsweredBy.parse(data["answered_by"]),
                answer = data["answer"].text(),
            )
        }
    }
}

/** The thread that raised an approval: `subagent_id` and `goal` on an `approval` request. */
data class ThreadApprovalAttribution(val subagentId: String, val goal: String?) {
    companion object {
        fun parse(params: JsonObject): ThreadApprovalAttribution? {
            val id = params["subagent_id"].text(200) ?: return null
            return ThreadApprovalAttribution(id, params["goal"].text(200))
        }
    }
}

/** What a `tool.start`/`tool.complete` frame says about a `kanban_create` call. */
enum class KanbanCreateSignal {
    None, Pending, Created, Failed;

    companion object {
        const val TOOL_NAME = "kanban_create"

        /** [raw] in lower case without an MCP or dotted namespace. */
        fun baseToolName(raw: String): String {
            var name = raw.trim().lowercase()
            if (name.startsWith("mcp__")) name = name.substring(name.lastIndexOf("__") + 2)
            return name.substring(name.lastIndexOf('.') + 1)
        }

        fun of(type: String, data: JsonObject): KanbanCreateSignal {
            if (type != "tool.start" && type != "tool.complete") return None
            val name = (data["name"] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return None
            if (baseToolName(name) != TOOL_NAME) return None
            if (type == "tool.start") return Pending
            if (data["error"].optionalString() != null || data["is_error"].isTrue()) return Failed
            val result = data["result"] as? JsonObject
            if (result != null) {
                if ((result["error"] != null && result["error"] !is kotlinx.serialization.json.JsonNull) || result["ok"].boolOrNull() == false) return Failed
                if (result["ok"].isTrue() && result["task_id"].optionalString() != null) return Created
            }
            return Pending
        }
    }
}

/** Status of a chat-launched Kanban card, as `kanban.threads` reports it. */
enum class KanbanThreadStatus(val wire: String) {
    Running("running"), Queued("queued"), Blocked("blocked"), Review("review"), Done("done");

    companion object {
        fun parse(value: JsonElement?): KanbanThreadStatus? = entries.firstOrNull { it.wire == value.optionalString() }
    }
}

/** One attempt of a Kanban card. */
data class KanbanThreadRun(
    val runId: Int,
    val status: String,
    val outcome: String? = null,
    val summary: String? = null,
    val startedAt: Long? = null,
    val endedAt: Long? = null,
    val transcript: Boolean = false,
) {
    companion object {
        fun parse(raw: JsonElement?): KanbanThreadRun? {
            val o = raw as? JsonObject ?: return null
            val id = o["run_id"].strictInt() ?: return null
            val status = o["status"].optionalString() ?: (o["status"] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return null
            return KanbanThreadRun(id, status, o["outcome"].optionalString(), o["summary"].optionalString(), o["started_at"].epochMs(), o["ended_at"].epochMs(), o["transcript"].isTrue())
        }
    }
}

/** One `kanban.threads` row: a card this chat launched. */
data class KanbanThread(
    val taskId: String,
    val board: String,
    val title: String,
    val status: KanbanThreadStatus,
    val blockKind: String? = null,
    /** The block reason while blocked, else the newest worker note or result. */
    val update: String? = null,
    val updateKind: String? = null,
    val createdAt: Long? = null,
    val updatedAt: Long? = null,
    /** Newest first. */
    val runs: List<KanbanThreadRun> = emptyList(),
    val runsTotal: Int = 0,
) {
    /** Unique per chat: a task id is unique only within its board. */
    val key: String get() = "$board/$taskId"

    /** The newest run whose transcript the gateway can serve. */
    val transcriptRun: KanbanThreadRun? get() = runs.firstOrNull { it.transcript }

    companion object {
        fun parse(raw: JsonElement?): KanbanThread? {
            val o = raw as? JsonObject ?: return null
            val taskId = (o["task_id"] as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it.isNotEmpty() } ?: return null
            val board = (o["board"] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return null
            val status = KanbanThreadStatus.parse(o["status"]) ?: return null
            return KanbanThread(
                taskId = taskId,
                board = board,
                title = o["title"].optionalString() ?: taskId,
                status = status,
                blockKind = o["block_kind"].optionalString(),
                update = o["update"].optionalString(),
                updateKind = o["update_kind"].optionalString(),
                createdAt = o["created_at"].epochMs(),
                updatedAt = o["updated_at"].epochMs(),
                runs = (o["runs"] as? JsonArray)?.mapNotNull(KanbanThreadRun::parse).orEmpty(),
                runsTotal = o["runs_total"].strictInt() ?: 0,
            )
        }
    }
}

/** One `kanban.threads` page. */
data class KanbanThreadsPage(val threads: List<KanbanThread> = emptyList(), val nextCursor: String? = null) {
    companion object {
        fun parse(result: JsonObject) = KanbanThreadsPage(
            (result["threads"] as? JsonArray)?.mapNotNull(KanbanThread::parse).orEmpty(),
            result["next_cursor"].optionalString(),
        )
    }
}

/** The `kanban.thread.transcript` result: the worker's own replies, oldest first. */
data class KanbanTranscriptSnapshot(
    val available: Boolean,
    val running: Boolean = false,
    val runId: Int? = null,
    val replies: List<String> = emptyList(),
    val truncated: Boolean = false,
) {
    companion object {
        fun parse(result: JsonObject) = KanbanTranscriptSnapshot(
            available = result["available"].isTrue(),
            running = result["running"].isTrue(),
            runId = result["run_id"].strictInt(),
            replies = (result["rows"] as? JsonArray)?.mapNotNull { (it as? JsonObject)?.get("text").optionalString() }.orEmpty(),
            truncated = result["truncated"].isTrue(),
        )
    }
}
