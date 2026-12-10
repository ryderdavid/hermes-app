package com.ryderdavid.hermes.data.selfbuild

import com.ryderdavid.hermes.core.model.Role
import com.ryderdavid.hermes.core.model.TranscriptItem

/** A chat's rows with self-build applied: which message carries which run, and which rows to leave out. */
data class SelfBuildDecoration(
    /** User message key -> the run its tag started. */
    val runs: Map<String, Run> = emptyMap(),
    /** Tagged messages just sent whose run has not been reported yet: shown as "Filing". */
    val pending: Set<String> = emptySet(),
    /** Tagged messages whose run never came: "Hermes did not pick this up", with "Send again". */
    val missed: Set<String> = emptySet(),
    /** Gateway acknowledgement rows the chips already say. */
    val hidden: Set<String> = emptySet(),
) {
    companion object {
        val None = SelfBuildDecoration()
    }
}

object SelfBuildTranscript {
    /** How long a just-sent tag shows "Filing" before it counts as not picked up. */
    const val PENDING_WINDOW_MS = 10_000L
    /** How long "did not pick this up" stays offered under a message of this app session. */
    const val MISSED_WINDOW_MS = 30 * 60_000L

    /**
     * Attaches runs to the tagged user messages of one chat. Each run goes to one message at
     * most; a message sent twice gets the run created closest to it. Acknowledgement rows are
     * hidden only for beads whose chip is shown (see [SelfBuildAck]).
     */
    fun decorate(
        items: List<TranscriptItem>,
        runs: List<Run>,
        sessionIds: Set<String>,
        nowMs: Long,
        /** False when tags are not taken as requests now (the feature is off): nothing is awaited. */
        awaiting: Boolean = true,
    ): SelfBuildDecoration {
        if (items.isEmpty()) return SelfBuildDecoration.None
        val attached = LinkedHashMap<String, Run>()
        val pending = mutableSetOf<String>()
        val missed = mutableSetOf<String>()
        val free = runs.toMutableList()
        val tagged = items.filterIsInstance<TranscriptItem.Message>()
            .filter { it.role == Role.User && !it.failed && SelfBuildTag.isTag(it.text) }
        // First by the request's own words.
        for (item in tagged) {
            val run = SelfBuildRepository.runFor(free, sessionIds, item.text, item.timestamp) ?: continue
            attached[item.key] = run
            free.remove(run)
        }
        // The gateway rewrites a run's request once a question about it is answered ("@Hermes"
        // becomes "@Hermes <the answer>"), so a message left over takes the run of this chat
        // that was filed when it was sent.
        for (item in tagged) {
            if (item.key in attached) continue
            val at = item.timestamp ?: continue
            val run = free.filter { r -> r.origin?.sessionId?.let { it in sessionIds } == true && kotlin.math.abs(r.createdAt * 1000 - at) <= FILED_WINDOW_MS }
                .minByOrNull { kotlin.math.abs(it.createdAt * 1000 - at) } ?: continue
            attached[item.key] = run
            free.remove(run)
        }
        for (item in tagged) {
            if (item.key in attached || !awaiting || !item.key.startsWith(LOCAL_PREFIX)) continue
            val at = item.timestamp ?: continue
            // A tagged reply to a run's question files nothing new: it is that run's answer.
            val answers = runs.any { r ->
                r.origin?.sessionId?.let { it in sessionIds } == true && r.createdAt * 1000 < at &&
                    (r.state == RunState.NeedsInput || (r.updatedAt * 1000).toLong() in (at - 2_000)..(at + ANSWER_WINDOW_MS))
            }
            if (answers) continue
            // A message stamped after the clock was last read was sent just now: it is pending.
            val age = nowMs - at
            if (age <= PENDING_WINDOW_MS) pending += item.key
            else if (age <= MISSED_WINDOW_MS) missed += item.key
        }
        if (attached.isEmpty()) return SelfBuildDecoration(pending = pending, missed = missed)
        val beads = attached.values.mapNotNull { it.beadId }.toSet()
        val hidden = if (beads.isEmpty()) emptySet() else items.mapNotNull { item ->
            val text = when (item) {
                is TranscriptItem.Message -> if (item.role == Role.Assistant && !item.streaming) item.text else null
                is TranscriptItem.Notice -> if (!item.isError) item.text else null
                else -> null
            } ?: return@mapNotNull null
            if (SelfBuildAck.isAckFor(text, beads)) item.key else null
        }.toSet()
        return SelfBuildDecoration(attached, pending, missed, hidden)
    }

    /** Keys of messages the chat sent itself (not yet reloaded from stored history). */
    const val LOCAL_PREFIX = "local-"
    /** How far a run's filing time may sit from its message's for the two to belong together. */
    const val FILED_WINDOW_MS = 60_000L
    /** How soon after a tagged reply the run it answered moves on. */
    const val ANSWER_WINDOW_MS = 15_000L
}
