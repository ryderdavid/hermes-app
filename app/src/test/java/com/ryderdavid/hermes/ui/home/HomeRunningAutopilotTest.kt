package com.ryderdavid.hermes.ui.home

import com.ryderdavid.hermes.data.autopilot.AutopilotCard
import com.ryderdavid.hermes.data.autopilot.AutopilotLink
import com.ryderdavid.hermes.data.autopilot.AutopilotPhase
import org.junit.Assert.assertEquals
import org.junit.Test

/** Home's Running lists autopilot cards a worker is still on (hermes-app-4p0). */
class HomeRunningAutopilotTest {
    private fun card(session: String, phase: AutopilotPhase, createdAt: Long = 1L) = AutopilotCard(
        link = AutopilotLink("c", session, "voicebar", "t_$session", "Title $session", "req", createdAt),
        phase = phase,
    )

    @Test
    fun queuedAndWorkingAreRunning() {
        val cards = listOf(card("a", AutopilotPhase.Queued), card("b", AutopilotPhase.Working(2)))
            .associateBy { it.link.sessionId }
        assertEquals(listOf("a", "b"), homeRunningAutopilot(cards, emptySet()).map { it.link.sessionId })
    }

    @Test
    fun finishedAndNeedsYouPhasesAreNot() {
        val cards = listOf(
            card("done", AutopilotPhase.Done(null)),
            card("stopped", AutopilotPhase.Stopped),
            card("blocked", AutopilotPhase.Blocked("x")),
            card("asks", AutopilotPhase.NeedsInput("why?")),
            card("test", AutopilotPhase.ReadyToTest("o", "1", emptyList(), stillOffered = true)),
            card("tested", AutopilotPhase.ReadyToTest("o", "1", emptyList(), stillOffered = false)),
        ).associateBy { it.link.sessionId }
        assertEquals(emptyList<AutopilotCard>(), homeRunningAutopilot(cards, emptySet()))
    }

    @Test
    fun aChatAlreadyListedIsNotListedTwice() {
        val cards = listOf(card("a", AutopilotPhase.Working(1)), card("b", AutopilotPhase.Queued))
            .associateBy { it.link.sessionId }
        assertEquals(listOf("b"), homeRunningAutopilot(cards, setOf("a")).map { it.link.sessionId })
    }

    @Test
    fun newestFirstAndStatusNamesTheBoard() {
        val cards = listOf(card("old", AutopilotPhase.Queued, 1L), card("new", AutopilotPhase.Queued, 5L))
            .associateBy { it.link.sessionId }
        val rows = homeRunningAutopilot(cards, emptySet())
        assertEquals(listOf("new", "old"), rows.map { it.link.sessionId })
        assertEquals("Worker · voicebar", autopilotRunningStatus(rows.first()))
    }
}
