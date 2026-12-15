package com.ryderdavid.hermes.data.needsyou

import androidx.compose.runtime.Immutable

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

/** Every chat that needs the owner, by any id it is known by (controller key or session id). */
@Immutable
data class NeedsYouState(
    private val byId: Map<String, NeedsYouReason> = emptyMap(),
    /** Session ids (not draft keys) of those chats, for listing chats not yet paged in. */
    val sessionIds: Set<String> = emptySet(),
    /** Distinct chats. */
    val count: Int = 0,
) {
    fun reason(id: String?): NeedsYouReason? = id?.let(byId::get)
    fun has(id: String?): Boolean = reason(id) != null
}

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
    val chats = LinkedHashSet<String>()
    for (p in prompts) {
        val reason = NeedsYouReason.Prompt(p.text)
        byId[p.chatKey] = reason
        p.sessionId?.let { byId[it] = reason; sessionIds += it }
        chats += p.sessionId ?: p.chatKey
    }
    for (id in waiting) {
        if (id in byId) continue
        byId[id] = NeedsYouReason.Waiting
        sessionIds += id
        chats += id
    }
    for (q in questions) {
        val id = q.sessionId
        if (id in byId || id in working) continue
        if (handled[id]?.let { q.askedAt <= it } == true) continue
        byId[id] = NeedsYouReason.Question(q.question)
        sessionIds += id
        chats += id
    }
    return NeedsYouState(byId, sessionIds, chats.size)
}
