package com.ryderdavid.hermes.data.chat

import com.ryderdavid.hermes.core.model.TranscriptItem

/** The reply a branch was asked for, and the follow-up prompt a reply action sends in the new chat. */
data class BranchPin(val item: TranscriptItem.Message, val followUp: String? = null)

/**
 * A branch asked for in this chat, while stock Hermes refuses branching a busy session.
 * Pure: each step returns the next state and what to do ([BranchStep.fire] or [BranchStep.error]).
 * Idle chat: fire at once (failures show, no retry). Busy chat: wait, fire on idle, and when the
 * gateway still refuses, wait for idle again and retry once before showing the error.
 */
sealed interface PendingBranch {
    /** The pin waiting for the chat to go idle, or being sent. */
    val pending: BranchPin? get() = null

    data object None : PendingBranch

    /** Waiting for idle; [attempts] tries already refused (0 or 1). */
    data class Waiting(val pin: BranchPin, val attempts: Int) : PendingBranch {
        override val pending get() = pin
        val retrying: Boolean get() = attempts > 0
    }

    /** The branch request is in flight. [queued] when it waited for the turn to end. */
    data class Firing(val pin: BranchPin, val attempts: Int, val queued: Boolean) : PendingBranch {
        override val pending get() = pin
    }

    fun request(pin: BranchPin, busy: Boolean): BranchStep =
        if (this != None) BranchStep(this)
        else if (busy) BranchStep(Waiting(pin, attempts = 0))
        else BranchStep(Firing(pin, attempts = 1, queued = false), fire = pin)

    fun idle(): BranchStep =
        if (this is Waiting) BranchStep(Firing(pin, attempts + 1, queued = true), fire = pin) else BranchStep(this)

    fun succeeded(): BranchStep = BranchStep(None)

    fun refused(message: String): BranchStep =
        if (this is Firing && queued && attempts < MAX_ATTEMPTS) BranchStep(Waiting(pin, attempts))
        else BranchStep(None, error = message)

    /** Only a waiting branch can be cancelled; a request in flight finishes. */
    fun cancel(): BranchStep = if (this is Waiting) BranchStep(None) else BranchStep(this)

    companion object {
        /** The first try on idle plus one retry. */
        const val MAX_ATTEMPTS = 2
    }
}

data class BranchStep(val state: PendingBranch, val fire: BranchPin? = null, val error: String? = null)
