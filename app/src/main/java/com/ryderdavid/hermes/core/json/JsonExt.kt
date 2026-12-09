package com.ryderdavid.hermes.core.json

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull

/** The app's one JSON configuration: lenient about what servers send. */
val HermesJson = Json {
    ignoreUnknownKeys = true
    isLenient = true
    explicitNulls = false
    encodeDefaults = true
    coerceInputValues = true
}

/*
 * Gateway payloads vary between server versions (several names for one
 * field, numbers sent as strings), so most reads go through these helpers
 * instead of strict data classes.
 */

val JsonElement?.obj: JsonObject? get() = this as? JsonObject
val JsonElement?.arr: JsonArray? get() = this as? JsonArray

fun JsonElement?.asString(): String? = when (this) {
    null, JsonNull -> null
    is JsonPrimitive -> content
    else -> null
}

fun JsonObject.str(vararg keys: String): String? {
    for (key in keys) {
        val value = this[key]
        if (value is JsonPrimitive && value !is JsonNull) {
            val s = value.content
            if (s.isNotEmpty()) return s
        }
    }
    return null
}

fun JsonObject.long(vararg keys: String): Long? {
    for (key in keys) {
        val p = this[key] as? JsonPrimitive ?: continue
        p.longOrNull?.let { return it }
        p.doubleOrNull?.let { return it.toLong() }
        p.content.toLongOrNull()?.let { return it }
    }
    return null
}

fun JsonObject.double(vararg keys: String): Double? {
    for (key in keys) {
        val p = this[key] as? JsonPrimitive ?: continue
        p.doubleOrNull?.let { return it }
    }
    return null
}

fun JsonObject.bool(vararg keys: String): Boolean? {
    for (key in keys) {
        val p = this[key] as? JsonPrimitive ?: continue
        p.booleanOrNull?.let { return it }
        when (p.content.lowercase()) {
            "true", "1", "yes" -> return true
            "false", "0", "no" -> return false
        }
    }
    return null
}

fun JsonObject.objAt(key: String): JsonObject? = this[key] as? JsonObject
fun JsonObject.arrAt(key: String): JsonArray? = this[key] as? JsonArray

/** A list payload, whether bare or wrapped in one of [wrappers]. */
fun JsonElement.listOrWrapped(vararg wrappers: String): List<JsonObject> {
    if (this is JsonArray) return mapNotNull { it as? JsonObject }
    val o = this as? JsonObject ?: return emptyList()
    for (w in wrappers) {
        (o[w] as? JsonArray)?.let { arr -> return arr.mapNotNull { it as? JsonObject } }
    }
    return emptyList()
}
