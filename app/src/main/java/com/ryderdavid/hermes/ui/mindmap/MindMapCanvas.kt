package com.ryderdavid.hermes.ui.mindmap

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.splineBasedDecay
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ryderdavid.hermes.data.mindmap.MindNode
import com.ryderdavid.hermes.data.mindmap.MindSide
import com.ryderdavid.hermes.data.mindmap.PlacedNode
import com.ryderdavid.hermes.ui.surfaces.rememberReducedMotion
import com.ryderdavid.hermes.ui.theme.BranchColors
import com.ryderdavid.hermes.ui.theme.mindMapBranchPalette
import com.ryderdavid.hermes.ui.util.LocalHaptics
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Where a dragged node would land. */
internal sealed interface DropTarget {
    /** As the last child of [parentId]. */
    data class Into(val parentId: String, val side: MindSide?) : DropTarget
    /** Beside [neighbourId], under the same parent, at [index] of that parent's children. */
    data class Between(val parentId: String, val index: Int, val side: MindSide?, val neighbourId: String, val after: Boolean) : DropTarget
}

/** A long-press drag in progress. [grab] is the pointer's place inside the node, in world pixels. */
@Stable
internal class DragState(val id: String, val grab: Offset, val subtree: Set<String>) {
    var pointer by mutableStateOf(Offset.Zero)
    var target by mutableStateOf<DropTarget?>(null)
}

private sealed interface Hit {
    data object None : Hit
    data object ChildHandle : Hit
    data object SiblingHandle : Hit
    data class Fold(val id: String) : Hit
    data class Node(val id: String) : Hit
    data class Ghost(val index: Int) : Hit
}

/** Below this zoom, labels are too small to read and are drawn as bars. */
private const val BarsBelow = 0.42f
/** Below this zoom the add handles are too small to hit and are left out. */
private const val HandlesAbove = 0.5f

/** Lets the screen ask the map view to frame the whole map again. */
@Stable
internal class MapViewHandle {
    var fit: () -> Unit = {}
}

/**
 * The map view: a canvas that pans, zooms and flings, draws only what is on screen, and
 * moves every node with a spring when the layout changes while the node being typed in
 * or touched stays put.
 */
@Composable
internal fun MindMapCanvas(
    vm: MindMapViewModel,
    topInset: Dp,
    bottomInset: Dp,
    handle: MapViewHandle,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val typography = MaterialTheme.typography
    val scheme = MaterialTheme.colorScheme
    val palette = remember(scheme) { mindMapBranchPalette(scheme) }
    val metrics = remember(density, typography) { MapMetrics(density, typography) }
    val measurer = rememberTextMeasurer(cacheSize = 0)
    val builder = remember(metrics, measurer) { SceneBuilder(metrics, measurer) }
    val reduced = rememberReducedMotion()
    val haptics = LocalHaptics.current
    val camera = remember { MindMapCamera() }
    val scope = rememberCoroutineScope()
    val layoutSpec: AnimationSpec<Float> = MaterialTheme.motionScheme.fastSpatialSpec()
    val cameraSpec: AnimationSpec<Float> = MaterialTheme.motionScheme.defaultSpatialSpec()
    val decay = remember(density) { splineBasedDecay<Offset>(density) }
    var drag by remember { mutableStateOf<DragState?>(null) }
    var cameraJob by remember { mutableStateOf<Job?>(null) }
    val canvasFocus = remember { FocusRequester() }
    val editing = vm.editing
    val imeBottom = WindowInsets.ime.getBottom(density)

    BoxWithConstraints(modifier.fillMaxSize()) {
        val twoSided = maxWidth >= 600.dp
        val display = vm.display
        val placeholder = if (editing?.id == display.id) "Central idea" else "New idea"
        val scene = remember(builder, display, twoSided, editing?.id, if (editing != null) vm.editText.text else null) {
            Snapshot.withoutReadObservation {
                builder.build(display, twoSided, editing?.id, vm.editText.text, placeholder, vm.anchorId, animate = !reduced && camera.placed)
            }
        }
        val sceneRef = rememberUpdatedState(scene)
        LaunchedEffect(scene) {
            if (scene.progress.value != 1f) scene.progress.animateTo(1f, layoutSpec)
        }

        val pad = with(density) { 20.dp.toPx() }
        val topPx = with(density) { topInset.toPx() }
        val bottomPx = with(density) { bottomInset.toPx() }
        val barPx = with(density) { 84.dp.toPx() }
        fun safeArea(extraBottom: Float = 0f): Rect {
            val vp = camera.viewport
            return Rect(pad, topPx + pad, vp.width - pad, max(topPx + pad * 2, vp.height - bottomPx - extraBottom - pad))
        }

        fun fitNow(animated: Boolean) {
            val sc = sceneRef.value
            if (camera.viewport.width == 0 || sc.nodes.isEmpty()) return
            val (o, s) = camera.framing(sc.bounds, safeArea(barPx))
            cameraJob?.cancel()
            cameraJob = scope.launch { camera.animateTo(o, s, if (animated && !reduced) cameraSpec else null) }
        }
        handle.fit = { fitNow(true) }

        // The first framing, and a new one whenever the screen asks (opening, focus, fold of the device).
        LaunchedEffect(vm.fitRequest, camera.viewport, twoSided, vm.loading) {
            if (camera.viewport.width == 0 || vm.loading) return@LaunchedEffect
            if (!camera.placed) {
                val area = safeArea(barPx)
                var (o, s) = camera.framing(scene.bounds, area)
                if (s < 0.6f) {
                    // Too big to read whole: open on the centre at a readable size instead.
                    s = 0.6f
                    val root = scene.nodes[0]
                    o = if (twoSided) area.center - Offset(root.centerX, root.centerY) * s
                    else Offset(area.left - root.x * s, area.center.y - root.centerY * s)
                }
                camera.offset = o
                camera.scale = s
                camera.placed = true
            } else {
                fitNow(true)
            }
        }

        // Typing or selecting moves the view only when the node would be hidden: off screen,
        // under the keyboard, or under the bar above it.
        LaunchedEffect(scene, editing?.id, vm.selectedId, imeBottom) {
            val id = editing?.id ?: vm.selectedId ?: return@LaunchedEffect
            if (!camera.placed || drag != null) return@LaunchedEffect
            val n = scene[id] ?: return@LaunchedEffect
            val area = safeArea(max(imeBottom - bottomPx, 0f) + barPx)
            val s = camera.scale
            val left = n.x * s + camera.offset.x
            val top = n.y * s + camera.offset.y
            val right = left + n.width * s
            val bottom = top + n.height * s
            val dx = when {
                right - left > area.width -> if (n.side == MindSide.Left) area.right - right else area.left - left
                left < area.left -> area.left - left
                right > area.right -> area.right - right
                else -> 0f
            }
            val dy = when {
                top < area.top -> area.top - top
                bottom > area.bottom -> area.bottom - bottom
                else -> 0f
            }
            if (abs(dx) > 0.5f || abs(dy) > 0.5f) {
                cameraJob?.cancel()
                camera.animateTo(camera.offset + Offset(dx, dy), s, if (reduced) null else cameraSpec)
            }
        }

        // Suggestions hang off a node; bring the node and all of them into view together.
        val ghosts = vm.ghosts
        LaunchedEffect(scene, ghosts?.parentId, ghosts?.items?.size, ghosts?.loading) {
            val g = ghosts ?: return@LaunchedEffect
            if (!camera.placed || drag != null) return@LaunchedEffect
            val parent = scene[g.parentId] ?: return@LaunchedEffect
            val hung = scene.nodes.filter { it.id.startsWith(GhostPrefix) }
            if (hung.isEmpty()) return@LaunchedEffect
            val all = hung + parent
            val s = camera.scale
            val area = safeArea(barPx)
            val left = all.minOf { it.x } * s + camera.offset.x
            val right = all.maxOf { it.x + it.width } * s + camera.offset.x
            val top = all.minOf { it.y } * s + camera.offset.y
            val bottom = all.maxOf { it.y + it.height } * s + camera.offset.y
            val dx = when {
                // Wider than the screen: keep the node they hang from at the near edge.
                right - left > area.width -> if (parent.side == MindSide.Left) area.right - right else area.left - left
                left < area.left -> area.left - left
                right > area.right -> area.right - right
                else -> 0f
            }
            val dy = when {
                bottom - top > area.height -> area.top - top
                top < area.top -> area.top - top
                bottom > area.bottom -> area.bottom - bottom
                else -> 0f
            }
            if (abs(dx) > 0.5f || abs(dy) > 0.5f) {
                cameraJob?.cancel()
                camera.animateTo(camera.offset + Offset(dx, dy), s, if (reduced) null else cameraSpec)
            }
        }

        // A drag near an edge pans the map under the finger.
        val dragging = drag
        if (dragging != null) {
            LaunchedEffect(dragging) {
                val edge = with(density) { 56.dp.toPx() }
                val speed = with(density) { 900.dp.toPx() }
                var last = withFrameNanos { it }
                while (true) {
                    val now = withFrameNanos { it }
                    val dt = (now - last) / 1e9f
                    last = now
                    val p = dragging.pointer
                    val vp = camera.viewport
                    fun push(distance: Float) = ((edge - distance) / edge).coerceIn(0f, 1f)
                    val vx = push(p.x) - push(vp.width - p.x)
                    val vy = push(p.y - topPx) - push(vp.height - bottomPx - p.y)
                    if (vx != 0f || vy != 0f) {
                        camera.panBy(Offset(vx, vy) * speed * dt)
                        dragging.target = dropTarget(sceneRef.value, metrics, camera.toWorld(p), dragging)
                    }
                }
            }
        }

        LaunchedEffect(editing == null) {
            if (editing == null) runCatching { canvasFocus.requestFocus() }
        }

        val colors = MapColors(
            surface = scheme.surface,
            rootFill = scheme.primary,
            rootText = scheme.onPrimary,
            text = scheme.onSurface,
            muted = scheme.onSurfaceVariant,
            accent = scheme.primary,
            onAccent = scheme.onPrimary,
            selection = scheme.secondaryContainer,
            handle = scheme.primaryContainer,
            onHandle = scheme.onPrimaryContainer,
            lift = scheme.surfaceContainerHighest,
            outline = scheme.outline,
        )
        val selectedId = vm.selectedId

        Canvas(
            Modifier
                .fillMaxSize()
                .onSizeChanged { camera.viewport = it }
                .focusRequester(canvasFocus)
                .focusable()
                .onKeyEvent { e ->
                    if (e.type != KeyEventType.KeyDown) return@onKeyEvent false
                    canvasKey(e.key, e.isShiftPressed, e.isCtrlPressed || e.isMetaPressed, vm, sceneRef.value)
                }
                .pointerInput(metrics) {
                    val slop = viewConfiguration.touchSlop
                    var lastEmptyTap = 0L
                    var lastEmptyAt = Offset.Zero
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        cameraJob?.cancel()
                        val sc = sceneRef.value
                        val showHandles = vm.editing == null && camera.scale >= HandlesAbove
                        val hit = hitTest(sc, metrics, camera.toWorld(down.position), vm.selectedId.takeIf { showHandles })
                        val tracker = VelocityTracker()
                        tracker.addPosition(down.uptimeMillis, down.position)
                        var up = false
                        val settled = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                            while (true) {
                                val e = awaitPointerEvent()
                                if (e.changes.count { it.pressed } > 1) break
                                val c = e.changes.firstOrNull { it.id == down.id } ?: e.changes.first()
                                if (!c.pressed) { up = true; break }
                                tracker.addPosition(c.uptimeMillis, c.position)
                                if ((c.position - down.position).getDistance() > slop) break
                            }
                        }
                        val held = settled == null
                        when {
                            up -> when (hit) {
                                Hit.ChildHandle -> vm.selectedId?.let { haptics.tick(); vm.addChild(it) }
                                Hit.SiblingHandle -> vm.selectedId?.let { haptics.tick(); vm.addSibling(it) }
                                is Hit.Ghost -> { haptics.confirm(); vm.acceptGhost(hit.index) }
                                is Hit.Fold -> { haptics.tick(); vm.toggleFold(hit.id) }
                                is Hit.Node -> vm.tapNode(hit.id)
                                Hit.None -> {
                                    val again = down.uptimeMillis - lastEmptyTap < viewConfiguration.doubleTapTimeoutMillis &&
                                        (down.position - lastEmptyAt).getDistance() < slop * 4
                                    if (again) {
                                        lastEmptyTap = 0L
                                        fitNow(true)
                                    } else {
                                        lastEmptyTap = down.uptimeMillis
                                        lastEmptyAt = down.position
                                        vm.tapEmpty()
                                    }
                                }
                            }
                            held && hit is Hit.Node && hit.id != sc.root.id && vm.editing == null -> {
                                // Long press and drag: move the node.
                                val i = sc.indexOf(hit.id)
                                val subtree = HashSet<String>().also { set -> sc.nodes[i].node.walk { set += it.id } }
                                val d = DragState(hit.id, camera.toWorld(down.position) - sc.rect(i).topLeft, subtree)
                                d.pointer = down.position
                                haptics.longPress()
                                vm.select(hit.id)
                                drag = d
                                try {
                                    while (true) {
                                        val e = awaitPointerEvent()
                                        val c = e.changes.firstOrNull { it.id == down.id } ?: break
                                        if (!c.pressed) break
                                        c.consume()
                                        d.pointer = c.position
                                        d.target = dropTarget(sceneRef.value, metrics, camera.toWorld(c.position), d)
                                    }
                                    when (val t = d.target) {
                                        is DropTarget.Into -> { haptics.confirm(); vm.move(d.id, t.parentId, null, t.side) }
                                        is DropTarget.Between -> { haptics.confirm(); vm.move(d.id, t.parentId, t.index, t.side) }
                                        null -> Unit
                                    }
                                } finally {
                                    drag = null
                                }
                            }
                            else -> {
                                // Pan with one finger, zoom about the fingers with two, fling on release.
                                var single = true
                                while (true) {
                                    val e = awaitPointerEvent()
                                    val pressed = e.changes.filter { it.pressed }
                                    if (pressed.isEmpty()) break
                                    val zoom = e.calculateZoom()
                                    val pan = e.calculatePan()
                                    if (zoom != 1f) camera.zoomBy(zoom, e.calculateCentroid(useCurrent = true))
                                    camera.panBy(pan)
                                    if (pressed.size == 1 && single) {
                                        tracker.addPosition(pressed[0].uptimeMillis, pressed[0].position)
                                    } else {
                                        single = false
                                    }
                                    e.changes.forEach { if (it.positionChanged()) it.consume() }
                                }
                                if (single) {
                                    val v = tracker.calculateVelocity()
                                    if (abs(v.x) + abs(v.y) > 300f) cameraJob = scope.launch { camera.fling(v, decay) }
                                }
                            }
                        }
                    }
                },
        ) {
            if (!camera.placed) return@Canvas
            drawMap(sceneRef.value, metrics, camera, colors, palette, selectedId, editing?.id, drag, measure = { builder.measureBadge(it) })
        }

        NodeSemantics(scene, camera, vm)

        // The text being typed, laid over its node at the map's zoom.
        if (editing != null) {
            val i = scene.indexOf(editing.id)
            if (i >= 0) {
                val n = scene.nodes[i]
                val kind = metrics.kinds[metrics.kindOf(n.depth)]
                val color = when (n.depth) {
                    0 -> colors.rootText
                    1 -> palette[n.branch.mod(palette.size)].onContainer
                    else -> colors.text
                }
                val focus = remember { FocusRequester() }
                val width = with(density) { (scene.textWidths[i] + metrics.dp).toDp() }
                BasicTextField(
                    value = vm.editText,
                    onValueChange = vm::onEditText,
                    textStyle = kind.style.copy(color = color),
                    cursorBrush = SolidColor(if (n.depth == 0) colors.rootText else colors.accent),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { vm.enter() }),
                    modifier = Modifier
                        .graphicsLayer {
                            val r = scene.rect(i)
                            val t = scene.textOffset(i, metrics)
                            transformOrigin = TransformOrigin(0f, 0f)
                            scaleX = camera.scale
                            scaleY = camera.scale
                            translationX = (r.left + t.x) * camera.scale + camera.offset.x
                            translationY = (r.top + t.y) * camera.scale + camera.offset.y
                        }
                        .width(width)
                        .focusRequester(focus)
                        .onPreviewKeyEvent { e -> editKey(e.key, e.type == KeyEventType.KeyDown, e.isShiftPressed, vm) },
                    decorationBox = { inner ->
                        Box {
                            if (vm.editText.text.isEmpty()) Text(placeholder, style = kind.style, color = color.copy(alpha = 0.55f), maxLines = 1, softWrap = false)
                            inner()
                        }
                    },
                )
                LaunchedEffect(editing.id) { runCatching { focus.requestFocus() } }
            }
        }
    }
}

// ---- Keys ----

private fun editKey(key: Key, down: Boolean, shift: Boolean, vm: MindMapViewModel): Boolean {
    val id = vm.editing?.id ?: return false
    when (key) {
        Key.Tab -> if (down) { if (shift) vm.outdent(id) else vm.finishEdit(MindMapViewModel.Then.Child) }
        Key.Enter, Key.NumPadEnter -> if (shift) return false else if (down) vm.enter()
        Key.Escape -> if (down) vm.cancelEdit()
        else -> return false
    }
    return true
}

private fun canvasKey(key: Key, shift: Boolean, ctrl: Boolean, vm: MindMapViewModel, scene: MapScene): Boolean {
    if (ctrl && key == Key.Z) {
        if (shift) vm.redo() else vm.undo()
        return true
    }
    if (ctrl && key == Key.Y) {
        vm.redo()
        return true
    }
    val id = vm.selectedId
    if (id == null) {
        // Any arrow picks the centre up, so the keyboard always has somewhere to start.
        if (key in setOf(Key.DirectionLeft, Key.DirectionRight, Key.DirectionUp, Key.DirectionDown, Key.Tab)) {
            vm.select(scene.root.id)
            return true
        }
        return false
    }
    when (key) {
        Key.Tab -> if (shift) vm.outdent(id) else vm.addChild(id)
        Key.Enter, Key.NumPadEnter -> vm.addSibling(id)
        Key.Spacebar, Key.F2 -> vm.startEdit(id, selectAll = key == Key.F2)
        Key.Backspace, Key.Delete -> vm.delete(id)
        Key.Escape -> vm.select(null)
        Key.DirectionLeft, Key.DirectionRight, Key.DirectionUp, Key.DirectionDown -> neighbour(scene, id, key)?.let(vm::select)
        else -> return false
    }
    return true
}

/** The node an arrow key moves to from [id]. */
private fun neighbour(scene: MapScene, id: String, key: Key): String? {
    val i = scene.indexOf(id)
    if (i < 0) return scene.root.id
    val n = scene.nodes[i]
    val kids = scene.nodes.filter { it.parentId == id }
    fun middle(list: List<PlacedNode>) = list.getOrNull(list.size / 2)?.id
    when (key) {
        Key.DirectionRight -> return when {
            n.depth == 0 -> middle(kids.filter { it.side == MindSide.Right })
            n.side == MindSide.Right -> middle(kids)
            else -> n.parentId
        }
        Key.DirectionLeft -> return when {
            n.depth == 0 -> middle(kids.filter { it.side == MindSide.Left })
            n.side == MindSide.Left -> middle(kids)
            else -> n.parentId
        }
        else -> Unit
    }
    val up = key == Key.DirectionUp
    // The closest node above or below, favouring ones in the same column.
    var best: PlacedNode? = null
    var bestCost = Float.MAX_VALUE
    for (o in scene.nodes) {
        if (o.id == id || o.side != n.side || o.depth == 0 || scene.isGhost(scene.indexOf(o.id))) continue
        val dy = o.centerY - n.centerY
        if (if (up) dy >= 0f else dy <= 0f) continue
        val cost = abs(dy) + abs(o.innerX - n.innerX) * 3f + if (o.parentId == n.parentId) 0f else 1f
        if (cost < bestCost) { bestCost = cost; best = o }
    }
    return best?.id
}

// ---- Hit testing ----

private fun childHandleCenter(n: PlacedNode, m: MapMetrics): Offset =
    Offset(if (n.side == MindSide.Left && n.depth > 0) n.x - m.handleOut else n.right + m.handleOut, n.centerY)

private fun siblingHandleCenter(n: PlacedNode, m: MapMetrics): Offset = Offset(n.centerX, n.bottom + m.siblingOut)

private fun hitTest(scene: MapScene, m: MapMetrics, w: Offset, handlesFor: String?): Hit {
    val sel = scene[handlesFor]
    if (sel != null && !scene.isGhost(scene.indexOf(sel.id))) {
        if ((w - childHandleCenter(sel, m)).getDistance() <= m.touch) return Hit.ChildHandle
        if (sel.depth > 0 && (w - siblingHandleCenter(sel, m)).getDistance() <= m.touch * 0.9f) return Hit.SiblingHandle
    }
    val slack = m.spacing.sibling / 2f
    val nodes = scene.nodes
    for (i in nodes.indices) {
        val n = nodes[i]
        if (w.y < n.y - slack || w.y > n.bottom + slack) continue
        val badge = scene.hasBadge(i)
        val left = n.side == MindSide.Left && n.depth > 0
        // The fold badge can be hit a little outside the box, where there is only link.
        val reach = if (badge) m.dp * 12f else 0f
        val x0 = if (left) n.x - reach else n.x
        val x1 = if (left) n.right else n.right + reach
        if (w.x < x0 || w.x > x1) continue
        if (scene.isGhost(i)) {
            val idx = n.id.removePrefix(GhostPrefix).toIntOrNull() ?: return Hit.None
            return Hit.Ghost(idx)
        }
        if (badge) {
            val zone = m.badgeSpace + m.dp * 6f
            val inBadge = if (left) w.x <= n.x + zone else w.x >= n.right - zone
            if (inBadge) return Hit.Fold(n.id)
        }
        return Hit.Node(n.id)
    }
    return Hit.None
}

/** Where the dragged node would go if released at [w]. Never inside its own subtree, never onto a ghost. */
private fun dropTarget(scene: MapScene, m: MapMetrics, w: Offset, drag: DragState): DropTarget? {
    val nodes = scene.nodes
    val rootId = scene.root.id
    val dragged = scene[drag.id]
    fun sideAt(): MindSide? = if (!scene.twoSided) null else if (w.x < nodes[0].centerX) MindSide.Left else MindSide.Right
    fun between(n: PlacedNode, after: Boolean): DropTarget? {
        val parentId = n.parentId ?: return null
        val siblings = scene.root.find(parentId)?.children ?: return null
        val at = siblings.indexOfFirst { it.id == n.id }
        if (at < 0) return null
        val index = if (after) at + 1 else at
        // Dropping a node next to itself changes nothing: show no target.
        if (dragged?.parentId == parentId) {
            val from = siblings.indexOfFirst { it.id == drag.id }
            if ((index == from || index == from + 1) && (parentId != rootId || dragged.side == n.side)) return null
        }
        return DropTarget.Between(parentId, index, if (parentId == rootId && scene.twoSided) n.side else null, n.id, after)
    }
    var nearest: PlacedNode? = null
    var nearestDistance = Float.MAX_VALUE
    for (i in nodes.indices) {
        val n = nodes[i]
        if (n.id in drag.subtree || scene.isGhost(i)) continue
        val dx = max(0f, max(n.x - w.x, w.x - n.right))
        val dy = max(0f, max(n.y - w.y, w.y - n.bottom))
        if (dx == 0f && dy == 0f) {
            if (n.depth == 0) return if (dragged?.parentId == rootId && (!scene.twoSided || dragged.side == sideAt())) null else DropTarget.Into(n.id, sideAt())
            // The outer quarters of a box mean "beside it"; the middle means "into it".
            val edge = n.height * 0.25f
            return when {
                w.y < n.y + edge -> between(n, after = false)
                w.y > n.bottom - edge -> between(n, after = true)
                dragged?.parentId == n.id -> null
                else -> DropTarget.Into(n.id, null)
            }
        }
        if (n.depth == 0) continue
        val d = dx * 1.5f + dy
        if (d < nearestDistance) { nearestDistance = d; nearest = n }
    }
    val n = nearest ?: return null
    if (nearestDistance > m.dp * 72f) return null
    return between(n, after = w.y > n.centerY)
}

// ---- Drawing ----

internal class MapColors(
    val surface: Color,
    val rootFill: Color,
    val rootText: Color,
    val text: Color,
    val muted: Color,
    val accent: Color,
    val onAccent: Color,
    val selection: Color,
    val handle: Color,
    val onHandle: Color,
    val lift: Color,
    val outline: Color,
)

private fun DrawScope.drawMap(
    scene: MapScene,
    m: MapMetrics,
    camera: MindMapCamera,
    c: MapColors,
    palette: List<BranchColors>,
    selectedId: String?,
    editingId: String?,
    drag: DragState?,
    measure: (String) -> TextLayoutResult,
) {
    val p = scene.progress.value
    val s = camera.scale
    val o = camera.offset
    val nodes = scene.nodes
    val margin = m.dp * 48f
    val view = Rect(-o.x / s - margin, -o.y / s - margin, (size.width - o.x) / s + margin, (size.height - o.y) / s + margin)
    val bars = s < BarsBelow
    val path = Path()
    val dash = PathEffect.dashPathEffect(floatArrayOf(m.dp * 5f, m.dp * 4f))
    fun branch(n: PlacedNode): BranchColors = palette[n.branch.coerceAtLeast(0) % palette.size]
    fun dim(i: Int): Float = scene.alpha(i, p) * if (drag != null && nodes[i].id in drag.subtree) 0.3f else 1f

    withTransform({
        translate(o.x, o.y)
        scale(s, s, pivot = Offset.Zero)
    }) {
        // Links first, so every node sits on top of the curves that reach it.
        for (i in 1 until nodes.size) {
            val j = scene.parent[i]
            if (j < 0) continue
            val n = nodes[i]
            val pn = nodes[j]
            val x = scene.x(i, p)
            val y = scene.y(i, p)
            val px = scene.x(j, p)
            val py = scene.y(j, p)
            if (max(x + n.width, px + pn.width) < view.left || minOf(x, px) > view.right ||
                max(y + n.height, py + pn.height) < view.top || minOf(y, py) > view.bottom
            ) continue
            val left = n.side == MindSide.Left
            // Pills hide a little of the curve under their rounded ends, so it never shows a gap.
            val tuck = m.dp * 8f
            val sx = when {
                pn.depth >= 2 -> if (left) px else px + pn.width
                left -> px + tuck
                else -> px + pn.width - tuck
            }
            val sy = py + scene.linkY(j, m)
            val ex = when {
                n.depth >= 2 -> if (left) x + n.width else x
                left -> x + n.width - tuck
                else -> x + tuck
            }
            val ey = y + scene.linkY(i, m)
            val mid = (sx + ex) / 2f
            path.rewind()
            path.moveTo(sx, sy)
            path.cubicTo(mid, sy, mid, ey, ex, ey)
            val ghost = scene.isGhost(i)
            drawPath(
                path,
                color = branch(n).line,
                alpha = dim(i) * if (ghost) 0.55f else 1f,
                style = Stroke(m.linkWidth(n.depth), cap = StrokeCap.Round, pathEffect = if (ghost) dash else null),
            )
        }

        for (i in nodes.indices) {
            val n = nodes[i]
            val x = scene.x(i, p)
            val y = scene.y(i, p)
            if (x + n.width < view.left || x > view.right || y + n.height < view.top || y > view.bottom) continue
            drawNode(scene, i, x, y, m, c, branch(n), dim(i), bars, selected = n.id == selectedId, editing = n.id == editingId, dash = dash, measure = measure)
        }

        // Where the drag would land.
        when (val t = drag?.target) {
            is DropTarget.Into -> scene[t.parentId]?.let { n ->
                val k = m.kinds[m.kindOf(n.depth)]
                val grow = m.dp * 4f
                val r = CornerRadius(minOf(k.corner, n.height / 2f) + grow)
                drawRoundRect(c.accent, Offset(n.x - grow, n.y - grow), Size(n.width + grow * 2, n.height + grow * 2), r, alpha = 0.14f)
                drawRoundRect(c.accent, Offset(n.x - grow, n.y - grow), Size(n.width + grow * 2, n.height + grow * 2), r, style = Stroke(m.dp * 3f))
            }
            is DropTarget.Between -> scene[t.neighbourId]?.let { n ->
                val gap = m.spacing.sibling / 2f
                val ly = if (t.after) n.bottom + gap else n.y - gap
                val inner = n.innerX
                drawLine(c.accent, Offset(n.x, ly), Offset(n.right, ly), m.dp * 3f, StrokeCap.Round)
                drawCircle(c.accent, m.dp * 5f, Offset(inner, ly))
                drawCircle(c.surface, m.dp * 2f, Offset(inner, ly))
            }
            null -> Unit
        }

        // The add handles of the selected node.
        val sel = scene.indexOf(selectedId)
        if (sel >= 0 && editingId == null && drag == null && s >= HandlesAbove && !scene.isGhost(sel)) {
            val n = nodes[sel]
            val shown = n.moved(scene.x(sel, p) - n.x, scene.y(sel, p) - n.y)
            val a = childHandleCenter(shown, m)
            drawCircle(c.surface, m.handleRadius + m.dp * 2f, a)
            drawCircle(c.accent, m.handleRadius, a)
            plus(a, m.dp * 6f, m.dp * 2.2f, c.onAccent)
            if (n.depth > 0) {
                val b = siblingHandleCenter(shown, m)
                drawCircle(c.surface, m.siblingRadius + m.dp * 2f, b)
                drawCircle(c.handle, m.siblingRadius, b)
                plus(b, m.dp * 4.5f, m.dp * 1.8f, c.onHandle)
            }
        }

        // The node in the hand.
        if (drag != null) {
            val i = scene.indexOf(drag.id)
            if (i >= 0) {
                val n = nodes[i]
                val at = camera.toWorld(drag.pointer) - drag.grab
                if (n.depth >= 2) {
                    val grow = m.dp * 6f
                    drawRoundRect(c.lift, Offset(at.x - grow, at.y - grow / 2), Size(n.width + grow * 2, n.height + grow), CornerRadius(m.dp * 12f), alpha = 0.95f)
                }
                drawNode(scene, i, at.x, at.y, m, c, branch(n), 0.95f, bars = false, selected = false, editing = false, dash = dash, measure = measure)
            }
        }
    }
}

private fun DrawScope.plus(center: Offset, arm: Float, width: Float, color: Color) {
    drawLine(color, center - Offset(arm, 0f), center + Offset(arm, 0f), width, StrokeCap.Round)
    drawLine(color, center - Offset(0f, arm), center + Offset(0f, arm), width, StrokeCap.Round)
}

private fun DrawScope.drawNode(
    scene: MapScene,
    i: Int,
    x: Float,
    y: Float,
    m: MapMetrics,
    c: MapColors,
    branch: BranchColors,
    alpha: Float,
    bars: Boolean,
    selected: Boolean,
    editing: Boolean,
    dash: PathEffect,
    measure: (String) -> TextLayoutResult,
) {
    val n = scene.nodes[i]
    val k = m.kinds[m.kindOf(n.depth)]
    val ghost = scene.isGhost(i)
    val left = n.side == MindSide.Left && n.depth > 0
    val corner = CornerRadius(minOf(k.corner, n.height / 2f))
    val topLeft = Offset(x, y)
    val box = Size(n.width, n.height)
    val textAt = topLeft + scene.textOffset(i, m)
    val text = scene.texts[i]

    if (selected || editing) {
        // Pills get a ring just outside them; text nodes a soft plate that stops at their underline.
        val g = m.dp * 3f
        val ringAt = if (n.depth >= 2) Offset(x - g, y - g / 2f) else Offset(x - g, y - g)
        val ringSize = if (n.depth >= 2) Size(n.width + g * 2, n.height + g) else Size(n.width + g * 2, n.height + g * 2)
        val r = CornerRadius(corner.x + g)
        if (n.depth >= 2) drawRoundRect(c.selection, ringAt, ringSize, r, alpha = 0.75f * alpha)
        drawRoundRect(c.accent, ringAt, ringSize, r, style = Stroke(m.dp * 2f), alpha = alpha)
    }

    val textColor: Color
    when {
        ghost -> {
            drawRoundRect(branch.container, topLeft, box, corner, alpha = 0.35f * alpha)
            drawRoundRect(branch.line, topLeft, box, corner, style = Stroke(m.dp * 1.5f, pathEffect = dash), alpha = 0.8f * alpha)
            textColor = c.text
        }
        n.depth == 0 -> {
            drawRoundRect(c.rootFill, topLeft, box, corner, alpha = alpha)
            textColor = c.rootText
        }
        n.depth == 1 -> {
            drawRoundRect(branch.container, topLeft, box, corner, alpha = alpha)
            textColor = branch.onContainer
        }
        else -> {
            val w = m.linkWidth(n.depth)
            val ly = y + n.height - w / 2f
            drawLine(branch.line, Offset(x, ly), Offset(x + n.width, ly), w, StrokeCap.Round, alpha = alpha)
            textColor = c.text
        }
    }

    if (bars) {
        if (n.depth >= 2 || ghost) {
            val h = max(m.dp * 6f, text.size.height * 0.34f)
            drawRoundRect(if (ghost) branch.line else c.muted, Offset(textAt.x, textAt.y + (text.size.height - h) / 2f), Size(scene.textWidths[i], h), CornerRadius(h / 2f), alpha = 0.38f * alpha)
        }
    } else if (!editing) {
        drawText(text, color = textColor, topLeft = textAt, alpha = if (ghost) 0.85f * alpha else alpha)
    }

    if (scene.hasBadge(i) && !bars) {
        val center = topLeft + scene.badgeCenter(i, m)
        val hidden = n.node.descendantCount
        if (n.node.folded) {
            val label = measure(if (hidden > 99) "99+" else hidden.toString())
            val half = max(m.badgeRadius, label.size.width / 2f + m.dp * 4f)
            // A wide count grows away from the text, toward the outer edge.
            val bx = if (left) minOf(center.x - m.badgeRadius, center.x + m.badgeRadius - half * 2) else center.x - m.badgeRadius
            drawRoundRect(branch.line, Offset(bx, center.y - m.badgeRadius), Size(half * 2, m.badgeRadius * 2), CornerRadius(m.badgeRadius), alpha = alpha)
            drawText(label, color = branch.onLine, topLeft = Offset(bx + half - label.size.width / 2f, center.y - label.size.height / 2f), alpha = alpha)
        } else {
            // Open: a small ring where the children leave. One tap folds them away.
            drawCircle(if (n.depth == 1) branch.onContainer else branch.line, m.dp * 4.5f, center, style = Stroke(m.dp * 1.6f), alpha = 0.9f * alpha)
        }
    }
}

// ---- Accessibility ----

/**
 * One invisible box per node on screen, so TalkBack can read the map and act on it. The
 * boxes take no touches; the canvas underneath keeps handling those.
 */
@Composable
private fun NodeSemantics(scene: MapScene, camera: MindMapCamera, vm: MindMapViewModel) {
    val visible by remember(scene) {
        derivedStateOf {
            val s = camera.scale
            val o = camera.offset
            val vp = camera.viewport
            if (!camera.placed || s < 0.3f) {
                emptyList()
            } else {
                val out = ArrayList<Int>()
                for (i in scene.nodes.indices) {
                    val n = scene.nodes[i]
                    val l = n.x * s + o.x
                    val t = n.y * s + o.y
                    if (l + n.width * s < 0 || l > vp.width || t + n.height * s < 0 || t > vp.height) continue
                    out += i
                    if (out.size >= 160) break
                }
                out
            }
        }
    }
    val selectedId = vm.selectedId
    val rootId = scene.root.id
    val assist = vm.assist.available
    Layout(
        content = {
            for (i in visible) {
                val n = scene.nodes[i]
                key(n.id) {
                    if (scene.isGhost(i)) {
                        val idx = n.id.removePrefix(GhostPrefix).toIntOrNull()
                        Box(Modifier.semantics {
                            contentDescription = if (idx == null) "Thinking of suggestions" else "Suggestion: ${n.node.text}"
                            if (idx != null) onClick("Add to map") { vm.acceptGhost(idx); true }
                        })
                    } else {
                        val node = n.node
                        val isSelected = n.id == selectedId
                        Box(Modifier.semantics {
                            contentDescription = describe(node, n.depth)
                            selected = isSelected
                            onClick(if (isSelected) "Edit text" else "Select") { vm.tapNode(n.id); true }
                            customActions = buildList {
                                add(CustomAccessibilityAction("Edit text") { vm.startEdit(n.id); true })
                                add(CustomAccessibilityAction("Add child") { vm.addChild(n.id); true })
                                if (n.id != rootId) {
                                    add(CustomAccessibilityAction("Add sibling") { vm.addSibling(n.id); true })
                                    add(CustomAccessibilityAction("Move up") { vm.moveBy(n.id, -1); true })
                                    add(CustomAccessibilityAction("Move down") { vm.moveBy(n.id, 1); true })
                                    add(CustomAccessibilityAction("Indent") { vm.indent(n.id); true })
                                    add(CustomAccessibilityAction("Outdent") { vm.outdent(n.id); true })
                                    if (node.children.isNotEmpty()) add(CustomAccessibilityAction(if (node.folded) "Unfold" else "Fold") { vm.toggleFold(n.id); true })
                                    add(CustomAccessibilityAction("Focus on branch") { vm.focus(n.id); true })
                                    add(CustomAccessibilityAction("Delete") { vm.delete(n.id); true })
                                }
                                if (assist) add(CustomAccessibilityAction("Expand with suggestions") { vm.expand(n.id); true })
                            }
                        })
                    }
                }
            }
        },
        modifier = Modifier.fillMaxSize(),
    ) { measurables, constraints ->
        val s = camera.scale
        val list = visible
        val count = minOf(measurables.size, list.size)
        val placeables = Array(count) { k ->
            val n = scene.nodes.getOrNull(list[k])
            measurables[k].measure(Constraints.fixed(((n?.width ?: 1f) * s).roundToInt().coerceAtLeast(1), ((n?.height ?: 1f) * s).roundToInt().coerceAtLeast(1)))
        }
        layout(constraints.maxWidth, constraints.maxHeight) {
            val o = camera.offset
            for (k in 0 until count) {
                val n = scene.nodes.getOrNull(list[k]) ?: continue
                placeables[k].place((n.x * s + o.x).roundToInt(), (n.y * s + o.y).roundToInt())
            }
        }
    }
}

/** "Flights, level 2, 3 children, folded" */
internal fun describe(node: MindNode, depth: Int): String = buildString {
    append(node.text.ifBlank { "Empty node" })
    append(if (depth == 0) ", centre of the map" else ", level $depth")
    when (val k = node.children.size) {
        0 -> append(", no children")
        1 -> append(", 1 child")
        else -> append(", $k children")
    }
    if (node.folded && node.children.isNotEmpty()) append(", folded, ${node.descendantCount} hidden")
    if (!node.note.isNullOrBlank()) append(", has a note")
}
