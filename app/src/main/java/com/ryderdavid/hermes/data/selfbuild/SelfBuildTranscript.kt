package com.ryderdavid.hermes.data.selfbuild

import androidx.compose.runtime.Immutable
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
    /** Gateway rows (acknowledgements, notices) of runs whose card is shown: the card already says them. */
    val hidden: Set<String> = emptySet(),
    /** Row key -> a run of this chat no message carries: its card is drawn in that row's place. */
    val cards: Map<String, Run> = emptyMap(),
    /** Runs of this chat with no row here at all: their cards stand where they were filed. */
    val loose: List<Run> = emptyList(),
) {
    companion object {
        val None = SelfBuildDecoration()
    }
}

/** A run's card standing on its own in a chat (no message of the chat carries it). Display only, never stored. */
@Immutable
data class SelfBuildCard(override val key: String, val run: Run) : TranscriptItem.Decoration

/**
 * The gateway's keys on self-build rows (`display_metadata.selfbuild_message`) and notices
 * (`notification.show` `key`): docs/self-build-protocol.md §1 and §5. Every key starts with its
 * run's id and a `-`. Rows are told apart by these keys, never by their wording.
 */
object SelfBuildKeys {
    fun of(item: TranscriptItem): String? = when (item) {
        is TranscriptItem.Message -> item.selfBuildKey
        is TranscriptItem.Notice -> item.selfBuildKey
        else -> null
    }

    fun belongsTo(key: String, runId: String): Boolean = key.startsWith("$runId-")

    /** [items] with a live [notice] added, unless a row with its self-build key is already there. */
    fun appendLive(items: List<TranscriptItem>, notice: TranscriptItem.Notice): List<TranscriptItem> {
        val key = notice.selfBuildKey ?: return items + notice
        return if (items.any { of(it) == key }) items else items + notice
    }

    /** Stored [history], then the [live] rows it does not hold: by row key, and by self-build key. */
    fun withLive(history: List<TranscriptItem>, live: List<TranscriptItem>): List<TranscriptItem> {
        val rows = history.mapTo(HashSet()) { it.key }
        val keyed = history.mapNotNullTo(HashSet()) { of(it) }
        return history + live.filter { it.key !in rows && of(it)?.let { k -> k in keyed } != true }
    }
}

object SelfBuildTranscript {
    /** How long a just-sent tag shows "Filing" before it counts as not picked up. */
    const val PENDING_WINDOW_MS = 10_000L
    /** How long "did not pick this up" stays offered under a message of this app session. */
    const val MISSED_WINDOW_MS = 30 * 60_000L

    /**
     * Attaches runs to the tagged user messages of one chat. Each run goes to one message at
     * most: the stored request row that names it by key, else the message with its words, else
     * the one sent when it was filed. A run of this chat no message carries still shows: in place
     * of its first gateway row, or where it was filed. Gateway rows of a shown run are hidden.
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
        val users = items.filterIsInstance<TranscriptItem.Message>().filter { it.role == Role.User && !it.failed }
        // The gateway's own key first: a stored request row names its run.
        for (item in users) {
            val key = item.selfBuildKey ?: continue
            val run = free.firstOrNull { SelfBuildKeys.belongsTo(key, it.id) } ?: continue
            attached[item.key] = run
            free.remove(run)
        }
        val tagged = users.filter { it.key !in attached && it.selfBuildKey == null && SelfBuildTag.isTag(it.text) }
        // Then by the request's own words.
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
        // Gateway rows (acknowledgement, notices), never a person's message, even one quoting them.
        val gatewayRows = items.filter { SelfBuildKeys.of(it) != null && !(it is TranscriptItem.Message && it.role == Role.User) }
        // Runs of this chat no message carries (the request row never reached this transcript).
        val cards = LinkedHashMap<String, Run>()
        val loose = mutableListOf<Run>()
        for (run in free) {
            if (run.origin?.sessionId?.let { it in sessionIds } != true) continue
            val anchor = gatewayRows.firstOrNull { SelfBuildKeys.belongsTo(SelfBuildKeys.of(it)!!, run.id) }
            if (anchor != null) cards[anchor.key] = run else loose += run
        }
        val shown = (attached.values + cards.values + loose).map { it.id }.toSet()
        val hidden = gatewayRows.filter { row -> shown.any { SelfBuildKeys.belongsTo(SelfBuildKeys.of(row)!!, it) } }
            .mapTo(LinkedHashSet()) { it.key }
        return SelfBuildDecoration(attached, pending, missed, hidden, cards, loose.sortedBy { it.createdAt })
    }

    /**
     * [rows] as drawn: hidden gateway rows left out, a card in place of its anchor row, and each
     * loose card before the first message sent after its run was filed (at the end when none was).
     */
    fun layout(rows: List<TranscriptItem>, decoration: SelfBuildDecoration): List<TranscriptItem> {
        if (decoration.hidden.isEmpty() && decoration.cards.isEmpty() && decoration.loose.isEmpty()) return rows
        val out = ArrayList<TranscriptItem>(rows.size + decoration.loose.size)
        val loose = ArrayDeque(decoration.loose)
        for (row in rows) {
            val at = (row as? TranscriptItem.Message)?.timestamp
            while (at != null && loose.isNotEmpty() && loose.first().createdAt * 1000 < at) out += card(loose.removeFirst())
            val run = decoration.cards[row.key]
            when {
                run != null -> out += card(run)
                row.key !in decoration.hidden -> out += row
            }
        }
        loose.forEach { out += card(it) }
        return out
    }

    private fun card(run: Run) = SelfBuildCard("selfbuild-card-${run.id}", run)

    /** Keys of messages the chat sent itself (not yet reloaded from stored history). */
    const val LOCAL_PREFIX = "local-"
    /** How far a run's filing time may sit from its message's for the two to belong together. */
    const val FILED_WINDOW_MS = 60_000L
    /** How soon after a tagged reply the run it answered moves on. */
    const val ANSWER_WINDOW_MS = 15_000L
}
