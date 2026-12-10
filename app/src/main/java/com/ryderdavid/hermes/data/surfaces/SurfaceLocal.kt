package com.ryderdavid.hermes.data.surfaces

import com.ryderdavid.hermes.data.surfaces.a2ui.DiagramPlacement
import com.ryderdavid.hermes.data.surfaces.a2ui.JsonPointer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

/** The JSON kind of a data-model value: what "the same type" means when a card's revision changes. */
enum class JsonKind {
    Absent, Bool, Number, Text, List, Map;

    companion object {
        fun of(value: JsonElement?): JsonKind = when (value) {
            null, is JsonNull -> Absent
            is JsonArray -> List
            is JsonObject -> Map
            is JsonPrimitive -> if (value.isString) Text else if (value.booleanOrNull != null) Bool else Number
        }
    }
}

/** One value the person set on a card, and the kind the data model held at that path when they did. */
data class SurfaceLocalEdit(val value: JsonElement, val was: JsonKind) {
    /**
     * Whether the edit still belongs on [model]: its key is there with the
     * type it had. A key the model never held carries while it stays absent,
     * or once the model gains it with the type the person entered.
     */
    fun carries(model: JsonElement, path: String): Boolean {
        val now = JsonKind.of(JsonPointer.get(model, path))
        return now == was || (was == JsonKind.Absent && now == JsonKind.of(value))
    }
}

/**
 * What the person did to one card that the gateway does not hold: the
 * values they set (slider, field, toggle, choice), keyed by data-model
 * path, and how they left its view (the open tab, a table's sort, a
 * stepper's step), keyed by [viewKey]. It also holds what the card drew
 * that a new revision should grow from, not replace.
 */
data class SurfaceLocalState(
    val edits: Map<String, SurfaceLocalEdit> = emptyMap(),
    val view: Map<String, String> = emptyMap(),
    /** Where each Diagram's nodes sit, keyed like [view], so a new revision grows from the drawing shown. */
    val diagrams: Map<String, DiagramPlacement> = emptyMap(),
) {
    val isEmpty: Boolean get() = edits.isEmpty() && view.isEmpty() && diagrams.isEmpty()

    /** [model] with the edits that carry laid over it, oldest first: the card's working copy. */
    fun dataOver(model: JsonElement): JsonElement =
        edits.entries.fold(model) { data, (path, edit) -> if (edit.carries(model, path)) JsonPointer.set(data, path, edit.value) else data }

    /** The person set [path] to [value] while the card's own data model was [model]. */
    fun edited(model: JsonElement, path: String, value: JsonElement): SurfaceLocalState =
        copy(edits = (edits - path) + (path to SurfaceLocalEdit(value, JsonKind.of(JsonPointer.get(model, path)))))

    fun viewed(key: String, value: String?): SurfaceLocalState =
        copy(view = if (value == null) view - key else view + (key to value))

    fun placed(key: String, placement: DiagramPlacement): SurfaceLocalState = copy(diagrams = diagrams + (key to placement))

    /**
     * The state a new revision starts from: edits whose key is gone or
     * changed type are dropped for good, and so is the view state of
     * components the new revision no longer has.
     */
    fun rebased(model: JsonElement, componentIds: Set<String>): SurfaceLocalState = copy(
        edits = edits.filter { (path, edit) -> edit.carries(model, path) },
        view = view.filterKeys { componentOf(it) in componentIds },
        diagrams = diagrams.filterKeys { componentOf(it) in componentIds },
    )

    companion object {
        /** The key of one piece of view state: the component it belongs to and which piece. */
        fun viewKey(componentId: String, slot: String): String = "$slot$SEPARATOR$componentId"

        private fun componentOf(key: String): String = key.substringAfter(SEPARATOR)

        private const val SEPARATOR = '\u0000'
    }
}

/**
 * Card values that outlive the composition: a card that scrolls out of the
 * transcript and back, or takes a new revision, shows what the person left.
 * In memory only, and owned by one chat's [SurfaceStore], so nothing passes
 * between chats or servers. The oldest cards are forgotten past [capacity].
 */
class SurfaceLocalStore(private val capacity: Int = 64) {
    private val _states = MutableStateFlow<Map<String, SurfaceLocalState>>(emptyMap())
    val states: StateFlow<Map<String, SurfaceLocalState>> = _states.asStateFlow()

    fun state(surfaceId: String): SurfaceLocalState = _states.value[surfaceId] ?: SurfaceLocalState()

    /** Changes one card's state; the card touched last is the last forgotten. */
    fun update(surfaceId: String, block: (SurfaceLocalState) -> SurfaceLocalState) = _states.update { all ->
        val before = all[surfaceId] ?: SurfaceLocalState()
        val next = block(before)
        when {
            next == before -> all
            next.isEmpty -> all - surfaceId
            else -> ((all - surfaceId) + (surfaceId to next)).let { if (it.size > capacity) it - it.keys.take(it.size - capacity).toSet() else it }
        }
    }

    fun forget(surfaceId: String) = _states.update { it - surfaceId }
}
