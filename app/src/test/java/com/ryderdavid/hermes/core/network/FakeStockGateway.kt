package com.ryderdavid.hermes.core.network

import com.ryderdavid.hermes.core.json.HermesJson
import com.ryderdavid.hermes.core.model.Connection
import com.ryderdavid.hermes.core.model.ConnectionSecrets
import com.ryderdavid.hermes.core.model.ResolvedConnection
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import java.util.concurrent.CopyOnWriteArrayList

/** One request frame the app sent: its method, params and id (a number for calls, a string for answers). */
data class SentFrame(val method: String?, val params: JsonObject?, val id: String?, val result: JsonObject?)

/**
 * A local fake of a stock Hermes gateway's `/api/ws`, for call-shape tests. Every frame the app
 * sends is recorded in [frames]. Calls are answered by [answer] (method, params) -> the raw
 * `"result":…` or `"error":…` member; by default every method of an optional family is unknown
 * (-32601), as on stock, and anything else gets an empty result.
 */
class FakeStockGateway {
    val server = MockWebServer()
    val frames = CopyOnWriteArrayList<SentFrame>()
    private val sockets = CopyOnWriteArrayList<WebSocket>()

    @Volatile var answer: (String, JsonObject) -> String = { method, _ -> default(method) }

    fun default(method: String): String =
        if (GatewayFeature.of(method) != null) UNKNOWN else """"result":{}"""

    private val listener = object : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            sockets += webSocket
            webSocket.send("""{"jsonrpc":"2.0","method":"event","params":{"type":"gateway.ready","payload":{}}}""")
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            val frame = HermesJson.parseToJsonElement(text).jsonObject
            val method = (frame["method"] as? JsonPrimitive)?.content
            val id = frame["id"]
            val params = frame["params"] as? JsonObject
            frames += SentFrame(method, params, (id as? JsonPrimitive)?.content, frame["result"] as? JsonObject)
            if (method == null || id == null || method == "gateway.ping") return
            webSocket.send("""{"jsonrpc":"2.0","id":$id,${answer(method, params ?: JsonObject(emptyMap()))}}""")
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            webSocket.close(1000, null)
        }
    }

    /** Pushes a session event, as stock frames it: generation beside the payload. */
    fun event(type: String, sessionId: String, payload: String, generation: Long? = null) {
        val gen = generation?.let { ""","execution_generation":$it""" }.orEmpty()
        sockets.forEach { it.send("""{"jsonrpc":"2.0","method":"event","params":{"type":"$type","session_id":"$sessionId"$gen,"payload":$payload}}""") }
    }

    /** Sends a server→client request. */
    fun request(id: String, method: String, params: String) {
        sockets.forEach { it.send("""{"jsonrpc":"2.0","id":"$id","method":"$method","params":$params}""") }
    }

    fun start(): GatewaySocket {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when {
                request.path.orEmpty().startsWith("/api/auth/ws-ticket") -> MockResponse().setBody("""{"ticket":"t"}""")
                request.path.orEmpty().startsWith("/api/ws") -> MockResponse().withWebSocketUpgrade(listener)
                else -> MockResponse().setResponseCode(404)
            }
        }
        server.start()
        val connection = Connection("c1", "Box", "127.0.0.1", port = server.port, dashboardPort = server.port, dashboardProxied = true)
        val resolved = ResolvedConnection(connection, ConnectionSecrets())
        return GatewaySocket(resolved, DashboardApi(resolved))
    }

    fun stop() {
        sockets.forEach { it.close(1001, null) }
        server.shutdown()
    }

    /** The calls the app made of [method]. */
    fun calls(method: String): List<JsonObject> = frames.filter { it.method == method }.mapNotNull { it.params }

    companion object {
        const val UNKNOWN = """"error":{"code":-32601,"message":"unknown method","data":{"reason":"unknown_method"}}"""
    }
}
