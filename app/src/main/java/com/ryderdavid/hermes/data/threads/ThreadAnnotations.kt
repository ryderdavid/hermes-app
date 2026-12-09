package com.ryderdavid.hermes.data.threads

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive

/*
 * The parent turns threads create: updates and questions
 * (`async_delegation_message`) and completion reports
 * (`async_delegation_complete`). The server annotation decides when present;
 * a row without one is matched on the gateway's own header at the very start
 * of its text, so a person's message that quotes a report is left alone.
 * Ported from the Flutter `thread_wire.dart`.
 */

enum class ThreadMessageKind { Update, Question }

/** A thread update or question: `display_metadata` of a parent turn, or a `subagent.message` payload. */
data class ThreadMessageAnnotation(
    /** Unique per delivery; cards are de-duplicated on it. */
    val messageId: String,
    val kind: ThreadMessageKind,
    val text: String,
    val subagentId: String,
    val delegationId: String? = null,
    val goal: String? = null,
    val sentAt: Long? = null,
    val mergedCount: Int? = null,
    val questionId: String? = null,
    val options: List<String> = emptyList(),
    val timeoutSeconds: Double? = null,
) {
    val isQuestion: Boolean get() = kind == ThreadMessageKind.Question

    /** When the thread stops waiting for an answer. */
    val expiresAt: Long?
        get() {
            val sent = sentAt ?: return null
            val timeout = timeoutSeconds ?: return null
            return sent + Math.round(timeout * 1000)
        }

    companion object {
        fun parse(value: JsonElement?): ThreadMessageAnnotation? {
            val map = value.map() ?: return null
            val type = map["type"]
            if (type != null && type !is kotlinx.serialization.json.JsonNull && type.text(80) != ThreadDisplayKind.MESSAGE) return null
            val subagentId = map["subagent_id"].text(200) ?: return null
            val kind = when (map["kind"].text(40)) {
                "update" -> ThreadMessageKind.Update
                "question" -> ThreadMessageKind.Question
                else -> return null
            }
            val questionId = map["question_id"].text(200)
            val sentRaw = (map["sent_at"] as? JsonPrimitive)?.content.orEmpty()
            return ThreadMessageAnnotation(
                messageId = map["message_id"].text(200) ?: "$subagentId:${questionId ?: sentRaw}",
                kind = kind,
                text = map["text"].text() ?: "",
                subagentId = subagentId,
                delegationId = map["delegation_id"].text(200),
                goal = map["goal"].text(500),
                sentAt = map["sent_at"].epochMs(),
                mergedCount = map["merged_count"].int(),
                questionId = questionId,
                options = map["options"].strings(),
                timeoutSeconds = map["timeout_seconds"].dbl(),
            )
        }

        private val UPDATE_HEADER = Regex("""^\[THREAD UPDATE — ([^\],\s]+)\]""")
        private val QUESTION_HEADER = Regex("""^\[THREAD QUESTION — ([^\],\s]+), question ([^\]\s]+)\]""")

        /** Rebuilds the annotation from the turn's scaffold text; null unless it starts with the gateway's header. */
        fun fromScaffold(text: String, rowId: String? = null): ThreadMessageAnnotation? {
            val body = text.trimStart()
            val question = QUESTION_HEADER.find(body)
            val update = if (question == null) UPDATE_HEADER.find(body) else null
            val match = question ?: update ?: return null
            val subagentId = match.groupValues[1]
            val lines = body.lines()
            val marker = if (question == null) "--- UPDATE ---" else "--- QUESTION ---"
            val start = lines.indexOf(marker)
            var content = if (start < 0) emptyList() else lines.subList(start + 1, lines.size)
            var options = emptyList<String>()
            if (question != null && content.isNotEmpty() && content.last().startsWith("Options: ")) {
                options = content.last().removePrefix("Options: ").split(" | ").map { it.trim() }.filter { it.isNotEmpty() }
                content = content.dropLast(1)
            }
            var goal: String? = null
            for (line in lines.take(if (start < 0) lines.size else start)) {
                if (line.startsWith("Thread task: ")) goal = JsonPrimitive(line.removePrefix("Thread task: ")).text(500)
            }
            val questionId = question?.groupValues?.get(2)
            return ThreadMessageAnnotation(
                messageId = "row:${rowId ?: questionId ?: body.hashCode()}",
                kind = if (question == null) ThreadMessageKind.Update else ThreadMessageKind.Question,
                text = content.joinToString("\n").trim(),
                subagentId = subagentId,
                goal = goal,
                questionId = questionId,
                options = options,
            )
        }
    }
}

/** One thread of a completion report. */
data class ThreadReportEntry(
    /** Absent on a legacy completion; needed for Open thread and Continue. */
    val subagentId: String? = null,
    val taskIndex: Int? = null,
    val goal: String? = null,
    /** `completed`, `failed`, `interrupted`, `error` or `timeout`. */
    val status: String? = null,
    val toolCount: Int? = null,
    val durationSeconds: Double? = null,
    /** The thread's result text, read from the turn's content. */
    val summary: String? = null,
    val childSessionId: String? = null,
) {
    fun withFallback(other: ThreadReportEntry) = ThreadReportEntry(
        subagentId = subagentId ?: other.subagentId,
        taskIndex = taskIndex ?: other.taskIndex,
        goal = goal ?: other.goal,
        status = status ?: other.status,
        toolCount = toolCount ?: other.toolCount,
        durationSeconds = durationSeconds ?: other.durationSeconds,
        summary = summary ?: other.summary,
        childSessionId = childSessionId ?: other.childSessionId,
    )
}

/** A finished thread's report: an `async_delegation_complete` parent turn. */
data class ThreadReportAnnotation(
    val delegationId: String? = null,
    /** One entry per thread that reported in this turn. */
    val entries: List<ThreadReportEntry> = emptyList(),
    /** An early warning for one failed task of a batch that is still running. */
    val earlyFailure: Boolean = false,
) {
    companion object {
        private val HEADER = Regex("""^\[ASYNC DELEGATION (COMPLETE|BATCH COMPLETE|TASK FAILED) — ([^\],\s]+)(?:, task (\d+)/\d+)?\]""")
        private val STATUS = Regex("""^Status: (\S+)""")
        private val DURATION = Regex("""Duration: (\d+(?:\.\d+)?)s""")
        private val BATCH_TASK = Regex("""^--- \S+ TASK (\d+)/\d+(?:: (.*?))?  \(status=([^,)]+)(?:, api_calls=\d+)?(?:, (\d+(?:\.\d+)?)s)?.*\) ---$""")
        private val DROP_PREFIXES = listOf("Full live transcript", "Live transcript:", "Handed off to you:", "Child left ", "Child's process ")

        /**
         * Classifies one stored user row. [displayKind] and [displayMetadata] win when the gateway
         * sent them; otherwise the gateway's header at the very start of [content] decides.
         */
        fun classify(content: String, displayKind: String? = null, displayMetadata: JsonElement? = null): ThreadReportAnnotation? {
            if (!displayKind.isNullOrEmpty() && displayKind != ThreadDisplayKind.COMPLETE) return null
            val body = content.trimStart()
            val header = HEADER.find(body)
            val metadata = displayMetadata.map()
            val annotated = displayKind == ThreadDisplayKind.COMPLETE && metadata != null
            if (header == null && !annotated) return null

            val fromText = if (header == null) emptyList() else entriesFromText(body, header)
            val fromMetadata = metadata?.get("threads").maps().map { row ->
                ThreadReportEntry(
                    subagentId = row["subagent_id"].text(200),
                    taskIndex = row["task_index"].int(),
                    goal = row["goal"].text(500),
                    status = row["status"].text(40)?.lowercase(),
                    toolCount = row["tool_count"].int(),
                    durationSeconds = row["duration_seconds"].dbl(),
                    childSessionId = row["child_session_id"].text(200),
                )
            }
            val entries = if (fromMetadata.isEmpty()) fromText else fromMetadata.mapIndexed { position, entry ->
                entry.withFallback(
                    fromText.firstOrNull { it.taskIndex != null && it.taskIndex == entry.taskIndex }
                        ?: if (fromText.size == fromMetadata.size) fromText[position] else ThreadReportEntry(),
                )
            }
            val delegationId = metadata?.get("delegation_id").text(200) ?: header?.groupValues?.get(2)
            if (entries.isEmpty()) {
                return ThreadReportAnnotation(
                    delegationId = delegationId,
                    entries = listOf(
                        ThreadReportEntry(
                            goal = metadata?.get("display_text").text(500),
                            status = if ((metadata?.get("failed_count").int() ?: 0) > 0) "failed" else null,
                            durationSeconds = metadata?.get("duration_seconds").dbl(),
                        ),
                    ),
                )
            }
            return ThreadReportAnnotation(delegationId, entries, earlyFailure = header?.groupValues?.get(1) == "TASK FAILED")
        }

        private fun clean(lines: List<String>): String? =
            JsonPrimitive(lines.filterNot { line -> DROP_PREFIXES.any { line.startsWith(it) } }.joinToString("\n")).text()

        private fun entriesFromText(body: String, header: MatchResult): List<ThreadReportEntry> {
            val lines = body.lines()
            val kind = header.groupValues[1]
            if (kind == "BATCH COMPLETE") {
                val entries = mutableListOf<ThreadReportEntry>()
                var index: Int? = null
                var goal: String? = null
                var status: String? = null
                var seconds: Double? = null
                var summary = mutableListOf<String>()
                fun flush() {
                    val i = index ?: return
                    entries += ThreadReportEntry(taskIndex = i, goal = goal, status = status, durationSeconds = seconds, summary = clean(summary))
                }
                for (line in lines.drop(1)) {
                    val task = BATCH_TASK.find(line)
                    if (task != null) {
                        flush()
                        index = task.groupValues[1].toInt() - 1
                        goal = JsonPrimitive(task.groupValues[2]).text(500)
                        status = task.groupValues[3].lowercase()
                        seconds = task.groupValues[4].toDoubleOrNull()
                        summary = mutableListOf()
                    } else if (index != null) {
                        summary += line
                    }
                }
                flush()
                return entries
            }
            var goal: String? = null
            var status: String? = null
            var seconds: Double? = null
            var error: String? = null
            var resultStart = -1
            for ((position, line) in lines.withIndex()) {
                if (line == "--- RESULT ---") {
                    resultStart = position + 1
                    break
                }
                when {
                    line.startsWith("Original goal: ") -> goal = JsonPrimitive(line.removePrefix("Original goal: ")).text(500)
                    line.startsWith("Task: ") -> goal = JsonPrimitive(line.removePrefix("Task: ")).text(500)
                    line.startsWith("Error: ") -> error = JsonPrimitive(line.removePrefix("Error: ")).text(1000)
                }
                STATUS.find(line)?.let { m ->
                    status = m.groupValues[1].lowercase()
                    seconds = DURATION.find(line)?.groupValues?.get(1)?.toDoubleOrNull()
                }
            }
            return listOf(
                ThreadReportEntry(
                    taskIndex = if (kind == "TASK FAILED") (header.groupValues[3].toIntOrNull() ?: 1) - 1 else null,
                    goal = goal,
                    status = status ?: if (kind == "TASK FAILED") "failed" else null,
                    durationSeconds = seconds,
                    summary = if (resultStart < 0) error else clean(lines.subList(resultStart, lines.size)),
                ),
            )
        }
    }
}
