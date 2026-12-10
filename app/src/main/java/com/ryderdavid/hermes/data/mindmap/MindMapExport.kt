package com.ryderdavid.hermes.data.mindmap

import kotlin.math.roundToInt
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Mind maps in other tools' formats. Pure functions; sharing them is the screen's job. */
object MindMapExport {

    /** OPML 2.0: one `outline` per node, notes in `_note` (the outliner convention). */
    fun opml(map: MindMap): String {
        val sb = StringBuilder()
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        sb.append("<opml version=\"2.0\">\n")
        sb.append("  <head>\n    <title>").append(xml(map.root.text)).append("</title>\n  </head>\n")
        sb.append("  <body>\n")
        fun write(n: MindNode, depth: Int) {
            val pad = "  ".repeat(depth + 2)
            sb.append(pad).append("<outline text=\"").append(xml(n.text)).append('"')
            n.note?.let { sb.append(" _note=\"").append(xml(it)).append('"') }
            if (n.children.isEmpty()) {
                sb.append("/>\n")
            } else {
                sb.append(">\n")
                n.children.forEach { write(it, depth + 1) }
                sb.append(pad).append("</outline>\n")
            }
        }
        write(map.root, 0)
        sb.append("  </body>\n</opml>\n")
        return sb.toString()
    }

    /**
     * JSON Canvas 1.0 (jsoncanvas.org): a text node per placed node at the layout's
     * position and size, and an edge from each parent's outer side to its child's inner
     * side. Folded branches are laid out open, so the canvas holds the whole map: pass a
     * layout of [unfolded].
     */
    fun canvas(layout: MindMapLayoutResult): String {
        val nodes = JsonArray(layout.nodes.map { p ->
            buildJsonObject {
                put("id", p.id)
                put("type", "text")
                put("text", if (p.depth == 0) "# ${p.node.text}" else p.node.text + (p.node.note?.let { "\n\n$it" } ?: ""))
                put("x", p.x.roundToInt())
                put("y", p.y.roundToInt())
                put("width", p.width.roundToInt())
                put("height", p.height.roundToInt())
                // Preset colours 1..6, one per first-level branch.
                if (p.branch >= 0) put("color", ((p.branch % 6) + 1).toString())
            }
        })
        val edges = JsonArray(layout.nodes.filter { it.parentId != null }.map { p ->
            val left = p.side == MindSide.Left
            buildJsonObject {
                put("id", "${p.parentId}-${p.id}")
                put("fromNode", p.parentId)
                put("fromSide", if (left) "left" else "right")
                put("toNode", p.id)
                put("toSide", if (left) "right" else "left")
                put("toEnd", "none")
            }
        })
        return pretty.encodeToString(JsonObject.serializer(), JsonObject(mapOf("nodes" to nodes, "edges" to edges))) + "\n"
    }

    /** The same tree with every fold opened. */
    fun unfolded(n: MindNode): MindNode {
        val kids = n.children.map(::unfolded)
        return if (!n.folded && kids.indices.all { kids[it] === n.children[it] }) n else n.copy(folded = false, children = kids)
    }

    private val pretty = Json { prettyPrint = true; prettyPrintIndent = "  " }

    private fun xml(s: String): String {
        val sb = StringBuilder(s.length + 8)
        for (ch in s) {
            when (ch) {
                '&' -> sb.append("&amp;")
                '<' -> sb.append("&lt;")
                '>' -> sb.append("&gt;")
                '"' -> sb.append("&quot;")
                '\n' -> sb.append("&#10;")
                else -> if (ch >= ' ' || ch == '\t') sb.append(ch)
            }
        }
        return sb.toString()
    }
}
