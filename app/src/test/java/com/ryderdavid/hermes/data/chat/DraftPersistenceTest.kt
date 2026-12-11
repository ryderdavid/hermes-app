package com.ryderdavid.hermes.data.chat

import com.ryderdavid.hermes.core.model.Connection
import com.ryderdavid.hermes.core.model.ConnectionSecrets
import com.ryderdavid.hermes.core.model.PendingRequest
import com.ryderdavid.hermes.core.model.ResolvedConnection
import com.ryderdavid.hermes.core.network.GatewayApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

private class DraftTestTransport(private val boundId: String? = null) : ChatTransport {
    override suspend fun bind(storedSessionId: String?, model: String?, projectId: String?): String? = boundId
    override suspend fun send(text: String, history: List<Pair<String, String>>, attachments: List<Attachment>, model: String?) = Unit
    override suspend fun interrupt() = Unit
    override suspend fun answer(request: PendingRequest, answer: RequestAnswer) = Unit
    override suspend fun setModel(provider: String?, model: String) = Unit
    override fun events(): Flow<ChatEvent> = MutableSharedFlow()
    override fun close() = Unit
}

/** hermes-agent-0ha: a composer draft outlives its controller (back out, chat released, app killed). */
class DraftPersistenceTest {
    private val api = GatewayApi(ResolvedConnection(Connection("1", "Box", "127.0.0.1", port = 9), ConnectionSecrets()))

    private fun TestScope.controller(store: DraftStore, sessionId: String?, projectId: String? = null, boundId: String? = null) = ChatController(
        key = sessionId ?: "draft-x",
        initialSessionId = sessionId,
        api = api,
        transport = DraftTestTransport(boundId),
        scope = backgroundScope,
        onTurnFinished = {},
        onRequest = { _, _ -> },
        supportsRequests = true,
        connectionId = "c1",
        projectId = projectId,
        drafts = store,
    ).also { it.start() }

    @Test fun anExistingChatsDraftComesBackInANewController() = runTest(UnconfinedTestDispatcher()) {
        val store = MemoryDraftStore()
        controller(store, "s1").updateDraft("half a thought", 4, 6)
        val reopened = controller(store, "s1")
        assertEquals(DraftState("half a thought", 4, 6), reopened.draft.value)
        // Another chat does not see it.
        assertEquals("", controller(store, "s2").draft.value.text)
    }

    @Test fun aNewChatsDraftReturnsOnTheNextNewChatInTheSamePlace() = runTest(UnconfinedTestDispatcher()) {
        val store = MemoryDraftStore()
        controller(store, null).updateDraft("new idea")
        assertEquals("new idea", controller(store, null).draft.value.text)
        assertEquals("", controller(store, null, projectId = "p1").draft.value.text)
    }

    @Test fun sendingClearsTheDraftAndLaterTextBelongsToTheSession() = runTest(UnconfinedTestDispatcher()) {
        val store = MemoryDraftStore()
        val c = controller(store, null, boundId = "s9")
        c.updateDraft("first message")
        c.send("first message")
        assertNull(store.load(Drafts.newChatKey("c1", null)))
        c.updateDraft("follow-up")
        // The follow-up is this chat's, not the next new chat's.
        assertNull(store.load(Drafts.newChatKey("c1", null)))
        assertEquals("follow-up", store.load(Drafts.chatKey("c1", "s9"))?.text)
    }

    @Test fun codecRoundTripsAndDropsBlankOrCorruptEntries() {
        val d = DraftState("héllo\nworld", 2, 5)
        assertEquals(d, DraftCodec.decode(DraftCodec.encode(d)))
        assertNull(DraftCodec.decode(DraftCodec.encode(DraftState("   "))))
        assertNull(DraftCodec.decode("not json"))
        assertEquals(DraftState("ab", 2, 2), DraftCodec.decode("""{"t":"ab","s":99,"e":99}"""))
    }
}
