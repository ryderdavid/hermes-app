package com.ryderdavid.hermes.data.surfaces.a2ui

import com.ryderdavid.hermes.data.surfaces.HERMES_CATALOG_IDS
import com.ryderdavid.hermes.data.surfaces.str
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Why an A2UI payload could not be drawn; the card then shows its fallback text. */
class A2uiProblem(val code: String) : Exception(code)

/** One component of a surface: its id, catalog type and its own properties. */
data class A2uiComponent(val id: String, val type: String, val props: JsonObject)

/**
 * An A2UI v1.0 surface rebuilt from its complete message list (the payload
 * of an `a2ui` envelope): the flat component table and the initial data
 * model. Immutable; the card keeps the person's edits to the data model
 * beside it.
 */
data class A2uiDocument(
    val surfaceId: String?,
    val catalogId: String?,
    val components: Map<String, A2uiComponent>,
    val dataModel: JsonElement,
    val deleted: Boolean = false,
) {
    val root: A2uiComponent? get() = components["root"]

    companion object {
        /** The components the Hermes catalog v1.1 defines. Anything else is refused. */
        val CATALOG_COMPONENTS = setOf(
            "Text", "Image", "Icon", "Row", "Column", "List", "Card", "Tabs", "Modal", "Divider",
            "Button", "TextField", "CheckBox", "ChoicePicker", "Slider", "DateTimeInput",
            "Metric", "StatusRow", "Progress", "Badge", "Table", "BarList", "Sparkline", "Chart",
            "Diagram", "Sequence", "OptionCompare", "DecisionCard", "CodeBlock", "FileRef", "Toggle",
        )

        const val MAX_COMPONENTS = 1000

        /**
         * Applies [messages] in order. [expectedSurfaceId] guards against a
         * payload that names another surface. Throws [A2uiProblem] for a
         * message this build cannot read, an unknown catalog or component,
         * or a surface without a root.
         */
        fun build(messages: List<JsonObject>, expectedSurfaceId: String? = null, strict: Boolean = true): A2uiDocument {
            var surfaceId: String? = null
            var catalogId: String? = null
            val components = LinkedHashMap<String, A2uiComponent>()
            var data: JsonElement = JsonObject(emptyMap())
            var deleted = false
            for (message in messages) {
                if (strict && message["version"].str() != "1.0") throw A2uiProblem("unsupported_message_version")
                if (strict && expectedSurfaceId != null) {
                    // Every message in a surface's list is about that surface.
                    val named = message.values.firstNotNullOfOrNull { (it as? JsonObject)?.get("surfaceId").str() }
                    if (named != null && named != expectedSurfaceId) throw A2uiProblem("foreign_surface_id")
                }
                val create = message["createSurface"] as? JsonObject
                val update = message["updateComponents"] as? JsonObject
                val model = message["updateDataModel"] as? JsonObject
                val delete = message["deleteSurface"] as? JsonObject
                when {
                    create != null -> {
                        surfaceId = create["surfaceId"].str()
                        catalogId = create["catalogId"].str()
                        if (catalogId != null && catalogId !in HERMES_CATALOG_IDS && strict) throw A2uiProblem("unknown_catalog")
                        components.clear()
                        (create["components"] as? JsonArray)?.forEach { addComponent(components, it, strict) }
                        data = create["dataModel"] ?: JsonObject(emptyMap())
                        deleted = false
                    }
                    update != null -> (update["components"] as? JsonArray)?.forEach { addComponent(components, it, strict) }
                    model != null -> {
                        val path = model["path"].str() ?: "/"
                        data = if ("value" in model) JsonPointer.set(data, path, model["value"] ?: JsonNull) else JsonPointer.remove(data, path)
                    }
                    // A stored surface is built from the three above; a delete has no place in a payload.
                    delete != null -> if (strict) throw A2uiProblem("unsupported_message") else deleted = true
                    // A message kind this build does not know (a renderer function call, say).
                    else -> if (strict) throw A2uiProblem("unknown_message")
                }
            }
            if (components.size > MAX_COMPONENTS) throw A2uiProblem("too_many_components")
            if (!deleted && "root" !in components && strict) throw A2uiProblem("no_root")
            return A2uiDocument(surfaceId, catalogId, components, data, deleted)
        }

        private fun addComponent(into: MutableMap<String, A2uiComponent>, raw: JsonElement, strict: Boolean) {
            val o = raw as? JsonObject ?: if (strict) throw A2uiProblem("malformed_component") else return
            val id = o["id"].str() ?: if (strict) throw A2uiProblem("malformed_component") else return
            val type = o["component"].str() ?: if (strict) throw A2uiProblem("malformed_component") else return
            if (type !in CATALOG_COMPONENTS && strict) throw A2uiProblem("unknown_component:$type")
            into[id] = A2uiComponent(id, type, o)
        }
    }
}

/** JSON Pointer (RFC 6901) reads and immutable writes over kotlinx JSON. */
object JsonPointer {
    fun segments(path: String): List<String> =
        path.trim('/').takeIf { it.isNotEmpty() }?.split('/')?.map { it.replace("~1", "/").replace("~0", "~") } ?: emptyList()

    /** [path] resolved against [base] when it is relative (template items). */
    fun absolute(path: String, base: String?): String = when {
        path.startsWith("/") -> path
        base.isNullOrEmpty() || base == "/" -> "/$path"
        path.isEmpty() || path == "." -> base
        else -> base.trimEnd('/') + "/" + path
    }

    fun get(root: JsonElement?, path: String): JsonElement? {
        var node = root
        for (segment in segments(path)) {
            node = when (node) {
                is JsonObject -> node[segment]
                is JsonArray -> segment.toIntOrNull()?.let { node.getOrNull(it) }
                else -> return null
            }
        }
        return node
    }

    fun set(root: JsonElement, path: String, value: JsonElement): JsonElement = write(root, segments(path), value)

    fun remove(root: JsonElement, path: String): JsonElement = write(root, segments(path), null)

    private fun write(node: JsonElement?, segments: List<String>, value: JsonElement?): JsonElement {
        if (segments.isEmpty()) return value ?: JsonObject(emptyMap())
        val head = segments.first()
        val rest = segments.drop(1)
        return when (node) {
            is JsonArray -> {
                val index = if (head == "-") node.size else head.toIntOrNull() ?: return node
                val list = node.toMutableList()
                if (rest.isEmpty() && value == null) {
                    if (index in list.indices) list.removeAt(index)
                } else {
                    val child = write(list.getOrNull(index), rest, value)
                    if (index in list.indices) list[index] = child else if (index == list.size) list.add(child) else return node
                }
                JsonArray(list)
            }
            else -> {
                val map = (node as? JsonObject)?.toMutableMap() ?: mutableMapOf()
                if (rest.isEmpty() && value == null) map.remove(head) else map[head] = write(map[head], rest, value)
                JsonObject(map)
            }
        }
    }
}

/** A JSON value as text the way a card shows it. */
fun JsonElement?.displayText(): String = when (this) {
    null, is JsonNull -> ""
    is JsonPrimitive -> if (isString) content else {
        val d = content.toDoubleOrNull()
        if (d != null && d == Math.floor(d) && !content.contains('e', true) && kotlin.math.abs(d) < 1e15) d.toLong().toString() else content
    }
    // A list (e.g. a multi-select's value) reads as words, not JSON.
    is kotlinx.serialization.json.JsonArray -> joinToString(", ") { it.displayText() }
    else -> toString()
}
