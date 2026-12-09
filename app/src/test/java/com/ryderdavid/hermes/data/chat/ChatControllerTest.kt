package com.ryderdavid.hermes.data.chat

import com.ryderdavid.hermes.core.model.Connection
import com.ryderdavid.hermes.core.model.ConnectionSecrets
import com.ryderdavid.hermes.core.model.PendingRequest
import com.ryderdavid.hermes.core.model.ResolvedConnection
import com.ryderdavid.hermes.core.model.Role
import com.ryderdavid.hermes.core.model.ToolActivity
import com.ryderdavid.hermes.core.model.ToolState
import com.ryderdavid.hermes.core.model.TranscriptItem
import com.ryderdavid.hermes.core.network.GatewayApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private class FakeTransport : ChatTransport {
    val events = MutableSharedFlow<ChatEvent>(extraBufferCapacity = 64)
    val sent = mutableListOf<String>()
    var failSend = false
    override suspend fun bind(storedSessionId: String?, model: String?, projectId: String?): String? = null
    override suspend fun send(text: String, history: List<Pair<String, String>>, attachments: List<Attachment>, model: String?) {
        if (failSend) error("offline")
        sent += text
    }
    override suspend fun interrupt() = Unit
    override suspend fun answer(request: PendingRequest, answer: RequestAnswer) = Unit
    override suspend fun setModel(provider: String?, model: String) = Unit
    override fun events(): Flow<ChatEvent> = events
    override fun close() = Unit
}

class ChatControllerTest {
    private val api = GatewayApi(ResolvedConnection(Connection("1", "Box", "127.0.0.1", port = 9), ConnectionSecrets()))

    private fun kotlinx.coroutines.test.TestScope.controller(
        transport: FakeTransport,
        outcomes: MutableList<TurnOutcome> = mutableListOf(),
        requests: MutableList<PendingRequest> = mutableListOf(),
    ) = ChatController(
        key = "k",
        initialSessionId = null,
        api = api,
        transport = transport,
        scope = backgroundScope,
        onTurnFinished = { outcomes += it },
        onRequest = { _, r -> requests += r },
        supportsRequests = true,
    ).also { it.start() }

    @Test fun streamsATurnIntoOneBubble() = runTest(UnconfinedTestDispatcher()) {
        val t = FakeTransport()
        val outcomes = mutableListOf<TurnOutcome>()
        val c = controller(t, outcomes)
        c.send("Hello")
        assertTrue(c.state.value.running)
        t.events.emit(ChatEvent.MessageStart)
        t.events.emit(ChatEvent.TextDelta("Hi "))
        t.events.emit(ChatEvent.TextDelta("there"))
        val streaming = c.state.value.items.last() as TranscriptItem.Message
        assertTrue(streaming.streaming)
        t.events.emit(ChatEvent.MessageComplete("Hi there!"))
        t.events.emit(ChatEvent.TurnEnd)

        val s = c.state.value
        assertFalse(s.running)
        assertEquals(listOf("Hello"), t.sent)
        assertEquals(listOf(Role.User, Role.Assistant), s.items.map { (it as TranscriptItem.Message).role })
        val reply = s.items.last() as TranscriptItem.Message
        assertEquals("Hi there!", reply.text)
        assertFalse(reply.streaming)
        assertEquals("Hi there!", outcomes.single().preview)
    }

    @Test fun toolsGroupBetweenMessagesAndSettleOnEnd() = runTest(UnconfinedTestDispatcher()) {
        val t = FakeTransport()
        val c = controller(t)
        c.send("Do it")
        t.events.emit(ChatEvent.TextDelta("Looking"))
        t.events.emit(ChatEvent.ToolStarted(ToolActivity("a", "terminal")))
        t.events.emit(ChatEvent.ToolStarted(ToolActivity("b", "read_file")))
        t.events.emit(ChatEvent.ToolFinished("a", "ok", null, 0.2))
        t.events.emit(ChatEvent.TextDelta("Done"))
        t.events.emit(ChatEvent.TurnEnd)

        val items = c.state.value.items
        assertEquals(4, items.size)
        val tools = (items[2] as TranscriptItem.Tools).tools
        assertEquals(listOf("a", "b"), tools.map { it.id })
        assertEquals(listOf(ToolState.Done, ToolState.Done), tools.map { it.state })
        assertEquals("Done", (items[3] as TranscriptItem.Message).text)
    }

    @Test fun errorEndsTurnWithNoticeAndFailsTools() = runTest(UnconfinedTestDispatcher()) {
        val t = FakeTransport()
        val outcomes = mutableListOf<TurnOutcome>()
        val c = controller(t, outcomes)
        c.send("Go")
        t.events.emit(ChatEvent.ToolStarted(ToolActivity("a", "terminal")))
        t.events.emit(ChatEvent.TurnError("Gateway went away"))
        val items = c.state.value.items
        assertEquals(ToolState.Failed, (items[1] as TranscriptItem.Tools).tools.single().state)
        val notice = items.last() as TranscriptItem.Notice
        assertTrue(notice.isError)
        assertEquals("Gateway went away", outcomes.single().error)
    }

    @Test fun failedSendMarksMessage() = runTest(UnconfinedTestDispatcher()) {
        val t = FakeTransport().apply { failSend = true }
        val c = controller(t)
        c.send("Hello")
        val s = c.state.value
        assertFalse(s.running)
        assertTrue((s.items.first() as TranscriptItem.Message).failed)
    }

    @Test fun requestsAreAddedOnceAndCancelled() = runTest(UnconfinedTestDispatcher()) {
        val t = FakeTransport()
        val requests = mutableListOf<PendingRequest>()
        val c = controller(t, requests = requests)
        val req = PendingRequest.Approval("r1", "w1", "rm", null, null, true, false)
        t.events.emit(ChatEvent.Request(req))
        t.events.emit(ChatEvent.Request(req))
        assertEquals(1, c.state.value.pendingRequests.size)
        assertEquals(1, requests.size)
        t.events.emit(ChatEvent.RequestCancelled("w1"))
        assertEquals(0, c.state.value.pendingRequests.size)
    }

    @Test fun blankSendIsIgnored() = runTest(UnconfinedTestDispatcher()) {
        val t = FakeTransport()
        val c = controller(t)
        c.send("   ")
        assertTrue(c.state.value.items.isEmpty())
        assertTrue(t.sent.isEmpty())
    }
}
