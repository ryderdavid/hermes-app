package com.ryderdavid.hermes.core.network

import com.ryderdavid.hermes.core.model.Connection
import com.ryderdavid.hermes.core.model.ConnectionSecrets
import com.ryderdavid.hermes.core.model.ResolvedConnection
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit

/** hermes-agent-i48d.4: a saved dashboard session token replaces the password sign-in. */
class DashboardSessionTokenTest {
    private lateinit var server: MockWebServer

    @Before fun start() {
        server = MockWebServer().also { it.start() }
    }

    private val serverSockets = CopyOnWriteArrayList<WebSocket>()

    @After fun stop() {
        serverSockets.forEach { it.close(1001, null) }
        server.shutdown()
    }

    private val base get() = server.url("/").toString().trimEnd('/')

    private fun api(token: String?, user: String? = "ryder", password: String? = "pw") = DashboardApi(
        ResolvedConnection(
            Connection(id = "c", label = "c", host = "localhost", dashboardUsername = user),
            ConnectionSecrets(dashboardPassword = password, dashboardSessionToken = token),
        ),
        baseOverride = base,
    )

    @Test fun theTokenIsSentAsBearerAndNoLoginIsMade() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"provider":"p","model":"m"}"""))
        server.enqueue(MockResponse().setBody("""{"jobs":[]}"""))
        val api = api("tok-123")
        assertEquals("m", api.modelInfo().model)
        assertTrue(api.cronJobs().isEmpty())
        val first = server.takeRequest()
        val second = server.takeRequest()
        listOf(first, second).forEach { r ->
            assertEquals("Bearer tok-123", r.getHeader("Authorization"))
            assertNull(r.getHeader("Cookie"))
            assertFalse(r.path!!.contains("password-login"))
        }
        assertEquals(2, server.requestCount)
        assertEquals(mapOf("Authorization" to "Bearer tok-123"), api.authHeaders())
    }

    @Test fun aRefusedTokenIsOneSignInErrorWithoutLooping() = runBlocking {
        repeat(5) { server.enqueue(MockResponse().setResponseCode(401).setBody("""{"detail":"Unauthorized"}""")) }
        try {
            api("stale").modelInfo()
            fail("expected a 401")
        } catch (e: HttpException) {
            assertEquals(401, e.code)
            assertEquals(DashboardApi.TOKEN_REFUSED, e.message)
        }
        assertEquals(1, server.requestCount)
        val r = server.takeRequest(1, TimeUnit.SECONDS)!!
        assertEquals("Bearer stale", r.getHeader("Authorization"))
        assertFalse(r.path!!.contains("password-login"))
    }

    @Test fun aRefusedTokenOnADownloadIsNotRetried() = runBlocking {
        repeat(3) { server.enqueue(MockResponse().setResponseCode(401).setBody("""{"detail":"Unauthorized"}""")) }
        runCatching { api("stale").bytes("files/download") }
        assertEquals(1, server.requestCount)
    }

    @Test fun blankTokenKeepsThePasswordSignIn() = runBlocking {
        server.enqueue(MockResponse().setBody("{}").addHeader("Set-Cookie", "hermes_session_at=S; Path=/"))
        server.enqueue(MockResponse().setBody("""{"provider":"p","model":"m"}"""))
        val api = api("   ")
        assertFalse(api.usesSessionToken)
        assertEquals("m", api.modelInfo().model)
        assertEquals("/auth/password-login", server.takeRequest().path)
        val call = server.takeRequest()
        assertNull(call.getHeader("Authorization"))
        assertEquals("hermes_session_at=S", call.getHeader("Cookie"))
    }

    @Test fun aTokenMakesChatUseTheSocket() {
        val c = Connection(id = "c", label = "c", host = "h")
        assertFalse(ResolvedConnection(c, ConnectionSecrets()).usesWebSocket)
        assertTrue(ResolvedConnection(c, ConnectionSecrets(dashboardSessionToken = "t")).usesWebSocket)
    }

    /** A stock dashboard: the ticket needs the Bearer token; the socket needs the ticket. */
    private fun stockGateway(acceptedToken: String): CopyOnWriteArrayList<RecordedRequest> {
        val seen = CopyOnWriteArrayList<RecordedRequest>()
        val ready = object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                serverSockets += webSocket
                webSocket.send("""{"jsonrpc":"2.0","method":"event","params":{"type":"gateway.ready","payload":{}}}""")
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(1000, null)
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val id = Regex(""""id"\s*:\s*(\d+)""").find(text)?.groupValues?.get(1) ?: return
                webSocket.send("""{"jsonrpc":"2.0","id":$id,"result":{}}""")
            }
        }
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                seen += request
                val path = request.path.orEmpty()
                return when {
                    path.startsWith("/api/auth/ws-ticket") ->
                        if (request.getHeader("Authorization") == "Bearer $acceptedToken") MockResponse().setBody("""{"ticket":"tk"}""")
                        else MockResponse().setResponseCode(401)
                    path.startsWith("/api/ws?") && "ticket=tk" in path -> MockResponse().withWebSocketUpgrade(ready)
                    else -> MockResponse().setResponseCode(401)
                }
            }
        }
        return seen
    }

    private fun socket(token: String): GatewaySocket {
        val connection = Connection("c", "c", "127.0.0.1", port = server.port, dashboardPort = server.port, dashboardUsername = "ryder")
        val resolved = ResolvedConnection(connection, ConnectionSecrets(dashboardPassword = "pw", dashboardSessionToken = token))
        return GatewaySocket(resolved, DashboardApi(resolved))
    }

    @Test fun theSocketTicketIsMintedWithTheToken() = runBlocking {
        val seen = stockGateway("tok-123")
        val socket = socket("tok-123")
        try {
            socket.start()
            withTimeout(5_000) { socket.state.first { it == SocketState.Ready } }
            val ticket = seen.first { it.path!!.startsWith("/api/auth/ws-ticket") }
            assertEquals("Bearer tok-123", ticket.getHeader("Authorization"))
            assertTrue(seen.none { it.path!!.contains("password-login") })
        } finally {
            socket.close()
        }
    }

    @Test fun aRefusedTokenDoesNotRetryTheTicketAtOnce() = runBlocking {
        val seen = stockGateway("the-real-one")
        val socket = socket("stale")
        try {
            socket.start()
            withTimeout(5_000) { while (seen.isEmpty()) delay(20) }
            // The first backoff is at least 500 ms; a sign-in retry would come at once.
            delay(300)
            assertEquals(1, seen.count { it.path!!.startsWith("/api/auth/ws-ticket") })
            assertTrue(seen.none { it.path!!.contains("password-login") })
        } finally {
            socket.close()
        }
    }
}
