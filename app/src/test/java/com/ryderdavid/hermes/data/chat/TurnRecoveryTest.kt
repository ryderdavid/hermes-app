package com.ryderdavid.hermes.data.chat

import com.ryderdavid.hermes.core.json.HermesJson
import com.ryderdavid.hermes.core.model.Connection
import com.ryderdavid.hermes.core.model.ConnectionSecrets
import com.ryderdavid.hermes.core.model.PendingRequest
import com.ryderdavid.hermes.core.model.ResolvedConnection
import com.ryderdavid.hermes.core.model.Role
import com.ryderdavid.hermes.core.model.TranscriptItem
import com.ryderdavid.hermes.core.network.GatewayApi
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A socket-like transport: the test drives drops, resumes and send outcomes. */
private class RecoverableTransport(private val storedId: String = "ws-1") : ChatTransport {
    val events = MutableSharedFlow<ChatEvent>(extraBufferCapacity = 64)
    val sent = mutableListOf<String>()
    var sendFailure: Throwable? = null
    /** What `session.resume` reports when bind() resumes a stored chat (process restart). */
    var resumeOnBind: ChatEvent.Reattached? = null
    override val supportsRecovery = true
    override suspend fun bind(storedSessionId: String?, model: String?, projectId: String?): String? {
        resumeOnBind?.let { events.emit(it) }
        return storedSessionId ?: storedId
    }
    override suspend fun send(text: String, history: List<Pair<String, String>>, attachments: List<Attachment>, model: String?) {
        sendFailure?.let { throw it }
        sent += text
    }
    override suspend fun interrupt() = Unit
    override suspend fun answer(request: PendingRequest, answer: RequestAnswer) = Unit
    override suspend fun setModel(provider: String?, model: String) = Unit
    override fun events(): Flow<ChatEvent> = events
    override fun close() = Unit
}

/** Stored history the test edits as "the server" progresses. */
private class FakeHistory(var rows: List<JsonObject> = emptyList()) : ChatHistorySource {
    var fetches = 0
    var failNext = false
    override suspend fun rows(sessionId: String): List<JsonObject> {
        fetches++
        if (failNext) { failNext = false; error("HTTP 502") }
        return rows
    }
    override suspend fun title(sessionId: String): String? = "Recovered chat"
}

private fun row(json: String): JsonObject = HermesJson.parseToJsonElement(json).jsonObject

private val earlier = listOf(
    row("""{"id": 1, "role": "user", "content": "Earlier question"}"""),
    row("""{"id": 2, "role": "assistant", "content": "Earlier answer"}"""),
)
private val userRow = row("""{"id": 3, "role": "user", "content": "Build it"}""")
private val toolStep = row("""{"id": 4, "role": "assistant", "content": "", "tool_calls": [{"id": "c1", "function": {"name": "terminal", "arguments": "{}"}}]}""")
private val reply = row("""{"id": 5, "role": "assistant", "content": "Built. All tests pass."}""")

@OptIn(ExperimentalCoroutinesApi::class)
class TurnRecoveryTest {
    private val api = GatewayApi(ResolvedConnection(Connection("c1", "Box", "127.0.0.1", port = 9), ConnectionSecrets()))

    private fun TestScope.controller(
        transport: RecoverableTransport,
        history: FakeHistory,
        journal: TurnJournal,
        sessionId: String? = "ws-1",
        outcomes: MutableList<TurnOutcome> = mutableListOf(),
    ) = ChatController(
        key = "k",
        initialSessionId = sessionId,
        api = api,
        transport = transport,
        scope = backgroundScope,
        onTurnFinished = { outcomes += it },
        onRequest = { _, _ -> },
        supportsRequests = true,
        journal = journal,
        connectionId = "c1",
        historySource = history,
        clock = { 1_000L },
    ).also { it.start() }

    @Test fun droppedSocketMidTurnSettlesFromHistoryWithoutResending() = runTest(UnconfinedTestDispatcher()) {
        val t = RecoverableTransport()
        val history = FakeHistory(earlier)
        val journal = InMemoryTurnJournal()
        val outcomes = mutableListOf<TurnOutcome>()
        val c = controller(t, history, journal, outcomes = outcomes)

        c.send("Build it")
        val written = journal.find("c1", "ws-1")!!
        assertEquals("write-ahead watermark is the newest stored row", 2L, written.watermark)
        t.events.emit(ChatEvent.MessageStart)
        t.events.emit(ChatEvent.TextDelta("Work"))

        // The socket drops mid-turn: the turn keeps running and says so once.
        t.events.emit(ChatEvent.Detached)
        assertTrue(c.state.value.running)
        assertTrue(c.state.value.recovering)
        t.events.emit(ChatEvent.Detached)
        assertEquals(1, c.state.value.items.count { it is TranscriptItem.Notice && it.text.startsWith("Connection lost") })

        // The server finishes while detached; the new socket's resume says it is no longer running.
        history.rows = earlier + userRow + toolStep + reply
        t.events.emit(ChatEvent.Reattached(running = false, error = null))
        runCurrent()

        val s = c.state.value
        assertFalse(s.running)
        assertFalse(s.recovering)
        assertEquals("Built. All tests pass.", (s.items.last() as TranscriptItem.Message).text)
        assertEquals(listOf("Build it"), t.sent)
        assertEquals("Built. All tests pass.", outcomes.single().preview)
        assertNull(outcomes.single().error)
        assertNull(journal.find("c1", "ws-1"))
    }

    @Test fun reconnectWhileStillRunningKeepsWaitingAndRetries() = runTest(UnconfinedTestDispatcher()) {
        val t = RecoverableTransport()
        val history = FakeHistory(earlier)
        val journal = InMemoryTurnJournal()
        val c = controller(t, history, journal)
        c.send("Build it")
        t.events.emit(ChatEvent.MessageStart)
        t.events.emit(ChatEvent.Detached)

        history.rows = earlier + userRow + toolStep // still working: a tool step is not a reply
        t.events.emit(ChatEvent.Reattached(running = true, error = null))
        runCurrent()
        assertTrue(c.state.value.running)
        val fetchesBefore = history.fetches

        // A failed read is not evidence either way: back off and look again.
        history.failNext = true
        advanceTimeBy(TurnRecovery.retryDelayMs(0) + 1)
        assertTrue(c.state.value.running)
        history.rows = earlier + userRow + toolStep + reply
        advanceTimeBy(TurnRecovery.retryDelayMs(1) + 1)
        assertTrue(history.fetches >= fetchesBefore + 2)
        assertFalse(c.state.value.running)
        assertEquals(listOf("Build it"), t.sent)
        assertNull(journal.find("c1", "ws-1"))
    }

    @Test fun liveTerminalEventAfterReattachFinishesAndAdoptsHistory() = runTest(UnconfinedTestDispatcher()) {
        val t = RecoverableTransport()
        val history = FakeHistory(earlier)
        val journal = InMemoryTurnJournal()
        val c = controller(t, history, journal)
        c.send("Build it")
        t.events.emit(ChatEvent.Detached)
        t.events.emit(ChatEvent.Reattached(running = true, error = null))
        history.rows = earlier + userRow + reply
        t.events.emit(ChatEvent.Interim("Built."))
        t.events.emit(ChatEvent.TurnEnd)
        runCurrent()
        assertFalse(c.state.value.running)
        assertEquals("Built. All tests pass.", (c.state.value.items.last() as TranscriptItem.Message).text)
        assertNull(journal.find("c1", "ws-1"))
    }

    @Test fun detachedFailureSettlesWithItsReason() = runTest(UnconfinedTestDispatcher()) {
        val t = RecoverableTransport()
        val journal = InMemoryTurnJournal()
        val outcomes = mutableListOf<TurnOutcome>()
        val c = controller(t, FakeHistory(earlier), journal, outcomes = outcomes)
        c.send("Build it")
        t.events.emit(ChatEvent.Detached)
        // session.resume reports inflight.error: the transport sends TurnError, then Reattached.
        t.events.emit(ChatEvent.TurnError("Model overloaded"))
        t.events.emit(ChatEvent.Reattached(running = false, error = "Model overloaded"))
        assertFalse(c.state.value.running)
        val notice = c.state.value.items.last() as TranscriptItem.Notice
        assertEquals("The detached reply failed: Model overloaded", notice.text)
        assertTrue(notice.isError)
        assertEquals("The detached reply failed: Model overloaded", outcomes.single().error)
        assertNull(journal.find("c1", "ws-1"))
    }

    @Test fun processRestartRecoversJournaledTurnWithoutResubmitting() = runTest(UnconfinedTestDispatcher()) {
        // The previous process sent "Build it" (journal written), then died. History lags behind.
        val journal = InMemoryTurnJournal(listOf(JournaledTurn("c1", "ws-1", 900L, watermark = 2, legacyTerminalCount = 0)))
        val history = FakeHistory(earlier + userRow)
        val t = RecoverableTransport().apply { resumeOnBind = ChatEvent.Reattached(running = false, error = null) }
        val outcomes = mutableListOf<TurnOutcome>()
        val c = controller(t, history, journal, outcomes = outcomes)
        runCurrent()

        assertTrue("restored turn shows as running", c.state.value.running)
        assertTrue(c.state.value.recovering)
        assertEquals(900L, c.state.value.turnStartedAt)

        history.rows = earlier + userRow + reply
        advanceTimeBy(TurnRecovery.retryDelayMs(0) + 1)
        assertFalse(c.state.value.running)
        assertEquals("Built. All tests pass.", (c.state.value.items.last() as TranscriptItem.Message).text)
        assertTrue("nothing is ever resent", t.sent.isEmpty())
        assertEquals(1, outcomes.size)
        assertNull(journal.find("c1", "ws-1"))
    }

    @Test fun unconfirmedSendWaitsForTheGatewayToRecordThePrompt() = runTest(UnconfinedTestDispatcher()) {
        val t = RecoverableTransport().apply { sendFailure = PromptOutcomeUnknown(IllegalStateException("connection_closed")) }
        val history = FakeHistory(earlier)
        val journal = InMemoryTurnJournal()
        val c = controller(t, history, journal)
        c.send("Build it")
        runCurrent()

        val s = c.state.value
        assertTrue(s.running)
        val bubble = s.items.first { it is TranscriptItem.Message && it.role == Role.User && it.text == "Build it" } as TranscriptItem.Message
        assertFalse("an unconfirmed send is not a failed send", bubble.failed)
        assertTrue(s.items.any { it is TranscriptItem.Notice && it.text == "Sent. Waiting for Hermes to confirm." })
        assertTrue(journal.find("c1", "ws-1")!!.awaitingUserTurn)

        // A reply row alone is not enough while the prompt itself is missing from history.
        history.rows = earlier
        advanceTimeBy(TurnRecovery.retryDelayMs(0) + 1)
        assertTrue(c.state.value.running)

        history.rows = earlier + userRow
        advanceTimeBy(TurnRecovery.retryDelayMs(1) + 1)
        assertTrue(c.state.value.running)
        assertFalse(journal.find("c1", "ws-1")!!.awaitingUserTurn)

        history.rows = earlier + userRow + reply
        advanceTimeBy(TurnRecovery.retryDelayMs(2) + 1)
        assertFalse(c.state.value.running)
        assertTrue(t.sent.isEmpty())
        assertNull(journal.find("c1", "ws-1"))
    }

    @Test fun refusedSendIsAFailureAndLeavesNoJournal() = runTest(UnconfinedTestDispatcher()) {
        val t = RecoverableTransport().apply { sendFailure = IllegalStateException("Not connected to the gateway") }
        val journal = InMemoryTurnJournal()
        val c = controller(t, FakeHistory(earlier), journal)
        c.send("Build it")
        runCurrent()
        assertFalse(c.state.value.running)
        assertTrue((c.state.value.items.first { it is TranscriptItem.Message && it.text == "Build it" } as TranscriptItem.Message).failed)
        assertNull(journal.find("c1", "ws-1"))
    }

    @Test fun normalTurnClearsItsJournalEntry() = runTest(UnconfinedTestDispatcher()) {
        val t = RecoverableTransport()
        val journal = InMemoryTurnJournal()
        val c = controller(t, FakeHistory(earlier), journal)
        c.send("Build it")
        assertTrue(journal.find("c1", "ws-1") != null)
        t.events.emit(ChatEvent.MessageStart)
        t.events.emit(ChatEvent.MessageComplete("Done"))
        t.events.emit(ChatEvent.TurnEnd)
        runCurrent()
        assertNull(journal.find("c1", "ws-1"))
        assertFalse(c.state.value.recovering)
    }
}

class TurnRecoveryRulesTest {
    @Test fun rowIdsAcceptNumbersAndNumericStrings() {
        assertEquals(7L, TurnRecovery.rowId(row("""{"id": 7}""")))
        assertEquals(8L, TurnRecovery.rowId(row("""{"id": "8"}""")))
        assertEquals(9L, TurnRecovery.rowId(row("""{"id": 9.0}""")))
        assertNull(TurnRecovery.rowId(row("""{"id": "m5"}""")))
        assertNull(TurnRecovery.rowId(row("""{"role": "user"}""")))
        assertEquals(5L, TurnRecovery.highestRowId(earlier + userRow + toolStep + reply))
        assertEquals(0L, TurnRecovery.highestRowId(emptyList()))
    }

    @Test fun onlyAFinalAssistantRowAfterTheWatermarkCounts() {
        assertFalse(TurnRecovery.hasTerminalAssistantAfter(earlier, 2, 0))
        assertFalse("a tool step is not the reply", TurnRecovery.hasTerminalAssistantAfter(earlier + userRow + toolStep, 2, 0))
        assertTrue(TurnRecovery.hasTerminalAssistantAfter(earlier + userRow + toolStep + reply, 2, 0))
        assertTrue(TurnRecovery.isTerminalAssistant(row("""{"role": "agent", "content": "x"}""")))
    }

    @Test fun gatewaysWithoutRowIdsFallBackToCounting() {
        val old = listOf(row("""{"role": "user", "content": "q"}"""), row("""{"role": "assistant", "content": "a"}"""))
        val legacy = TurnRecovery.legacyTerminalCount(old)
        assertEquals(1, legacy)
        assertFalse(TurnRecovery.hasTerminalAssistantAfter(old, 0, legacy))
        val newer = old + row("""{"role": "user", "content": "q2"}""") + row("""{"role": "assistant", "content": ""}""")
        assertFalse("an empty placeholder is not a reply", TurnRecovery.hasTerminalAssistantAfter(newer, 0, legacy))
        assertTrue(TurnRecovery.hasTerminalAssistantAfter(old + row("""{"role": "assistant", "content": "a2"}"""), 0, legacy))
    }

    @Test fun userTurnCheckTrustsHistoryWithoutIds() {
        assertFalse(TurnRecovery.hasUserTurnAfter(earlier, 2))
        assertTrue(TurnRecovery.hasUserTurnAfter(earlier + userRow, 2))
        assertTrue(TurnRecovery.hasUserTurnAfter(listOf(row("""{"role": "user", "content": "q"}""")), 2))
    }

    @Test fun retryBacksOffToThirtySeconds() {
        assertEquals(500L, TurnRecovery.retryDelayMs(0))
        assertEquals(1000L, TurnRecovery.retryDelayMs(1))
        assertEquals(16_000L, TurnRecovery.retryDelayMs(5))
        assertEquals(30_000L, TurnRecovery.retryDelayMs(6))
        assertEquals(30_000L, TurnRecovery.retryDelayMs(40))
    }

    @Test fun journalRoundTripsAndDropsStaleOrCorruptEntries() {
        val fresh = JournaledTurn("c1", "s1", submittedAt = 10_000, watermark = 4, legacyTerminalCount = 1, awaitingUserTurn = true)
        val stale = JournaledTurn("c1", "s2", submittedAt = 0, watermark = 0, legacyTerminalCount = 0)
        val raw = TurnJournalCodec.encode(listOf(fresh, stale))
        assertFalse("no prompt text is stored", raw.contains("text"))
        val now = JournaledTurn.MAX_AGE_MS + 5_000
        assertEquals(listOf(fresh), TurnJournalCodec.decode(raw, now))
        assertTrue(TurnJournalCodec.decode("{not json", now).isEmpty())
        val replaced = TurnJournalCodec.upsert(listOf(fresh), fresh.copy(watermark = 9))
        assertEquals(listOf(9L), replaced.map { it.watermark })
    }
}
