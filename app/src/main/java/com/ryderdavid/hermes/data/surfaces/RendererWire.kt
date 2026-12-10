package com.ryderdavid.hermes.data.surfaces

import com.ryderdavid.hermes.core.json.HermesJson
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/*
 * The wire formats of the WebView-hosted renderers: canvas (T1), Vega-Lite
 * (T1), MockStudio (T1) and MCP Apps (T3). From the Flutter wire files
 * under `lib/core/surfaces/` and each page's `CONTRACT.md` under `web/`.
 */

// ---------------------------------------------------------------- canvas

object CanvasRpc {
    const val APPLY = "ui.canvas.apply"
    const val CREATE = "ui.canvas.create"
}

/** One element of a canvas document, read for the native preview. Unknown kinds are kept. */
data class CanvasElement(
    val id: String,
    val kind: String,
    val label: String,
    val x: Double, val y: Double, val w: Double, val h: Double,
    val tone: String?,
    val shape: String?,
    val source: String?,
    val target: String?,
    val parent: String?,
)

/** The `canvas` payload: `{document: {schema, elements, engine_data}, facts}`. */
data class CanvasPayload(val document: JsonObject, val facts: JsonObject, val elements: List<CanvasElement>) {
    val nodes get() = elements.filter { it.kind != "edge" }
    val edges get() = elements.filter { it.kind == "edge" }

    companion object {
        fun parse(payload: JsonObject?): CanvasPayload? {
            val document = payload?.get("document") as? JsonObject ?: return null
            val elements = (document["elements"] as? JsonArray ?: return null).mapNotNull { e ->
                val o = e as? JsonObject ?: return@mapNotNull null
                val id = o["id"].nonEmpty() ?: return@mapNotNull null
                CanvasElement(
                    id = id,
                    kind = o["kind"].str() ?: "node",
                    label = o["label"].str().orEmpty(),
                    x = o["x"].num() ?: 0.0, y = o["y"].num() ?: 0.0,
                    w = o["w"].num() ?: 160.0, h = o["h"].num() ?: 60.0,
                    tone = o["tone"].str(), shape = o["shape"].str(),
                    source = o["source"].str(), target = o["target"].str(),
                    parent = o["parent"].str(),
                )
            }
            return CanvasPayload(document, payload["facts"] as? JsonObject ?: JsonObject(emptyMap()), elements)
        }
    }
}

/** Applies canvas operations (contract section 2) to a document, as the gateway did. */
object CanvasOps {
    /**
     * [document] after [ops], or null when an operation does not apply
     * (the store then reads the surface again). Hints change nothing.
     */
    fun apply(document: JsonObject, ops: List<JsonObject>): JsonObject? {
        val elements = (document["elements"] as? JsonArray)?.mapNotNull { it as? JsonObject }?.toMutableList() ?: return null
        var engineData: JsonElement? = document["engine_data"]
        fun indexOf(id: String?) = elements.indexOfFirst { it["id"].str() == id }
        for (op in ops) {
            when (op["op"].str()) {
                "create" -> {
                    val element = op["element"] as? JsonObject ?: return null
                    if (element["id"].nonEmpty() == null || indexOf(element["id"].str()) >= 0) return null
                    elements += element
                }
                "update" -> {
                    val i = indexOf(op["id"].str()).takeIf { it >= 0 } ?: return null
                    val patch = op["patch"] as? JsonObject ?: return null
                    val merged = elements[i].toMutableMap()
                    patch.forEach { (k, v) -> if (k != "id" && k != "kind") { if (v is JsonNull) merged.remove(k) else merged[k] = v } }
                    elements[i] = JsonObject(merged)
                }
                "delete" -> {
                    val id = op["id"].str()
                    if (indexOf(id) < 0) return null
                    elements.removeAll { it["id"].str() == id || (it["kind"].str() == "edge" && (it["source"].str() == id || it["target"].str() == id)) }
                    for (j in elements.indices) {
                        if (elements[j]["parent"].str() == id) elements[j] = JsonObject(elements[j] - "parent")
                    }
                }
                "connect" -> {
                    val id = op["id"].nonEmpty() ?: return null
                    if (indexOf(id) >= 0) return null
                    elements += buildJsonObject {
                        put("id", id); put("kind", "edge")
                        put("label", op["label"].str().orEmpty())
                        put("source", op["source"].str() ?: return null)
                        put("target", op["target"].str() ?: return null)
                    }
                }
                "set_engine_data" -> engineData = op["engine_data"]
                "select", "set_viewport" -> Unit
                else -> return null
            }
        }
        val next = document.toMutableMap()
        next["elements"] = JsonArray(elements)
        if (engineData == null || engineData is JsonNull) next.remove("engine_data") else next["engine_data"] = engineData!!
        return JsonObject(next)
    }

    /** [envelope] after a canvas patch on top of its revision, or null when it does not apply. */
    fun envelopeAfterPatch(envelope: SurfaceEnvelope, patch: SurfaceEvent.Patch): SurfaceEnvelope? {
        val ops = patch.ops ?: return null
        val payload = envelope.payload ?: return null
        val document = payload["document"] as? JsonObject ?: return null
        val next = apply(document, ops) ?: return null
        return envelope.copy(
            revision = patch.revision,
            payload = JsonObject(payload + ("document" to next)),
            title = patch.title ?: envelope.title,
            fallbackText = patch.fallbackText ?: envelope.fallbackText,
            updatedAt = patch.updatedAt ?: envelope.updatedAt,
            status = patch.status ?: envelope.status,
            actions = patch.actions ?: envelope.actions,
        )
    }

    /** `ui.canvas.apply` params. */
    fun applyParams(sessionId: String?, surfaceId: String, baseRevision: Int, requestId: String, ops: JsonArray) = buildJsonObject {
        sessionId?.let { put("session_id", it) }
        put("surface_id", surfaceId); put("base_revision", baseRevision); put("request_id", requestId); put("ops", ops)
    }
}

// ---------------------------------------------------------------- Vega-Lite

/** One Vega-Lite view as the gateway sent it: the Hermes wrapper `{provenance, unit, as_of, spec}`. */
data class VegaLitePayload(val provenance: String, val unit: String, val asOf: String, val spec: JsonObject, val raw: JsonObject) {
    /** Width over height: the spec's own size, else [fallback], else 3:2; kept between 0.75 and 3. */
    fun aspect(fallback: Double? = null): Double {
        val w = spec["width"].num(); val h = spec["height"].num()
        val own = if (w != null && h != null && w > 0 && h > 0) w / h else null
        return (own ?: fallback ?: 1.5).coerceIn(0.75, 3.0)
    }

    companion object {
        private val provenances = setOf("measured", "estimated", "illustrative")

        fun parse(raw: JsonObject?): VegaLitePayload? {
            raw ?: return null
            val provenance = raw["provenance"].str()?.takeIf { it in provenances } ?: return null
            val unit = raw["unit"].str()?.takeIf { it.isNotEmpty() && it.length <= 24 } ?: return null
            val asOf = raw["as_of"].str()?.takeIf { it.isNotEmpty() && it.length <= 40 } ?: return null
            val spec = raw["spec"] as? JsonObject ?: return null
            return VegaLitePayload(provenance, unit, asOf, spec, raw)
        }

        /** The page's `render` message. */
        fun renderMessage(surfaceId: String, revision: Int, payload: JsonObject, theme: JsonObject, poster: Boolean) = buildJsonObject {
            put("type", "render")
            put("surface_id", surfaceId)
            put("revision", revision)
            put("mode", if (poster) "poster" else "live")
            put("payload", payload)
            put("theme", theme)
        }
    }
}

// ---------------------------------------------------------------- MockStudio

/** The `mock` payload: a sanitized node tree and rule list, never markup. */
data class MockPayload(val pack: String, val tree: JsonArray, val rules: JsonArray, val targets: List<String>) {
    companion object {
        val PACKS = listOf("android-m3e", "ios-26", "macos-26", "web-saas")
        val STATES = listOf("populated", "loading", "empty", "error")

        fun parse(raw: JsonObject?): MockPayload? {
            raw ?: return null
            val pack = raw["pack"].str()?.takeIf { it in PACKS } ?: return null
            val tree = raw["tree"] as? JsonArray ?: return null
            val rules = when (val r = raw["rules"]) {
                null, is JsonNull -> JsonArray(emptyList())
                is JsonArray -> r
                else -> return null
            }
            val targets = (raw["targets"] as? JsonArray)?.mapNotNull { it.str()?.takeIf { t -> t in PACKS } }.orEmpty().ifEmpty { listOf(pack) }
            return MockPayload(pack, tree, rules, targets)
        }

        /** The page's `render` message. [reducedMotion] is the system setting unless the caller says otherwise. */
        fun renderMessage(
            surfaceId: String, revision: Int, payload: MockPayload, pack: String, state: String, widthClass: String, dark: Boolean, accent: JsonObject?,
            reducedMotion: Boolean = ReducedMotion.enabled,
        ) = buildJsonObject {
            put("type", "render")
            put("surface_id", surfaceId)
            put("revision", revision)
            put("tree", payload.tree)
            put("rules", payload.rules)
            put("view", buildJsonObject { put("pack", pack); put("state", state); put("width_class", widthClass); put("theme", if (dark) "dark" else "light") })
            accent?.let { put("accent", it) }
            put("reduced_motion", reducedMotion)
        }
    }
}

// ---------------------------------------------------------------- MCP Apps

object McpAppRpc {
    const val RESOURCE = "ui.mcp.resource"
    const val MESSAGE = "ui.mcp.message"
    const val HOSTS = "ui.mcp.hosts"
    const val OPEN_ON_DESKTOP = "ui.mcp.open_on_desktop"
    const val UNKNOWN_SURFACE = 4004
    const val NO_DESKTOP_HOST = 4090
}

/** The replay record an `mcp_app` surface carries as its payload: never the document. */
data class McpAppRecord(val server: String, val tool: String, val resourceUri: String, val displayMode: String) {
    companion object {
        fun parse(payload: JsonObject?): McpAppRecord? {
            payload ?: return null
            val server = payload["server"].str()?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            val tool = payload["tool"].str() ?: return null
            val uri = payload["resource_uri"].str()?.takeIf { it.startsWith("ui://") } ?: return null
            return McpAppRecord(server, tool, uri, if (payload["display_mode"].str() == "fullscreen") "fullscreen" else "inline")
        }
    }
}

enum class McpResourceStatus { Ok, UpdatedSince, Unavailable, Unsupported;
    companion object {
        fun parse(raw: JsonElement?) = when (raw.str()) {
            "ok" -> Ok
            "updated_since" -> UpdatedSince
            "unavailable" -> Unavailable
            else -> Unsupported
        }
    }
}

/** The answer to `ui.mcp.resource`: the view document, or why the stored text is shown instead. */
data class McpResourceResult(
    val status: McpResourceStatus,
    val fallbackText: String,
    val note: String?,
    val html: String?,
    val csp: Map<String, List<String>>,
    val prefersBorder: Boolean?,
    val displayMode: String?,
) {
    val hostable get() = status == McpResourceStatus.Ok && !html.isNullOrEmpty()

    companion object {
        fun parse(raw: JsonObject): McpResourceResult {
            val cspRaw = raw["csp"] as? JsonObject
            val csp = listOf("connectDomains", "resourceDomains", "frameDomains", "baseUriDomains").associateWith { key ->
                (cspRaw?.get(key) as? JsonArray)?.mapNotNull { it.str()?.takeIf(String::isNotEmpty) }.orEmpty()
            }
            return McpResourceResult(
                status = McpResourceStatus.parse(raw["status"]),
                fallbackText = raw["fallback_text"].str().orEmpty(),
                note = raw["note"].str()?.takeIf { it.isNotBlank() },
                html = raw["html"].str(),
                csp = csp,
                prefersBorder = raw["prefers_border"].bool(),
                displayMode = raw["display_mode"].str(),
            )
        }
    }
}

/** One step the host carries out after posting the reply (`apply`). */
sealed interface McpViewApply {
    data class Deliver(val messages: List<JsonObject>) : McpViewApply
    data class OpenLink(val url: String) : McpViewApply
    data class Resize(val width: Double?, val height: Double?) : McpViewApply
    data class DisplayMode(val mode: String) : McpViewApply

    companion object {
        fun parse(raw: JsonElement?): McpViewApply? {
            val o = raw as? JsonObject ?: return null
            return when (o["kind"].str()) {
                "deliver" -> Deliver((o["messages"] as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty())
                "open_link" -> o["url"].str()?.let { OpenLink(it) }
                "resize" -> Resize(o["width"].num(), o["height"].num())
                "display_mode" -> o["mode"].str()?.let { DisplayMode(it) }
                else -> null
            }
        }
    }
}

/** The mediator's decision for one view message (`ui.mcp.message`). */
data class McpViewDecision(val decision: String, val reason: String?, val reply: JsonObject?, val apply: McpViewApply?) {
    companion object {
        fun parse(raw: JsonObject) = McpViewDecision(
            decision = raw["decision"].str() ?: "dropped",
            reason = raw["reason"].str(),
            reply = raw["reply"] as? JsonObject,
            apply = McpViewApply.parse(raw["apply"]),
        )

        fun messageParams(sessionId: String?, surfaceId: String, message: JsonObject, gestureAgeMs: Long?, hostContext: JsonObject) = buildJsonObject {
            sessionId?.let { put("session_id", it) }
            put("surface_id", surfaceId)
            put("message", message)
            if (gestureAgeMs != null) put("gesture_age_ms", gestureAgeMs) else put("gesture_age_ms", JsonNull)
            put("host_context", hostContext)
        }
    }
}

/** Parses a view message the host page passed on; null when it is not a JSON object. */
fun parseViewMessage(text: String): JsonObject? = runCatching { HermesJson.parseToJsonElement(text) as? JsonObject }.getOrNull()

internal fun stringsArray(list: List<String>) = buildJsonArray { list.forEach { add(JsonPrimitive(it)) } }
