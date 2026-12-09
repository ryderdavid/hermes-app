package com.ryderdavid.hermes.ui.webhost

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
import java.security.SecureRandom
import java.util.Base64

/**
 * The bridge protocol between the app and a bundled (T1) page, as fixed in
 * the canvas contract section 4 (Flutter
 * `lib/core/trusted_host/trusted_host_messages.dart`). Pure Kotlin.
 */
object HostProtocol {
    const val VERSION = 1

    /** The largest message either side accepts, in UTF-8 bytes. */
    const val MAX_MESSAGE_BYTES = 524288

    private val random = SecureRandom()

    /** A document's channel: 256 random bits, base64url without padding. */
    fun newChannelId(): String {
        val bytes = ByteArray(32).also(random::nextBytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    fun withinLimit(text: String): Boolean {
        if (text.length > MAX_MESSAGE_BYTES) return false
        if (text.length * 3 <= MAX_MESSAGE_BYTES) return true
        return text.toByteArray(Charsets.UTF_8).size <= MAX_MESSAGE_BYTES
    }

    /** [message] with `v` and `channel` set, as JSON text; null when it has no type or is too large. */
    fun encode(channelId: String, message: JsonObject): String? {
        if ((message["type"] as? JsonPrimitive)?.isString != true) return null
        val full = JsonObject(message + mapOf("v" to JsonPrimitive(VERSION), "channel" to JsonPrimitive(channelId)))
        val text = HermesJson.encodeToString(JsonObject.serializer(), full)
        return if (withinLimit(text)) text else null
    }
}

enum class HostDropReason { Oversize, Malformed, Version, Channel, UnknownType, Schema, Native }

/** A message from the page that passed every check. [fields] holds only what the contract defines. */
data class HostMessage(val type: String, val fields: JsonObject)

/** The message types one bundled page may send, and the fields of each. */
interface PageProtocol {
    val pageTypes: List<String>

    /** The checked fields of [type], or null when one is missing or has the wrong shape. */
    fun fields(type: String, m: JsonObject): JsonObject?
}

/**
 * Checks messages from a page: a JSON object within the size limit, `v` 1,
 * this document's channel, a known type and every field of that type with
 * the right shape. Unknown fields are removed.
 */
class HostMessageValidator(private val channelId: String, private val protocol: PageProtocol) {
    val dropped = mutableMapOf<HostDropReason, Int>()

    fun noteNativeDrop() = drop(HostDropReason.Native)

    fun validate(raw: String): HostMessage? {
        if (!HostProtocol.withinLimit(raw)) return drop(HostDropReason.Oversize)
        val decoded = runCatching { HermesJson.parseToJsonElement(raw) }.getOrNull() as? JsonObject
            ?: return drop(HostDropReason.Malformed)
        val v = decoded["v"] as? JsonPrimitive
        if (v == null || v.isString || v.content != HostProtocol.VERSION.toString()) return drop(HostDropReason.Version)
        val channel = decoded["channel"] as? JsonPrimitive
        if (channel == null || !channel.isString || channel.content != channelId) return drop(HostDropReason.Channel)
        val type = (decoded["type"] as? JsonPrimitive)?.takeIf { it.isString }?.content
        if (type == null || type !in protocol.pageTypes) return drop(HostDropReason.UnknownType)
        val fields = protocol.fields(type, decoded) ?: return drop(HostDropReason.Schema)
        return HostMessage(type, fields)
    }

    private fun drop(reason: HostDropReason): HostMessage? {
        dropped[reason] = (dropped[reason] ?: 0) + 1
        return null
    }
}

// Small typed readers for the protocols below.
internal fun JsonElement?.textOrNull(): String? = (this as? JsonPrimitive)?.takeIf { it.isString }?.content
internal fun JsonElement?.intOrNull(): Long? = (this as? JsonPrimitive)?.takeIf { !it.isString && !it.content.contains('.') }?.longOrNull
internal fun JsonElement?.numberOrNull(): Double? = (this as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull?.takeIf { it.isFinite() }
internal fun JsonElement?.boolOrNull(): Boolean? = (this as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull
private fun short(v: JsonElement?): String? = v.textOrNull()?.takeIf { it.isNotEmpty() && it.length <= 128 }
private fun id(v: JsonElement?): String? = v.textOrNull()?.takeIf { it.isNotEmpty() && it.length <= 256 }

/** The canvas page's messages (canvas contract section 4). */
object CanvasPageProtocol : PageProtocol {
    override val pageTypes = listOf("ready", "ops", "selection", "action", "viewport", "export_result", "ref_options_request", "ui_state", "error")
    private val actionNames = setOf("open_ref", "start_thread", "ask_about")
    private val opNames = setOf("create", "update", "delete", "connect", "select", "set_viewport")

    override fun fields(type: String, m: JsonObject): JsonObject? = when (type) {
        "ready" -> {
            val engine = short(m["engine"]); val version = short(m["engine_version"])
            if (engine == null || version == null) null else buildJsonObject { put("engine", engine); put("engine_version", version) }
        }
        "ops" -> {
            val ops = m["ops"] as? JsonArray
            val seq = m["local_seq"].intOrNull(); val base = m["base_revision"].intOrNull()
            val opsOk = ops != null && ops.isNotEmpty() && ops.all { (it as? JsonObject)?.get("op").textOrNull() in opNames }
            if (!opsOk || seq == null || seq < 0 || base == null || base < 0) null
            else buildJsonObject { put("ops", ops!!); put("local_seq", seq); put("base_revision", base) }
        }
        "selection" -> {
            val ids = m["ids"] as? JsonArray; val labels = m["labels"] as? JsonArray
            if (ids == null || labels == null || ids.size != labels.size) null
            else if (!ids.all { id(it) != null } || !labels.all { it.textOrNull() != null }) null
            else buildJsonObject { put("ids", ids); put("labels", labels) }
        }
        "action" -> {
            val name = m["name"].textOrNull(); val element = id(m["element_id"])
            if (name !in actionNames || element == null) null else buildJsonObject { put("name", name); put("element_id", element) }
        }
        "viewport" -> {
            val x = m["x"].numberOrNull(); val y = m["y"].numberOrNull(); val zoom = m["zoom"].numberOrNull()
            if (x == null || y == null || zoom == null || zoom <= 0) null else buildJsonObject { put("x", x); put("y", y); put("zoom", zoom) }
        }
        "export_result" -> {
            val rid = short(m["id"]); val png = m["png_data_url"].textOrNull()
            if (rid == null || png == null || !png.startsWith("data:image/png;base64,")) null
            else buildJsonObject { put("id", rid); put("png_data_url", png) }
        }
        "ref_options_request" -> short(m["id"])?.let { buildJsonObject { put("id", it) } }
        "ui_state" -> m["dialog"].boolOrNull()?.let { d -> buildJsonObject { put("dialog", d) } }
        "error" -> m["message"].textOrNull()?.let { buildJsonObject { put("message", it) } }
        else -> null
    }
}

/** The Vega-Lite page's messages (`web/vega_lite/CONTRACT.md` section 3). */
object VegaLitePageProtocol : PageProtocol {
    override val pageTypes = listOf("ready", "rendered", "error")

    override fun fields(type: String, m: JsonObject): JsonObject? = when (type) {
        "ready" -> {
            val version = short(m["engine_version"])
            if (m["engine"].textOrNull() != "vega_lite" || version == null) null
            else buildJsonObject { put("engine", "vega_lite"); put("engine_version", version) }
        }
        "rendered" -> {
            val surface = short(m["surface_id"]); val revision = m["revision"].intOrNull()
            val width = m["width"].intOrNull(); val height = m["height"].intOrNull()
            if (surface == null || revision == null || revision < 1 || width == null || height == null || width < 0 || height < 0) null
            else buildJsonObject { put("surface_id", surface); put("revision", revision); put("width", width); put("height", height) }
        }
        "error" -> {
            val message = short(m["message"]); val surfaceRaw = m["surface_id"]
            val surface = if (surfaceRaw == null || surfaceRaw is JsonNull) null else short(surfaceRaw) ?: return null
            if (message == null) null else buildJsonObject { put("message", message); surface?.let { put("surface_id", it) } }
        }
        else -> null
    }
}

/** The MockStudio page's messages (`web/mock_studio/CONTRACT.md`). */
object MockStudioPageProtocol : PageProtocol {
    override val pageTypes = listOf("ready", "rendered", "pick", "error")
    private val mid = Regex("^[a-z][a-z0-9_-]{0,47}$")

    override fun fields(type: String, m: JsonObject): JsonObject? = when (type) {
        "ready" -> {
            val version = short(m["engine_version"])
            if (m["engine"].textOrNull() != "mock_studio" || version == null) null
            else buildJsonObject { put("engine", "mock_studio"); put("engine_version", version) }
        }
        "rendered" -> {
            val surface = short(m["surface_id"]); val revision = m["revision"].intOrNull()
            val path = m["path"].textOrNull(); val parts = m["parts"] as? JsonArray
            if (surface == null || revision == null || revision < 1 || (path != "adopted" && path != "inline") || parts == null || parts.size > 400) null
            else {
                val checked = parts.map { p ->
                    val o = p as? JsonObject ?: return null
                    val pm = o["mid"].textOrNull()?.takeIf(mid::matches) ?: return null
                    val label = o["label"].textOrNull()?.takeIf { it.length <= 200 } ?: return null
                    buildJsonObject { put("mid", pm); put("label", label) }
                }
                buildJsonObject {
                    put("surface_id", surface); put("revision", revision); put("path", path)
                    put("parts", buildJsonArray { checked.forEach { add(it) } })
                }
            }
        }
        "pick" -> {
            val surface = short(m["surface_id"]); val pm = m["mid"].textOrNull()?.takeIf(mid::matches)
            val label = m["label"].textOrNull()?.takeIf { it.length <= 200 }
            val box = m["box"] as? JsonObject
            val nums = box?.let { b -> listOf("x", "y", "w", "h").map { b[it].numberOrNull() } }
            if (surface == null || pm == null || label == null || nums == null || nums.any { it == null }) null
            else buildJsonObject { put("surface_id", surface); put("mid", pm); put("label", label); put("box", box) }
        }
        "error" -> short(m["message"])?.let { buildJsonObject { put("message", it) } }
        else -> null
    }
}
