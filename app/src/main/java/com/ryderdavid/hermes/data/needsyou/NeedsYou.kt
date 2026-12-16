package com.ryderdavid.hermes.data.needsyou

import androidx.compose.runtime.Immutable
import com.ryderdavid.hermes.data.devloop.needsOwner

/** A chat whose last finished reply ended with a question, as the needs-you plugin reports it. */
data class QuestionEntry(val sessionId: String, val question: String, val askedAt: Double)

/** A chat with an unanswered clarify/approval request this app holds. */
data class PromptChat(val chatKey: String, val sessionId: String?, val text: String?)

/** Why a chat needs the owner. A prompt outranks the gateway's waiting, which outranks a question. */
sealed interface NeedsYouReason {
    data class Prompt(val text: String?) : NeedsYouReason
    data object Waiting : NeedsYouReason
    data class Question(val text: String) : NeedsYouReason
}

/** One chat that needs the owner: [id] is its session id, or its controller key while it has none. */
data class NeedsYouChat(val id: String, val chatKey: String?, val sessionId: String?, val reason: NeedsYouReason)

/** Every chat that needs the owner, by any id it is known by (controller key or session id). */
@Immutable
data class NeedsYouState(
    private val byId: Map<String, NeedsYouReason> = emptyMap(),
    /** Session ids (not draft keys) of those chats, for listing chats not yet paged in. */
    val sessionIds: Set<String> = emptySet(),
    /** Those chats, once each, in order: prompts, gateway waiting, question replies. */
    val chats: List<NeedsYouChat> = emptyList(),
) {
    /** Distinct chats. */
    val count: Int get() = chats.size
    fun reason(id: String?): NeedsYouReason? = id?.let(byId::get)
    fun has(id: String?): Boolean = reason(id) != null
}

/** An open chat whose workers ask the owner something ([questions] of them). */
data class WorkerAsk(val chatKey: String, val sessionId: String?, val questions: Int)

/**
 * What Home lists under Needs you, and the one count the Home tab badge and the section header
 * share (spec chat-needs-you): one per row, the pending build only while it waits on the owner.
 */
@Immutable
data class NeedsYouSummary(
    val chats: List<NeedsYouChat> = emptyList(),
    /** Chats whose workers ask, other than chats already in [chats]. */
    val workers: List<WorkerAsk> = emptyList(),
    val offers: List<com.ryderdavid.hermes.data.devloop.OfferCard> = emptyList(),
    /** The pending build card, listed in every state; counted only when it [needsOwner]. */
    val pending: com.ryderdavid.hermes.data.devloop.PendingCardState? = null,
) {
    val count: Int get() = chats.size + workers.size + offers.size + (if (pending?.needsOwner == true) 1 else 0)
    /** Nothing to list (a building pending card is still listed, so it is not empty). */
    val isEmpty: Boolean get() = chats.isEmpty() && workers.isEmpty() && offers.isEmpty() && pending == null
}

/** Builds the summary: each chat once, a worker chat only when its chat is not already listed. */
fun needsYouSummary(
    chats: NeedsYouState,
    workers: List<WorkerAsk>,
    offers: List<com.ryderdavid.hermes.data.devloop.OfferCard>,
    pending: com.ryderdavid.hermes.data.devloop.PendingCardState?,
): NeedsYouSummary = NeedsYouSummary(
    chats = chats.chats,
    workers = workers
        .filter { it.questions > 0 && !chats.has(it.chatKey) && !chats.has(it.sessionId) }
        .distinctBy { it.chatKey },
    offers = offers,
    pending = pending,
)

/**
 * Merges the three sources (spec chat-needs-you). A question is dropped while its chat is
 * [working] (the owner already answered) and when the owner marked that very question handled
 * ([handled] holds the `askedAt` they dismissed; a newer question shows again).
 */
fun mergeNeedsYou(
    questions: List<QuestionEntry>,
    prompts: List<PromptChat>,
    waiting: Set<String>,
    working: Set<String>,
    handled: Map<String, Double>,
): NeedsYouState {
    val byId = LinkedHashMap<String, NeedsYouReason>()
    val sessionIds = LinkedHashSet<String>()
    val chats = LinkedHashMap<String, NeedsYouChat>()
    for (p in prompts) {
        val reason = NeedsYouReason.Prompt(p.text)
        byId[p.chatKey] = reason
        p.sessionId?.let { byId[it] = reason; sessionIds += it }
        val id = p.sessionId ?: p.chatKey
        // The first prompt of a chat names it (a request before its autopilot entry).
        if (id !in chats) chats[id] = NeedsYouChat(id, p.chatKey, p.sessionId, reason)
    }
    for (id in waiting) {
        if (id in byId) continue
        byId[id] = NeedsYouReason.Waiting
        sessionIds += id
        chats[id] = NeedsYouChat(id, null, id, NeedsYouReason.Waiting)
    }
    for (q in questions) {
        val id = q.sessionId
        if (id in byId || id in working) continue
        if (handled[id]?.let { q.askedAt <= it } == true) continue
        val reason = NeedsYouReason.Question(q.question)
        byId[id] = reason
        sessionIds += id
        chats[id] = NeedsYouChat(id, null, id, reason)
    }
    return NeedsYouState(byId, sessionIds, chats.values.toList())
}
