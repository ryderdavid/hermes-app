package com.ryderdavid.hermes.data.kanban

import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** The Kanban plugin's events WebSocket: frames, reconnect from the cursor, and a refused upgrade. */
class KanbanEventsTest {
    private lateinit var server: MockWebServer
    private val client = OkHttpClient()

    @Before fun start() {
        server = MockWebServer()
        server.start()
    }

    @After fun stop() = server.shutdown()

    private fun events(credential: String? = "ticket=abc") = KanbanEvents(
        baseUrl = server.url("/").toString().trimEnd('/'),
        credential = { credential },
        client = client,
        backoffMs = { 10 },
        refusedRetryMs = 10,
    )

    /** A server socket that sends [frames] on open, then closes normally. */
    private fun upgrade(vararg frames: String) = MockResponse().withWebSocketUpgrade(object : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            frames.forEach { webSocket.send(it) }
            webSocket.close(1000, "bye")
        }
    })

    @Test fun framesArriveAndTheStreamResumesFromItsCursor() = runBlocking {
        val live = KanbanFixtures.text("events-live-frames.json")
        val frames = kotlinx.serialization.json.Json.parseToJsonElement(live) as kotlinx.serialization.json.JsonArray
        server.enqueue(upgrade(frames[0].toString(), frames[1].toString()))
        server.enqueue(upgrade(frames[5].toString()))
        val got = withTimeout(10_000) { events().stream("ext-trial", since = 24).take(7).toList() }
        assertEquals(
            listOf(KanbanLive.Connected::class, KanbanLive.Events::class, KanbanLive.Events::class, KanbanLive.Disconnected::class, KanbanLive.Connected::class, KanbanLive.Events::class, KanbanLive.Disconnected::class),
            got.map { it::class },
        )
        assertEquals(listOf("created"), (got[1] as KanbanLive.Events).frame.events.map { it.kind })
        assertEquals(listOf("claimed", "tip_scratch_workspace", "spawned"), (got[2] as KanbanLive.Events).frame.events.map { it.kind })
        assertEquals(listOf("commented"), (got[5] as KanbanLive.Events).frame.events.map { it.kind })

        val first = server.takeRequest()
        assertEquals("/api/plugins/kanban/events?board=ext-trial&since=24&ticket=abc", first.path)
        // OkHttp sends no Origin: stock Hermes refuses an upgrade whose Origin names the dashboard.
        assertNull(first.getHeader("Origin"))
        // The reconnect starts after the last cursor it saw, so nothing is replayed or lost.
        assertEquals("/api/plugins/kanban/events?board=ext-trial&since=28&ticket=abc", server.takeRequest().path)
    }

    @Test fun withoutACursorTheServerStartsAtTheTail() = runBlocking {
        server.enqueue(upgrade())
        withTimeout(10_000) { events(credential = "token=t0k").stream("default").take(1).toList() }
        assertEquals("/api/plugins/kanban/events?board=default&token=t0k", server.takeRequest().path)
    }

    @Test fun aRefusedUpgradeSaysSoSoTheBoardPolls() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(403))
        server.enqueue(upgrade())
        val got = withTimeout(10_000) { events().stream("ext-trial").take(2).toList() }
        assertEquals(KanbanLive.Refused, got[0])
        // It tries the socket again later and recovers.
        assertEquals(KanbanLive.Connected, got[1])
    }

    @Test fun aDroppedSocketIsNotARefusal() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(502))
        val got = withTimeout(10_000) { events().stream("ext-trial").take(1).toList() }
        assertTrue(got.single() is KanbanLive.Disconnected)
    }

    @Test fun theCredentialIsAOneUseTicketFromTheDashboard() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"ticket":"tk-1","ttl_seconds":30}"""))
        val q = DashboardWsCredential(KanbanFixtures.dashboard(server), server.url("/").toString().trimEnd('/')).query()
        assertEquals("ticket=tk-1", q)
        val r = server.takeRequest()
        assertEquals("POST", r.method)
        assertEquals("/api/auth/ws-ticket", r.path)
    }

    @Test fun noTicketMeansNoCredentialNotAFailure() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(404))
        assertNull(DashboardWsCredential(KanbanFixtures.dashboard(server), server.url("/").toString().trimEnd('/')).query())
    }
}
