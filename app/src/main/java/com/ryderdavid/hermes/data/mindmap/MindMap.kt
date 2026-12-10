package com.ryderdavid.hermes.data.mindmap

import java.util.concurrent.atomic.AtomicLong

/** Which side of the root a first-level branch grows on. */
enum class MindSide { Left, Right }

/**
 * One node of a mind map. Immutable: an edit returns a new tree that shares every
 * untouched subtree with the old one, which is what makes undo cheap.
 *
 * [id] is stable for the life of the node in memory (it is not stored in the note).
 * [side] only has meaning on the root's children; null lets the layout choose.
 */
data class MindNode(
    val id: String,
    val text: String,
    val note: String? = null,
    val folded: Boolean = false,
    val side: MindSide? = null,
    val children: List<MindNode> = emptyList(),
) {
    /** This node and everything under it. */
    val size: Int get() = 1 + children.sumOf { it.size }

    /** Everything under this node, not counting itself. */
    val descendantCount: Int get() = size - 1

    fun find(id: String): MindNode? {
        if (this.id == id) return this
        for (c in children) c.find(id)?.let { return it }
        return null
    }

    operator fun contains(id: String): Boolean = find(id) != null

    /** Depth-first, parents before children. */
    fun walk(visit: (MindNode) -> Unit) {
        visit(this)
        children.forEach { it.walk(visit) }
    }
}

/**
 * A mind map: a rooted tree. [extraFrontmatter] keeps frontmatter lines this app does
 * not own (tags, aliases) so a note edited in Obsidian keeps them.
 */
data class MindMap(val root: MindNode, val extraFrontmatter: List<String> = emptyList()) {
    val nodeCount: Int get() = root.size

    fun find(id: String): MindNode? = root.find(id)

    /** The parent of [id], or null for the root or an unknown id. */
    fun parentOf(id: String): MindNode? = pathTo(id).let { if (it.size >= 2) it[it.size - 2] else null }

    /** Root .. node, or empty when [id] is not in the map. */
    fun pathTo(id: String): List<MindNode> {
        val out = ArrayList<MindNode>()
        fun go(n: MindNode): Boolean {
            out += n
            if (n.id == id) return true
            for (c in n.children) if (go(c)) return true
            out.removeAt(out.lastIndex)
            return false
        }
        go(root)
        return out
    }

    fun depthOf(id: String): Int = pathTo(id).size - 1

    /** The tree with [id] replaced by [transform]'s result (null removes it). The root cannot be removed. */
    fun replace(id: String, transform: (MindNode) -> MindNode?): MindMap {
        fun go(n: MindNode): MindNode? {
            if (n.id == id) return transform(n)
            var changed: MutableList<MindNode>? = null
            for ((i, c) in n.children.withIndex()) {
                val r = go(c)
                if (r !== c) {
                    if (changed == null) changed = n.children.toMutableList()
                    // Later indexes shift when an earlier child was removed; removal happens at most once.
                    val at = changed.indexOfFirst { it === c }
                    if (r == null) changed.removeAt(at) else changed[at] = r
                    break
                }
            }
            return if (changed == null) n else n.copy(children = changed)
        }
        val next = go(root) ?: return this
        return if (next === root) this else copy(root = next)
    }

    companion object {
        fun blank(title: String): MindMap = MindMap(MindNode(MindIds.next(), title))
    }
}

/** Process-wide ids for nodes. They only need to be unique in memory. */
object MindIds {
    private val counter = AtomicLong(0)
    fun next(): String = "n" + counter.incrementAndGet()
}
