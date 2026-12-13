package com.ryderdavid.hermes.data.push

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

/** What the push relay's `GET /api/push` says it can do for this server. */
data class PushCapabilities(val fcmAvailable: Boolean, val fcmProjectId: String?)

/** The body of `PUT /api/push/devices/{id}`. */
data class PushRegistration(val provider: String, val token: String, val app: String, val name: String, val projectId: String?)

object PushWire {
    private val idPattern = Regex("[A-Za-z0-9_-]{8,64}")

    fun validDeviceId(id: String): Boolean = idPattern.matches(id)

    fun capabilities(json: JsonElement): PushCapabilities {
        val fcm = ((json as? JsonObject)?.get("providers") as? JsonObject)?.get("fcm") as? JsonObject
        return PushCapabilities(
            fcmAvailable = (fcm?.get("available") as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull == true,
            fcmProjectId = (fcm?.get("project_id") as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull?.takeIf { it.isNotBlank() },
        )
    }

    fun body(r: PushRegistration): JsonObject = buildJsonObject {
        put("provider", r.provider)
        put("token", r.token)
        put("app", r.app)
        put("name", r.name)
        // Sent only when the build knows it; the gateway refuses another project's app (409).
        r.projectId?.let { put("project_id", it) }
    }
}

/** The three push calls for one server. */
interface PushGateway {
    /** Null when the server has no mobile connector to pair with (404): only "Stay connected" is offered. */
    suspend fun capabilities(connectionId: String): PushCapabilities?
    suspend fun register(connectionId: String, deviceId: String, registration: PushRegistration)
    suspend fun unregister(connectionId: String, deviceId: String)
}
