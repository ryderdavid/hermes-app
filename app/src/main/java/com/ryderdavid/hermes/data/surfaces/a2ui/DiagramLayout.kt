package com.ryderdavid.hermes.data.surfaces.a2ui

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Where one node of a diagram sits: its layer, and its place across the
 * layer counted in half cells (two apart is one node apart), so a short
 * layer can sit centred under a wide one.
 */
data class DiagramSlot(val layer: Int, val across: Int)

/** The place of every node of one diagram. */
data class DiagramPlacement(val slots: Map<String, DiagramSlot>) {
    /** How many layers the drawing needs, empty ones included. */
    val layers: Int get() = (slots.values.maxOfOrNull { it.layer } ?: -1) + 1

    /** How many half cells across the drawing needs. */
    val span: Int get() = (slots.values.maxOfOrNull { it.across } ?: -2) + 2
}

/**
 * The layered layout of the Diagram component, as a pure function: the
 * placement a diagram had goes in, the placement it has now comes out.
 *
 * A diagram that changes (a new revision adds or removes nodes and edges)
 * keeps what the reader already found: a node that was placed stays where
 * it was, a removed node leaves its place empty, and a new node goes next
 * to the nodes it is linked to, in a free place. Only [place] without a
 * previous placement lays everything out again.
 */
object DiagramLayout {
    /** Ranks of a layered layout: each node one past its deepest predecessor, cycles cut by a pass limit. */
    fun ranks(ids: List<String>, edges: List<Pair<String, String>>): Map<String, Int> {
        val rank = ids.associateWith { 0 }.toMutableMap()
        repeat(ids.size) {
            var changed = false
            for ((a, b) in edges) {
                val ra = rank[a] ?: continue
                val rb = rank[b] ?: continue
                if (a != b && rb < ra + 1 && ra + 1 < ids.size) { rank[b] = ra + 1; changed = true }
            }
            if (!changed) return rank
        }
        return rank
    }

    fun place(ids: List<String>, edges: List<Pair<String, String>>, previous: DiagramPlacement? = null): DiagramPlacement {
        val all = ids.distinct()
        val ranks = ranks(all, edges)
        val kept = previous?.slots?.filterKeys { it in ranks }.orEmpty()
        if (kept.isEmpty()) return fresh(all, ranks)
        val slots = LinkedHashMap(kept)
        // New nodes nearest the top first, so a chain of new nodes hangs from the node it starts at.
        for (id in all.filter { it !in slots }.sortedBy { ranks.getValue(it) }) {
            val before = edges.filter { it.second == id && it.first != id }.mapNotNull { slots[it.first] }
            val after = edges.filter { it.first == id && it.second != id }.mapNotNull { slots[it.second] }
            val layer = when {
                before.isNotEmpty() -> before.maxOf { it.layer } + 1
                after.isNotEmpty() -> (after.minOf { it.layer } - 1).coerceAtLeast(0)
                else -> 0
            }
            val linked = before + after
            val wanted = if (linked.isEmpty()) 0 else linked.map { it.across }.average().roundToInt()
            slots[id] = DiagramSlot(layer, freeNear(wanted, slots.values.filter { it.layer == layer }.map { it.across }))
        }
        return DiagramPlacement(slots)
    }

    /** Every node laid out from nothing: layers by rank, each layer in the order given and centred under the widest. */
    private fun fresh(ids: List<String>, ranks: Map<String, Int>): DiagramPlacement {
        val layers = ids.groupBy { ranks.getValue(it) }.toSortedMap().values.toList()
        val widest = layers.maxOfOrNull { it.size } ?: 0
        val slots = LinkedHashMap<String, DiagramSlot>()
        layers.forEachIndexed { li, layer ->
            layer.forEachIndexed { i, id -> slots[id] = DiagramSlot(li, 2 * i + (widest - layer.size)) }
        }
        return DiagramPlacement(slots)
    }

    /** The free place nearest [wanted] in a layer whose [taken] places each need a whole cell; never left of the first cell. */
    private fun freeNear(wanted: Int, taken: List<Int>): Int {
        fun free(at: Int) = at >= 0 && taken.none { abs(it - at) < 2 }
        var step = 0
        while (true) {
            if (free(wanted + step)) return wanted + step
            if (free(wanted - step)) return wanted - step
            step++
        }
    }
}

/** One node of a diagram written out: its label and the labels of the nodes it links to and from. */
data class DiagramOutlineRow(val id: String, val label: String, val to: List<String>, val from: List<String>) {
    /** "Build. Links to Canary, Scan. Linked from Commit." */
    val spoken: String get() = listOfNotNull(
        label,
        to.takeIf { it.isNotEmpty() }?.let { "Links to ${it.joinToString(", ")}" },
        from.takeIf { it.isNotEmpty() }?.let { "Linked from ${it.joinToString(", ")}" },
    ).joinToString(". ") + "."
}

/**
 * A diagram too large to draw in a card, as a list a person can read:
 * every node in the order given, with its links by label. An undirected
 * edge is listed from both ends.
 */
object DiagramOutline {
    /** Past this many nodes a diagram is listed, not drawn. */
    const val MAX_DRAWN = 40

    data class Edge(val from: String, val to: String, val directed: Boolean = true)

    fun rows(nodes: List<Pair<String, String>>, edges: List<Edge>): List<DiagramOutlineRow> {
        val labels = nodes.toMap()
        val to = LinkedHashMap<String, MutableList<String>>()
        val from = LinkedHashMap<String, MutableList<String>>()
        fun link(a: String, b: String, into: MutableMap<String, MutableList<String>>) {
            val label = labels[b] ?: return
            if (a in labels) into.getOrPut(a) { mutableListOf() }.let { if (label !in it) it += label }
        }
        for (e in edges) {
            link(e.from, e.to, to)
            if (e.directed) link(e.to, e.from, from) else link(e.to, e.from, to)
        }
        return nodes.distinctBy { it.first }.map { (id, label) -> DiagramOutlineRow(id, label, to[id].orEmpty(), from[id].orEmpty()) }
    }

    /** "55 nodes, 62 links". */
    fun counts(nodes: Int, links: Int): String = "$nodes ${if (nodes == 1) "node" else "nodes"}, $links ${if (links == 1) "link" else "links"}"
}
