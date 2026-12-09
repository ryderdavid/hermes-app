package com.ryderdavid.hermes.data.threads

import com.ryderdavid.hermes.core.json.HermesJson
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull

/*
 * Value readers for the thread and board wire shapes, matching the Flutter
 * `thread_wire.dart` helpers: text is trimmed, NUL-free and capped; numbers
 * may arrive as strings; gateway times are epoch seconds.
 */

internal fun JsonElement?.text(max: Int = 4000): String? {
    val raw = when (this) {
        null, JsonNull -> return null
        is JsonPrimitive -> content
        else -> toString()
    }
    val text = raw.replace("\u0000", "").trim()
    if (text.isEmpty()) return null
    return if (text.length <= max) text else text.substring(0, max)
}

internal fun JsonElement?.int(): Int? {
    val p = this as? JsonPrimitive ?: return null
    if (p is JsonNull) return null
    p.longOrNull?.let { return it.toInt() }
    p.doubleOrNull?.let { return it.toInt() }
    return p.content.toIntOrNull()
}

/** Strictly an integer number (the board's `int` fields), not a numeric string. */
internal fun JsonElement?.strictInt(): Int? {
    val p = this as? JsonPrimitive ?: return null
    if (p.isString || p is JsonNull) return null
    return p.longOrNull?.toInt()
}

internal fun JsonElement?.dbl(): Double? {
    val p = this as? JsonPrimitive ?: return null
    if (p is JsonNull) return null
    return p.doubleOrNull ?: p.content.toDoubleOrNull()
}

internal fun JsonElement?.boolOrNull(): Boolean? {
    val p = this as? JsonPrimitive ?: return null
    if (p.isString || p is JsonNull) return null
    return p.booleanOrNull
}

internal fun JsonElement?.isTrue(): Boolean = boolOrNull() == true

/** Epoch seconds to epoch millis; null when absent or not positive. */
internal fun JsonElement?.epochMs(): Long? {
    val seconds = dbl() ?: return null
    if (seconds <= 0) return null
    return Math.round(seconds * 1000)
}

/** An object, or a JSON object encoded in a string. */
internal fun JsonElement?.map(): JsonObject? = when (this) {
    is JsonObject -> this
    is JsonPrimitive -> if (isString && content.trimStart().startsWith("{")) {
        runCatching { HermesJson.parseToJsonElement(content) as? JsonObject }.getOrNull()
    } else null
    else -> null
}

internal fun JsonElement?.maps(): List<JsonObject> = (this as? JsonArray)?.mapNotNull { it.map() }.orEmpty()

internal fun JsonElement?.strings(max: Int = 400): List<String> = (this as? JsonArray)?.mapNotNull { it.text(max) }.orEmpty()

/** A non-blank string value (the `_optionalString` of the Kanban wire), untrimmed. */
internal fun JsonElement?.optionalString(): String? {
    val p = this as? JsonPrimitive ?: return null
    if (!p.isString) return null
    return p.content.takeIf { it.isNotBlank() }
}

/** A non-empty string value or null (the board's `_str`). */
internal fun JsonElement?.nonEmptyString(): String? {
    val p = this as? JsonPrimitive ?: return null
    if (!p.isString) return null
    return p.content.takeIf { it.isNotEmpty() }
}
