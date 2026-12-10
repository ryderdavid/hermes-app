package com.ryderdavid.hermes.data.selfbuild

import com.ryderdavid.hermes.data.prefs.ClientPreferences
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject

/**
 * Self-build bookkeeping in the client DataStore: per connection, the run states already
 * notified and whether the gateway knows the feature. Not a setting, so not in backups.
 */
class DataStoreSelfBuildStore(private val prefs: ClientPreferences) : SelfBuildStore {
    private fun parse(raw: String?): Map<String, Set<String>> {
        val o = raw?.let { runCatching { Json.parseToJsonElement(it) as? JsonObject }.getOrNull() } ?: return emptyMap()
        return o.mapValues { (_, v) -> (v as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.content }?.toSet().orEmpty() }
    }

    private fun encode(map: Map<String, Set<String>>): String = Json.encodeToString(
        JsonObject.serializer(),
        buildJsonObject { map.forEach { (k, v) -> put(k, buildJsonArray { v.forEach { add(JsonPrimitive(it)) } }) } },
    )

    override suspend fun seen(connectionId: String): Set<String>? =
        parse(prefs.raw()[ClientPreferences.Keys.selfBuildSeen])[connectionId]

    override suspend fun setSeen(connectionId: String, keys: Set<String>) = prefs.edit { p ->
        p[ClientPreferences.Keys.selfBuildSeen] = encode(parse(p[ClientPreferences.Keys.selfBuildSeen]) + (connectionId to keys))
    }

    override suspend fun supported(connectionId: String): Boolean =
        connectionId in parse(prefs.raw()[ClientPreferences.Keys.selfBuildSupported]).keys

    override suspend fun setSupported(connectionId: String, value: Boolean) = prefs.edit { p ->
        val now = parse(p[ClientPreferences.Keys.selfBuildSupported])
        if ((connectionId in now.keys) == value) return@edit
        p[ClientPreferences.Keys.selfBuildSupported] = encode(if (value) now + (connectionId to emptySet()) else now - connectionId)
    }
}
