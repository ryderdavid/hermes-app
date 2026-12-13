package com.ryderdavid.hermes.service

import com.ryderdavid.hermes.data.push.ChatPush
import com.ryderdavid.hermes.data.push.PushChannel

/**
 * One notification per chat and kind, whichever path posts it. The live socket ([TurnNotifier])
 * and a relay push ([ChatPushNotifier]) can both report the same finished reply or the same
 * approval; they derive the same [Slot] here, so the second replaces the first instead of adding
 * a notification. Pure Kotlin.
 */
object ChatNotificationIds {
    /** A notification's place: Android keys a notification by the pair (tag, id). */
    data class Slot(val tag: String) {
        val id: Int get() = tag.hashCode()
    }

    private const val PREFIX = "hermes.chat."

    /** A finished reply or failed turn in the chat [sessionId]; [fallback] names the chat when it has no session yet. */
    fun reply(sessionId: String?, fallback: String): Slot =
        Slot(PREFIX + "reply:" + (sessionId?.takeIf { it.isNotBlank() }?.let { "session:$it" } ?: fallback))

    /** An approval or question: one per request, else one per chat. */
    fun prompt(requestId: String?, sessionId: String?, fallback: String): Slot = Slot(
        PREFIX + "prompt:" + (
            requestId?.takeIf { it.isNotBlank() }?.let { "request:$it" }
                ?: sessionId?.takeIf { it.isNotBlank() }?.let { "session:$it" }
                ?: fallback
            ),
    )

    /** The live socket's finished turn. */
    fun forOutcome(sessionId: String?, chatKey: String): Slot = reply(sessionId, "chat:$chatKey")

    /** The live socket's approval or question. */
    fun forRequest(requestId: String, sessionId: String?, chatKey: String): Slot = prompt(requestId, sessionId, "chat:$chatKey")

    /** A relay push: replies and failed turns share the reply slot, prompts the prompt slot. */
    fun forPush(push: ChatPush): Slot {
        // The relay's own key ("prompt:<id>", "session:<id>") names the request or chat when the fields are missing.
        val requestId = push.requestId ?: push.key.takeIf { it.startsWith("prompt:") }?.removePrefix("prompt:")
        val sessionId = push.sessionId ?: push.key.takeIf { it.startsWith("session:") }?.removePrefix("session:")
        val fallback = "push:" + push.key
        return when {
            push.channel == PushChannel.Attention -> prompt(requestId, sessionId, fallback)
            push.kind == "reply" || push.kind == "turn_error" -> reply(sessionId, fallback)
            else -> Slot(PREFIX + push.kind + ":" + (sessionId?.let { "session:$it" } ?: fallback))
        }
    }
}

/** Which path posted a chat notification. */
enum class NotificationSource { Socket, Push }

/** What to do with a chat notification about to be posted. */
enum class PostDecision {
    /** Post and alert as usual. */
    Post,

    /** The other path already posted this and it is still showing: replace it without sound or vibration. */
    Replace,

    /** The other path already posted this and the person dismissed it: post nothing. */
    Skip,
}

/**
 * Remembers which path last posted each [ChatNotificationIds.Slot], so a reply reported by both
 * the live socket and a push alerts once. Each turn is reported at most once per path, so the
 * first report from the other path within [windowMillis] is that turn's duplicate and stays quiet;
 * any later report (the same path again, or a third report) is a new turn and alerts as usual.
 */
class ChatNotificationLedger(private val windowMillis: Long = DEFAULT_WINDOW_MILLIS) {
    private data class Entry(val source: NotificationSource, val atMillis: Long, val paired: Boolean)

    private val posted = HashMap<String, Entry>()

    @Synchronized
    fun decide(slot: ChatNotificationIds.Slot, source: NotificationSource, nowMillis: Long, stillShowing: Boolean): PostDecision {
        posted.entries.removeAll { nowMillis - it.value.atMillis > windowMillis }
        val last = posted[slot.tag]
        if (last != null && !last.paired && last.source != source) {
            posted[slot.tag] = last.copy(paired = true)
            return if (stillShowing) PostDecision.Replace else PostDecision.Skip
        }
        posted[slot.tag] = Entry(source, nowMillis, paired = false)
        return PostDecision.Post
    }

    companion object {
        const val DEFAULT_WINDOW_MILLIS = 5 * 60_000L

        /** Shared by both paths in this process. */
        val shared = ChatNotificationLedger()
    }
}

/** Whether a chat notification slot is on screen now. */
object ChatNotificationSlots {
    fun isShowing(context: android.content.Context, slot: ChatNotificationIds.Slot): Boolean = runCatching {
        context.getSystemService(android.app.NotificationManager::class.java)
            .activeNotifications.any { it.id == slot.id && it.tag == slot.tag }
    }.getOrDefault(false)
}
