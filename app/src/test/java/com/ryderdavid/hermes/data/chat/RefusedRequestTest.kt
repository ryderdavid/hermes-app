package com.ryderdavid.hermes.data.chat

import com.ryderdavid.hermes.core.model.Connection
import com.ryderdavid.hermes.core.model.ConnectionSecrets
import com.ryderdavid.hermes.core.model.PendingRequest
import com.ryderdavid.hermes.core.model.ResolvedConnection
import com.ryderdavid.hermes.core.model.TranscriptItem
import com.ryderdavid.hermes.core.network.GatewayApi
import com.ryderdavid.hermes.core.network.RpcException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A tagged message the gateway refuses (protocol §10: the dev gateway could not hand it to the
 * main gateway) is not lost and not left as a failed bubble: its text is back in the composer.
 */
class RefusedRequestTest {
    private class Transport : ChatTransport {
        var failWith: Throwable? = null
        /** When set, a send waits here before it answers: the gateway is slow to say no. */
        var hold: kotlinx.coroutines.CompletableDeferred<Unit>? = null
        val sent = mutableListOf<String>()
        override suspend fun bind(storedSessionId: String?, model: String?, projectId: String?): String? = null
        override suspend fun send(text: String, history: List<Pair<String, String>>, attachments: List<Attachment>, model: String?) {
            hold?.await()
            failWith?.let { throw it }
            sent += text
        }
        override suspend fun interrupt() = Unit
        override suspend fun answer(request: PendingRequest, answer: RequestAnswer) = Unit
        override suspend fun setModel(provider: String?, model: String) = Unit
        override fun events(): Flow<ChatEvent> = MutableSharedFlow()
        override fun close() = Unit
    }

    private val api = GatewayApi(ResolvedConnection(Connection("1", "Box", "127.0.0.1", port = 9), ConnectionSecrets()))
    private val notAnswering = "The main gateway is not answering, so this was not filed. Try again in a moment."

    private fun TestScope.controller(transport: Transport) = ChatController(
        key = "k", initialSessionId = null, api = api, transport = transport, scope = backgroundScope,
        onTurnFinished = {}, onRequest = { _, _ -> }, supportsRequests = true,
        isSelfBuildTag = { it.startsWith("@Hermes") },
    ).also { it.start() }

    @Test fun aRefusedRequestGoesBackToTheComposerWithTheGatewaysSentence() = runTest(UnconfinedTestDispatcher()) {
        val t = Transport().apply { failWith = RpcException(5081, notAnswering) }
        val c = controller(t)

        c.send("@Hermes app: the picker flickers")

        assertEquals("@Hermes app: the picker flickers", c.draft.value.text)
        assertEquals(c.draft.value.text.length, c.draft.value.selectionStart)
        assertEquals(notAnswering, c.state.value.error)
        assertTrue("no failed bubble is left behind", c.state.value.items.isEmpty())
        assertFalse(c.state.value.running)
        // Sent again once the gateway answers, it goes out once.
        t.failWith = null
        c.send(c.draft.value.text)
        assertEquals(listOf("@Hermes app: the picker flickers"), t.sent)
        assertEquals("", c.draft.value.text)
        assertEquals(1, c.state.value.items.size)
    }

    @Test fun whatThePersonTypedMeanwhileIsNotOverwritten() = runTest(UnconfinedTestDispatcher()) {
        val t = Transport().apply { failWith = RpcException(5081, notAnswering); hold = kotlinx.coroutines.CompletableDeferred() }
        val c = controller(t)
        c.send("@Hermes app: the picker flickers")
        c.updateDraft("something new")  // typed while the gateway had not answered yet

        t.hold!!.complete(Unit)

        assertEquals("something new", c.draft.value.text)
        // The request is still there to be read and sent again: as a failed message, with the reason.
        val kept = c.state.value.items.single() as TranscriptItem.Message
        assertTrue(kept.failed)
        assertEquals("@Hermes app: the picker flickers", kept.text)
        assertEquals(notAnswering, c.state.value.error)
    }

    @Test fun anyOtherFailureKeepsTheMessageAsAFailedOne() = runTest(UnconfinedTestDispatcher()) {
        val t = Transport().apply { failWith = RpcException(5080, "The self-build request failed") }
        val c = controller(t)

        c.send("@Hermes app: the picker flickers")

        assertEquals("", c.draft.value.text)
        assertTrue((c.state.value.items.single() as TranscriptItem.Message).failed)
    }

    @Test fun aRefusedOrdinaryMessageIsNotTouchedByThis() = runTest(UnconfinedTestDispatcher()) {
        val t = Transport().apply { failWith = RpcException(5081, "refused") }
        val c = controller(t)

        c.send("an ordinary message")

        assertEquals("", c.draft.value.text)
        assertTrue((c.state.value.items.first() as TranscriptItem.Message).failed)
    }
}
