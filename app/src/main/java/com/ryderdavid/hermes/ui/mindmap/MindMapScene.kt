package com.ryderdavid.hermes.ui.mindmap

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.material3.Typography
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.ryderdavid.hermes.data.mindmap.LayoutSpacing
import com.ryderdavid.hermes.data.mindmap.MindMapLayout
import com.ryderdavid.hermes.data.mindmap.MindMapLayoutResult
import com.ryderdavid.hermes.data.mindmap.MindNode
import com.ryderdavid.hermes.data.mindmap.MindSide
import com.ryderdavid.hermes.data.mindmap.NodeSize
import com.ryderdavid.hermes.data.mindmap.PlacedNode
import kotlin.math.max
import kotlin.math.roundToInt

/** How a node of one level is drawn: 0 the centre, 1 a first-level pill, 2 text on an underline. */
internal class NodeKind(
    val style: TextStyle,
    /** Padding on the side facing the parent, and on the side children hang from. */
    val padInner: Float,
    val padOuter: Float,
    val padTop: Float,
    val padBottom: Float,
    val minHeight: Float,
    val corner: Float,
)

/** Every size the map view uses, in pixels for the current density and font scale. */
internal class MapMetrics(density: Density, typography: Typography) {
    private fun Density.px(v: Float) = v.dp.toPx()
    val density: Float = density.density
    val maxText: Int = with(density) { 240.dp.roundToPx() }
    val kinds: Array<NodeKind> = with(density) {
        arrayOf(
            NodeKind(typography.titleMediumEmphasized, px(22f), px(22f), px(13f), px(13f), px(48f), px(28f)),
            NodeKind(typography.titleSmall, px(16f), px(16f), px(9f), px(9f), px(38f), px(20f)),
            NodeKind(typography.bodyMedium, px(2f), px(6f), px(5f), px(7f), px(30f), px(8f)),
        )
    }
    /** Room at a node's outer end for the fold badge, when it has children. */
    val badgeSpace: Float = with(density) { px(24f) }
    val badgeRadius: Float = with(density) { px(9f) }
    val badgeStyle: TextStyle = typography.labelSmall
    val emptyWidth: Float = with(density) { px(28f) }
    val spacing = with(density) { LayoutSpacing(sibling = px(8f), cousin = px(16f), level = px(48f)) }
    val linkWidths: FloatArray = with(density) { floatArrayOf(px(4f), px(3f), px(2.2f), px(1.5f)) }
    val handleOut: Float = with(density) { px(22f) }
    val handleRadius: Float = with(density) { px(14f) }
    val siblingOut: Float = with(density) { px(20f) }
    val siblingRadius: Float = with(density) { px(11f) }
    val touch: Float = with(density) { px(22f) }
    val dp: Float = with(density) { px(1f) }

    fun linkWidth(depth: Int): Float = linkWidths[(depth - 1).coerceIn(0, linkWidths.lastIndex)]
    fun kindOf(depth: Int): Int = depth.coerceAtMost(2)
}

/**
 * One laid-out picture of the map, and where each node was in the picture before it, so
 * the change between them can be drawn as motion. Positions are world pixels.
 */
internal class MapScene(
    val root: MindNode,
    val layout: MindMapLayoutResult,
    val twoSided: Boolean,
    val texts: Array<TextLayoutResult>,
    /** Width of each node's widest line of text (a wrapped paragraph reports the full wrap width instead). */
    val textWidths: FloatArray,
    val parent: IntArray,
    private val fromX: FloatArray,
    private val fromY: FloatArray,
    private val fresh: BooleanArray,
    /** 0 = the previous picture, 1 = this one. May pass 1 briefly (the spring's overshoot). */
    val progress: Animatable<Float, AnimationVector1D>,
) {
    val nodes: List<PlacedNode> get() = layout.nodes
    private val index = HashMap<String, Int>(nodes.size * 2).also { m -> nodes.forEachIndexed { i, n -> m[n.id] = i } }

    fun indexOf(id: String?): Int = if (id == null) -1 else index[id] ?: -1
    operator fun get(id: String?): PlacedNode? = indexOf(id).let { if (it < 0) null else nodes[it] }

    fun x(i: Int, p: Float): Float = fromX[i] + (nodes[i].x - fromX[i]) * p
    fun y(i: Int, p: Float): Float = fromY[i] + (nodes[i].y - fromY[i]) * p
    /** New nodes fade in as they grow out of their parent. */
    fun alpha(i: Int, p: Float): Float = if (fresh[i]) p.coerceIn(0f, 1f) else 1f

    /** The node's box right now, mid-motion. */
    fun rect(i: Int): Rect {
        val p = progress.value
        val n = nodes[i]
        val x = x(i, p)
        val y = y(i, p)
        return Rect(x, y, x + n.width, y + n.height)
    }

    fun hasBadge(i: Int): Boolean = i > 0 && nodes[i].node.children.isNotEmpty() && !isGhost(i)
    fun isGhost(i: Int): Boolean = nodes[i].id.startsWith(GhostPrefix)

    /** Where a node's text starts inside its box. */
    fun textOffset(i: Int, m: MapMetrics): Offset {
        val n = nodes[i]
        val k = m.kinds[m.kindOf(n.depth)]
        val t = texts[i]
        val left = n.side == MindSide.Left && n.depth > 0
        val badge = if (hasBadge(i)) m.badgeSpace else 0f
        val x = when {
            n.depth == 0 -> (n.width - textWidths[i]) / 2f
            left -> badge + k.padOuter
            else -> k.padInner
        }
        val y = k.padTop + max(0f, (n.height - k.padTop - k.padBottom - t.size.height) / 2f)
        return Offset(x, y)
    }

    /** The y, inside the box, where links meet the node: mid-height for pills, the underline otherwise. */
    fun linkY(i: Int, m: MapMetrics): Float {
        val n = nodes[i]
        return if (n.depth < 2) n.height / 2f else n.height - m.linkWidth(n.depth) / 2f
    }

    /** Centre of the fold badge inside the box. */
    fun badgeCenter(i: Int, m: MapMetrics): Offset {
        val n = nodes[i]
        val k = m.kinds[m.kindOf(n.depth)]
        val inset = if (n.depth >= 2) m.badgeSpace / 2f - m.dp else m.badgeSpace / 2f + k.padOuter / 2f - m.dp * 2
        val cy = if (n.depth >= 2) (n.height - k.padBottom + k.padTop) / 2f else n.height / 2f
        return Offset(if (n.side == MindSide.Left) inset else n.width - inset, cy)
    }

    val bounds: Rect get() = Rect(layout.left, layout.top, layout.right, layout.bottom)
}

/** Measures node text (cached), runs the layout and ties each picture to the one before. */
internal class SceneBuilder(private val metrics: MapMetrics, private val measurer: TextMeasurer) {
    private val cache = HashMap<String, TextLayoutResult>()
    var current: MapScene? = null
        private set

    fun measure(text: String, kind: Int): TextLayoutResult {
        val key = "$kind\u0000$text"
        cache[key]?.let { return it }
        if (cache.size > 6000) cache.clear()
        return measurer.measure(
            AnnotatedString(text),
            style = metrics.kinds[kind].style,
            constraints = Constraints(maxWidth = metrics.maxText),
        ).also { cache[key] = it }
    }

    /** The right edge of the widest line, rounded up. */
    private fun inkWidth(t: TextLayoutResult): Float {
        if (t.lineCount <= 1) return t.size.width.toFloat()
        var w = 0f
        for (line in 0 until t.lineCount) w = max(w, t.getLineRight(line))
        return kotlin.math.ceil(w)
    }

    /** The count on a fold badge. */
    fun measureBadge(text: String): TextLayoutResult {
        val key = "b\u0000$text"
        return cache.getOrPut(key) { measurer.measure(AnnotatedString(text), style = metrics.badgeStyle, maxLines = 1) }
    }

    /**
     * [editingId] is measured with [editText] (or [placeholder] while that is empty) so
     * its box follows the typing. [anchorId] is the node that must not move on screen: the
     * new picture is slid so that node's inner edge stays where it was drawn last.
     */
    fun build(
        root: MindNode,
        twoSided: Boolean,
        editingId: String?,
        editText: String,
        placeholder: String,
        anchorId: String?,
        animate: Boolean,
    ): MapScene {
        val m = metrics
        val depths = HashMap<String, Int>()
        val sizes = HashMap<String, NodeSize>()
        val measured = HashMap<String, TextLayoutResult>()
        val widths = HashMap<String, Float>()
        fun visit(n: MindNode, depth: Int) {
            depths[n.id] = depth
            val kind = m.kindOf(depth)
            val k = m.kinds[kind]
            val text = if (n.id == editingId) editText.ifEmpty { placeholder } else n.text
            val t = measure(text, kind)
            measured[n.id] = t
            val badge = if (depth > 0 && n.children.isNotEmpty()) m.badgeSpace else 0f
            // One pixel of slack so the text field, which lays the same text out itself, never wraps earlier.
            val tw = inkWidth(t)
            widths[n.id] = tw
            val w = max(tw + m.dp, if (text.isEmpty()) m.emptyWidth else 0f) + k.padInner + k.padOuter + badge
            val h = max(t.size.height + k.padTop + k.padBottom, k.minHeight)
            sizes[n.id] = NodeSize(w.roundToInt().toFloat(), h.roundToInt().toFloat())
            if (depth == 0 || !n.folded) n.children.forEach { visit(it, depth + 1) }
        }
        visit(root, 0)
        val prev = current
        val sameRoot = prev != null && prev.root.id == root.id
        // First-level branches keep the side they are on: a branch that grows, or a new
        // neighbour, must not make others jump across the map. Only branches the view has
        // not placed yet are balanced; opening the map or folding the device starts afresh.
        val keep = if (prev != null && sameRoot && prev.twoSided == twoSided) {
            HashMap<String, MindSide>().also { m2 -> prev.nodes.forEach { if (it.depth == 1 && !it.id.startsWith(GhostPrefix)) m2[it.id] = it.side } }
        } else {
            emptyMap()
        }
        var layout = MindMapLayout.layout(root, { sizes.getValue(it.id) }, twoSided, m.spacing, keep)
        var shift = Offset.Zero
        if (prev != null && sameRoot) {
            // The anchor, or failing that the nearest ancestor both pictures have, or the centre.
            var a = anchorId?.let { id -> layout[id]?.takeIf { prev[id] != null } }
            if (a == null && anchorId != null) {
                var up = layout[anchorId]?.parentId
                while (up != null && a == null) {
                    a = layout[up]?.takeIf { prev[up] != null }
                    up = layout[up]?.parentId
                }
            }
            // A node that changed sides cannot stay put; the centre does instead.
            if (a != null && prev[a.id]?.side != a.side) a = null
            val now = a ?: layout.nodes[0]
            val was = prev.indexOf(now.id)
            if (was >= 0) {
                val old = prev.nodes[was]
                val oldRect = prev.rect(was)
                val sameSide = old.side == now.side && (old.depth == 0) == (now.depth == 0)
                shift = when {
                    !sameSide || now.depth == 0 -> oldRect.center - Offset(now.centerX, now.centerY)
                    now.side == MindSide.Left -> Offset(oldRect.right - now.right, oldRect.center.y - now.centerY)
                    else -> Offset(oldRect.left - now.x, oldRect.center.y - now.centerY)
                }
            }
        }
        layout = layout.moved(shift.x, shift.y)

        val nodes = layout.nodes
        val count = nodes.size
        val index = HashMap<String, Int>(count * 2)
        nodes.forEachIndexed { i, n -> index[n.id] = i }
        val parent = IntArray(count) { i -> nodes[i].parentId?.let { index[it] } ?: -1 }
        val fromX = FloatArray(count)
        val fromY = FloatArray(count)
        val fresh = BooleanArray(count)
        val moving = animate && prev != null && sameRoot
        for (i in 0 until count) {
            val n = nodes[i]
            val was = if (moving) prev!!.indexOf(n.id) else -1
            when {
                !moving -> { fromX[i] = n.x; fromY[i] = n.y }
                was >= 0 -> prev!!.rect(was).let { r ->
                    // A box that changed width keeps its inner edge, like the text inside it.
                    fromX[i] = if (n.side == MindSide.Left && n.depth > 0) r.right - n.width else r.left
                    fromY[i] = r.center.y - n.height / 2f
                }
                else -> {
                    // New on screen: grows out of where its parent is drawn.
                    fresh[i] = true
                    val p = parent[i]
                    if (p >= 0) {
                        val pn = nodes[p]
                        val px = fromX[p]
                        val py = fromY[p]
                        fromX[i] = if (n.side == MindSide.Left) px - n.width * 0.4f else px + pn.width - n.width * 0.6f
                        fromY[i] = py + pn.height / 2f - n.height / 2f
                    } else {
                        fromX[i] = n.x; fromY[i] = n.y
                    }
                }
            }
        }
        val texts = Array(count) { measured.getValue(nodes[it].id) }
        val textWidths = FloatArray(count) { widths.getValue(nodes[it].id) }
        return MapScene(root, layout, twoSided, texts, textWidths, parent, fromX, fromY, fresh, Animatable(if (moving) 0f else 1f)).also { current = it }
    }
}
