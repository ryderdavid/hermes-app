package com.ryderdavid.hermes.data.chat

import com.ryderdavid.hermes.core.json.HermesJson
import com.ryderdavid.hermes.core.json.arrAt
import com.ryderdavid.hermes.core.json.double
import com.ryderdavid.hermes.core.json.obj
import com.ryderdavid.hermes.core.json.objAt
import com.ryderdavid.hermes.core.json.str
import com.ryderdavid.hermes.core.model.Role
import com.ryderdavid.hermes.core.model.ToolActivity
import com.ryderdavid.hermes.core.model.ToolState
import com.ryderdavid.hermes.core.model.TranscriptItem
import com.ryderdavid.hermes.data.surfaces.SurfaceFollowUpText
import com.ryderdavid.hermes.data.surfaces.SurfaceRowAnnotation
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Turns `/api/sessions/{id}/messages` rows (oldest first) into transcript items. */
object HistoryMapper {
    fun map(rows: List<JsonObject>): List<TranscriptItem> {
        val items = mutableListOf<TranscriptItem>()
        // Tool results arrive as separate rows; index them by call id first.
        val results = rows.filter { it.str("role") == "tool" }
            .mapNotNull { r -> r.str("tool_call_id")?.let { it to r } }.toMap()
        var pendingTools = mutableListOf<ToolActivity>()
        fun flushTools(anchor: String) {
            if (pendingTools.isNotEmpty()) {
                items += TranscriptItem.Tools("tools-$anchor", pendingTools.toList())
                pendingTools = mutableListOf()
            }
        }
        rows.forEachIndexed { index, row ->
            val key = row.str("id", "message_id") ?: "row$index"
            val role = row.str("role")
            val ts = row.double("timestamp")?.let { (it * 1000).toLong() }
            when (role) {
                "user" -> {
                    val (text, images) = content(row["content"])
                    // The hidden turn a surface action became never draws.
                    if (SurfaceFollowUpText.isHiddenRow(row.str("display_kind"), text)) return@forEachIndexed
                    flushTools(key)
                    if (row.str("display_kind") == "process_complete") {
                        items += TranscriptItem.Notice("n-$key", text.lineSequence().firstOrNull() ?: "Process finished")
                    } else {
                        items += TranscriptItem.Message("m-$key", Role.User, text, timestamp = ts, imageUris = images, selfBuildKey = selfBuildKey(row))
                    }
                }
                "assistant", "agent" -> {
                    val (text, _) = content(row["content"])
                    val reasoning = row.str("reasoning", "reasoning_content")
                    val calls = row.arrAt("tool_calls").orEmpty()
                    if (text.isNotBlank() || (calls.isEmpty() && reasoning != null)) {
                        flushTools(key)
                        val kind = row.str("display_kind")
                        if (kind == "review_summary") {
                            items += TranscriptItem.Notice("n-$key", text)
                        } else {
                            items += TranscriptItem.Message("m-$key", Role.Assistant, text, reasoning = reasoning, timestamp = ts, answeredBy = com.ryderdavid.hermes.data.assist.parseAnsweredBy(row.objAt("answered_by") ?: metadata(row)?.objAt("answered_by")), selfBuildKey = selfBuildKey(row))
                        }
                    }
                    calls.forEach { c ->
                        val call = c.obj ?: return@forEach
                        val id = call.str("id", "call_id") ?: return@forEach
                        val fn = call.objAt("function")
                        val meta = metadata(row)?.objAt("tool_activity")
                        val result = results[id]
                        // A call that made a UI surface draws as the surface, in its place.
                        val surfaceRow = result?.let { SurfaceRowAnnotation.ofRow(it) }
                        if (surfaceRow != null) {
                            flushTools(id)
                            if (items.none { it.key == "surface-${surfaceRow.surfaceId}" }) {
                                items += TranscriptItem.Surface("surface-${surfaceRow.surfaceId}", surfaceRow.surfaceId)
                            }
                            return@forEach
                        }
                        val output = result?.let { content(it["content"]).first }
                        val failed = output?.let { looksFailed(it) } ?: false
                        pendingTools += ToolActivity(
                            id = id,
                            name = fn?.str("name") ?: call.str("name") ?: "tool",
                            purpose = call.str("purpose") ?: meta?.str("purpose"),
                            category = call.str("action_category") ?: meta?.str("action_category"),
                            args = fn?.get("arguments").text(),
                            summary = output?.take(4000),
                            state = if (failed) ToolState.Failed else ToolState.Done,
                        )
                    }
                }
                "tool" -> Unit // folded into the calls above
            }
        }
        flushTools("end")
        return items
    }

    /** The `ui_surface` annotations of [rows], for the chat's surface store. */
    fun surfaceRows(rows: List<JsonObject>): List<SurfaceRowAnnotation> = rows.mapNotNull { SurfaceRowAnnotation.ofRow(it) }

    private fun looksFailed(output: String): Boolean {
        val head = output.take(200).lowercase()
        return head.startsWith("error") || head.contains("\"error\":") && !head.contains("\"error\": null")
    }

    /** A self-build row's key (`display_metadata.selfbuild_message`, self-build protocol §1). */
    private fun selfBuildKey(row: JsonObject): String? = metadata(row)?.str("selfbuild_message")?.takeIf { it.isNotBlank() }

    private fun metadata(row: JsonObject): JsonObject? = when (val m = row["display_metadata"]) {
        is JsonObject -> m
        is JsonPrimitive -> runCatching { HermesJson.parseToJsonElement(m.content).obj }.getOrNull()
        else -> null
    }

    private fun JsonElement?.text(): String? = when (this) {
        null -> null
        is JsonPrimitive -> content
        else -> HermesJson.encodeToString(JsonElement.serializer(), this)
    }

    /** Text and image URLs from a string or OpenAI-style parts. */
    fun content(element: JsonElement?): Pair<String, List<String>> = when (element) {
        is JsonPrimitive -> element.content to emptyList()
        is JsonArray -> {
            val text = StringBuilder()
            val images = mutableListOf<String>()
            element.forEach { part ->
                val o = part.obj ?: return@forEach
                when (o.str("type")) {
                    "text", "input_text" -> o.str("text")?.let { if (text.isNotEmpty()) text.append('\n'); text.append(it) }
                    "image_url" -> (o.objAt("image_url")?.str("url") ?: o.str("image_url"))?.let(images::add)
                }
            }
            text.toString() to images
        }
        else -> "" to emptyList()
    }
}
