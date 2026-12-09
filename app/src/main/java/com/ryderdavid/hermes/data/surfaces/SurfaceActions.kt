package com.ryderdavid.hermes.data.surfaces

import com.ryderdavid.hermes.core.json.HermesJson
import com.ryderdavid.hermes.core.network.RpcException
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import java.util.UUID

/** What became of one action a card sent. */
sealed interface SurfaceActionOutcome {
    data class Sent(val result: SurfaceActionResult) : SurfaceActionOutcome
    data class Refused(val reason: SurfaceRefusalReason) : SurfaceActionOutcome {
        val message get() = reason.message
    }
    data class Failed(val message: String) : SurfaceActionOutcome
}

/**
 * Sends `ui.surface.action` for a card (Flutter `surface_card.dart`'s
 * action path). The revision is the one the card shows, so an action on an
 * outdated card is refused as `stale_revision` and the card is read again.
 * [rpc] is the chat's session-scoped call, which adds `session_id`.
 */
class SurfaceActions(
    private val store: SurfaceStore,
    private val rpc: suspend (String, JsonObject) -> JsonElement,
) {
    suspend fun send(surfaceId: String, revision: Int, action: String, context: JsonObject): SurfaceActionOutcome {
        val bytes = HermesJson.encodeToString(JsonObject.serializer(), context).toByteArray(Charsets.UTF_8).size
        if (bytes > SurfaceActionWire.MAX_CONTEXT_BYTES) return SurfaceActionOutcome.Refused(SurfaceRefusalReason.TooLarge)
        val params = SurfaceActionWire.params(null, surfaceId, revision, action, UUID.randomUUID().toString(), context)
        return try {
            val raw = rpc(SurfaceRpc.ACTION, params) as? JsonObject ?: JsonObject(emptyMap())
            SurfaceActionOutcome.Sent(SurfaceActionResult.parse(raw))
        } catch (e: RpcException) {
            val reason = SurfaceRefusalReason.parse(e.reason)
            if (reason == SurfaceRefusalReason.StaleRevision || reason == SurfaceRefusalReason.UnknownSurface) store.repair(surfaceId)
            if (reason == SurfaceRefusalReason.Other) SurfaceActionOutcome.Failed(e.message ?: reason.message) else SurfaceActionOutcome.Refused(reason)
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            SurfaceActionOutcome.Failed(e.message ?: "The action didn't go through")
        }
    }
}
