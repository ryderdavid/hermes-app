package com.ryderdavid.hermes.data.kanban

import com.ryderdavid.hermes.core.json.HermesJson
import com.ryderdavid.hermes.core.json.obj
import com.ryderdavid.hermes.core.json.str
import com.ryderdavid.hermes.core.network.DashboardApi
import com.ryderdavid.hermes.core.network.Http
import com.ryderdavid.hermes.core.network.await
import com.ryderdavid.hermes.core.network.json
import com.ryderdavid.hermes.core.network.jsonOrThrow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.isActive
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import kotlin.random.Random

/** What the live events stream says. */
sealed interface KanbanLive {
    /** The socket is open: changes arrive as [Events]. */
    data object Connected : KanbanLive

    data class Events(val frame: KanbanEventsFrame) : KanbanLive

    /** The socket dropped; it reconnects by itself from the last cursor. Poll meanwhile. */
    data object Disconnected : KanbanLive

    /** The server refused the upgrade (401/403/404): poll instead. It tries again after a long pause. */
    data object Refused : KanbanLive
}

/** The WebSocket upgrade's credential as a query pair (`ticket=…` or `token=…`), or null to send none. */
fun interface WsCredential {
    suspend fun query(): String?
}

/**
 * The credential the dashboard's WebSocket gate takes (`web_server_chat._ws_auth_reason`), the
 * same way [com.ryderdavid.hermes.core.network.GatewaySocket] gets its own: a single-use ticket
 * from `POST /api/auth/ws-ticket` when the dashboard has sign-in; a loopback dashboard (no
 * sign-in, so no ticket) takes the page's session token as `?token=`. A proxied dashboard (the
 * proxy adds auth) may need nothing: then none is sent.
 */
class DashboardWsCredential(private val dashboard: DashboardApi, private val base: String) : WsCredential {
    override suspend fun query(): String? = query(retried = false)

    private suspend fun query(retried: Boolean): String? {
        val headers = dashboard.authHeaders()
        val response = Http.client.newCall(
            Request.Builder().url("$base/api/auth/ws-ticket").apply { headers.forEach { (k, v) -> header(k, v) } }.json("POST", null).build(),
        ).await()
        val token = headers[DashboardApi.SESSION_TOKEN_HEADER]
        if (response.code == 401 && token != null) {
            response.close()
            return "token=" + enc(token)
        }
        if (response.code == 401 && headers.isNotEmpty() && !retried && !dashboard.usesSessionToken) {
            response.close()
            dashboard.forgetAuth()
            return query(retried = true)
        }
        if (!response.isSuccessful) {
            response.close()
            return null
        }
        return response.jsonOrThrow().obj?.str("ticket")?.let { "ticket=" + enc(it) }
    }

    private fun enc(s: String) = java.net.URLEncoder.encode(s, "UTF-8")
}

/**
 * The Kanban plugin's live event stream, `WS /api/plugins/kanban/events?board=…&since=…`. Each
 * frame is `{events:[…], cursor:N}`. The stream keeps its cursor across reconnects, so nothing
 * is missed or replayed twice; without a starting cursor the server starts at the board's tail.
 *
 * OkHttp sends no `Origin` header on an upgrade, which is what the plugin's gate needs: with an
 * Origin naming the dashboard (as a browser sends) stock Hermes 1.0.3 answered 403.
 */
class KanbanEvents(
    private val baseUrl: String,
    private val credential: WsCredential,
    private val client: OkHttpClient = Http.streaming,
    /** Wait before reconnect attempt n (1-based). */
    private val backoffMs: (Int) -> Long = ::defaultBackoff,
    /** Wait after a refused upgrade before trying the socket again. */
    private val refusedRetryMs: Long = 60_000,
) {
    private sealed interface Msg {
        data object Open : Msg
        data class Text(val text: String) : Msg
        data class Closed(val code: Int) : Msg
        data class Failed(val error: Throwable, val status: Int?) : Msg
    }

    fun stream(board: String, since: Long? = null): Flow<KanbanLive> = channelFlow {
        var cursor = since
        var attempt = 0
        while (isActive) {
            val auth = try {
                credential.query()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            val inbox = Channel<Msg>(Channel.UNLIMITED)
            val url = url(board, cursor, auth)
            val ws = client.newWebSocket(
                Request.Builder().url(url).build(),
                object : WebSocketListener() {
                    override fun onOpen(webSocket: WebSocket, response: Response) {
                        inbox.trySend(Msg.Open)
                    }

                    override fun onMessage(webSocket: WebSocket, text: String) {
                        inbox.trySend(Msg.Text(text))
                    }

                    override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                        webSocket.close(1000, null)
                        inbox.trySend(Msg.Closed(code))
                    }

                    override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                        inbox.trySend(Msg.Closed(code))
                    }

                    override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                        inbox.trySend(Msg.Failed(t, response?.code))
                    }
                },
            )
            var opened = false
            var refused = false
            try {
                loop@ for (msg in inbox) {
                    when (msg) {
                        Msg.Open -> {
                            opened = true
                            attempt = 0
                            send(KanbanLive.Connected)
                        }
                        is Msg.Text -> {
                            val frame = runCatching { HermesJson.parseToJsonElement(msg.text).obj?.let(KanbanEventsFrame::parse) }.getOrNull() ?: continue@loop
                            if (frame.cursor > (cursor ?: -1)) cursor = frame.cursor
                            if (frame.events.isNotEmpty()) send(KanbanLive.Events(frame))
                        }
                        is Msg.Closed -> {
                            // Closed before it opened (1008): the board is gone or the credential was refused.
                            if (!opened) refused = true
                            break@loop
                        }
                        is Msg.Failed -> {
                            if (!opened && msg.status in REFUSED) refused = true
                            break@loop
                        }
                    }
                }
            } finally {
                ws.cancel()
                inbox.close()
            }
            if (refused) {
                send(KanbanLive.Refused)
                delay(refusedRetryMs)
            } else {
                send(KanbanLive.Disconnected)
                attempt++
                delay(backoffMs(attempt))
            }
        }
    }

    private fun url(board: String, since: Long?, auth: String?): String {
        val http = "$baseUrl/api/plugins/kanban/events".toHttpUrl().newBuilder().addQueryParameter("board", board)
        since?.let { http.addQueryParameter("since", it.toString()) }
        var s = http.build().toString()
        if (auth != null) s += "&$auth"
        return s.replaceFirst("https://", "wss://").replaceFirst("http://", "ws://")
    }

    companion object {
        private val REFUSED = setOf(401, 403, 404)

        /** 1 s, 2 s, 4 s … capped at 30 s, with jitter. */
        fun defaultBackoff(attempt: Int): Long {
            val cap = (1000L shl (attempt - 1).coerceIn(0, 5)).coerceAtMost(30_000)
            return cap / 2 + Random.nextLong(cap / 2 + 1)
        }

        /** The stream for a workspace's dashboard. */
        fun forDashboard(dashboard: DashboardApi, baseUrl: String) = KanbanEvents(baseUrl, DashboardWsCredential(dashboard, baseUrl))
    }
}
