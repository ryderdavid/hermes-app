package com.ryderdavid.hermes.data.workspace

import com.ryderdavid.hermes.data.autopilot.AutopilotCard
import com.ryderdavid.hermes.data.autopilot.AutopilotLink
import com.ryderdavid.hermes.data.autopilot.AutopilotPhase
import com.ryderdavid.hermes.ui.chat.autopilotHintText
import com.ryderdavid.hermes.ui.chat.autopilotNeedLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AutopilotAttentionTest {
    private fun card(session: String, phase: AutopilotPhase, at: Long) =
        AutopilotCard(AutopilotLink("c", session, "b", "t_$session", "Title $session", "req", at), phase)

    @Test fun onlyCardsThatNeedTheOwnerAreAttention() {
        val items = autopilotAttention(
            mapOf(
                "a" to card("a", AutopilotPhase.Working(2), 1),
                "b" to card("b", AutopilotPhase.NeedsInput("Backfill?"), 3),
                "c" to card("c", AutopilotPhase.ReadyToTest("off", "3.0.0-compose.83", emptyList(), stillOffered = true), 2),
                "d" to card("d", AutopilotPhase.ReadyToTest("off2", null, emptyList(), stillOffered = false), 4),
                "e" to card("e", AutopilotPhase.Blocked("lint"), 5),
            ),
        )
        // Oldest first; keyed by session id so the chat and its row in Chats both match.
        assertEquals(listOf("c", "b"), items.map { it.sessionId })
        assertEquals(listOf("c", "b"), items.map { it.chatKey })
        assertTrue(items.all { it.request == null && it.autopilot != null })
        assertEquals("Title c", items.first().title)
    }

    @Test fun theNeedLineSaysWhatTheWorkerWants() {
        assertEquals("Ready to test: 3.0.0-compose.83", autopilotNeedLine(AutopilotPhase.ReadyToTest("o", "3.0.0-compose.83", emptyList(), true)))
        assertEquals("Backfill the old cards?", autopilotNeedLine(AutopilotPhase.NeedsInput("Backfill the old cards?\nOptions: a / b")))
        assertEquals("Autopilot", autopilotNeedLine(null))
    }

    @Test fun theHintNamesTheBoard() {
        assertTrue(autopilotHintText("Hermes Android").contains("on the Hermes Android board"))
        assertTrue(autopilotHintText(null).contains("on the project board"))
    }

    @Test fun aGatewayRequestIsStillAnAttentionItem() {
        assertNull(AttentionItem("k", "s", "t").request)
    }
}
