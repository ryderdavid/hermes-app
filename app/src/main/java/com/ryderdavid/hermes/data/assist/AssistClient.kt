package com.ryderdavid.hermes.data.assist

import com.ryderdavid.hermes.core.json.arrAt
import com.ryderdavid.hermes.core.json.obj
import com.ryderdavid.hermes.core.json.str
import com.ryderdavid.hermes.core.network.RpcException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** A gateway call: the method, its params, and how long to wait. Null result = no socket. */
typealias AssistRpc = suspend (method: String, params: JsonObject, timeoutMs: Long) -> JsonElement?

/**
 * The server-wide half of the assist service: settings, the wiki, and what a gateway can do.
 * One per workspace. A method the gateway does not know (-32601) marks the service missing,
 * after which nothing here calls the gateway again until [refresh].
 */
class AssistService(private val rpc: AssistRpc) {
    /** null = not asked yet; false = this gateway has no assist service. */
    private val _available = MutableStateFlow<Boolean?>(null)
    val available: StateFlow<Boolean?> = _available.asStateFlow()

    private val _settings = MutableStateFlow(AssistSettings())
    val settings: StateFlow<AssistSettings> = _settings.asStateFlow()

    /** Any other assist call on this connection; null when there is no gateway socket. */
    suspend fun call(method: String, params: JsonObject, timeoutMs: Long): JsonElement? = rpc(method, params, timeoutMs)

    /** Reads the gateway's settings; safe to call often (a missing service is remembered). */
    suspend fun refresh(force: Boolean = false): AssistSettings? {
        if (_available.value == false && !force) return null
        return try {
            val raw = rpc("assist.settings.get", JsonObject(emptyMap()), 15_000) ?: run {
                _available.value = false
                return null
            }
            AssistSettings.parse(raw).also {
                _settings.value = it
                _available.value = true
            }
        } catch (e: RpcException) {
            if (e.code == -32601) _available.value = false
            null
        }
    }

    /** The gateway has no assist service (its feature probe said "unknown method"). */
    fun markUnavailable() {
        _available.value = false
    }

    /** Applies [changes] (a partial `assist.settings.set` body) and returns the settings as stored. */
    suspend fun update(changes: JsonObject): AssistSettings {
        val raw = rpc("assist.settings.set", changes, 20_000) ?: throw RpcException(-32601, "This needs the desktop gateway connection")
        return AssistSettings.parse(raw).also { _settings.value = it }
    }

    suspend fun setEagerness(level: Int) = update(buildJsonObject { put("enrich", buildJsonObject { put("eagerness", level.coerceIn(0, 4)) }) })

    suspend fun setCaptureMode(mode: CaptureMode) = update(buildJsonObject { put("capture", buildJsonObject { put("mode", mode.wire) }) })

    suspend fun setQuickModel(model: AssistModel?) = update(
        buildJsonObject {
            put("route", buildJsonObject {
                if (model == null) put("quick_model", kotlinx.serialization.json.JsonNull)
                else put("quick_model", buildJsonObject { put("provider", model.provider); put("id", model.id); put("label", model.label) })
            })
        },
    )

    suspend fun searchWiki(query: String, limit: Int = 8): List<WikiHit> {
        val raw = rpc("assist.wiki.search", buildJsonObject { put("query", query); put("limit", limit) }, 15_000)
        return raw.obj?.arrAt("hits").orEmpty().mapNotNull { e ->
            val o = e.obj ?: return@mapNotNull null
            WikiHit(o.str("path") ?: return@mapNotNull null, o.str("title") ?: o.str("path")!!, o.str("snippet").orEmpty())
        }
    }
}

/**
 * The per-chat half: calls that need the chat's session. [rpc] adds the session id.
 * Every call that sits in front of a send returns its fallback instead of failing.
 */
class ChatAssist(private val rpc: AssistRpc) {
    /**
     * One judge call for a prompt about to be sent. Never throws and never takes longer than
     * [deadlineMs]: a slow or missing judge means "send it as usual".
     */
    suspend fun triage(text: String, route: Boolean, drift: Boolean, attachments: Int, codeSession: Boolean, deadlineMs: Long = TRIAGE_DEADLINE_MS): Triage {
        if (!route && !drift) return Triage.Fallback
        val params = buildJsonObject {
            put("text", text)
            put("want", buildJsonArray { if (route) add(JsonPrimitive("route")); if (drift) add(JsonPrimitive("drift")) })
            put("attachments", attachments)
            put("code_session", codeSession)
        }
        return try {
            withTimeoutOrNull(deadlineMs) { Triage.parse(rpc("assist.triage", params, deadlineMs)) } ?: Triage.Fallback
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Triage.Fallback
        }
    }

    /** A new chat for [text], which left this chat's topic. Throws with a message the UI can show. */
    suspend fun branch(text: String, title: String?, idempotencyKey: String): TopicBranch {
        val raw = rpc(
            "assist.branch",
            buildJsonObject { put("text", text); title?.let { put("title", it) }; put("idempotency_key", idempotencyKey) },
            45_000,
        ).obj ?: throw IllegalStateException("Branching needs the desktop gateway connection.")
        val id = raw.str("stored_session_id", "session_id")?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("The gateway did not return the new chat.")
        return TopicBranch(id, raw.str("title")?.takeIf { it.isNotBlank() }, raw.str("summary")?.takeIf { it.isNotBlank() })
    }

    /** What a branch concluded, for its parent. [parentSessionId] is the parent's stored id. */
    suspend fun mergeBack(parentSessionId: String): String? =
        rpc("assist.merge_back", buildJsonObject { put("parent_session_id", parentSessionId) }, 45_000).obj?.str("text")?.trim()?.takeIf { it.isNotEmpty() }

    suspend fun capture(): CaptureResult = CaptureResult.parse(rpc("assist.capture", JsonObject(emptyMap()), 45_000))

    suspend fun saveCapture(items: List<CaptureItem>): List<SavedNote> {
        val body = buildJsonObject {
            put("items", JsonArray(items.map { i ->
                buildJsonObject {
                    put("id", i.id); put("title", i.title); put("kind", i.kind); put("body_md", i.body)
                    put("tags", JsonArray(i.tags.map(::JsonPrimitive))); put("confidence", i.confidence)
                }
            }))
        }
        return rpc("assist.capture.save", body, 30_000).obj?.arrAt("saved").orEmpty().mapNotNull { e ->
            val o = e.obj ?: return@mapNotNull null
            SavedNote(o.str("path") ?: return@mapNotNull null, o.str("title").orEmpty())
        }
    }

    /** The chat as a mind-map outline: its title and Markdown, or null when the gateway has none. */
    suspend fun mapOfChat(): Pair<String, String>? {
        val o = rpc("assist.mindmap.from_chat", JsonObject(emptyMap()), 60_000).obj ?: return null
        val md = o.str("markdown")?.takeIf { it.isNotBlank() } ?: return null
        return (o.str("title")?.takeIf { it.isNotBlank() } ?: "Chat map") to md
    }

    companion object {
        /** The judge's own deadline is 2.5 s; a little more covers the round trip. */
        const val TRIAGE_DEADLINE_MS = 3_200L
    }
}
