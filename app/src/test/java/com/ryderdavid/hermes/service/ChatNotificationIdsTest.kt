package com.ryderdavid.hermes.service

import com.ryderdavid.hermes.data.push.PushRoute
import com.ryderdavid.hermes.data.push.PushRouting
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/** hermes-agent-i48d.18: the live socket and a push for the same reply share one notification. */
class ChatNotificationIdsTest {
    private fun push(vararg data: Pair<String, String>) =
        (PushRouting.route(mapOf("type" to "server.notice", "title" to "Hermes", "body" to "Done") + data) as PushRoute.Chat).push

    @Test fun aFinishedReplyHasOneSlotOnBothPaths() {
        val socket = ChatNotificationIds.forOutcome(sessionId = "s-1", chatKey = "local-key-7")
        val relay = ChatNotificationIds.forPush(push("kind" to "reply", "key" to "session:s-1", "session_id" to "s-1"))
        assertEquals(socket, relay)
        assertEquals(socket.id, relay.id)
        assertEquals(socket.id, ChatPushIntents.notificationId(push("kind" to "reply", "session_id" to "s-1")))
    }

    @Test fun aFailedTurnSharesTheReplySlot() {
        val socket = ChatNotificationIds.forOutcome("s-1", "k")
        assertEquals(socket, ChatNotificationIds.forPush(push("kind" to "turn_error", "session_id" to "s-1")))
    }

    @Test fun aPromptHasOneSlotOnBothPaths() {
        val socket = ChatNotificationIds.forRequest(requestId = "r-9", sessionId = "s-2", chatKey = "k")
        val relay = ChatNotificationIds.forPush(push("kind" to "approval", "key" to "prompt:r-9", "session_id" to "s-2", "request_id" to "r-9"))
        assertEquals(socket, relay)
        assertEquals(socket, ChatNotificationIds.forPush(push("kind" to "clarify", "request_id" to "r-9")))
    }

    @Test fun kindsAndChatsDoNotCollide() {
        val reply = ChatNotificationIds.forOutcome("s-1", "k")
        assertNotEquals(reply, ChatNotificationIds.forRequest("r-1", "s-1", "k"))
        assertNotEquals(reply, ChatNotificationIds.forOutcome("s-2", "k"))
        assertNotEquals(reply, ChatNotificationIds.forPush(push("kind" to "delivery", "session_id" to "s-1")))
    }

    @Test fun aChatWithoutASessionFallsBackToItsKey() {
        assertNotEquals(ChatNotificationIds.forOutcome(null, "a"), ChatNotificationIds.forOutcome(null, "b"))
        assertEquals(ChatNotificationIds.forOutcome(null, "a"), ChatNotificationIds.forOutcome("", "a"))
    }

    private val slot = ChatNotificationIds.forOutcome("s-1", "k")

    @Test fun theSecondPathReplacesQuietlyOrSkips() {
        val ledger = ChatNotificationLedger()
        assertEquals(PostDecision.Post, ledger.decide(slot, NotificationSource.Socket, 0, stillShowing = false))
        assertEquals(PostDecision.Replace, ledger.decide(slot, NotificationSource.Push, 2_000, stillShowing = true))

        val dismissed = ChatNotificationLedger()
        dismissed.decide(slot, NotificationSource.Push, 0, stillShowing = false)
        assertEquals(PostDecision.Skip, dismissed.decide(slot, NotificationSource.Socket, 1_000, stillShowing = false))
    }

    @Test fun theNextTurnAlertsAgain() {
        val ledger = ChatNotificationLedger()
        ledger.decide(slot, NotificationSource.Socket, 0, false)
        ledger.decide(slot, NotificationSource.Push, 1_000, true) // turn 1's duplicate
        assertEquals(PostDecision.Post, ledger.decide(slot, NotificationSource.Socket, 30_000, true)) // turn 2
        assertEquals(PostDecision.Replace, ledger.decide(slot, NotificationSource.Push, 31_000, true))
        // Only one path alive: every turn alerts.
        val socketOnly = ChatNotificationLedger()
        repeat(3) { assertEquals(PostDecision.Post, socketOnly.decide(slot, NotificationSource.Socket, it * 1_000L, true)) }
    }

    @Test fun aLateDuplicateAfterTheWindowAlerts() {
        val ledger = ChatNotificationLedger(windowMillis = 60_000)
        ledger.decide(slot, NotificationSource.Socket, 0, false)
        assertEquals(PostDecision.Post, ledger.decide(slot, NotificationSource.Push, 61_000, true))
    }
}
