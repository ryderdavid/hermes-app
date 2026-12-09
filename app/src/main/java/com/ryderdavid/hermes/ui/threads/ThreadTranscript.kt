package com.ryderdavid.hermes.ui.threads

import androidx.compose.runtime.Immutable
import com.ryderdavid.hermes.core.model.Role
import com.ryderdavid.hermes.core.model.TranscriptItem
import com.ryderdavid.hermes.data.threads.ThreadMessageAnnotation
import com.ryderdavid.hermes.data.threads.ThreadReportAnnotation
import com.ryderdavid.hermes.data.threads.ThreadsState

/** Thread rows layered onto a chat transcript at display time. */
sealed interface ThreadDecoration : TranscriptItem.Decoration

/** "Started N threads": the threads one turn launched, in start order. */
@Immutable
data class ThreadsStartedRow(override val key: String, val threadIds: List<String>) : ThreadDecoration

/** A thread's update or question, in place of the scaffold turn the gateway stored. */
@Immutable
data class ThreadMessageRow(override val key: String, val message: ThreadMessageAnnotation) : ThreadDecoration

/** A thread's completion report, in place of the scaffold turn the gateway stored. */
@Immutable
data class ThreadReportRow(override val key: String, val report: ThreadReportAnnotation) : ThreadDecoration

/**
 * Layers thread cards onto [items] (oldest first) and returns the result oldest first.
 *
 * - A user row that is a thread scaffold (update, question, completion report) becomes its card.
 * - A live update or question that stored history does not show yet is appended.
 * - Each turn that started threads gets one "Started" card after its last tool group (the
 *   delegate call), else after the person's message. A thread belongs to the newest turn that
 *   began before it was spawned; one with no such turn goes last.
 */
fun decorateTranscript(items: List<TranscriptItem>, threads: ThreadsState?): List<TranscriptItem> {
    if (threads == null) return items
    val out = ArrayList<TranscriptItem>(items.size + 4)
    // Index (in [out]) of each turn's person message; scaffold rows are not turns.
    val turnStarts = ArrayList<Pair<Int, Long?>>()
    val shownQuestions = HashSet<String>()
    val shownUpdates = HashSet<String>()
    for (item in items) {
        if (item is TranscriptItem.Message && item.role == Role.User) {
            val message = ThreadMessageAnnotation.fromScaffold(item.text, rowId = item.key)
            if (message != null) {
                message.questionId?.let(shownQuestions::add)
                shownUpdates += updateKey(message)
                out += ThreadMessageRow("thread-msg-${item.key}", message)
                continue
            }
            val report = ThreadReportAnnotation.classify(item.text)
            if (report != null) {
                out += ThreadReportRow("thread-report-${item.key}", report)
                continue
            }
            turnStarts += out.size to item.timestamp
        }
        out += item
    }

    // Started cards, grouped by the turn each thread belongs to.
    val byTurn = LinkedHashMap<Int, MutableList<String>>()
    for (thread in threads.inStartOrder) {
        val spawned = thread.spawnedAt ?: continue
        val turn = turnStarts.indexOfLast { (_, ts) -> ts == null || ts <= spawned }
        byTurn.getOrPut(turn) { mutableListOf() } += thread.id
    }
    // Insert from the last turn backwards so earlier indices stay valid.
    for ((turn, ids) in byTurn.entries.sortedByDescending { it.key }) {
        val at = if (turn < 0) {
            out.size
        } else {
            val start = turnStarts[turn].first
            val end = if (turn + 1 < turnStarts.size) turnStarts[turn + 1].first else out.size
            val lastTools = (start + 1 until end).lastOrNull { out[it] is TranscriptItem.Tools }
            (lastTools ?: start) + 1
        }
        val anchor = if (turn < 0) "orphan" else out[turnStarts[turn].first].key
        out.add(at.coerceAtMost(out.size), ThreadsStartedRow("threads-started-$anchor", ids))
    }

    // Live messages the stored history does not show yet.
    for (message in threads.liveMessages) {
        val qid = message.questionId
        if (qid != null && qid in shownQuestions) continue
        if (qid == null && updateKey(message) in shownUpdates) continue
        out += ThreadMessageRow("thread-live-${message.messageId}", message)
    }
    return out
}

private fun updateKey(m: ThreadMessageAnnotation) = "${m.subagentId}\u0000${m.text.trim()}"
