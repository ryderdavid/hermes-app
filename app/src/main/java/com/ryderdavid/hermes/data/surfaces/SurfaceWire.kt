package com.ryderdavid.hermes.data.surfaces

import com.ryderdavid.hermes.core.json.HermesJson
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/*
 * Wire shapes of the gateway's UI surface contract (hermes-agent
 * `docs/ui-surfaces.md`), from Flutter `lib/core/surfaces/surface_wire.dart`.
 * Every field name the app reads from, or sends to, the gateway for
 * surfaces lives here. Nothing here touches Android.
 */

object SurfaceRpc {
    const val GET = "ui.surface.get"
    const val LIST = "ui.surface.list"
    const val ACTION = "ui.surface.action"
}

/** Capability keys in `session.info.capabilities`. */
object SurfaceCapabilityKey {
    const val SURFACES = "ui.surfaces"
    const val A2UI = "ui.a2ui"
    const val ASK = "ui.ask"
    const val STREAM = "ui.surface.stream"
}

object SurfaceRendererId {
    const val A2UI = "a2ui"
    const val CANVAS = "canvas"
    const val MOCK = "mock"
    const val VEGA_LITE = "vega_lite"
    const val MCP_APP = "mcp_app"
}

const val HERMES_CATALOG_ID = "https://github.com/ryderdavid/hermes-agent/a2ui/catalogs/hermes/v1.1/catalog.json"
const val HERMES_CATALOG_V1_ID = "https://github.com/ryderdavid/hermes-agent/a2ui/catalogs/hermes/v1/catalog.json"
val HERMES_CATALOG_IDS = listOf(HERMES_CATALOG_ID, HERMES_CATALOG_V1_ID)

/** What this build tells the gateway it can draw (`client.capabilities.surfaces`). */
object SurfaceClientCapabilities {
    const val SCHEMA = 1
    const val MAX_PAYLOAD_BYTES = 262144
    val A2UI_VERSIONS = listOf("1.0")
    val MOCK_PACK_VERSIONS = mapOf(
        "android-m3e" to "1+1b70c32af1",
        "ios-26" to "1+98e1ccd98f",
        "macos-26" to "1+427e66f2c9",
        "web-saas" to "1+734f43ad1a",
    )

    /**
     * The `surfaces` value. [mcpAppServers] are the MCP servers the owner
     * opted in on this phone; with none, no MCP App host is advertised.
     */
    fun advertisement(mcpAppServers: Collection<String> = emptyList()): JsonObject = buildJsonObject {
        put("schema", SCHEMA)
        put("renderers", buildJsonObject {
            put(SurfaceRendererId.A2UI, buildJsonObject {
                put("versions", strings(A2UI_VERSIONS))
                put("catalogs", strings(HERMES_CATALOG_IDS))
            })
            put(SurfaceRendererId.CANVAS, buildJsonObject { put("versions", strings(listOf("1"))) })
            put(SurfaceRendererId.MOCK, buildJsonObject {
                put("versions", strings(listOf("1")))
                put("packs", buildJsonObject { MOCK_PACK_VERSIONS.forEach { (k, v) -> put(k, v) } })
            })
            put(SurfaceRendererId.VEGA_LITE, buildJsonObject { put("versions", strings(listOf("5"))) })
            val servers = mcpAppServers.map { it.trim() }.filter { it.isNotEmpty() }.toSortedSet()
            if (servers.isNotEmpty()) {
                put(SurfaceRendererId.MCP_APP, buildJsonObject {
                    put("versions", strings(listOf("1")))
                    put("servers", strings(servers.toList()))
                })
            }
        })
        put("max_payload_bytes", MAX_PAYLOAD_BYTES)
        put("capabilities", strings(listOf(SurfaceCapabilityKey.STREAM)))
    }

    private fun strings(list: List<String>) = buildJsonArray { list.forEach { add(JsonPrimitive(it)) } }
}

object SurfaceEventType {
    const val PREFIX = "ui.surface."
    const val SNAPSHOT = "ui.surface.snapshot"
    const val PATCH = "ui.surface.patch"
    const val STATUS = "ui.surface.status"
    const val REMOVED = "ui.surface.removed"
    const val STREAM = "ui.surface.stream"
    const val STREAM_ABORT = "ui.surface.stream_abort"

    /** Other `ui.*` events the chat routes to its surfaces. */
    const val CANVAS_FACTS = "ui.canvas.facts"
    const val CANVAS_HINT = "ui.canvas.hint"

    fun isSurfaceEvent(type: String) = type.startsWith(PREFIX)

    /** Every event type a chat hands to its surface store. */
    fun isRouted(type: String) = isSurfaceEvent(type) || type == CANVAS_FACTS || type == CANVAS_HINT
}

object SurfaceDisplayKind {
    const val UI_SURFACE = "ui_surface"
    const val HIDDEN = "hidden"
}

/** The text of the hidden user turn a follow-up action becomes. */
object SurfaceFollowUpText {
    const val HEADER = "[surface action]"

    fun isHiddenRow(displayKind: String?, text: String): Boolean =
        displayKind == SurfaceDisplayKind.HIDDEN ||
            (displayKind.isNullOrEmpty() && text.startsWith("$HEADER\nsurface: "))
}

enum class SurfaceStatus(val wire: String) {
    Streaming("streaming"),
    Ready("ready"),
    Waiting("waiting"),
    Answered("answered"),
    Error("error"),
    Removed("removed"),
    Unknown("");

    /** The surface takes no action in this state. */
    val isClosed: Boolean get() = this == Removed || this == Error || this == Answered || this == Unknown

    companion object {
        fun parse(raw: JsonElement?): SurfaceStatus {
            val s = raw.str() ?: return Unknown
            return entries.firstOrNull { it != Unknown && it.wire == s } ?: Unknown
        }
    }
}

// ---- lenient readers that follow the Dart type checks exactly ----

internal fun JsonElement?.str(): String? = (this as? JsonPrimitive)?.takeIf { it.isString }?.content
internal fun JsonElement?.nonEmpty(): String? = str()?.takeIf { it.isNotEmpty() }
internal fun JsonElement?.int(): Long? = (this as? JsonPrimitive)?.takeIf { !it.isString && !it.content.contains('.') && !it.content.contains('e', true) }?.longOrNull
internal fun JsonElement?.revision(): Int? = int()?.takeIf { it >= 1 && it <= Int.MAX_VALUE }?.toInt()
internal fun JsonElement?.num(): Double? = (this as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull?.takeIf { it.isFinite() }
internal fun JsonElement?.bool(): Boolean? = (this as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull
internal fun JsonElement?.stringList(): List<String>? {
    if (this == null || this is JsonNull) return emptyList()
    val arr = this as? JsonArray ?: return null
    return arr.map { it.str() ?: return null }
}

/** A list of whole JSON objects, or null when any element is not one. */
internal fun JsonElement?.objectList(): List<JsonObject>? {
    val arr = this as? JsonArray ?: return null
    return arr.map { it as? JsonObject ?: return null }
}

enum class SurfaceSizeBlockKind { Text, Rows, Chart, Diagram, Table, Control, Media }

data class SurfaceSizeBlock(val kind: SurfaceSizeBlockKind, val amount: Int = 0, val aspect: Double? = null)

/** The structural `size_hint` of an `a2ui` surface: the blocks it stacks, never pixels. */
data class SurfaceSizeHint(val blocks: List<SurfaceSizeBlock>) {
    companion object {
        const val VERSION = 1
        const val MAX_BLOCKS = 64

        fun parse(raw: JsonElement?): SurfaceSizeHint? {
            val map = raw as? JsonObject ?: return null
            if (map["v"].int() != VERSION.toLong()) return null
            val rawBlocks = map["blocks"] as? JsonArray ?: return null
            val blocks = rawBlocks.take(MAX_BLOCKS).mapNotNull { item ->
                val block = item as? JsonObject ?: return@mapNotNull null
                val kind = SurfaceSizeBlockKind.entries.firstOrNull { it.name.lowercase() == block["kind"].str() } ?: return@mapNotNull null
                when (kind) {
                    SurfaceSizeBlockKind.Text, SurfaceSizeBlockKind.Rows, SurfaceSizeBlockKind.Table, SurfaceSizeBlockKind.Control -> {
                        val amount = block[if (kind == SurfaceSizeBlockKind.Text) "lines" else "count"].int()
                        if (amount == null || amount < 0 || amount > 100000) null else SurfaceSizeBlock(kind, amount = amount.toInt())
                    }
                    SurfaceSizeBlockKind.Chart, SurfaceSizeBlockKind.Diagram -> {
                        val aspect = block["aspect"].num()
                        if (aspect == null || aspect <= 0) null else SurfaceSizeBlock(kind, aspect = aspect)
                    }
                    SurfaceSizeBlockKind.Media -> SurfaceSizeBlock(kind)
                }
            }
            return if (blocks.isEmpty()) null else SurfaceSizeHint(blocks)
        }
    }
}

/** One surface at one revision. */
data class SurfaceEnvelope(
    val surfaceId: String,
    val name: String,
    val renderer: String,
    val rendererVersion: String,
    val revision: Int,
    val title: String,
    val fallbackText: String,
    val status: SurfaceStatus,
    val catalogId: String? = null,
    val actions: List<String> = emptyList(),
    /** Null for an envelope from `ui.surface.list` or a history row: the payload has to be read. */
    val payload: JsonObject? = null,
    val messageId: String? = null,
    val createdAt: String? = null,
    val updatedAt: String? = null,
    val statusReason: String? = null,
    val sizeHint: SurfaceSizeHint? = null,
) {
    val hasPayload: Boolean get() = payload != null

    /** The complete A2UI message list of an `a2ui` payload, or null. */
    val a2uiMessages: List<JsonObject>? get() = payload?.get("messages").objectList()

    fun withoutPayload() = copy(payload = null)

    /** A copy with a new status; a reason belongs to the status it came with. */
    fun withStatus(next: SurfaceStatus, revision: Int = this.revision) =
        copy(status = next, revision = revision, statusReason = if (next == status) statusReason else null)

    companion object {
        fun parse(raw: JsonElement?): SurfaceEnvelope? {
            val map = raw as? JsonObject ?: return null
            if (map["schema"].int() != SurfaceClientCapabilities.SCHEMA.toLong()) return null
            val surfaceId = map["surface_id"].nonEmpty() ?: return null
            val renderer = map["renderer"].nonEmpty() ?: return null
            val rendererVersion = map["renderer_version"].nonEmpty() ?: return null
            val revision = map["revision"].revision() ?: return null
            val rawFallback = map["fallback_text"]
            val fallback = if (rawFallback == null || rawFallback is JsonNull) "" else rawFallback.str() ?: return null
            val title = map["title"].str() ?: return null
            val rawName = map["name"]
            val name = if (rawName == null || rawName is JsonNull) "" else rawName.str() ?: return null
            val actions = map["actions"].stringList() ?: return null
            val rawPayload = map["payload"]
            val payload = when (rawPayload) {
                null, is JsonNull -> null
                is JsonObject -> rawPayload
                else -> return null
            }
            val messageId = (map["message_id"] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content
            val reason = (map["status_reason"] ?: map["reason"]).str()?.takeIf { it.isNotEmpty() && it.length <= 64 }
            return SurfaceEnvelope(
                surfaceId = surfaceId,
                name = name,
                renderer = renderer,
                rendererVersion = rendererVersion,
                revision = revision,
                title = title,
                fallbackText = fallback,
                status = SurfaceStatus.parse(map["status"]),
                catalogId = map["catalog_id"].nonEmpty(),
                actions = actions,
                payload = payload,
                messageId = messageId,
                createdAt = map["created_at"].nonEmpty(),
                updatedAt = map["updated_at"].nonEmpty(),
                statusReason = reason,
                sizeHint = SurfaceSizeHint.parse(map["size_hint"]),
            )
        }
    }
}

/** The `display_metadata` of a `ui_surface` history row: enough to draw the title and fallback. */
data class SurfaceRowAnnotation(
    val surfaceId: String,
    val name: String,
    val renderer: String,
    val revision: Int?,
    val title: String,
    val status: SurfaceStatus,
    val fallbackText: String,
) {
    companion object {
        fun ofRow(row: JsonObject): SurfaceRowAnnotation? {
            if (row["display_kind"].str() != SurfaceDisplayKind.UI_SURFACE) return null
            val metadata = when (val m = row["display_metadata"]) {
                is JsonObject -> m
                is JsonPrimitive -> if (m.isString) runCatching { HermesJson.parseToJsonElement(m.content) as? JsonObject }.getOrNull() else null
                else -> null
            } ?: return null
            val surfaceId = metadata["surface_id"].nonEmpty() ?: return null
            fun text(key: String) = metadata[key].str().orEmpty()
            return SurfaceRowAnnotation(
                surfaceId = surfaceId,
                name = text("name"),
                renderer = text("renderer"),
                revision = metadata["revision"].revision(),
                title = text("title"),
                status = SurfaceStatus.parse(metadata["status"]),
                fallbackText = text("fallback_text"),
            )
        }
    }
}

/** One `ui.surface.*` event. */
sealed interface SurfaceEvent {
    val surfaceId: String?

    data class Snapshot(val surface: SurfaceEnvelope) : SurfaceEvent {
        override val surfaceId get() = surface.surfaceId
    }

    data class Patch(
        override val surfaceId: String,
        val baseRevision: Int,
        val revision: Int,
        val messages: List<JsonObject>,
        /** canvas: the document operations of a canvas patch; null for an A2UI patch. */
        val ops: List<JsonObject>? = null,
        val status: SurfaceStatus? = null,
        val actions: List<String>? = null,
        val updatedAt: String? = null,
        val title: String? = null,
        val fallbackText: String? = null,
    ) : SurfaceEvent

    data class Status(
        override val surfaceId: String,
        val revision: Int,
        val status: SurfaceStatus,
        val reason: String? = null,
        val answer: JsonObject? = null,
    ) : SurfaceEvent

    data class Removed(override val surfaceId: String, val revision: Int) : SurfaceEvent

    /** A provisional part of the pending revision of a card still being written. */
    data class Stream(
        override val surfaceId: String,
        val revision: Int,
        val seq: Int,
        val messages: List<JsonObject>,
        val sizeHint: SurfaceSizeHint? = null,
    ) : SurfaceEvent

    data class StreamAbort(override val surfaceId: String, val revision: Int, val reason: String) : SurfaceEvent {
        /** The card could not be finished: the place it held says so. */
        val isFailure get() = reason == "invalid" || reason == "error"
    }

    /** A streamed part that could not be read: dropped, never repaired. */
    data class StreamIgnored(val type: String, override val surfaceId: String?) : SurfaceEvent

    /** An event this build cannot apply: repaired with a read. */
    data class Unknown(val type: String, override val surfaceId: String?) : SurfaceEvent

    companion object {
        /** Reads an event whose type starts with `ui.surface.`; null for any other type. */
        fun parse(type: String, data: JsonObject): SurfaceEvent? {
            if (!SurfaceEventType.isSurfaceEvent(type)) return null
            val surfaceId = data["surface_id"].nonEmpty()
            val revision = data["revision"].revision()
            when (type) {
                SurfaceEventType.SNAPSHOT -> {
                    SurfaceEnvelope.parse(data["surface"])?.let { return Snapshot(it) }
                    return Unknown(type, (data["surface"] as? JsonObject)?.get("surface_id").nonEmpty())
                }
                SurfaceEventType.PATCH -> {
                    val base = data["base_revision"].int()
                    val ops = if ("ops" in data) data["ops"].objectList() else null
                    val messages = if (ops != null && "messages" !in data) emptyList() else data["messages"].objectList()
                    val actions = if ("actions" in data) data["actions"].stringList() else null
                    if (surfaceId != null && revision != null && base != null && messages != null && !("actions" in data && actions == null)) {
                        return Patch(
                            surfaceId = surfaceId,
                            baseRevision = base.toInt(),
                            revision = revision,
                            messages = messages,
                            ops = ops,
                            status = if ("status" in data) SurfaceStatus.parse(data["status"]) else null,
                            actions = actions,
                            updatedAt = data["updated_at"].nonEmpty(),
                            title = data["title"].str(),
                            fallbackText = data["fallback_text"].nonEmpty(),
                        )
                    }
                }
                SurfaceEventType.STATUS -> if (surfaceId != null && revision != null) {
                    return Status(surfaceId, revision, SurfaceStatus.parse(data["status"]), data["reason"].nonEmpty(), data["answer"] as? JsonObject)
                }
                SurfaceEventType.REMOVED -> if (surfaceId != null && revision != null) return Removed(surfaceId, revision)
                SurfaceEventType.STREAM -> {
                    val seq = data["seq"].int()
                    val messages = data["messages"].objectList()
                    if (surfaceId == null || revision == null || seq == null || seq < 0 || messages == null) {
                        return StreamIgnored(type, surfaceId)
                    }
                    return Stream(surfaceId, revision, seq.toInt(), messages, SurfaceSizeHint.parse(data["size_hint"]))
                }
                SurfaceEventType.STREAM_ABORT -> {
                    if (surfaceId == null || revision == null) return StreamIgnored(type, surfaceId)
                    return StreamAbort(surfaceId, revision, data["reason"].str().orEmpty())
                }
            }
            return Unknown(type, surfaceId)
        }
    }
}

/** What a form was answered with: `payload.answer` of an `answered` surface. */
data class SurfaceAnswer(val action: String, val context: JsonObject) {
    companion object {
        fun ofPayload(payload: JsonObject?): SurfaceAnswer? {
            val raw = payload?.get("answer") as? JsonObject ?: return null
            val action = raw["action"].nonEmpty() ?: return null
            return SurfaceAnswer(action, raw["context"] as? JsonObject ?: JsonObject(emptyMap()))
        }
    }
}

/** Who a card's content came from, when Hermes drew it from an MCP tool: `payload.source`. */
data class SurfaceSource(val server: String, val label: String, val tool: String?, val via: String?) {
    companion object {
        fun ofPayload(payload: JsonObject?): SurfaceSource? {
            val raw = payload?.get("source") as? JsonObject ?: return null
            if (raw["kind"].str() != "mcp") return null
            val server = raw["server"].nonEmpty()?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            val label = raw["label"].nonEmpty()?.trim()?.takeIf { it.isNotEmpty() } ?: server
            return SurfaceSource(server, label, raw["tool"].nonEmpty(), raw["via"].nonEmpty())
        }
    }
}

/** Result of `ui.surface.list`. */
data class SurfaceListResult(val surfaces: List<SurfaceEnvelope>, val openAsks: List<String>) {
    companion object {
        fun parse(result: JsonObject) = SurfaceListResult(
            surfaces = (result["surfaces"] as? JsonArray)?.mapNotNull { SurfaceEnvelope.parse(it) }.orEmpty(),
            openAsks = result["open_asks"].stringList().orEmpty(),
        )
    }
}

/** `ui.surface.action` params and limits. */
object SurfaceActionWire {
    const val MAX_CONTEXT_BYTES = 16384

    fun params(sessionId: String?, surfaceId: String, revision: Int, action: String, requestId: String, context: JsonObject) = buildJsonObject {
        sessionId?.let { put("session_id", it) }
        put("surface_id", surfaceId)
        put("revision", revision)
        put("action", action)
        put("request_id", requestId)
        put("context", context)
    }
}

data class SurfaceActionResult(val kind: String, val revision: Int?, val turnId: String?, val queued: Boolean?) {
    val isFollowUp get() = kind == "follow_up"
    val isAnswer get() = kind == "answer"

    companion object {
        fun parse(result: JsonObject) = SurfaceActionResult(
            kind = result["kind"].str().orEmpty(),
            revision = result["revision"].revision(),
            turnId = result["turn_id"].str()?.takeIf { it.isNotEmpty() && it.length <= 200 },
            queued = result["queued"].bool(),
        )
    }
}

enum class SurfaceRefusalReason(val wire: String) {
    UnknownSurface("unknown_surface"),
    StaleRevision("stale_revision"),
    UnknownAction("unknown_action"),
    TooLarge("too_large"),
    NotActionable("not_actionable"),
    Busy("busy"),
    UnknownElement("unknown_element"),
    Other("");

    /** What the card says when an action is refused. */
    val message: String
        get() = when (this) {
            UnknownSurface -> "This card is no longer on the server"
            StaleRevision -> "The card changed; try again"
            UnknownAction -> "The card doesn't offer that action"
            TooLarge -> "What you entered is too long"
            NotActionable -> "This card no longer takes answers"
            Busy -> "Hermes is busy; try again in a moment"
            UnknownElement -> "That element is no longer on the canvas"
            Other -> "The action didn't go through"
        }

    companion object {
        fun parse(raw: String?) = entries.firstOrNull { it != Other && it.wire == raw } ?: Other
    }
}
