package com.ryderdavid.hermes.core.network

import android.util.Log
import com.ryderdavid.hermes.core.json.HermesJson
import com.ryderdavid.hermes.core.json.asString
import com.ryderdavid.hermes.core.json.long
import com.ryderdavid.hermes.core.json.obj
import com.ryderdavid.hermes.core.json.objAt
import com.ryderdavid.hermes.core.json.str
import com.ryderdavid.hermes.core.model.ResolvedConnection
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlin.random.Random

/** An event the gateway pushed: `{"method":"event","params":{type, session_id, payload}}`. */
data class GatewayEvent(
    val type: String,
    val sessionId: String?,
    val payload: JsonObject,
    val turnId: String?,
    /** The session's execution generation the frame was stamped with (stock puts it beside `payload`). */
    val generation: Long? = null,
)

/** A request the gateway sent us (approval, clarify, sudo, secret); answer with [GatewaySocket.respond]. */
data class ServerRequest(val id: String, val method: String, val params: JsonObject) {
    val sessionId: String? get() = params.str("session_id")
}

open class RpcException(
    val code: Int,
    message: String,
    val reason: String? = null,
    /** The error's `data` object: a fence refusal names the session's current `revision` and `execution_generation` there. */
    val data: JsonObject? = null,
) : Exception(message) {
    val sessionGone: Boolean
        // Stock uses 4001 for a refused parameter too (reason "invalid_params"): that is a client
        // bug, never a lost session, and treating it as one silently starts a new chat.
        // Only "not_found" and "permission_denied" (resume required) mean the session must be resumed.
        get() = ((code == 4001 || code == 4007) && (reason == null || reason == "not_found" || reason == "permission_denied")) ||
            message.orEmpty().contains("not found", ignoreCase = true) ||
            message.orEmpty().contains("not in memory", ignoreCase = true)
}

enum class SocketState { Idle, Connecting, Ready, Reconnecting, Failed }

/** [GatewaySocket.awaitReady] ran out of time: an ordinary failure, not a cancellation. */
class SocketNotReadyException(message: String) : java.io.IOException(message)

/**
 * One JSON-RPC 2.0 socket to the desktop gateway (`/api/ws`), shared by
 * every chat on a connection. It mints a single-use ticket per connect,
 * waits for `gateway.ready`, advertises server-request support, pings every
 * 15 s, and reconnects with jittered backoff (1–30 s). After a reconnect,
 * [reconnects] ticks so chats can `session.resume` their stored ids.
 * [reconnectNow] skips the backoff when there is reason to expect success
 * (foreground, network back, the person asked).
 */
class GatewaySocket(
    private val resolved: ResolvedConnection,
    private val dashboard: DashboardApi,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val base = resolved.connection.desktopGatewayBaseUrl
    private val profile = resolved.connection.gatewayProfile?.takeIf { it.isNotBlank() }

    private val _state = MutableStateFlow(SocketState.Idle)
    val state: StateFlow<SocketState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<GatewayEvent>(extraBufferCapacity = 512)
    val events: SharedFlow<GatewayEvent> = _events

    private val _requests = MutableSharedFlow<ServerRequest>(replay = 0, extraBufferCapacity = 64)
    val requests: SharedFlow<ServerRequest> = _requests

    /** Increments after every successful (re)connect past the first. */
    private val _reconnects = MutableStateFlow(0)
    val reconnects: StateFlow<Int> = _reconnects.asStateFlow()

    var lastError: String? = null
        private set

    /** Which optional backends this server has; probed after every connect (see [GatewayFeatures]). */
    val features = GatewayFeatures()

    private val nextId = AtomicLong(1)
    private val pending = ConcurrentHashMap<Long, CompletableDeferred<JsonElement>>()
    @Volatile private var socket: WebSocket? = null
    @Volatile private var lastFrameAt = 0L
    @Volatile private var attemptStartedAt = 0L
    @Volatile private var inBackoff = false
    private var loop: Job? = null
    @Volatile private var connectedOnce = false
    private val restartLock = Mutex()

    @Synchronized
    fun start() {
        if (loop?.isActive == true) return
        loop = scope.launch { runLoop() }
    }

    fun close() {
        loop?.cancel()
        socket?.close(1000, "closed")
        scope.cancel()
    }

    suspend fun awaitReady(timeoutMs: Long = 20_000) {
        start()
        withTimeoutOrNull(timeoutMs) { state.first { it == SocketState.Ready } }
            ?: throw SocketNotReadyException(lastError?.let { "Not connected to the gateway yet. $it" } ?: "Not connected to the gateway yet.")
    }

    /**
     * Reconnects now if the socket is not connected: drops the backoff wait or
     * the stale attempt and starts a fresh one with the backoff reset. A
     * connected socket silent for over [ReconnectPolicy.STALE_AFTER_MS] is
     * pinged and replaced only if nothing comes back; a healthy one is kept.
     */
    fun reconnectNow(reason: String) {
        scope.launch {
            restartLock.withLock {
                val action = ReconnectPolicy.decide(_state.value, inBackoff, attemptStartedAt, lastFrameAt, System.currentTimeMillis())
                when (action) {
                    ReconnectAction.None -> Unit
                    ReconnectAction.Restart -> {
                        Log.i(TAG, "reconnecting now ($reason, was ${_state.value})")
                        restartLoop()
                    }
                    ReconnectAction.Probe -> if (!probe()) {
                        Log.i(TAG, "socket silent after a ping ($reason); reconnecting")
                        restartLoop()
                    }
                }
            }
        }
    }

    /** Pings the connected socket; true when any frame arrives within [PROBE_TIMEOUT_MS]. */
    private suspend fun probe(): Boolean {
        val ws = socket ?: return false
        val sentAt = System.currentTimeMillis()
        if (!ws.send("""{"jsonrpc":"2.0","id":"probe-$sentAt","method":"gateway.ping","params":{}}""")) return false
        return withTimeoutOrNull(PROBE_TIMEOUT_MS) {
            while (lastFrameAt < sentAt) delay(100)
            true
        } ?: false
    }

    /** Cancels the running loop (its backoff wait or attempt) and starts a fresh one, attempt counter at zero. */
    private suspend fun restartLoop() {
        val old = synchronized(this) { loop }
        old?.cancelAndJoin()
        failPending("connection_closed")
        synchronized(this) {
            // start() may already have replaced the cancelled loop.
            if (loop === old || loop?.isActive != true) loop = scope.launch { runLoop() }
        }
    }

    private suspend fun runLoop() {
        var attempt = 0
        while (scope.isActive) {
            _state.value = if (connectedOnce) SocketState.Reconnecting else SocketState.Connecting
            val startedAt = System.currentTimeMillis()
            attemptStartedAt = startedAt
            inBackoff = false
            try {
                connectOnce()
            } catch (e: Throwable) {
                if (e is kotlinx.coroutines.CancellationException && !currentCoroutineContext().isActive) throw e
                lastError = e.friendlyMessage()
                Log.w(TAG, "socket ended: ${e.message}")
            }
            failPending("connection_closed")
            if (System.currentTimeMillis() - startedAt > 10_000) attempt = 0
            attempt++
            if (attempt > 3 && !connectedOnce) _state.value = SocketState.Failed
            else if (_state.value == SocketState.Ready) _state.value = SocketState.Reconnecting
            val backoff = (1000L shl (attempt - 1).coerceAtMost(5)).coerceAtMost(30_000)
            inBackoff = true
            delay(backoff / 2 + Random.nextLong(backoff / 2 + 1))
        }
    }

    /**
     * The upgrade's credential. A gateway that requires sign-in mints a
     * single-use ticket. A loopback gateway (`hermes dashboard` on this
     * machine, reached through a tunnel) has no sign-in to mint one from and
     * refuses with 401; it takes the page's session token on the URL instead.
     * A sign-in that has expired (12 hours on a password gateway) is also a
     * 401: sign in again once, as the REST calls do, before giving up. A
     * saved session token (sent as `Authorization: Bearer`) mints the ticket
     * the same way; its 401 is final.
     */
    private suspend fun socketCredential(retried: Boolean = false): String {
        val headers = dashboard.authHeaders()
        val response = Http.client.newCall(
            Request.Builder().url("$base/api/auth/ws-ticket").apply {
                headers.forEach { (k, v) -> header(k, v) }
            }.json("POST", null).build(),
        ).await()
        val token = headers[DashboardApi.SESSION_TOKEN_HEADER]
        if (response.code == 401 && token != null) {
            response.close()
            return "token=" + java.net.URLEncoder.encode(token, "UTF-8")
        }
        if (response.code == 401 && headers.isNotEmpty() && !retried && !dashboard.usesSessionToken) {
            response.close()
            dashboard.forgetAuth()
            return socketCredential(retried = true)
        }
        val ticket = response.jsonOrThrow().obj?.str("ticket") ?: throw IllegalStateException("Gateway gave no WebSocket ticket")
        return "ticket=" + java.net.URLEncoder.encode(ticket, "UTF-8")
    }

    private suspend fun connectOnce() {
        val wsUrl = base.replaceFirst("https://", "wss://").replaceFirst("http://", "ws://") + "/api/ws?" + socketCredential()
        val closed = CompletableDeferred<Throwable?>()
        val ready = CompletableDeferred<JsonObject>()
        val ws = Http.streaming.newWebSocket(Request.Builder().url(wsUrl).build(), object : WebSocketListener() {
            override fun onMessage(webSocket: WebSocket, text: String) {
                lastFrameAt = System.currentTimeMillis()
                handleFrame(text, ready)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                val cause = IllegalStateException("closed $code $reason")
                closed.complete(cause)
                // Closed before the gateway was ready: end the attempt now, not at the ready timeout.
                ready.completeExceptionally(cause)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                closed.complete(t)
                ready.completeExceptionally(t)
            }
        })
        socket = ws
        var heartbeat: Job? = null
        try {
            withTimeout(15_000) { ready.await() }
            // Only what stock accepts: a key it does not know refuses the whole call. Keys features
            // registered with ClientCapabilities (the fork's `surfaces`) are no longer sent.
            runCatching { call("client.capabilities", buildJsonObject { put("server_requests", true) }, timeoutMs = 3_000, scoped = false) }
            // Who this client is (attribution only; its own call, so an older backend refuses just this).
            // Plugins read it: Atlas writes its ::atlas line, not a Desktop MEDIA file, for a mobile client.
            runCatching { call("client.capabilities", buildJsonObject { put("client", CLIENT_IDENTITY) }, timeoutMs = 3_000, scoped = false) }
            // What features say about this client before anything else is sent (ConnectCalls). An
            // older gateway answers "unknown method" to one it does not have, which is ignored.
            ConnectCalls.all().forEach { (method, params) -> runCatching { call(method, params, timeoutMs = 3_000, scoped = false) } }
            lastError = null
            _state.value = SocketState.Ready
            if (connectedOnce) _reconnects.value++
            connectedOnce = true
            // Learn (again) which optional backends this server has. Gated calls wait for it.
            scope.launch { features.probeSocket { method -> send(method, JsonObject(emptyMap()), 10_000, scoped = true) } }
            heartbeat = scope.launch {
                var n = 0
                while (isActive) {
                    delay(15_000)
                    if (System.currentTimeMillis() - lastFrameAt > 45_000) {
                        ws.close(4000, "heartbeat timeout")
                        closed.complete(IllegalStateException("heartbeat timeout"))
                        break
                    }
                    ws.send("""{"jsonrpc":"2.0","id":"heartbeat-${n++}","method":"gateway.ping","params":{}}""")
                }
            }
            val cause = closed.await()
            throw cause ?: IllegalStateException("closed")
        } finally {
            heartbeat?.cancel()
            // A restart may already have installed the next attempt's socket.
            if (socket === ws) socket = null
            ws.cancel()
        }
    }

    private fun handleFrame(text: String, ready: CompletableDeferred<JsonObject>) {
        val frame = runCatching { HermesJson.parseToJsonElement(text).obj }.getOrNull() ?: return
        val method = frame.str("method")
        val idElement = frame["id"]
        when {
            method == "event" -> {
                val params = frame.objAt("params") ?: return
                val type = params.str("type") ?: return
                val payload = params.objAt("payload") ?: JsonObject(emptyMap())
                if (type == "gateway.ready") {
                    ready.complete(payload)
                    return
                }
                _events.tryEmit(
                    GatewayEvent(
                        type, params.str("session_id", "sid") ?: payload.str("session_id"), payload, params.str("turn_id"),
                        params.long("execution_generation") ?: payload.long("execution_generation"),
                    ),
                )
            }
            method != null && idElement is JsonPrimitive -> {
                val request = ServerRequest(idElement.content, method, frame.objAt("params") ?: JsonObject(emptyMap()))
                _requests.tryEmit(request)
            }
            idElement is JsonPrimitive -> {
                val id = idElement.content.toLongOrNull() ?: return // heartbeat answers have string ids
                val deferred = pending.remove(id) ?: return
                val error = frame.objAt("error")
                if (error != null) {
                    deferred.completeExceptionally(
                        RpcException(
                            error.long("code")?.toInt() ?: -1,
                            error.str("message") ?: "Gateway error",
                            error.objAt("data")?.str("reason"),
                            error.objAt("data"),
                        ),
                    )
                } else {
                    deferred.complete(frame["result"] ?: JsonNull)
                }
            }
        }
    }

    /**
     * Calls [method]. A method of an optional family ([GatewayFeature]) is sent only once this
     * server is known to have it; otherwise a [FeatureAbsentException] ("unknown method") is thrown
     * and nothing is sent. An "unknown method" answer turns the method's family off.
     */
    suspend fun call(method: String, params: JsonObject = JsonObject(emptyMap()), timeoutMs: Long = 30_000, scoped: Boolean = true): JsonElement {
        val feature = GatewayFeature.of(method)
        if (feature != null) features.require(method, feature)
        return try {
            send(method, params, timeoutMs, scoped)
        } catch (e: RpcException) {
            if (feature != null && e.code == UNKNOWN_METHOD) features.markAbsent(feature)
            throw e
        }
    }

    private suspend fun send(method: String, params: JsonObject, timeoutMs: Long, scoped: Boolean): JsonElement {
        val ws = socket ?: throw RpcException(-1, "Not connected to the gateway", "transport_closed")
        val id = nextId.getAndIncrement()
        val scopedParams = if (scoped && profile != null && "profile" !in params) {
            JsonObject(params + ("profile" to JsonPrimitive(profile)))
        } else {
            params
        }
        val frame = buildJsonObject {
            put("jsonrpc", "2.0"); put("method", method); put("params", scopedParams); put("id", id)
        }
        val deferred = CompletableDeferred<JsonElement>()
        pending[id] = deferred
        if (!ws.send(HermesJson.encodeToString(JsonObject.serializer(), frame))) {
            pending.remove(id)
            throw RpcException(-1, "Could not send to the gateway", "transport_closed")
        }
        return try {
            withTimeout(timeoutMs) { deferred.await() }
        } finally {
            pending.remove(id)
        }
    }

    /** Answers a server request (approval, sudo, …). */
    fun respond(requestId: String, result: JsonObject) {
        val frame = buildJsonObject { put("jsonrpc", "2.0"); put("id", requestId); put("result", result) }
        socket?.send(HermesJson.encodeToString(JsonObject.serializer(), frame))
    }

    fun eventsFor(sessionId: () -> String?) = events.filter { e -> e.sessionId == null || e.sessionId == sessionId() }

    private fun failPending(reason: String) {
        val all = pending.values.toList()
        pending.clear()
        all.forEach { it.completeExceptionally(RpcException(-1, "Connection closed", reason)) }
    }

    companion object {
        private const val TAG = "GatewaySocket"
        private const val PROBE_TIMEOUT_MS = 3_000L

        /** `client.capabilities` `client` (stock CanonicalClientIdentity): name, version, kind. */
        internal val CLIENT_IDENTITY = buildJsonObject {
            put("name", "hermes-android")
            com.ryderdavid.hermes.BuildConfig.VERSION_NAME.filter { it in '!'..'~' }.take(64).takeIf { it.isNotEmpty() }?.let { put("version", it) }
            put("kind", "mobile")
        }
    }
}

fun JsonElement?.stringOrNull(): String? = this.asString()
