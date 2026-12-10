package com.ryderdavid.hermes.data.assist

/** What the person chose for chats whose topic moves. */
enum class AutoBranchMode(val storage: String, val label: String) {
    Off("off", "Off"),
    /** Send here, and offer a branch under the message. */
    Suggest("suggest", "Suggest"),
    /** Move a clearly new topic into its own chat, with one tap to undo. */
    Auto("auto", "Automatic");

    companion object {
        fun parse(raw: String?) = entries.firstOrNull { it.storage == raw } ?: Suggest
    }
}

/** What to do with one message, given the judge's verdict and this chat's recent history. */
sealed interface DriftDecision {
    data object Stay : DriftDecision
    /** Send here; show "New topic? Branch it" under the message. */
    data class Offer(val title: String?) : DriftDecision
    /** Send in a new chat instead. */
    data class Branch(val title: String?) : DriftDecision
}

/**
 * Per-chat memory for the drift rules: how many messages in a row left the topic, and how
 * the person reacted to earlier offers. Immutable; [DriftPolicy.decide] returns the next one.
 */
data class DriftMemory(
    val userTurns: Int = 0,
    val offTopicRun: Int = 0,
    val dismissals: Int = 0,
    /** The user-turn count at the last dismissal, or -1. */
    val dismissedAt: Int = -1,
) {
    val muted get() = dismissals >= DriftPolicy.MUTE_AFTER
}

/**
 * When a moved topic becomes a branch. The rules are deliberately slow to fire: an unwanted
 * branch costs more than a missed one (the person can always branch by hand).
 *
 * - Never in a chat's first [MIN_TURNS] messages, and never for a one-line aside.
 * - Not within [QUIET_AFTER_DISMISS] messages of a declined offer; two declines mute the chat.
 * - An offer needs either two off-topic messages in a row, or one that the judge calls a
 *   new topic at [OFFER_SINGLE] or more.
 * - A branch made without asking needs a new topic at [AUTO_SINGLE] or more (or
 *   [AUTO_RUN] or more on the second off-topic message in a row). Tangents only ever get an offer.
 */
object DriftPolicy {
    const val MIN_TURNS = 4
    const val QUIET_AFTER_DISMISS = 6
    const val MUTE_AFTER = 2
    const val OFFER_SINGLE = 0.85
    const val OFFER_RUN = 0.6
    const val AUTO_SINGLE = 0.92
    const val AUTO_RUN = 0.85

    /** [memory] is the chat's state before this message. Returns the decision and the state after it. */
    fun decide(mode: AutoBranchMode, verdict: DriftVerdict, memory: DriftMemory): Pair<DriftDecision, DriftMemory> {
        val turns = memory.userTurns + 1
        val leaves = verdict.label.leaves && !verdict.short
        val run = if (leaves) memory.offTopicRun + 1 else 0
        val next = memory.copy(userTurns = turns, offTopicRun = run)
        if (mode == AutoBranchMode.Off || !leaves || memory.muted) return DriftDecision.Stay to next
        if (turns <= MIN_TURNS) return DriftDecision.Stay to next
        if (memory.dismissedAt >= 0 && turns - memory.dismissedAt <= QUIET_AFTER_DISMISS) return DriftDecision.Stay to next

        val newTopic = verdict.label == DriftLabel.NewTopic
        val c = verdict.confidence
        val auto = mode == AutoBranchMode.Auto && newTopic && (c >= AUTO_SINGLE || (run >= 2 && c >= AUTO_RUN))
        if (auto) return DriftDecision.Branch(verdict.title) to next.copy(offTopicRun = 0)
        val offer = (newTopic && c >= OFFER_SINGLE) || (run >= 2 && c >= OFFER_RUN)
        return if (offer) DriftDecision.Offer(verdict.title) to next else DriftDecision.Stay to next
    }

    /** The person declined an offer, or undid a branch made for them. */
    fun dismissed(memory: DriftMemory) = memory.copy(dismissals = memory.dismissals + 1, dismissedAt = memory.userTurns, offTopicRun = 0)

    /** The person took an offer: the topic has left, so the run starts over. */
    fun accepted(memory: DriftMemory) = memory.copy(offTopicRun = 0)
}
