package com.ryderdavid.hermes.core.model

import com.ryderdavid.hermes.core.json.bool
import com.ryderdavid.hermes.core.json.double
import com.ryderdavid.hermes.core.json.long
import com.ryderdavid.hermes.core.json.str
import kotlinx.serialization.json.JsonObject

/** A chat as the gateway lists it. Times are epoch seconds. */
data class Session(
    val id: String,
    val title: String?,
    val model: String?,
    val source: String?,
    val messageCount: Int,
    val preview: String?,
    val startedAt: Double?,
    val endedAt: Double?,
    val lastActive: Double?,
    val pinned: Boolean,
    val archived: Boolean,
    val isActiveFlag: Boolean?,
    /** The chat's working folder on the server, when the listing carries it. */
    val cwd: String? = null,
    /** The project the gateway assigned the chat to, when the listing carries it. */
    val projectId: String? = null,
) {
    val displayTitle: String
        get() = title?.takeIf { it.isNotBlank() }
            ?: preview?.lineSequence()?.firstOrNull()?.take(60)?.takeIf { it.isNotBlank() }
            ?: "New chat"

    val sortTime: Double get() = lastActive ?: endedAt ?: startedAt ?: 0.0

    fun isActive(nowSeconds: Double = System.currentTimeMillis() / 1000.0): Boolean =
        isActiveFlag ?: (endedAt == null && lastActive != null && nowSeconds - lastActive < 300)

    companion object {
        fun parse(o: JsonObject): Session? {
            val id = o.str("id", "session_id") ?: return null
            return Session(
                id = id,
                title = o.str("title"),
                model = o.str("model"),
                source = o.str("source"),
                messageCount = o.long("message_count")?.toInt() ?: 0,
                preview = o.str("preview", "snippet"),
                startedAt = o.double("started_at", "session_started"),
                endedAt = o.double("ended_at"),
                lastActive = o.double("last_active"),
                pinned = o.bool("pinned") ?: false,
                archived = o.bool("archived") ?: false,
                isActiveFlag = o.bool("is_active"),
                cwd = o.str("cwd"),
                projectId = o.str("project_id"),
            )
        }
    }
}

data class SessionPage(val sessions: List<Session>, val hasMore: Boolean)
