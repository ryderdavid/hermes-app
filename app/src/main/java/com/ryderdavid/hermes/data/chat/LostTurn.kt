package com.ryderdavid.hermes.data.chat

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull

/**
 * A turn the gateway lost across a restart (spec live-session-status, hermes-app-awg). It cannot tell
 * whether the turn finished, so it pauses the chat (`unknown_execution`): the lost admission is held
 * as `unknown`, and [held] later messages wait, saved but not run, until it is discarded
 * (`prompt.resolve_unknown`, fenced on [generation]) or the owner starts over.
 */
data class LostTurn(val admissionId: String, val generation: Long, val held: Int)

/**
 * The lost turn in a `session.resume` snapshot: its first `pending` row with `status` `unknown`, and
 * the `queued` rows behind it. Null when nothing is lost (or the gateway sends no `pending`). A row
 * without its `execution_generation` takes the snapshot's.
 */
fun parseLostTurn(snapshot: JsonObject): LostTurn? {
    val rows = (snapshot["pending"] as? JsonArray)?.mapNotNull { it as? JsonObject } ?: return null
    val lost = rows.firstOrNull { it.text("status") == "unknown" } ?: return null
    val id = lost.text("admission_id") ?: return null
    val generation = lost.number("execution_generation") ?: snapshot.number("execution_generation") ?: 0L
    return LostTurn(id, generation, held = rows.count { it.text("status") == "queued" })
}

private fun JsonObject.text(key: String): String? =
    (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull?.takeIf { it.isNotBlank() }

private fun JsonObject.number(key: String): Long? = (this[key] as? JsonPrimitive)?.takeIf { !it.isString }?.longOrNull
