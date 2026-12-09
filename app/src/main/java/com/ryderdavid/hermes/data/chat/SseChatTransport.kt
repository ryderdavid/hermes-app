package com.ryderdavid.hermes.data.chat

import com.ryderdavid.hermes.core.json.HermesJson
import com.ryderdavid.hermes.core.json.arrAt
import com.ryderdavid.hermes.core.json.obj
import com.ryderdavid.hermes.core.json.objAt
import com.ryderdavid.hermes.core.json.str
import com.ryderdavid.hermes.core.model.PendingRequest
import com.ryderdavid.hermes.core.model.ResolvedConnection
import com.ryderdavid.hermes.core.network.GatewayApi
import com.ryderdavid.hermes.core.network.Http
import com.ryderdavid.hermes.core.network.HttpException
import com.ryderdavid.hermes.core.network.toBody
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.Response
import okhttp3.sse.EventSource
import okhttp3.sse.EventSourceListener
import okhttp3.sse.EventSources
import java.util.UUID
import kotlin.coroutines.resume

/**
 * Chat over the gateway's OpenAI-compatible `/v1/chat/completions` stream,
 * for connections without the desktop gateway. The phone sends the whole
 * history each turn; `X-Hermes-Session-Id` keeps the server-side session.
 * Stop = cancel the request (the server treats a disconnect as interrupt).
 */
class SseChatTransport(private val resolved: ResolvedConnection) : ChatTransport {
    private val api = GatewayApi(resolved)
    private val out = MutableSharedFlow<ChatEvent>(extraBufferCapacity = 512, onBufferOverflow = BufferOverflow.SUSPEND)
    private var sessionId: String? = null
    @Volatile private var source: EventSource? = null

    override fun events(): Flow<ChatEvent> = out

    override suspend fun bind(storedSessionId: String?, model: String?, projectId: String?): String {
        val id = storedSessionId ?: "mob-${System.currentTimeMillis()}-${UUID.randomUUID()}"
        sessionId = id
        return id
    }

    override suspend fun send(text: String, history: List<Pair<String, String>>, attachments: List<Attachment>, model: String?) {
        val image = attachments.firstOrNull { it.mimeType.startsWith("image/") }
        val body = buildJsonObject {
            put("model", model ?: "hermes-agent")
            put("stream", true)
            putJsonArray("messages") {
                history.forEach { (role, content) -> addJsonObject { put("role", role); put("content", content) } }
                addJsonObject {
                    put("role", "user")
                    if (image == null) {
                        put("content", text)
                    } else {
                        putJsonArray("content") {
                            addJsonObject { put("type", "text"); put("text", text) }
                            addJsonObject { put("type", "image_url"); putJsonObject("image_url") { put("url", image.dataUrl) } }
                        }
                    }
                }
            }
        }
        val request = api.request("v1/chat/completions")
            .header("X-Hermes-Session-Id", sessionId ?: bind(null, model))
            .header("Accept", "text/event-stream")
            .post(body.toBody())
            .build()
        out.emit(ChatEvent.MessageStart)
        val ended = suspendCancellableCoroutine { cont ->
            val listener = object : EventSourceListener() {
                override fun onEvent(eventSource: EventSource, id: String?, type: String?, data: String) {
                    if (data.trim() == "[DONE]") {
                        eventSource.cancel()
                        if (cont.isActive) cont.resume(null)
                        return
                    }
                    val json = runCatching { HermesJson.parseToJsonElement(data).obj }.getOrNull() ?: return
                    if (type == "hermes.tool.progress") {
                        parseTool(json)?.let { out.tryEmit(ChatEvent.ToolStarted(it)) }
                            ?: json.str("label", "name")?.let { out.tryEmit(ChatEvent.Status(it)) }
                        return
                    }
                    val delta = json.arrAt("choices")?.firstOrNull()?.obj?.objAt("delta")?.str("content")
                    if (delta != null) out.tryEmit(ChatEvent.TextDelta(delta))
                }

                override fun onClosed(eventSource: EventSource) {
                    if (cont.isActive) cont.resume(null)
                }

                override fun onFailure(eventSource: EventSource, t: Throwable?, response: Response?) {
                    val message = response?.let { r ->
                        val text = runCatching { r.body.string() }.getOrNull().orEmpty()
                        val o = runCatching { HermesJson.parseToJsonElement(text).obj }.getOrNull()
                        o?.objAt("error")?.str("message") ?: o?.str("message") ?: "HTTP ${r.code}"
                    } ?: t?.message ?: "Stream failed"
                    if (cont.isActive) cont.resume(if (source == null) null else message)
                }
            }
            source = EventSources.createFactory(Http.streaming).newEventSource(request, listener)
            cont.invokeOnCancellation { source?.cancel() }
        }
        val wasCancelled = source == null
        source = null
        when {
            ended != null -> out.emit(ChatEvent.TurnError(ended))
            wasCancelled -> out.emit(ChatEvent.TurnError("Stopped"))
            else -> {
                out.emit(ChatEvent.MessageComplete(null))
                out.emit(ChatEvent.TurnEnd)
            }
        }
    }

    override suspend fun interrupt() {
        val s = source
        source = null
        s?.cancel()
    }

    override suspend fun answer(request: PendingRequest, answer: RequestAnswer) {
        throw HttpException(501, "This connection has no desktop gateway, so it can't answer requests.")
    }

    override suspend fun setModel(provider: String?, model: String) = Unit

    override fun close() {
        source?.cancel()
    }
}
