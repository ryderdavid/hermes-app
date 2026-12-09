package com.ryderdavid.hermes.data.surfaces

import com.ryderdavid.hermes.core.json.HermesJson
import com.ryderdavid.hermes.core.network.Http
import com.ryderdavid.hermes.core.network.HttpException
import com.ryderdavid.hermes.core.network.await
import com.ryderdavid.hermes.data.workspace.Workspace
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request

/**
 * The two dashboard reads the surface features need, kept out of the
 * shared `DashboardApi`: the MCP server names (`GET /api/mcp/servers`) and
 * an artifact file's bytes (`GET /api/fs/download`). Both use the
 * dashboard's own auth headers.
 */
class SurfaceDashboard(private val workspace: Workspace) {
    private val base get() = workspace.connection.dashboardBaseUrl
    private val profile get() = workspace.connection.gatewayProfile?.takeIf { it.isNotBlank() }

    private suspend fun get(endpoint: String, query: Map<String, String>): okhttp3.Response {
        val url = "$base/api/$endpoint".toHttpUrl().newBuilder().apply {
            query.forEach { (k, v) -> addQueryParameter(k, v) }
            profile?.let { addQueryParameter("profile", it) }
        }.build()
        val builder = Request.Builder().url(url).get()
        workspace.dashboard.authHeaders().forEach { (k, v) -> builder.header(k, v) }
        return Http.client.newCall(builder.build()).await()
    }

    /** The configured MCP servers' names, sorted, without duplicates. */
    suspend fun mcpServerNames(): List<String> = withContext(Dispatchers.IO) {
        get("mcp/servers", emptyMap()).use { r ->
            val text = r.body.string()
            if (!r.isSuccessful) throw HttpException(r.code, "Couldn't list MCP servers (HTTP ${r.code})")
            parseServerNames(HermesJson.parseToJsonElement(text) as? JsonObject)
        }
    }

    /** The bytes of [path], at most [maxBytes]; larger files are refused. */
    suspend fun download(path: String, sessionId: String?, maxBytes: Int): ByteArray = withContext(Dispatchers.IO) {
        val query = buildMap { put("path", path); sessionId?.let { put("session_id", it) } }
        get("fs/download", query).use { r ->
            if (!r.isSuccessful) throw HttpException(r.code, "Couldn't download the file (HTTP ${r.code})")
            val length = r.body.contentLength()
            if (length > maxBytes) throw IllegalStateException("The file is too large to preview")
            val bytes = r.body.source().use { src ->
                src.request(maxBytes.toLong() + 1)
                src.buffer.readByteArray(minOf(src.buffer.size, maxBytes.toLong() + 1))
            }
            if (bytes.size > maxBytes) throw IllegalStateException("The file is too large to preview")
            bytes
        }
    }

    companion object {
        fun parseServerNames(json: JsonObject?): List<String> =
            (json?.get("servers") as? JsonArray)?.mapNotNull { (it as? JsonObject)?.get("name").str()?.trim()?.takeIf(String::isNotEmpty) }
                ?.toSortedSet()?.toList().orEmpty()
    }
}
