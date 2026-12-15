package com.ryderdavid.hermes.data.chat

import com.ryderdavid.hermes.core.model.Connection
import com.ryderdavid.hermes.core.model.ConnectionSecrets
import com.ryderdavid.hermes.core.model.ModelOption
import com.ryderdavid.hermes.core.model.PendingRequest
import com.ryderdavid.hermes.core.model.ResolvedConnection
import com.ryderdavid.hermes.core.network.GatewayApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** A gateway that guards the first switch (as stock's `status: confirmation_required`). */
private class GuardedTransport(private val guard: Boolean = true, private val fail: Boolean = false) : ChatTransport {
    val events = MutableSharedFlow<ChatEvent>(extraBufferCapacity = 8)
    val switches = mutableListOf<Pair<String, JsonElement?>>()
    val sent = mutableListOf<String>()
    override suspend fun bind(storedSessionId: String?, model: String?, projectId: String?): String? = null
    override suspend fun send(text: String, history: List<Pair<String, String>>, attachments: List<Attachment>, model: String?) { sent += text }
    override suspend fun interrupt() = Unit
    override suspend fun answer(request: PendingRequest, answer: RequestAnswer) = Unit
    override suspend fun setModel(provider: String?, model: String) = setModel(provider, model, null)
    override suspend fun setModel(provider: String?, model: String, confirm: JsonElement?) {
        if (fail) error("offline")
        if (guard && confirm == null) throw ModelSwitchNeedsConfirmation("Large context", "Re-sends 435K tokens.", JsonPrimitive("tok"))
        switches += model to confirm
    }
    override fun events(): Flow<ChatEvent> = events
    override fun close() = Unit
}

class ModelSwitchConfirmTest {
    private val api = GatewayApi(ResolvedConnection(Connection("1", "Box", "127.0.0.1", port = 9), ConnectionSecrets()))
    private val opus = ModelOption(id = "claude-opus-5-5", label = "Claude Opus 5.5", provider = "anthropic")

    private fun kotlinx.coroutines.test.TestScope.controller(t: ChatTransport) = ChatController(
        key = "k", initialSessionId = null, api = api, transport = t, scope = backgroundScope,
        onTurnFinished = {}, onRequest = { _, _ -> }, supportsRequests = true,
    ).also { it.start() }

    @Test fun guardedSwitchWaitsForTheOwnerAndResendsTheToken() = runTest(UnconfinedTestDispatcher()) {
        val t = GuardedTransport()
        val c = controller(t)
        c.setModel(opus)
        // Nothing switched yet: the pill keeps the chat's real model and a question is open.
        assertNull(c.state.value.model)
        assertEquals("Claude Opus 5.5", c.state.value.modelConfirmation?.option?.label)
        c.confirmModelSwitch()
        assertEquals(listOf("claude-opus-5-5" to JsonPrimitive("tok")), t.switches)
        assertEquals(opus, c.state.value.model)
        assertNull(c.state.value.modelConfirmation)
    }

    @Test fun declinedSwitchKeepsTheModel() = runTest(UnconfinedTestDispatcher()) {
        val t = GuardedTransport()
        val c = controller(t)
        c.setModel(opus)
        c.cancelModelSwitch()
        assertNull(c.state.value.model)
        assertNull(c.state.value.modelConfirmation)
        assertEquals(emptyList<Pair<String, JsonElement?>>(), t.switches)
    }

    @Test fun failedSwitchDoesNotShowThePick() = runTest(UnconfinedTestDispatcher()) {
        val c = controller(GuardedTransport(fail = true))
        c.setModel(opus)
        assertNull(c.state.value.model)
    }

    @Test fun kickoffMessageWaitsForTheAnswerThenSendsOnTheNewModel() = runTest(UnconfinedTestDispatcher()) {
        val t = GuardedTransport()
        val c = controller(t)
        c.sendWhenOpen("hello", opus, judge = false)
        assertEquals(emptyList<String>(), t.sent)
        c.confirmModelSwitch()
        assertEquals(listOf("hello"), t.sent)
        assertEquals(opus, c.state.value.model)
    }
}
