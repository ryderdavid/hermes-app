package com.ryderdavid.hermes.data.chat

import com.ryderdavid.hermes.core.model.Connection
import com.ryderdavid.hermes.core.model.ConnectionSecrets
import com.ryderdavid.hermes.core.model.PendingRequest
import com.ryderdavid.hermes.core.model.ResolvedConnection
import com.ryderdavid.hermes.core.model.TranscriptItem
import com.ryderdavid.hermes.core.network.GatewayApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private class PausingTransport : ChatTransport {
    val events = MutableSharedFlow<ChatEvent>(extraBufferCapacity = 64)
    val sent = mutableListOf<String>()
    val resolved = mutableListOf<LostTurn>()
    var failResolve = false
    override suspend fun bind(storedSessionId: String?, model: String?, projectId: String?): String? = "s"
    override suspend fun send(text: String, history: List<Pair<String, String>>, attachments: List<Attachment>, model: String?) {
        sent += text
    }
    override suspend fun interrupt() = Unit
    override suspend fun answer(request: PendingRequest, answer: RequestAnswer) = Unit
    override suspend fun setModel(provider: String?, model: String) = Unit
    override suspend fun resolveLostTurn(lost: LostTurn) {
        if (failResolve) error("refused")
        resolved += lost
    }
    override fun events(): Flow<ChatEvent> = events
    override fun close() = Unit
}

/** A turn the gateway lost across a restart pauses the chat (hermes-app-awg). */
class PausedLostTurnTest {
    private val api = GatewayApi(ResolvedConnection(Connection("1", "Box", "127.0.0.1", port = 9), ConnectionSecrets()))
    private val lost = LostTurn("adm-lost", generation = 4, held = 1)

    private fun kotlinx.coroutines.test.TestScope.controller(t: PausingTransport, outcomes: MutableList<TurnOutcome> = mutableListOf()) = ChatController(
        key = "k",
        initialSessionId = null,
        api = api,
        transport = t,
        scope = backgroundScope,
        onTurnFinished = { outcomes += it },
        onRequest = { _, _ -> },
        supportsRequests = true,
    ).also { it.start() }

    @Test fun aPauseAfterASendStopsTheWorkingLineAndHoldsTheMessage() = runTest(UnconfinedTestDispatcher()) {
        val t = PausingTransport()
        val outcomes = mutableListOf<TurnOutcome>()
        val c = controller(t, outcomes)
        c.send("Are you stuck?")
        assertTrue(c.state.value.running)
        t.events.emit(ChatEvent.Paused(lost))

        val s = c.state.value
        assertFalse("no working line while paused", s.running)
        assertNull("no ticking timer", s.turnStartedAt)
        assertEquals(lost, s.paused)
        // The message is saved on the gateway, not failed.
        val mine = s.items.filterIsInstance<TranscriptItem.Message>().single()
        assertFalse(mine.failed)
        // No turn finished: nothing to notify.
        assertTrue(outcomes.isEmpty())
    }

    @Test fun aResumeWithoutAnUnknownRowClearsThePause() = runTest(UnconfinedTestDispatcher()) {
        val t = PausingTransport()
        val c = controller(t)
        t.events.emit(ChatEvent.Paused(lost))
        t.events.emit(ChatEvent.Paused(null))
        assertNull(c.state.value.paused)
    }

    @Test fun aTurnStartingClearsThePause() = runTest(UnconfinedTestDispatcher()) {
        val t = PausingTransport()
        val c = controller(t)
        t.events.emit(ChatEvent.Paused(lost))
        t.events.emit(ChatEvent.MessageStart)
        assertNull(c.state.value.paused)
        assertTrue(c.state.value.running)
    }

    @Test fun discardResolvesTheLostTurnAndTheHeldMessageRuns() = runTest(UnconfinedTestDispatcher()) {
        val t = PausingTransport()
        val c = controller(t)
        t.events.emit(ChatEvent.Paused(lost))
        c.discardLostTurn()

        assertEquals(listOf(lost), t.resolved)
        val s = c.state.value
        assertNull(s.paused)
        assertTrue("the held message runs now", s.running)
        assertNotNull(s.turnStartedAt)

        // Its turn then ends as any other.
        t.events.emit(ChatEvent.MessageStart)
        t.events.emit(ChatEvent.MessageComplete("I'm here."))
        t.events.emit(ChatEvent.TurnEnd)
        assertFalse(c.state.value.running)
    }

    @Test fun discardWithNothingHeldLeavesTheChatIdle() = runTest(UnconfinedTestDispatcher()) {
        val t = PausingTransport()
        val c = controller(t)
        t.events.emit(ChatEvent.Paused(lost.copy(held = 0)))
        c.discardLostTurn()
        assertNull(c.state.value.paused)
        assertFalse(c.state.value.running)
    }

    @Test fun aRefusedDiscardKeepsThePauseAndSaysWhy() = runTest(UnconfinedTestDispatcher()) {
        val t = PausingTransport().apply { failResolve = true }
        val c = controller(t)
        t.events.emit(ChatEvent.Paused(lost))
        c.discardLostTurn()
        assertEquals(lost, c.state.value.paused)
        assertFalse(c.state.value.running)
        assertNotNull(c.state.value.error)
    }

    @Test fun aSendIntoAPausedChatStaysPausedWhenTheGatewaySaysSo() = runTest(UnconfinedTestDispatcher()) {
        val t = PausingTransport()
        val c = controller(t)
        t.events.emit(ChatEvent.Paused(lost))
        c.send("still there?")
        // The transport's post-send check reports the pause again, now with one more held.
        t.events.emit(ChatEvent.Paused(lost.copy(held = 2)))
        assertEquals(2, c.state.value.paused?.held)
        assertFalse(c.state.value.running)
        assertEquals(listOf("still there?"), t.sent)
    }
}
