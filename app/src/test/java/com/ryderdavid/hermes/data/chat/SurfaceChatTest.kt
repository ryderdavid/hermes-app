package com.ryderdavid.hermes.data.chat

import com.ryderdavid.hermes.core.json.HermesJson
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
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private class SurfaceTransport : ChatTransport {
    val events = MutableSharedFlow<ChatEvent>(extraBufferCapacity = 64)
    val calls = mutableListOf<Pair<String, JsonObject>>()
    override suspend fun bind(storedSessionId: String?, model: String?, projectId: String?): String? = null
    override suspend fun send(text: String, history: List<Pair<String, String>>, attachments: List<Attachment>, model: String?) = Unit
    override suspend fun interrupt() = Unit
    override suspend fun answer(request: PendingRequest, answer: RequestAnswer) = Unit
    override suspend fun setModel(provider: String?, model: String) = Unit
    override fun events(): Flow<ChatEvent> = events
    override fun close() = Unit
    override suspend fun rpc(method: String, params: JsonObject): JsonElement? {
        calls += method to params
        return HermesJson.parseToJsonElement("""{"surface":{"schema":1,"surface_id":"${(params["surface_id"] as kotlinx.serialization.json.JsonPrimitive).content}","renderer":"a2ui","renderer_version":"1.0","revision":1,"title":"T","fallback_text":"F","status":"ready","actions":[],"payload":{"messages":[]}}}""")
    }
}

class SurfaceChatTest {
    private val api = GatewayApi(ResolvedConnection(Connection("1", "Box", "127.0.0.1", port = 9), ConnectionSecrets()))
    private fun obj(s: String) = HermesJson.parseToJsonElement(s).jsonObject

    @Test fun aSurfaceTakesItsPlaceAfterTheTextSoFar() = runTest(UnconfinedTestDispatcher()) {
        val t = SurfaceTransport()
        val c = ChatController("k", null, api, t, backgroundScope, {}, { _, _ -> }, true).also { it.start() }
        t.events.emit(ChatEvent.MessageStart)
        t.events.emit(ChatEvent.TextDelta("Here it is:"))
        val snapshot = obj("""{"surface":{"schema":1,"surface_id":"s1","renderer":"a2ui","renderer_version":"1.0","revision":1,"title":"Form","fallback_text":"F","status":"waiting","actions":["submit"],"payload":{"messages":[]}}}""")
        mapGatewayEvent("ui.surface.snapshot", snapshot).forEach { t.events.emit(it) }
        // A second event for the same surface does not add it twice.
        mapGatewayEvent("ui.surface.status", obj("""{"surface_id":"s1","revision":2,"status":"answered"}""")).forEach { t.events.emit(it) }
        val items = c.state.value.items
        val surfaces = items.filterIsInstance<TranscriptItem.Surface>()
        assertEquals(1, surfaces.size)
        assertTrue(items.indexOfFirst { it is TranscriptItem.Message } < items.indexOf(surfaces[0]))
        assertEquals("answered", c.surfaces.entry("s1")!!.envelope!!.status.wire)
    }

    @Test fun historyDrawsSurfaceRowsInPlaceAndHidesFollowUps() {
        val rows = HermesJson.parseToJsonElement(
            """[
              {"id":"1","role":"user","content":"Plan the deploy"},
              {"id":"2","role":"assistant","content":"","tool_calls":[{"id":"c1","function":{"name":"ui_surface","arguments":"{}"}}]},
              {"id":"3","role":"tool","tool_call_id":"c1","content":"ok","display_kind":"ui_surface","display_metadata":{"surface_id":"s7","title":"Deploy","revision":1,"status":"waiting","fallback_text":"A form"}},
              {"id":"4","role":"user","content":"[surface action]\nsurface: s7\naction: submit"},
              {"id":"5","role":"assistant","content":"Deploying."}
            ]""",
        ).jsonArray.map { it.jsonObject }
        val items = HistoryMapper.map(rows)
        assertEquals(listOf("m-1", "surface-s7", "m-5"), items.map { it.key })
        assertEquals("s7", HistoryMapper.surfaceRows(rows).single().surfaceId)
    }
}
