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

/**
 * Calls a [GatewaySocket] makes after each connect, before it is ready for anything else: a
 * feature tells the gateway something about this client that its later requests depend on. Each
 * is its own call, so a gateway that does not know the method refuses only that one.
 */
object ConnectCalls {
    private val calls = ConcurrentHashMap<String, suspend () -> kotlinx.serialization.json.JsonObject?>()

    fun register(method: String, params: suspend () -> kotlinx.serialization.json.JsonObject?) {
        calls[method] = params
    }

    /** The calls to make now: method to params. A provider returning null leaves its call out. */
    suspend fun all(): Map<String, kotlinx.serialization.json.JsonObject> = calls.mapNotNull { (method, params) ->
        runCatching { params() }.getOrNull()?.let { method to it }
    }.toMap()
}
