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
        for (item in items) {
            if (item !is TranscriptItem.Message || item.role != Role.User || item.failed) continue
            if (!SelfBuildTag.isTag(item.text)) continue
            val run = SelfBuildRepository.runFor(free, sessionIds, item.text, item.timestamp)
            if (run != null) {
                attached[item.key] = run
                free.remove(run)
            } else if (awaiting && item.key.startsWith(LOCAL_PREFIX) && item.timestamp != null) {
                // A message stamped after the clock was last read was sent just now: it is pending.
                val age = nowMs - item.timestamp
                if (age <= PENDING_WINDOW_MS) pending += item.key
                else if (age <= MISSED_WINDOW_MS) missed += item.key
            }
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
}
