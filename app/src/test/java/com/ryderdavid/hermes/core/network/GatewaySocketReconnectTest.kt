package com.ryderdavid.hermes.core.network

import com.ryderdavid.hermes.core.model.Connection
import com.ryderdavid.hermes.core.model.ConnectionSecrets
import com.ryderdavid.hermes.core.model.ResolvedConnection
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/** [GatewaySocket.reconnectNow] against a local fake gateway (ticket endpoint + `/api/ws`). */
class GatewaySocketReconnectTest {
    private val server = MockWebServer()
    private val failing = AtomicBoolean(false)
    private val tickets = AtomicInteger(0)
    private val upgrades = AtomicInteger(0)
    private val serverSockets = java.util.concurrent.CopyOnWriteArrayList<WebSocket>()
    private lateinit var socket: GatewaySocket

    /** Sends `gateway.ready` on open and answers every request with an empty result. */
    private val gateway = object : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            serverSockets += webSocket
            webSocket.send("""{"jsonrpc":"2.0","method":"event","params":{"type":"gateway.ready","payload":{}}}""")
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            val id = Regex("\"id\":(\"[^\"]*\"|\\d+)").find(text)?.groupValues?.get(1) ?: return
            webSocket.send("""{"jsonrpc":"2.0","id":$id,"result":{}}""")
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            webSocket.close(1000, null)
        }
    }

    @Before
    fun setUp() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when {
                request.path.orEmpty().startsWith("/api/auth/ws-ticket") -> {
                    tickets.incrementAndGet()
                    if (failing.get()) MockResponse().setResponseCode(503) else MockResponse().setBody("""{"ticket":"t"}""")
                }
                request.path.orEmpty().startsWith("/api/ws") -> {
                    upgrades.incrementAndGet()
                    MockResponse().withWebSocketUpgrade(gateway)
                }
                else -> MockResponse().setResponseCode(404)
            }
        }
        server.start()
        val connection = Connection("c1", "Box", "127.0.0.1", port = server.port, dashboardPort = server.port, dashboardProxied = true)
        val resolved = ResolvedConnection(connection, ConnectionSecrets())
        socket = GatewaySocket(resolved, DashboardApi(resolved))
    }

    @After
    fun tearDown() {
        socket.close()
        serverSockets.forEach { it.close(1001, null) }
        server.shutdown()
    }

    @Test
    fun reconnectNowSkipsTheBackoffWait() = runBlocking {
        failing.set(true)
        socket.start()
        // Three failed attempts: the loop now waits 2-4 s before the fourth.
        withTimeout(10_000) { while (tickets.get() < 3) kotlinx.coroutines.delay(20) }
        kotlinx.coroutines.delay(300)
        failing.set(false)
        socket.reconnectNow("test")
        val ready = withTimeoutOrNull(1_500) { socket.state.first { it == SocketState.Ready } }
        assertNotNull("connected without waiting out the backoff", ready)
        assertEquals(4, tickets.get())
    }

    @Test
    fun healthySocketIsKept() = runBlocking {
        socket.start()
        withTimeout(5_000) { socket.state.first { it == SocketState.Ready } }
        assertEquals(1, upgrades.get())
        socket.reconnectNow("test")
        kotlinx.coroutines.delay(500)
        assertEquals(SocketState.Ready, socket.state.value)
        assertEquals(1, upgrades.get())
        assertEquals(0, socket.reconnects.value)
    }

    @Test
    fun awaitReadyTimingOutIsAnOrdinaryError() = runBlocking {
        failing.set(true)
        val error = runCatching { socket.awaitReady(timeoutMs = 300) }.exceptionOrNull()
        assertTrue("got $error", error is SocketNotReadyException)
    }
}
