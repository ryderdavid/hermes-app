package com.ryderdavid.hermes.data.mindmap

import kotlin.math.max
import kotlin.math.min

/** A measured node box. Units are whatever the caller measures in (pixels on screen). */
data class NodeSize(val width: Float, val height: Float)

/** Spacing of the tree, in the same units as the node sizes. */
data class LayoutSpacing(
    /** Vertical gap between two children of one parent. */
    val sibling: Float = 8f,
    /** Vertical gap between neighbours that have different parents. */
    val cousin: Float = 16f,
    /** Horizontal gap from a parent's outer edge to its children. */
    val level: Float = 48f,
)

/** Where one node landed. [x], [y] is the top-left corner. */
class PlacedNode(
    val node: MindNode,
    val parentId: String?,
    val depth: Int,
    /** The side of the root this node is on; the root itself is [MindSide.Right]. */
    val side: MindSide,
    /** Index of the first-level branch this node belongs to, in the root's child order; -1 for the root. */
    val branch: Int,
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
) {
    val id: String get() = node.id
    val right: Float get() = x + width
    val bottom: Float get() = y + height
    val centerX: Float get() = x + width / 2f
    val centerY: Float get() = y + height / 2f
    /** The x of the edge children hang from. */
    val outerX: Float get() = if (side == MindSide.Left && depth > 0) x else right
    /** The x of the edge facing the parent. */
    val innerX: Float get() = if (side == MindSide.Left && depth > 0) right else x

    fun moved(dx: Float, dy: Float) = PlacedNode(node, parentId, depth, side, branch, x + dx, y + dy, width, height)
}

class MindMapLayoutResult(
    /** Parents before children, in tree order. */
    val nodes: List<PlacedNode>,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    private val byId: Map<String, PlacedNode> by lazy { nodes.associateBy { it.id } }
    operator fun get(id: String): PlacedNode? = byId[id]
    val width: Float get() = right - left
    val height: Float get() = bottom - top

    fun moved(dx: Float, dy: Float): MindMapLayoutResult =
        if (dx == 0f && dy == 0f) this else MindMapLayoutResult(nodes.map { it.moved(dx, dy) }, left + dx, top + dy, right + dx, bottom + dy)

    /** The same picture in other units (pixels to dp, say). */
    fun scaled(f: Float): MindMapLayoutResult = MindMapLayoutResult(
        nodes.map { PlacedNode(it.node, it.parentId, it.depth, it.side, it.branch, it.x * f, it.y * f, it.width * f, it.height * f) },
        left * f, top * f, right * f, bottom * f,
    )

    companion object {
        val Empty = MindMapLayoutResult(emptyList(), 0f, 0f, 0f, 0f)
    }
}

/**
 * Two-sided mind map layout: the non-layered tidy tree of A. J. van der Ploeg,
 * "Drawing Non-layered Tidy Trees in Linear Time" (2013), as d3-flextree runs it,
 * with depth on x and breadth on y. A child starts a fixed gap from its own parent's
 * edge, so columns are not aligned across the tree and short labels waste no room.
 *
 * Pure: node sizes are an input, nothing here measures text. O(n).
 * The root's centre is at (0, 0).
 */
object MindMapLayout {

    fun layout(
        root: MindNode,
        sizes: (MindNode) -> NodeSize,
        twoSided: Boolean = true,
        spacing: LayoutSpacing = LayoutSpacing(),
        /**
         * Sides to keep for first-level branches that have no explicit side, by node id: what
         * the view showed last, so a branch does not change sides just because it grew.
         */
        keepSides: Map<String, MindSide> = emptyMap(),
    ): MindMapLayoutResult {
        val rootSize = sizes(root)
        // The centre is never drawn folded: a map must always show its first level.
        val kids = root.children
        val out = ArrayList<PlacedNode>(64)
        out += PlacedNode(root, null, 0, MindSide.Right, -1, -rootSize.width / 2f, -rootSize.height / 2f, rootSize.width, rootSize.height)
        if (kids.isEmpty()) return finish(out)

        val sides = assignSides(kids, sizes, twoSided, spacing, keepSides)
        for (side in MindSide.entries) {
            val indices = kids.indices.filter { sides[it] == side }
            if (indices.isEmpty()) continue
            // A stand-in root carrying only this side's branches.
            val t = Tree(root, rootSize.height, rootSize.width + spacing.level, null)
            t.depth = 0
            t.c = Array(indices.size) { k -> build(kids[indices[k]], t, 1, indices[k], sizes, spacing) }
            firstWalk(t, spacing)
            secondWalk(t, 0f)
            // Breadth of the stand-in root centre, to put the real root's centre on y = 0.
            val shiftY = -(t.x + t.w / 2f)
            val originX = -rootSize.width / 2f
            emit(t, side, originX, shiftY, spacing, out)
        }
        return finish(out)
    }

    /**
     * Right first, in order, until the right side holds half the summed height; the rest go
     * left. A branch with an explicit side keeps it. One-sided layouts put everything right.
     */
    internal fun assignSides(
        kids: List<MindNode>,
        sizes: (MindNode) -> NodeSize,
        twoSided: Boolean,
        spacing: LayoutSpacing,
        keepSides: Map<String, MindSide> = emptyMap(),
    ): Array<MindSide> {
        if (!twoSided) return Array(kids.size) { MindSide.Right }
        val heights = FloatArray(kids.size) { subtreeHeight(kids[it], sizes, spacing) }
        val total = heights.sum()
        var right = 0f
        for (i in kids.indices) if ((kids[i].side ?: keepSides[kids[i].id]) == MindSide.Right) right += heights[i]
        var filling = true
        return Array(kids.size) { i ->
            kids[i].side ?: keepSides[kids[i].id] ?: if (filling && right < total / 2f) {
                right += heights[i]
                MindSide.Right
            } else {
                filling = false
                MindSide.Left
            }
        }
    }

    /** A cheap upper estimate of how tall a subtree draws: its own box, or its children stacked. */
    private fun subtreeHeight(n: MindNode, sizes: (MindNode) -> NodeSize, spacing: LayoutSpacing): Float {
        val own = sizes(n).height
        if (n.folded || n.children.isEmpty()) return own
        var sum = 0f
        for (c in n.children) sum += subtreeHeight(c, sizes, spacing)
        sum += spacing.sibling * (n.children.size - 1)
        return max(own, sum)
    }

    private fun finish(out: List<PlacedNode>): MindMapLayoutResult {
        var l = Float.POSITIVE_INFINITY
        var t = Float.POSITIVE_INFINITY
        var r = Float.NEGATIVE_INFINITY
        var b = Float.NEGATIVE_INFINITY
        for (n in out) {
            l = min(l, n.x); t = min(t, n.y); r = max(r, n.right); b = max(b, n.bottom)
        }
        return MindMapLayoutResult(out, l, t, r, b)
    }

    // ---- van der Ploeg's algorithm. In its terms: x is breadth (our y), y is depth (our x). ----

    private class Tree(val node: MindNode, val w: Float, val h: Float, val parent: Tree?) {
        var depth = 0
        var branch = -1
        var x = 0f
        var y = 0f
        var prelim = 0f
        var mod = 0f
        var shift = 0f
        var change = 0f
        var tl: Tree? = null
        var tr: Tree? = null
        var el: Tree? = null
        var er: Tree? = null
        var msel = 0f
        var mser = 0f
        var c: Array<Tree> = NONE
        val bottom: Float get() = y + h
    }

    private val NONE = emptyArray<Tree>()

    private fun build(n: MindNode, parent: Tree, depth: Int, branch: Int, sizes: (MindNode) -> NodeSize, spacing: LayoutSpacing): Tree {
        val s = sizes(n)
        val t = Tree(n, s.height, s.width + spacing.level, parent)
        t.depth = depth
        t.branch = branch
        t.y = parent.bottom
        if (!n.folded && n.children.isNotEmpty()) {
            t.c = Array(n.children.size) { build(n.children[it], t, depth + 1, branch, sizes, spacing) }
        }
        return t
    }

    private fun emit(t: Tree, side: MindSide, originX: Float, shiftY: Float, spacing: LayoutSpacing, out: MutableList<PlacedNode>) {
        if (t.depth > 0) {
            val width = t.h - spacing.level
            // Depth runs right from the root's left edge; the left side is its mirror image about x = 0.
            val xr = originX + t.y
            val x = if (side == MindSide.Right) xr else -(xr + width)
            out += PlacedNode(t.node, t.parent!!.node.id, t.depth, side, t.branch, x, t.x + shiftY, width, t.w)
        }
        for (c in t.c) emit(c, side, originX, shiftY, spacing, out)
    }

    private fun firstWalk(t: Tree, sp: LayoutSpacing) {
        if (t.c.isEmpty()) {
            setExtremes(t)
            return
        }
        firstWalk(t.c[0], sp)
        var ih: IYL? = updateIYL(t.c[0].el!!.bottom, 0, null)
        for (i in 1 until t.c.size) {
            firstWalk(t.c[i], sp)
            val minY = t.c[i].er!!.bottom
            separate(t, i, ih!!, sp)
            ih = updateIYL(minY, i, ih)
        }
        positionRoot(t)
        setExtremes(t)
    }

    private fun setExtremes(t: Tree) {
        if (t.c.isEmpty()) {
            t.el = t; t.er = t
            t.msel = 0f; t.mser = 0f
        } else {
            t.el = t.c[0].el; t.msel = t.c[0].msel
            t.er = t.c[t.c.size - 1].er; t.mser = t.c[t.c.size - 1].mser
        }
    }

    private fun separate(t: Tree, i: Int, ihIn: IYL, sp: LayoutSpacing) {
        var ih = ihIn
        var sr: Tree? = t.c[i - 1]
        var mssr = sr!!.mod
        var cl: Tree? = t.c[i]
        var mscl = cl!!.mod
        while (sr != null && cl != null) {
            if (sr.bottom > ih.lowY) ih = ih.nxt!!
            val gap = if (sr.parent === cl.parent) sp.sibling else sp.cousin
            val dist = (mssr + sr.prelim + sr.w) - (mscl + cl.prelim) + gap
            if (dist > 0f) {
                mscl += dist
                moveSubtree(t, i, ih.index, dist)
            }
            val sy = sr.bottom
            val cy = cl.bottom
            if (sy <= cy) {
                sr = nextRightContour(sr)
                if (sr != null) mssr += sr.mod
            }
            if (sy >= cy) {
                cl = nextLeftContour(cl)
                if (cl != null) mscl += cl.mod
            }
        }
        if (sr == null && cl != null) setLeftThread(t, i, cl, mscl)
        else if (sr != null && cl == null) setRightThread(t, i, sr, mssr)
    }

    private fun moveSubtree(t: Tree, i: Int, si: Int, dist: Float) {
        t.c[i].mod += dist
        t.c[i].msel += dist
        t.c[i].mser += dist
        distributeExtra(t, i, si, dist)
    }

    private fun nextLeftContour(t: Tree): Tree? = if (t.c.isEmpty()) t.tl else t.c[0]
    private fun nextRightContour(t: Tree): Tree? = if (t.c.isEmpty()) t.tr else t.c[t.c.size - 1]

    private fun setLeftThread(t: Tree, i: Int, cl: Tree, modsumcl: Float) {
        val li = t.c[0].el!!
        li.tl = cl
        val diff = (modsumcl - cl.mod) - t.c[0].msel
        li.mod += diff
        li.prelim -= diff
        t.c[0].el = t.c[i].el
        t.c[0].msel = t.c[i].msel
    }

    private fun setRightThread(t: Tree, i: Int, sr: Tree, modsumsr: Float) {
        val ri = t.c[i].er!!
        ri.tr = sr
        val diff = (modsumsr - sr.mod) - t.c[i].mser
        ri.mod += diff
        ri.prelim -= diff
        t.c[i].er = t.c[i - 1].er
        t.c[i].mser = t.c[i - 1].mser
    }

    /** The parent sits centred on the span from its first child's top to its last child's bottom. */
    private fun positionRoot(t: Tree) {
        val first = t.c[0]
        val last = t.c[t.c.size - 1]
        t.prelim = (first.prelim + first.mod + last.mod + last.prelim + last.w) / 2f - t.w / 2f
    }

    private fun secondWalk(t: Tree, modsumIn: Float) {
        val modsum = modsumIn + t.mod
        t.x = t.prelim + modsum
        addChildSpacing(t)
        for (c in t.c) secondWalk(c, modsum)
    }

    private fun distributeExtra(t: Tree, i: Int, si: Int, dist: Float) {
        if (si != i - 1) {
            val nr = (i - si).toFloat()
            t.c[si + 1].shift += dist / nr
            t.c[i].shift -= dist / nr
            t.c[i].change -= dist - dist / nr
        }
    }

    private fun addChildSpacing(t: Tree) {
        var d = 0f
        var modsumdelta = 0f
        for (c in t.c) {
            d += c.shift
            modsumdelta += d + c.change
            c.mod += modsumdelta
        }
    }

    /** Left siblings and the lowest depth each reaches, deepest first. */
    private class IYL(val lowY: Float, val index: Int, val nxt: IYL?)

    private fun updateIYL(minY: Float, i: Int, ihIn: IYL?): IYL {
        var ih = ihIn
        while (ih != null && minY >= ih.lowY) ih = ih.nxt
        return IYL(minY, i, ih)
    }
}
