package com.ryderdavid.hermes.data.push

import com.ryderdavid.hermes.data.prefs.ClientPreferences
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.security.SecureRandom

/** Push bookkeeping in the client DataStore. */
class DataStorePushStore(private val prefs: ClientPreferences) : PushStore {
    override suspend fun deviceId(): String {
        prefs.raw()[ClientPreferences.Keys.pushDeviceId]?.takeIf(PushWire::validDeviceId)?.let { return it }
        var made = newDeviceId()
        prefs.edit { p ->
            // Another process may have made one in the meantime: the first stays.
            val existing = p[ClientPreferences.Keys.pushDeviceId]?.takeIf(PushWire::validDeviceId)
            if (existing != null) made = existing else p[ClientPreferences.Keys.pushDeviceId] = made
        }
        return made
    }

    override suspend fun registered(): Map<String, Long> = parse(prefs.raw()[ClientPreferences.Keys.pushRegistered])

    override suspend fun setRegistered(connectionId: String, atMs: Long?) = prefs.edit { p ->
        val now = parse(p[ClientPreferences.Keys.pushRegistered])
        val next = if (atMs == null) now - connectionId else now + (connectionId to atMs)
        p[ClientPreferences.Keys.pushRegistered] = Json.encodeToString(JsonObject.serializer(), buildJsonObject { next.forEach { (k, v) -> put(k, v) } })
    }

    companion object {
        private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789"

        /** 32 random characters: nothing about the phone or the person. */
        fun newDeviceId(random: java.util.Random = SecureRandom()): String =
            buildString { repeat(32) { append(ALPHABET[random.nextInt(ALPHABET.length)]) } }

        fun parse(raw: String?): Map<String, Long> {
            val o = raw?.let { runCatching { Json.parseToJsonElement(it) as? JsonObject }.getOrNull() } ?: return emptyMap()
            return o.mapNotNull { (k, v) -> (v as? JsonPrimitive)?.longOrNull?.let { k to it } }.toMap()
        }
    }
}
