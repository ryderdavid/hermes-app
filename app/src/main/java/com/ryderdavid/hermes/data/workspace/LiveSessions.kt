package com.ryderdavid.hermes.data.workspace

import androidx.compose.runtime.Immutable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** A session's live state as the gateway reports it (`session.active_list`, live-session-status). */
enum class LiveStatus { Idle, Working, Waiting }

/**
 * `session.active_list` → status by session key and by runtime id; null when the reply has no
 * session list (an old gateway). `starting` counts as working; unknown values as idle.
 */
fun parseActiveList(raw: JsonElement): Map<String, LiveStatus>? {
    val rows = ((raw as? JsonObject)?.get("sessions") as? JsonArray) ?: return null
    val out = HashMap<String, LiveStatus>()
    for (row in rows) {
        val o = row as? JsonObject ?: continue
        val status = when (o.str("status")) {
            "working", "starting" -> LiveStatus.Working
            "waiting" -> LiveStatus.Waiting
            else -> LiveStatus.Idle
        }
        listOfNotNull(o.str("session_key"), o.str("id")).forEach { key ->
            // One key may appear twice (a live session and its replacement): the busier state wins.
            val prev = out[key]
            if (prev == null || status.ordinal > prev.ordinal) out[key] = status
        }
    }
    return out
}

/** Which chats are working or waiting, from this app's own chats and the gateway. */
@Immutable
data class SessionActivity(
    val working: Set<String> = emptySet(),
    val waiting: Set<String> = emptySet(),
    /** The gateway answered `session.active_list`: its silence about a chat means idle. */
    val gatewayKnown: Boolean = false,
    /** Chats this app knows are paused behind a lost turn: never working, whatever the gateway says. */
    val paused: Set<String> = emptySet(),
) {
    fun isWaiting(id: String?): Boolean = id != null && id in waiting
    fun isWorking(id: String?): Boolean = id != null && id in working && id !in waiting && id !in paused

    /** The Live state: working or waiting; without gateway status, recent activity (the old rule). */
    fun isLive(id: String?, recentlyActive: Boolean): Boolean =
        isWorking(id) || isWaiting(id) || (!gatewayKnown && recentlyActive && id !in paused)
}

/**
 * [localWorking]/[localWaiting]/[localPaused] hold both controller keys and session ids of this app's
 * chats. A paused chat has input queued behind its lost turn, which `session.active_list` reports
 * `starting` (hermes-app-awg): [localPaused] overrides that.
 */
fun sessionActivity(
    localWorking: Set<String>,
    localWaiting: Set<String>,
    gateway: Map<String, LiveStatus>?,
    localPaused: Set<String> = emptySet(),
): SessionActivity {
    val working = HashSet(localWorking)
    val waiting = HashSet(localWaiting)
    gateway?.forEach { (id, status) ->
        when (status) {
            LiveStatus.Working -> working += id
            LiveStatus.Waiting -> waiting += id
            LiveStatus.Idle -> Unit
        }
    }
    return SessionActivity(working, waiting, gatewayKnown = gateway != null, paused = localPaused)
}

private fun JsonObject.str(key: String): String? =
    (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull?.takeIf { it.isNotBlank() }
