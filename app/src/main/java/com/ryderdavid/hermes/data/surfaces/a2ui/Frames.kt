package com.ryderdavid.hermes.data.surfaces.a2ui

import com.ryderdavid.hermes.data.surfaces.str
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/**
 * One step of a walk through a Diagram or a Sequence (`frames`): the ids
 * to look at and a note to read. The reader steps; nothing plays.
 */
data class Frame(val highlight: Set<String>, val note: String) {
    /** A frame that names nothing dims nothing: it shows the whole drawing. */
    val dims: Boolean get() = highlight.isNotEmpty()

    /** Whether the node or actor [id] is in view on this frame. */
    fun shows(id: String?): Boolean = !dims || (id != null && id in highlight)

    /** An edge or a message is in view when the frame names it, or names both its ends. */
    fun showsLink(id: String?, from: String?, to: String?): Boolean =
        !dims || (id != null && id in highlight) || (from != null && to != null && from in highlight && to in highlight)

    companion object {
        /** The most frames a card steps through; more are not read. */
        const val MAX = 12

        /** Reads `frames: [{highlight: [ids], note}]`; anything that is not a frame is skipped. */
        fun parse(raw: JsonElement?): List<Frame> = (raw as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }.take(MAX).map { o ->
            Frame((o["highlight"] as? JsonArray).orEmpty().map { it.displayText() }.filter { it.isNotEmpty() }.toSet(), o["note"].str().orEmpty().trim())
        }

        /** The step the card stands at, from what was kept for it: the first step unless the person moved. */
        fun step(kept: String?, count: Int): Int = (kept?.toIntOrNull() ?: 0).coerceIn(0, (count - 1).coerceAtLeast(0))
    }
}
