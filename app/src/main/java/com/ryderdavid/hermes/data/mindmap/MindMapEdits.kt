package com.ryderdavid.hermes.data.mindmap

/**
 * One change to a mind map. Each is a pure function from the old tree to the new one;
 * a change that cannot apply (unknown id, moving a node into itself) returns the map
 * unchanged, which [MindMapHistory] then ignores.
 */
sealed interface MindMapEdit {
    val label: String
    fun apply(map: MindMap): MindMap

    /** A new child of [parentId] at [index] (end when null). Unfolds the parent so the child shows. */
    data class AddChild(val parentId: String, val newId: String, val text: String = "", val index: Int? = null, val side: MindSide? = null) : MindMapEdit {
        override val label get() = "Add"
        override fun apply(map: MindMap): MindMap = map.replace(parentId) { p ->
            val at = (index ?: p.children.size).coerceIn(0, p.children.size)
            p.copy(folded = false, children = p.children.toMutableList().apply { add(at, MindNode(newId, text, side = side)) })
        }
    }

    /** A new node next to [siblingId], under the same parent. On the root it adds a child. */
    data class AddSibling(val siblingId: String, val newId: String, val text: String = "", val after: Boolean = true) : MindMapEdit {
        override val label get() = "Add"
        override fun apply(map: MindMap): MindMap {
            val parent = map.parentOf(siblingId) ?: return if (map.root.id == siblingId) AddChild(siblingId, newId, text).apply(map) else map
            val at = parent.children.indexOfFirst { it.id == siblingId }
            val side = if (parent.id == map.root.id) parent.children[at].side else null
            return AddChild(parent.id, newId, text, if (after) at + 1 else at, side).apply(map)
        }
    }

    data class SetText(val id: String, val text: String) : MindMapEdit {
        override val label get() = "Edit"
        override fun apply(map: MindMap): MindMap = map.replace(id) { if (it.text == text) it else it.copy(text = text) }
    }

    data class SetNote(val id: String, val note: String?) : MindMapEdit {
        override val label get() = "Note"
        override fun apply(map: MindMap): MindMap = map.replace(id) { n -> note?.takeIf { it.isNotBlank() }.let { if (n.note == it) n else n.copy(note = it) } }
    }

    /** Removes [id] and everything under it. The root stays. */
    data class Delete(val id: String) : MindMapEdit {
        override val label get() = "Delete"
        override fun apply(map: MindMap): MindMap = if (id == map.root.id) map else map.replace(id) { null }
    }

    /**
     * Moves [id] (with its subtree) under [parentId] at [index] (end when null). [index] counts
     * the new parent's children as they are before the move. Covers reparenting and reordering.
     */
    data class Move(val id: String, val parentId: String, val index: Int? = null, val side: MindSide? = null, val keepSide: Boolean = false) : MindMapEdit {
        override val label get() = "Move"
        override fun apply(map: MindMap): MindMap {
            val node = map.find(id) ?: return map
            if (id == map.root.id || parentId in node) return map
            val oldParent = map.parentOf(id) ?: return map
            val newParent = map.find(parentId) ?: return map
            val from = oldParent.children.indexOfFirst { it.id == id }
            var at = (index ?: newParent.children.size).coerceIn(0, newParent.children.size)
            if (oldParent.id == parentId) {
                if (at > from) at--
                if (at == from && (keepSide || node.side == side || parentId != map.root.id)) return map
            }
            val toRoot = parentId == map.root.id
            val moved = node.copy(side = if (!toRoot) null else if (keepSide) node.side else side)
            return map.replace(id) { null }.replace(parentId) { p ->
                p.copy(folded = false, children = p.children.toMutableList().apply { add(at.coerceIn(0, size), moved) })
            }
        }
    }

    data class SetFolded(val id: String, val folded: Boolean) : MindMapEdit {
        override val label get() = if (folded) "Fold" else "Unfold"
        override fun apply(map: MindMap): MindMap = map.replace(id) { if (it.folded == folded || it.children.isEmpty()) it else it.copy(folded = folded) }
    }

    /** Pins a first-level branch to a side; null hands it back to the layout. */
    data class SetSide(val id: String, val side: MindSide?) : MindMapEdit {
        override val label get() = "Side"
        override fun apply(map: MindMap): MindMap =
            if (map.parentOf(id)?.id != map.root.id) map else map.replace(id) { if (it.side == side) it else it.copy(side = side) }
    }

    /** Several edits undone as one. */
    data class Batch(val edits: List<MindMapEdit>, override val label: String) : MindMapEdit {
        override fun apply(map: MindMap): MindMap = edits.fold(map) { m, e -> e.apply(m) }
    }

    companion object {
        /** Makes [id] the last child of the sibling above it; null when there is none. */
        fun indent(map: MindMap, id: String): MindMapEdit? {
            val parent = map.parentOf(id) ?: return null
            val at = parent.children.indexOfFirst { it.id == id }
            if (at <= 0) return null
            return Move(id, parent.children[at - 1].id)
        }

        /** Makes [id] the next sibling of its parent; null on the root and on first-level nodes. */
        fun outdent(map: MindMap, id: String): MindMapEdit? {
            val path = map.pathTo(id)
            if (path.size < 3) return null
            val parent = path[path.size - 2]
            val grand = path[path.size - 3]
            val side = if (grand.id == map.root.id) parent.side else null
            return Move(id, grand.id, grand.children.indexOfFirst { it.id == parent.id } + 1, side)
        }

        /** Moves [id] by [delta] places among its siblings; null at the ends. */
        fun reorder(map: MindMap, id: String, delta: Int): MindMapEdit? {
            val parent = map.parentOf(id) ?: return null
            val at = parent.children.indexOfFirst { it.id == id }
            val to = at + delta
            if (to !in parent.children.indices || delta == 0) return null
            return Move(id, parent.id, if (delta > 0) to + 1 else to, keepSide = true)
        }
    }
}

/**
 * The undo stack. Each entry is the edit and the tree before and after it; trees share
 * structure, so an entry costs only the path that changed.
 */
class MindMapHistory(initial: MindMap, private val limit: Int = 200) {
    private class Entry(val edit: MindMapEdit, val before: MindMap, var after: MindMap)

    private val undo = ArrayDeque<Entry>()
    private val redo = ArrayDeque<Entry>()

    var map: MindMap = initial
        private set

    val canUndo: Boolean get() = undo.isNotEmpty()
    val canRedo: Boolean get() = redo.isNotEmpty()
    val undoLabel: String? get() = undo.lastOrNull()?.edit?.label
    val redoLabel: String? get() = redo.lastOrNull()?.edit?.label

    /**
     * Applies [edit]; false when it changed nothing. [merge] folds it into the previous
     * entry (typing into a node that was just added is one step back, not two).
     */
    fun apply(edit: MindMapEdit, merge: Boolean = false): Boolean {
        val next = edit.apply(map)
        if (next === map || next == map) return false
        val last = undo.lastOrNull()
        if (merge && last != null) {
            last.after = next
        } else {
            undo.addLast(Entry(edit, map, next))
            if (undo.size > limit) undo.removeFirst()
        }
        redo.clear()
        map = next
        return true
    }

    fun undo(): Boolean {
        val e = undo.removeLastOrNull() ?: return false
        redo.addLast(e)
        map = e.before
        return true
    }

    fun redo(): Boolean {
        val e = redo.removeLastOrNull() ?: return false
        undo.addLast(e)
        map = e.after
        return true
    }

    /** Takes back the last edit and forgets it: for a new node abandoned before it got any text. */
    fun discardLast(): Boolean {
        val e = undo.removeLastOrNull() ?: return false
        map = e.before
        return true
    }

    /** Replaces the tree and forgets all history (a reload from the store). */
    fun reset(map: MindMap) {
        undo.clear()
        redo.clear()
        this.map = map
    }
}
