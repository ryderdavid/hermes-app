package com.ryderdavid.hermes.ui.mindmap

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.ryderdavid.hermes.data.mindmap.MindNode
import com.ryderdavid.hermes.ui.components.ReadableWidth
import com.ryderdavid.hermes.ui.theme.mindMapBranchPalette
import com.ryderdavid.hermes.ui.util.LocalHaptics
import kotlin.math.abs
import kotlinx.coroutines.launch

/** One visible line of the outline. */
private class OutlineRow(
    val node: MindNode,
    val depth: Int,
    val parentId: String?,
    val index: Int,
    val branch: Int,
    /** Its children are showing right below it. */
    val open: Boolean,
)

/** Where a dragged row would land: under [parentId] at [index], drawn as a line at [depth] below row [after]. */
private data class OutlineDrop(val parentId: String, val index: Int, val depth: Int, val lineItem: Int, val below: Boolean)

private val Indent = 22.dp
private val SwipeTrigger = 52.dp

/**
 * The same map as an indented list. Tap a line to type in it; swipe it right or left to
 * indent or outdent; drag its handle to move it. Every change goes through the same
 * model and undo stack as the map view.
 */
@Composable
internal fun MindMapOutline(vm: MindMapViewModel, contentPadding: PaddingValues, modifier: Modifier = Modifier) {
    val root = vm.display
    val rows = remember(root) {
        val out = ArrayList<OutlineRow>()
        fun visit(n: MindNode, depth: Int, parentId: String?, index: Int, branch: Int) {
            if (n.id.startsWith(GhostPrefix)) return
            val kids = n.children.filter { !it.id.startsWith(GhostPrefix) }
            val open = kids.isNotEmpty() && (depth == 0 || !n.folded)
            out += OutlineRow(n, depth, parentId, index, branch, open)
            if (open) kids.forEachIndexed { i, c -> visit(c, depth + 1, n.id, i, if (depth == 0) i else branch) }
        }
        visit(root, 0, null, 0, -1)
        out
    }
    val listState = rememberLazyListState()
    val density = LocalDensity.current
    val haptics = LocalHaptics.current
    val scheme = MaterialTheme.colorScheme
    val palette = remember(scheme) { mindMapBranchPalette(scheme) }
    val indentPx = with(density) { Indent.toPx() }
    val startPx = with(density) { 16.dp.toPx() }

    var dragId by remember { mutableStateOf<String?>(null) }
    var dragSubtree by remember { mutableStateOf(emptySet<String>()) }
    // The finger's y in list coordinates, and where it was when the drag began.
    var dragY by remember { mutableFloatStateOf(0f) }
    var dragStartY by remember { mutableFloatStateOf(0f) }
    var dragStartOffset by remember { mutableFloatStateOf(0f) }
    var drop by remember { mutableStateOf<OutlineDrop?>(null) }

    fun findDrop(): OutlineDrop? {
        val items = listState.layoutInfo.visibleItemsInfo
        var best: OutlineDrop? = null
        for (item in items) {
            val row = rows.getOrNull(item.index) ?: continue
            if (row.node.id in dragSubtree) continue
            val top = item.offset.toFloat()
            val bottom = top + item.size
            val inside = dragY >= top && dragY < bottom
            val lastChance = item === items.last() && dragY >= bottom
            if (!inside && !lastChance) continue
            val upper = dragY < top + item.size / 2f
            best = when {
                row.parentId == null -> OutlineDrop(row.node.id, 0, 1, item.index, below = true)
                upper -> OutlineDrop(row.parentId, row.index, row.depth, item.index, below = false)
                row.open -> OutlineDrop(row.node.id, 0, row.depth + 1, item.index, below = true)
                else -> OutlineDrop(row.parentId, row.index + 1, row.depth, item.index, below = true)
            }
        }
        return best
    }

    // Dragging near the top or bottom scrolls the list.
    if (dragId != null) {
        LaunchedEffect(dragId) {
            val edge = with(density) { 72.dp.toPx() }
            val speed = with(density) { 700.dp.toPx() }
            var last = withFrameNanos { it }
            while (true) {
                val now = withFrameNanos { it }
                val dt = (now - last) / 1e9f
                last = now
                val info = listState.layoutInfo
                val top = info.viewportStartOffset + info.beforeContentPadding.toFloat()
                val bottom = info.viewportEndOffset - info.afterContentPadding.toFloat()
                val v = when {
                    dragY < top + edge -> -((top + edge - dragY) / edge).coerceIn(0f, 1f)
                    dragY > bottom - edge -> ((dragY - (bottom - edge)) / edge).coerceIn(0f, 1f)
                    else -> 0f
                }
                if (v != 0f) {
                    listState.scrollBy(v * speed * dt)
                    drop = findDrop()
                }
            }
        }
    }

    val accent = scheme.primary
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            state = listState,
            contentPadding = contentPadding,
            modifier = Modifier
                .widthIn(max = ReadableWidth.dp)
                .fillMaxSize()
                .drawWithContent {
                    drawContent()
                    val d = drop ?: return@drawWithContent
                    val item = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == d.lineItem } ?: return@drawWithContent
                    val y = item.offset + (if (d.below) item.size else 0) - listState.layoutInfo.viewportStartOffset.toFloat()
                    val x = startPx + indentPx * d.depth
                    drawLine(accent, Offset(x, y), Offset(size.width - startPx, y), 3.dp.toPx(), StrokeCap.Round)
                    drawCircle(accent, 5.dp.toPx(), Offset(x, y))
                },
        ) {
            itemsIndexed(rows, key = { _, r -> r.node.id }) { itemIndex, row ->
                val id = row.node.id
                val isDragged = dragId == id
                val inDrag = id in dragSubtree
                val editing = vm.editing?.id == id
                val selected = vm.selectedId == id
                val swipe = remember { Animatable(0f) }
                val scope = rememberCoroutineScope()
                val line = if (row.branch >= 0) palette[row.branch % palette.size].line else scheme.primary
                val guide = scheme.outlineVariant
                Row(
                    Modifier
                        .animateItem()
                        .zIndex(if (isDragged) 1f else 0f)
                        .fillMaxWidth()
                        .graphicsLayer {
                            translationX = swipe.value
                            if (isDragged) {
                                val item = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == itemIndex }
                                translationY = (dragY - dragStartY) + (dragStartOffset - (item?.offset?.toFloat() ?: dragStartOffset))
                            }
                            alpha = if (inDrag && !isDragged) 0.35f else 1f
                        }
                        .padding(horizontal = 8.dp, vertical = 1.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            when {
                                isDragged -> scheme.surfaceContainerHighest
                                selected -> scheme.secondaryContainer.copy(alpha = 0.7f)
                                else -> scheme.surface.copy(alpha = 0f)
                            },
                        )
                        .drawBehind {
                            // One guide per level the line sits under; its own level is drawn in the branch colour.
                            for (level in 1..row.depth) {
                                val x = 8.dp.toPx() + indentPx * (level - 1) + indentPx / 2f
                                drawLine(if (level == row.depth) line.copy(alpha = 0.55f) else guide, Offset(x, 0f), Offset(x, size.height), 1.5.dp.toPx())
                            }
                        }
                        .pointerInput(id, row.depth) {
                            val limit = 72.dp.toPx()
                            val trigger = SwipeTrigger.toPx()
                            var armed = false
                            detectHorizontalDragGestures(
                                onDragEnd = {
                                    val v = swipe.value
                                    scope.launch { swipe.animateTo(0f) }
                                    if (v > trigger) vm.indent(id) else if (v < -trigger) vm.outdent(id)
                                },
                                onDragCancel = { scope.launch { swipe.animateTo(0f) } },
                            ) { change, amount ->
                                if (row.depth == 0) return@detectHorizontalDragGestures
                                change.consume()
                                val next = (swipe.value + amount).coerceIn(-limit, limit)
                                val nowArmed = abs(next) > trigger
                                if (nowArmed && !armed) haptics.tick()
                                armed = nowArmed
                                scope.launch { swipe.snapTo(next) }
                            }
                        }
                        .heightIn(min = 48.dp)
                        .padding(start = Indent * row.depth)
                        .semantics(mergeDescendants = true) {
                            contentDescription = describe(row.node, row.depth)
                            customActions = buildList {
                                add(CustomAccessibilityAction("Add child") { vm.addChild(id); true })
                                if (row.depth > 0) {
                                    add(CustomAccessibilityAction("Add sibling") { vm.addSibling(id); true })
                                    add(CustomAccessibilityAction("Indent") { vm.indent(id); true })
                                    add(CustomAccessibilityAction("Outdent") { vm.outdent(id); true })
                                    add(CustomAccessibilityAction("Move up") { vm.moveBy(id, -1); true })
                                    add(CustomAccessibilityAction("Move down") { vm.moveBy(id, 1); true })
                                    add(CustomAccessibilityAction("Focus on branch") { vm.focus(id); true })
                                    add(CustomAccessibilityAction("Delete") { vm.delete(id); true })
                                }
                            }
                        },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val kids = row.node.children.size
                    // Fold toggle, or a bullet on a leaf.
                    Box(
                        Modifier
                            .size(40.dp)
                            .then(
                                if (kids > 0 && row.depth > 0) Modifier.clip(CircleShape).clickable(onClickLabel = if (row.open) "Fold" else "Unfold") { haptics.tick(); vm.toggleFold(id) }
                                else Modifier,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        when {
                            row.depth == 0 -> Box(Modifier.size(10.dp).background(scheme.primary, CircleShape))
                            kids > 0 -> Icon(if (row.open) Icons.Rounded.KeyboardArrowDown else Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = line)
                            else -> Box(Modifier.size(6.dp).background(line.copy(alpha = 0.8f), CircleShape))
                        }
                    }
                    val style = when (row.depth) {
                        0 -> MaterialTheme.typography.titleMediumEmphasized
                        1 -> MaterialTheme.typography.bodyLargeEmphasized
                        else -> MaterialTheme.typography.bodyLarge
                    }
                    if (editing) {
                        val focus = remember { FocusRequester() }
                        BasicTextField(
                            value = vm.editText,
                            onValueChange = vm::onEditText,
                            textStyle = style.copy(color = scheme.onSurface),
                            cursorBrush = SolidColor(scheme.primary),
                            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { vm.enter() }),
                            modifier = Modifier
                                .weight(1f)
                                .padding(vertical = 10.dp)
                                .focusRequester(focus)
                                .onPreviewKeyEvent { e -> outlineKey(e.key, e.type == KeyEventType.KeyDown, e.isShiftPressed, vm) },
                            decorationBox = { inner ->
                                Box {
                                    if (vm.editText.text.isEmpty()) Text(if (row.depth == 0) "Central idea" else "New idea", style = style, color = scheme.onSurfaceVariant.copy(alpha = 0.7f))
                                    inner()
                                }
                            },
                        )
                        LaunchedEffect(id) { runCatching { focus.requestFocus() } }
                    } else {
                        Text(
                            row.node.text.ifBlank { "Empty" },
                            style = style,
                            color = if (row.node.text.isBlank()) scheme.onSurfaceVariant else scheme.onSurface,
                            modifier = Modifier
                                .weight(1f)
                                .clickable(onClickLabel = "Edit text", indication = null, interactionSource = null) { vm.startEdit(id) }
                                .padding(vertical = 10.dp),
                        )
                    }
                    if (row.node.folded && kids > 0 && row.depth > 0) {
                        Surface(color = line, contentColor = palette[row.branch.coerceAtLeast(0) % palette.size].onLine, shape = CircleShape, modifier = Modifier.padding(start = 8.dp)) {
                            Text(row.node.descendantCount.let { if (it > 99) "99+" else it.toString() }, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp))
                        }
                    }
                    if (row.depth > 0) {
                        Box(
                            Modifier
                                .size(48.dp)
                                .pointerInput(id) {
                                    detectDragGestures(
                                        onDragStart = { at ->
                                            val item = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == id } ?: return@detectDragGestures
                                            if (vm.editing != null) vm.finishEdit(MindMapViewModel.Then.Stop)
                                            haptics.longPress()
                                            dragSubtree = HashSet<String>().also { set -> row.node.walk { set += it.id } }
                                            dragStartOffset = item.offset.toFloat()
                                            dragStartY = item.offset + at.y
                                            dragY = dragStartY
                                            dragId = id
                                        },
                                        onDragEnd = {
                                            val d = drop
                                            if (d != null && dragId != null) {
                                                haptics.confirm()
                                                vm.move(id, d.parentId, d.index, null)
                                            }
                                            dragId = null; dragSubtree = emptySet(); drop = null
                                        },
                                        onDragCancel = { dragId = null; dragSubtree = emptySet(); drop = null },
                                    ) { change, amount ->
                                        if (dragId == null) return@detectDragGestures
                                        change.consume()
                                        dragY += amount.y
                                        drop = findDrop()
                                    }
                                }
                                .semantics { contentDescription = "Drag to move" },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Rounded.DragIndicator, null, tint = scheme.onSurfaceVariant.copy(alpha = 0.7f))
                        }
                    } else {
                        Box(Modifier.size(48.dp))
                    }
                }
            }
        }
    }
}

private fun outlineKey(key: androidx.compose.ui.input.key.Key, down: Boolean, shift: Boolean, vm: MindMapViewModel): Boolean {
    val id = vm.editing?.id ?: return false
    when (key) {
        // In a list, Tab indents the line itself, as every outliner does.
        androidx.compose.ui.input.key.Key.Tab -> if (down) { if (shift) vm.outdent(id) else vm.indent(id) }
        androidx.compose.ui.input.key.Key.Enter, androidx.compose.ui.input.key.Key.NumPadEnter -> if (shift) return false else if (down) vm.enter()
        androidx.compose.ui.input.key.Key.Escape -> if (down) vm.cancelEdit()
        else -> return false
    }
    return true
}
