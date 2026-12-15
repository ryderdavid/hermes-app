package com.ryderdavid.hermes.data.needsyou

import com.ryderdavid.hermes.core.json.obj
import com.ryderdavid.hermes.core.network.DashboardApi
import com.ryderdavid.hermes.core.network.HttpException
import com.ryderdavid.hermes.data.kanban.DashboardRequester
import com.ryderdavid.hermes.data.kanban.requester
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull

/** What the app reads from and tells the needs-you plugin. Tests pass a fake. */
interface NeedsYouSource {
    /** Chats whose last reply ended with a question; null when the server has no needs-you plugin. */
    suspend fun questions(): List<QuestionEntry>?
    suspend fun markHandled(sessionId: String)
}

/**
 * The needs-you plugin's REST (`/api/plugins/needs-you/…` on the dashboard origin), with the
 * dashboard's auth. Stock Hermes answers 404 when the plugin is not installed: then the app
 * shows Needs you only for prompts and the gateway's waiting state.
 */
class NeedsYouClient(private val http: DashboardRequester) : NeedsYouSource {
    constructor(dashboard: DashboardApi) : this(dashboard.requester())

    override suspend fun questions(): List<QuestionEntry>? {
        val reply = try {
            http.request("GET", "$BASE/sessions", emptyMap(), null).obj
        } catch (e: HttpException) {
            if (e.code == 404) return null else throw e
        } ?: return null
        val rows = reply["sessions"] as? JsonArray ?: return emptyList()
        return rows.mapNotNull { row ->
            val o = row as? JsonObject ?: return@mapNotNull null
            val id = o.string("session_id")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            QuestionEntry(id, o.string("question").orEmpty(), (o["asked_at"] as? JsonPrimitive)?.doubleOrNull ?: 0.0)
        }
    }

    override suspend fun markHandled(sessionId: String) {
        http.request("POST", "$BASE/sessions/${seg(sessionId)}/handled", emptyMap(), buildJsonObject { })
    }

    companion object {
        const val BASE = "plugins/needs-you"
        private fun seg(id: String): String = java.net.URLEncoder.encode(id, "UTF-8").replace("+", "%20")
        private fun JsonObject.string(key: String) = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
    }
}
