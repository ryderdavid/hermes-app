package com.ryderdavid.hermes.core.network

import kotlinx.serialization.json.JsonElement
import java.util.concurrent.ConcurrentHashMap

/**
 * Extra keys for the `client.capabilities` call a [GatewaySocket] makes
 * after each connect. Features register a provider for their key (for
 * example `surfaces`); a provider returning null leaves the key out, so the
 * socket sends exactly what it sent before the feature existed.
 */
object ClientCapabilities {
    private val providers = ConcurrentHashMap<String, suspend () -> JsonElement?>()

    fun register(key: String, provider: suspend () -> JsonElement?) {
        providers[key] = provider
    }

    /** The current extra keys, read when a socket connects. */
    suspend fun extras(): Map<String, JsonElement> = providers.mapNotNull { (key, provider) ->
        runCatching { provider() }.getOrNull()?.let { key to it }
    }.toMap()
}
