package com.ryderdavid.hermes.core.network

import com.ryderdavid.hermes.core.json.arrAt
import com.ryderdavid.hermes.core.json.bool
import com.ryderdavid.hermes.core.json.listOrWrapped
import com.ryderdavid.hermes.core.json.obj
import com.ryderdavid.hermes.core.model.ResolvedConnection
import com.ryderdavid.hermes.core.model.Session
import com.ryderdavid.hermes.core.model.SessionPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import java.util.concurrent.TimeUnit

/** The gateway API server (default port 8642), Bearer-authenticated. */
class GatewayApi(private val resolved: ResolvedConnection) {
    private val base = resolved.connection.gatewayBaseUrl

    private fun url(path: String, query: Map<String, Any?> = emptyMap()) =
        "$base/${path.trimStart('/')}".toHttpUrl().newBuilder().apply {
            query.forEach { (k, v) -> if (v != null) addQueryParameter(k, v.toString()) }
        }.build()

    internal fun request(path: String, query: Map<String, Any?> = emptyMap()) = Request.Builder()
        .url(url(path, query))
        .header("Authorization", "Bearer ${resolved.secrets.apiKey}")
        .header("Accept", "application/json")

    private suspend fun call(method: String, path: String, query: Map<String, Any?> = emptyMap(), body: JsonElement? = null): JsonElement =
        withContext(Dispatchers.IO) {
            Http.client.newCall(request(path, query).json(method, body).build()).await().jsonOrThrow()
        }

    /** `/health` must answer, then `/api/sessions` proves the key works. */
    suspend fun verify() = withContext(Dispatchers.IO) {
        val quick = Http.client.newBuilder().callTimeout(8, TimeUnit.SECONDS).build()
        quick.newCall(request("health").get().build()).await().use { r ->
            if (!r.isSuccessful) throw HttpException(r.code, "Health check failed (HTTP ${r.code})")
        }
        quick.newCall(request("api/sessions", mapOf("limit" to 1)).get().build()).await().jsonOrThrow()
    }

    suspend fun sessions(offset: Int = 0, limit: Int = 50, title: String? = null): SessionPage {
        val json = call("GET", "api/sessions", mapOf("limit" to limit, "offset" to offset, "title" to title))
        val sessions = json.listOrWrapped("data", "sessions").mapNotNull(Session::parse)
        return SessionPage(sessions, json.obj?.bool("has_more") ?: (sessions.size >= limit))
    }

    suspend fun session(id: String): Session? =
        call("GET", "api/sessions/$id").obj?.let { (it["session"].obj ?: it) }?.let(Session::parse)

    suspend fun rename(id: String, title: String) {
        call("PATCH", "api/sessions/$id", body = buildJsonObject { put("title", title) })
    }

    /** Archives ([archived] true) or restores a chat: stock's durable sidebar flag. */
    suspend fun setArchived(id: String, archived: Boolean) {
        call("PATCH", "api/sessions/$id", body = buildJsonObject { put("archived", archived) })
    }

    suspend fun delete(id: String) {
        try {
            call("DELETE", "api/sessions/$id")
        } catch (e: HttpException) {
            if (e.code != 404) throw e
        }
    }

    /**
     * Newest [limit] rows first page; each page oldest-to-newest. [includeCompacted]: also the
     * rows a context compaction folded away (stock's display view).
     */
    suspend fun messages(id: String, limit: Int = 100, offset: Int = 0, includeCompacted: Boolean = false): List<JsonObject> =
        call(
            "GET", "api/sessions/$id/messages",
            mapOf("limit" to limit, "offset" to offset, "order" to "latest") + (if (includeCompacted) mapOf("include_compacted" to "true") else emptyMap()),
        )
            .listOrWrapped("data", "messages")

    /** Model options as the gateway itself serves them (gateway-only connections). */
    suspend fun modelOptions(): JsonElement = call("GET", "api/model/options")

    suspend fun models(): List<String> =
        call("GET", "v1/models").obj?.arrAt("data")?.mapNotNull { it.obj?.get("id")?.let { id -> id.toString().trim('"') } }
            ?: emptyList()
}
