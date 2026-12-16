package com.ryderdavid.hermes.data.threads

import androidx.compose.runtime.Immutable
import com.ryderdavid.hermes.core.json.HermesJson
import com.ryderdavid.hermes.core.json.arrAt
import com.ryderdavid.hermes.core.json.bool
import com.ryderdavid.hermes.core.json.str
import com.ryderdavid.hermes.core.model.Role
import com.ryderdavid.hermes.core.model.ToolActivity
import com.ryderdavid.hermes.core.model.ToolState
import com.ryderdavid.hermes.core.model.TranscriptItem
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/*
 * Kanban jobs a chat started (kanban-jobs-in-chat). A Kanban worker is a sibling session, never a
 * sub-thread of the chat, so stock Hermes has no link from the chat to it. The chat's own tool
 * results carry the card ids: dev-loop's `dev_request` (`{"ok":true,"request_id":…,"cards":[…]}`)
 * and the Kanban plugin's `kanban_create` (`{"ok":true,"task_id":…,"gated":…}`). They are matched
 * on the result's shape, not the call's name: the assistant call is often wrapped as `tool_call`.
 */

/** One Kanban card this chat started. [replyKey]: the transcript item the hook line hangs under. */
@Immutable
data class ChatJob(
    val card: String,
    val requestId: String? = null,
    val board: String? = null,
    val bead: String? = null,
    val replyKey: String? = null,
)

/** A [ChatJob] with what its board says about it. */
@Immutable
data class ChatJobView(
    val job: ChatJob,
    val title: String,
    val status: KanbanThreadStatus = KanbanThreadStatus.Unknown,
    val board: String? = job.board,
    val bead: String? = job.bead,
    /** The card's hand-off (dev-loop's `result`), e.g. "merged into main; …". */
    val result: String? = null,
) {
    val merged: Boolean get() = status == KanbanThreadStatus.Done && result?.trimStart()?.startsWith("merged", ignoreCase = true) == true

    /** "Merged", "Running", "Closed"; null when the board's answer is not known. */
    val statusLabel: String?
        get() = when {
            merged -> "Merged"
            status == KanbanThreadStatus.Unknown -> null
            else -> kanbanJobStatusLabel(status)
        }

    /** As a Threads-sheet Kanban row. */
    fun asKanbanThread(): KanbanThread = KanbanThread(
        taskId = job.card,
        board = board.orEmpty(),
        title = title,
        status = status,
        update = result,
        bead = bead,
    )
}

fun kanbanJobStatusLabel(status: KanbanThreadStatus): String = when (status) {
    KanbanThreadStatus.Running -> "Running"
    KanbanThreadStatus.Queued -> "Queued"
    KanbanThreadStatus.Blocked -> "Blocked"
    KanbanThreadStatus.Review -> "In review"
    KanbanThreadStatus.Done -> "Done"
    KanbanThreadStatus.Closed -> "Closed"
    KanbanThreadStatus.Unknown -> "Unknown"
}

object ChatJobs {
    /** A stock Kanban task status (or dev-loop's copy of it) as a job status. */
    fun status(raw: String?): KanbanThreadStatus = when (raw?.trim()?.lowercase()) {
        "running" -> KanbanThreadStatus.Running
        "ready", "todo", "triage", "scheduled", "queued" -> KanbanThreadStatus.Queued
        "blocked" -> KanbanThreadStatus.Blocked
        "review" -> KanbanThreadStatus.Review
        "done", "merged" -> KanbanThreadStatus.Done
        "archived", "closed", "missing" -> KanbanThreadStatus.Closed
        else -> KanbanThreadStatus.Unknown
    }

    /** A Kanban title without its leading `[bead] ` tag. */
    fun displayTitle(title: String): String = title.replaceFirst(BEAD_TAG, "").ifBlank { title }

    /** Quick test before any JSON parsing: the text can hold a job. */
    private fun mayHold(text: String?): Boolean =
        text != null && ("\"request_id\"" in text || "\"task_id\"" in text)

    /** Whether [tool] finished with a result that names a card this chat started. */
    fun mayHold(tool: ToolActivity): Boolean = tool.state == ToolState.Done && (mayHold(tool.result) || mayHold(tool.summary))

    /**
     * The cards [tool]'s result started, in order. [replyKey] is set on every job found.
     * A result is read whole, or inside a wrapper (a list, or `results` of a `tool_call`).
     */
    fun fromTool(tool: ToolActivity, replyKey: String? = null): List<ChatJob> {
        if (!mayHold(tool)) return emptyList()
        val text = tool.result?.takeIf { mayHold(it) } ?: tool.summary ?: return emptyList()
        val root = parse(text) ?: return emptyList()
        val createName = baseName(tool.name) == KanbanCreateSignal.TOOL_NAME
        val argBoard by lazy { tool.args?.let(::parse)?.let { findString(it, "board", 0) } }
        val out = mutableListOf<ChatJob>()
        walk(root, 0) { o ->
            if (o.bool("ok") != true) return@walk
            val request = o.str("request_id")
            val cards = o.arrAt("cards")
            if (request != null && cards != null) {
                cards.forEach { e ->
                    val c = e as? JsonObject ?: return@forEach
                    val card = c.str("card") ?: return@forEach
                    out += ChatJob(card, request, c.str("board"), c.str("bead"), replyKey)
                }
                return@walk
            }
            val task = o.str("task_id") ?: return@walk
            if (createName || o.containsKey("gated")) out += ChatJob(task, null, o.str("board") ?: argBoard, null, replyKey)
        }
        return out
    }

    /**
     * Every job [items] started, each hung under the reply that started it: the first later reply
     * in the same turn that names the card, else the turn's last reply after the call (an interim
     * "now checking…" line is not it), else the turn's reply before the call, else the tool group.
     */
    fun fromTranscript(items: List<TranscriptItem>): List<ChatJob> {
        val out = mutableListOf<ChatJob>()
        items.forEachIndexed { i, item ->
            if (item !is TranscriptItem.Tools) return@forEachIndexed
            val found = item.tools.flatMap { fromTool(it) }
            if (found.isEmpty()) return@forEachIndexed
            val after = repliesAfter(items, i)
            val fallback = after.lastOrNull()?.key ?: replyBefore(items, i) ?: item.key
            out += found.map { job -> job.copy(replyKey = after.firstOrNull { job.card in it.text }?.key ?: fallback) }
        }
        return out
    }

    /** [older] (no reply on screen) then [current]; one job per card, the newer mention winning its anchor. */
    fun merge(older: List<ChatJob>, current: List<ChatJob>): List<ChatJob> {
        val byCard = LinkedHashMap<String, ChatJob>()
        (older + current).forEach { j ->
            val prev = byCard[j.card]
            byCard[j.card] = if (prev == null) j else j.copy(
                requestId = j.requestId ?: prev.requestId,
                board = j.board ?: prev.board,
                bead = j.bead ?: prev.bead,
                replyKey = j.replyKey ?: prev.replyKey,
            )
        }
        return byCard.values.toList()
    }

    /** The assistant replies after [from] up to the turn's end (the next user message). */
    private fun repliesAfter(items: List<TranscriptItem>, from: Int): List<TranscriptItem.Message> {
        val out = mutableListOf<TranscriptItem.Message>()
        for (k in from + 1 until items.size) {
            val m = items[k] as? TranscriptItem.Message ?: continue
            if (m.role == Role.User) break
            if (m.text.isNotBlank()) out += m
        }
        return out
    }

    private fun replyBefore(items: List<TranscriptItem>, from: Int): String? {
        for (k in from - 1 downTo 0) {
            val m = items[k] as? TranscriptItem.Message ?: continue
            if (m.role == Role.User) return null
            if (m.text.isNotBlank()) return m.key
        }
        return null
    }

    private fun parse(text: String): JsonElement? = runCatching { HermesJson.parseToJsonElement(text.trim()) }.getOrNull()

    private fun walk(e: JsonElement, depth: Int, visit: (JsonObject) -> Unit) {
        if (depth > MAX_DEPTH) return
        when (e) {
            is JsonObject -> {
                visit(e)
                e.values.forEach { if (it is JsonObject || it is JsonArray) walk(it, depth + 1, visit) }
            }
            is JsonArray -> e.forEach { walk(it, depth + 1, visit) }
            else -> Unit
        }
    }

    private fun findString(e: JsonElement, key: String, depth: Int): String? {
        if (depth > MAX_DEPTH) return null
        return when (e) {
            is JsonObject -> e.str(key) ?: e.values.firstNotNullOfOrNull { findString(it, key, depth + 1) }
            is JsonArray -> e.firstNotNullOfOrNull { findString(it, key, depth + 1) }
            else -> null
        }
    }

    private fun baseName(raw: String): String = KanbanCreateSignal.baseToolName(raw)

    private val BEAD_TAG = Regex("""^\s*\[[^\]]{1,64}]\s*""")
    private const val MAX_DEPTH = 5
}
