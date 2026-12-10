package com.ryderdavid.hermes.ui.chat

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CallMerge
import androidx.compose.material.icons.automirrored.rounded.CallSplit
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.ryderdavid.hermes.data.chat.BranchChat
import com.ryderdavid.hermes.data.chat.BranchGraph
import com.ryderdavid.hermes.data.chat.BranchLink
import com.ryderdavid.hermes.data.chat.BranchRail
import com.ryderdavid.hermes.data.chat.BranchRow
import com.ryderdavid.hermes.data.chat.BranchRowKind
import com.ryderdavid.hermes.data.chat.RailKind
import com.ryderdavid.hermes.data.chat.buildBranchGraph
import com.ryderdavid.hermes.ui.components.reducedMotion
import com.ryderdavid.hermes.ui.util.relativeTime
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The family a chat belongs to, as a rail: the chat it began in at the top, each branch
 * leaving to the right. A tap opens a chat. [onMergeBack] offers "Bring conclusions back"
 * on branches that have not been merged yet; leave it null to hide the action.
 *
 * [chats] is what the server lists for [connectionId]; while that list is still loading
 * pass [chatsComplete] = false so nothing is called missing.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BranchMapSheet(
    links: List<BranchLink>,
    connectionId: String,
    sessionId: String?,
    chats: List<BranchChat>,
    onOpen: (sessionId: String) -> Unit,
    onDismiss: () -> Unit,
    onMergeBack: ((BranchLink) -> Unit)? = null,
    chatsComplete: Boolean = true,
) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        BranchMapContent(
            links, connectionId, sessionId, chats,
            onOpen = { onDismiss(); onOpen(it) },
            onMergeBack = onMergeBack?.let { merge -> { link: BranchLink -> onDismiss(); merge(link) } },
            chatsComplete = chatsComplete,
            modifier = Modifier.navigationBarsPadding(),
        )
    }
}

/** The sheet's content on its own, for a pane or a preview. */
@Composable
fun BranchMapContent(
    links: List<BranchLink>,
    connectionId: String,
    sessionId: String?,
    chats: List<BranchChat>,
    onOpen: (sessionId: String) -> Unit,
    modifier: Modifier = Modifier,
    onMergeBack: ((BranchLink) -> Unit)? = null,
    chatsComplete: Boolean = true,
) {
    var expanded by rememberSaveable(connectionId, sessionId) { mutableStateOf(emptyList<String>()) }
    val graph = remember(links, connectionId, sessionId, chats, expanded, chatsComplete) {
        buildBranchGraph(links, connectionId, sessionId, chats, expanded.toSet(), chatsComplete = chatsComplete)
    }
    Column(modifier.fillMaxWidth()) {
        Column(Modifier.padding(start = 24.dp, end = 24.dp, bottom = 8.dp)) {
            Text("Branch map", style = MaterialTheme.typography.headlineSmall)
            Text(
                if (graph.isEmpty) "This chat has no branches yet. Branch from any reply, or turn on auto-branch." else branchMapSummary(graph),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        if (graph.isEmpty) {
            Spacer(Modifier.size(24.dp))
        } else {
            BranchRailList(graph, onOpen, onMergeBack, onExpand = { expanded = expanded + it })
        }
    }
}

/** "4 chats · 2 running". */
internal fun branchMapSummary(graph: BranchGraph): String =
    listOfNotNull("${graph.chatCount} chats", if (graph.runningCount > 0) "${graph.runningCount} running" else null).joinToString(" · ")

/**
 * What a screen reader says for a row: the chat, how it relates to its parent, and its state.
 * [started] is the spoken age of the branch ("2 hours ago"), or blank.
 */
internal fun branchRowDescription(row: BranchRow, started: String): String {
    if (row.kind == BranchRowKind.Stub) {
        return "Show ${row.hiddenCount} nested ${if (row.hiddenCount == 1) "branch" else "branches"} under ${row.title}"
    }
    val relation = when {
        row.link == null -> "Where this family of chats began"
        else -> "Branch of ${row.parentTitle ?: "another chat"}" + if (started.isNotBlank()) ", started $started" else ""
    }
    val states = listOfNotNull(
        if (row.auto) "automatic" else null,
        if (row.mergedBackAt != null) "conclusions brought back" else null,
        if (row.running) "running" else null,
        if (row.isCurrent) "the chat you have open" else null,
        if (row.missing) "no longer on the server" else null,
    )
    return (listOf("${row.title}. $relation") + states).joinToString(", ")
}

// Rail measures. Lane 0's node sits with its left edge on the sheet's 24dp text margin.
private val NodeRadius = 6.dp
private val Lane0 = 24.dp + NodeRadius
private val LanePitch = 16.dp
private val RailToText = 14.dp
private val RailStroke = 2.dp
private val RowTopPadding = 12.dp

private class RailMetrics(val lane0: Float, val pitch: Float, val nodeY: Float, val radius: Float, val stroke: Float) {
    fun x(lane: Int) = lane0 + lane * pitch
}

@Composable
private fun BranchRailList(graph: BranchGraph, onOpen: (String) -> Unit, onMergeBack: ((BranchLink) -> Unit)?, onExpand: (String) -> Unit) {
    val reduced = reducedMotion()
    // Rows fade and rise in once, when the map opens; rows met later by scrolling are just there.
    var entered by remember { mutableStateOf(reduced) }
    val list = rememberLazyListState()
    LaunchedEffect(Unit) { delay(700); entered = true }
    // On open, bring the open chat into view if it is not already, with the row before it for context.
    // The sheet and its insets change the list's height while it opens, so this looks again each
    // time the height settles during the first two seconds, then leaves the list to the person.
    LaunchedEffect(Unit) {
        val current = graph.currentIndex
        if (current < 0) return@LaunchedEffect
        withTimeoutOrNull(2000) {
            snapshotFlow { list.layoutInfo.viewportEndOffset }.filter { it > 0 }.collectLatest {
                delay(200)
                val info = list.layoutInfo
                val item = info.visibleItemsInfo.firstOrNull { it.index == current }
                val inView = item != null && item.offset >= 0 && item.offset + item.size <= info.viewportEndOffset
                // A jump, not a glide: the sheet takes an animated scroll for a drag on itself and swallows it.
                if (!inView && !list.isScrollInProgress) list.scrollToItem((current - 1).coerceAtLeast(0))
            }
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        // The rail never takes more than 40% of the width: lanes close up before that.
        val lanes = (graph.laneCount - 1).coerceAtLeast(0)
        val room = maxWidth * 0.4f - Lane0 - NodeRadius - RailToText
        val pitch: Dp = if (lanes == 0) LanePitch else minOf(LanePitch, room / lanes).coerceAtLeast(8.dp)
        val textStart = Lane0 + pitch * lanes + NodeRadius + RailToText
        val titleLine = with(LocalDensity.current) { MaterialTheme.typography.titleMedium.lineHeight.toDp() }
        val nodeY = RowTopPadding + titleLine / 2
        LazyColumn(state = list, contentPadding = PaddingValues(bottom = 16.dp)) {
            itemsIndexed(graph.rows, key = { _, r -> r.key }) { index, row ->
                val order = index.coerceIn(0, 10)
                Box(Modifier.animateItem().riseIn(animate = !entered, order = order)) {
                    if (row.kind == BranchRowKind.Stub) StubRow(row, pitch, textStart) { onExpand(row.sessionId) }
                    else ChatRow(row, pitch, nodeY, textStart, onOpen, onMergeBack)
                }
            }
        }
        // A hairline under the header once rows have scrolled beneath it.
        if (list.canScrollBackward) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

/** Fade and rise into place with the theme's motion, [order] steps after the first row. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Modifier.riseIn(animate: Boolean, order: Int): Modifier {
    val alpha = remember { Animatable(if (animate) 0f else 1f) }
    val rise = remember { Animatable(if (animate) 1f else 0f) }
    val fade = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    val move = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    LaunchedEffect(Unit) {
        if (alpha.value == 1f) return@LaunchedEffect
        delay(order * 28L)
        launch { alpha.animateTo(1f, fade) }
        rise.animateTo(0f, move)
    }
    return graphicsLayer {
        this.alpha = alpha.value.coerceIn(0f, 1f)
        translationY = rise.value * 14.dp.toPx()
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ChatRow(row: BranchRow, pitch: Dp, nodeY: Dp, textStart: Dp, onOpen: (String) -> Unit, onMergeBack: ((BranchLink) -> Unit)?) {
    val scheme = MaterialTheme.colorScheme
    val link = row.link
    val canOpen = !row.missing
    val canMerge = onMergeBack != null && link != null && link.mergedBackAt == null && !row.missing
    val hasActions = canOpen || canMerge
    var menu by remember { mutableStateOf(false) }
    val started = if (link != null && link.createdAt > 0) relativeTime(link.createdAt / 1000.0) else ""
    val description = branchRowDescription(row, started)
    val rail = scheme.outlineVariant
    val node = scheme.outline
    val accent = scheme.primary
    Box {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .drawBehind {
                    val m = RailMetrics(Lane0.toPx(), pitch.toPx(), nodeY.toPx(), NodeRadius.toPx(), RailStroke.toPx())
                    mirrored(layoutDirection) {
                        drawRails(row.rails, row.lane, m, rail, accent)
                        drawNode(row, m, node, accent)
                    }
                }
                .then(
                    if (hasActions) Modifier.combinedClickable(
                        role = Role.Button,
                        onClickLabel = if (canOpen) "Open chat" else "Show actions",
                        onLongClickLabel = "Show actions",
                        onLongClick = { menu = true },
                        onClick = { if (canOpen) onOpen(row.sessionId) else menu = true },
                    ) else Modifier,
                )
                .semantics { contentDescription = description },
            verticalAlignment = Alignment.Top,
        ) {
            // An opened stub's chats share a lane; a small step in shows who is under whom.
            val step = ((row.depth - row.lane).coerceIn(0, 4) * 10).dp
            Column(
                Modifier.weight(1f).padding(start = textStart + step, top = RowTopPadding, bottom = RowTopPadding).clearAndSetSemantics {},
            ) {
                Text(
                    row.title,
                    style = if (row.isCurrent) MaterialTheme.typography.titleMediumEmphasized else MaterialTheme.typography.titleMedium,
                    color = if (row.missing) scheme.onSurfaceVariant else scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                row.about?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                RowMeta(row, started)
            }
            if (hasActions) {
                IconButton(onClick = { menu = true }, modifier = Modifier.padding(top = RowTopPadding - 12.dp, end = 8.dp)) {
                    Icon(Icons.Rounded.MoreVert, "Actions for ${row.title}", tint = scheme.onSurfaceVariant)
                }
            } else {
                Spacer(Modifier.width(24.dp))
            }
        }
        Box(Modifier.align(Alignment.TopEnd).padding(end = 16.dp)) {
            DropdownMenuPopup(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuGroup(shapes = MenuDefaults.groupShape(0, 1)) {
                    val count = (if (canOpen) 1 else 0) + (if (canMerge) 1 else 0)
                    if (canOpen) DropdownMenuItem(
                        text = { Text("Open") }, leadingIcon = { Icon(Icons.AutoMirrored.Rounded.OpenInNew, null) },
                        onClick = { menu = false; onOpen(row.sessionId) }, shape = MenuDefaults.itemShape(0, count).shape,
                    )
                    if (canMerge) DropdownMenuItem(
                        text = { Text("Bring conclusions back") }, leadingIcon = { Icon(Icons.AutoMirrored.Rounded.CallMerge, null) },
                        onClick = { menu = false; onMergeBack(link) }, shape = MenuDefaults.itemShape(count - 1, count).shape,
                    )
                }
            }
        }
    }
}

/** Time, then the tags: this chat, auto, merged back, live, missing. */
@Composable
private fun RowMeta(row: BranchRow, started: String) {
    val scheme = MaterialTheme.colorScheme
    val time = when {
        row.missing -> "No longer on this Hermes"
        row.link == null -> listOfNotNull("Original chat", relativeTime(row.lastActive).takeIf { it.isNotBlank() }).joinToString(" · ")
        else -> started
    }
    Row(
        Modifier.padding(top = 2.dp).heightIn(min = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (time.isNotBlank()) {
            Text(time, style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        }
        if (row.isCurrent) Text("This chat", style = MaterialTheme.typography.labelMedium, color = scheme.primary, maxLines = 1)
        if (row.auto) AutoTag()
        if (row.mergedBackAt != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.AutoMirrored.Rounded.CallMerge, null, Modifier.size(14.dp), tint = scheme.onSurfaceVariant)
                Spacer(Modifier.width(3.dp))
                Text("merged back", style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant, maxLines = 1)
            }
        }
        if (row.running) LiveTag()
    }
}

/** The mark of a branch the app made itself. */
@Composable
internal fun AutoTag(modifier: Modifier = Modifier) {
    Surface(color = MaterialTheme.colorScheme.tertiaryContainer, shape = MaterialTheme.shapes.small, modifier = modifier) {
        Text("auto", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onTertiaryContainer, maxLines = 1, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
    }
}

/** The chat list's "Live" pill, so a running chat looks the same here as there. */
@Composable
private fun LiveTag() {
    Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = MaterialTheme.shapes.small) {
        Text("Live", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimaryContainer, maxLines = 1, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
    }
}

@Composable
private fun StubRow(row: BranchRow, pitch: Dp, textStart: Dp, onExpand: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val rail = scheme.outlineVariant
    val dot = scheme.outline
    val accent = scheme.primary
    val description = branchRowDescription(row, "")
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .drawBehind {
                val m = RailMetrics(Lane0.toPx(), pitch.toPx(), size.height / 2, NodeRadius.toPx(), RailStroke.toPx())
                mirrored(layoutDirection) {
                    drawRails(row.rails, row.lane, m, rail, accent)
                    // Three dots: more of the same lane, folded away.
                    val x = m.x(row.lane)
                    for (i in -1..1) drawCircle(dot, 1.5.dp.toPx(), Offset(x, m.nodeY + i * 5.dp.toPx()))
                }
            }
            .clickable(role = Role.Button, onClickLabel = "Show", onClick = onExpand)
            .semantics { contentDescription = description }
            .padding(start = textStart, end = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "+${row.hiddenCount} nested ${if (row.hiddenCount == 1) "branch" else "branches"}",
            style = MaterialTheme.typography.labelLarge,
            color = scheme.primary,
            modifier = Modifier.clearAndSetSemantics {},
        )
        Spacer(Modifier.width(2.dp))
        Icon(Icons.Rounded.ExpandMore, null, Modifier.size(18.dp), tint = scheme.primary)
    }
}

/** Rails are drawn for left-to-right; a right-to-left layout sees them flipped. */
private inline fun DrawScope.mirrored(direction: LayoutDirection, block: DrawScope.() -> Unit) {
    if (direction == LayoutDirection.Rtl) scale(-1f, 1f) { block() } else block()
}

/** Quarter-circle handle length for a cubic. */
private const val Arc = 0.5523f

private fun DrawScope.drawRails(rails: List<BranchRail>, ownLane: Int, m: RailMetrics, line: Color, accent: Color) {
    val h = size.height
    val stroke = Stroke(m.stroke, cap = StrokeCap.Butt)
    // The open chat's rail goes on last, over its neighbours where they share a lane.
    for (r in rails.sortedBy { it.current }) {
        val color = if (r.current) accent else line
        val x = m.x(r.lane)
        when (r.kind) {
            RailKind.Through -> drawLine(color, Offset(x, 0f), Offset(x, h), m.stroke)
            RailKind.Above -> drawLine(color, Offset(x, 0f), Offset(x, m.nodeY - m.radius), m.stroke)
            RailKind.Below -> drawLine(color, Offset(x, m.nodeY + m.radius), Offset(x, h), m.stroke)
            RailKind.Fork -> {
                // Down the parent's lane, then a quarter turn into the node's side.
                val end = m.x(r.toLane) - m.radius
                val turn = minOf(end - x, m.nodeY).coerceAtLeast(0f)
                // The straight part is still the parent's lane; the turn is the branch's.
                // (Where the lane runs on through the row, that rail already covers it.)
                if (rails.none { it.kind == RailKind.Through && it.lane == r.lane }) {
                    drawLine(if (r.parentCurrent) accent else line, Offset(x, 0f), Offset(x, m.nodeY - turn), m.stroke)
                }
                val path = Path().apply {
                    moveTo(x, m.nodeY - turn)
                    cubicTo(x, m.nodeY - turn * (1 - Arc), x + turn * (1 - Arc), m.nodeY, x + turn, m.nodeY)
                    lineTo(end, m.nodeY)
                }
                drawPath(path, color, style = stroke)
            }
            RailKind.Merge -> {
                // An S from the branch's lane back onto the parent's, landing upright at the row's foot.
                val to = m.x(r.toLane)
                val startY = if (r.fromNode && r.lane == ownLane) m.nodeY + m.radius else m.nodeY
                val reach = (h - startY) * 0.62f
                val path = Path().apply {
                    if (!r.fromNode) { moveTo(x, 0f); lineTo(x, startY) } else moveTo(x, startY)
                    cubicTo(x, startY + reach, to, h - reach, to, h)
                }
                drawPath(path, color, style = stroke)
            }
        }
    }
}

private fun DrawScope.drawNode(row: BranchRow, m: RailMetrics, outline: Color, accent: Color) {
    val center = Offset(m.x(row.lane), m.nodeY)
    val inner = m.radius - m.stroke / 2
    when {
        row.isCurrent -> drawCircle(accent, m.radius, center)
        row.missing -> drawCircle(
            outline, inner, center,
            style = Stroke(m.stroke * 0.75f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(m.stroke, m.stroke))),
        )
        else -> drawCircle(outline, inner, center, style = Stroke(m.stroke))
    }
}

/**
 * How a branch shows up in the parent chat, at the message where it left: a thin rail off
 * the left margin that turns into a card naming the branch. The whole card opens it.
 */
@Composable
fun BranchRailMarker(link: BranchLink, onOpen: (sessionId: String) -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val title = link.childTitle?.takeIf { it.isNotBlank() } ?: "Branch"
    val about = listOf(link.summary, link.trigger, link.excerpt).firstOrNull { !it.isNullOrBlank() }?.trim()
    val merged = link.mergedBackAt != null
    val description = listOfNotNull(
        "Open branch: $title",
        if (link.auto) "automatic" else null,
        if (merged) "conclusions brought back" else null,
        about,
    ).joinToString(", ")
    val rail = scheme.outlineVariant
    Box(
        modifier
            .fillMaxWidth()
            .drawBehind {
                // From the margin above, a quarter turn, and into the card's side.
                val x = MarkerRailX.toPx()
                val turn = MarkerTurn.toPx()
                val mid = (size.height + MarkerTop.toPx() - MarkerBottom.toPx()) / 2
                val path = Path().apply {
                    moveTo(x, 0f)
                    lineTo(x, mid - turn)
                    cubicTo(x, mid - turn * (1 - Arc), x + turn * (1 - Arc), mid, x + turn, mid)
                    lineTo(MarkerCardStart.toPx(), mid)
                }
                mirrored(layoutDirection) { drawPath(path, rail, style = Stroke(RailStroke.toPx())) }
            }
            .padding(start = MarkerCardStart, top = MarkerTop, bottom = MarkerBottom),
    ) {
        Surface(
            onClick = { onOpen(link.childId) },
            shape = MaterialTheme.shapes.large,
            color = scheme.surfaceContainerHigh,
            contentColor = scheme.onSurface,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).semantics { contentDescription = description },
        ) {
            Row(Modifier.padding(start = 12.dp, end = 8.dp, top = 8.dp, bottom = 8.dp).clearAndSetSemantics {}, verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.AutoMirrored.Rounded.CallSplit, null, Modifier.size(20.dp), tint = scheme.primary)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(title, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                        if (link.auto) AutoTag(Modifier.padding(start = 8.dp))
                        if (merged) Icon(Icons.AutoMirrored.Rounded.CallMerge, null, Modifier.padding(start = 6.dp).size(14.dp), tint = scheme.onSurfaceVariant)
                    }
                    if (about != null) {
                        Text(about, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Spacer(Modifier.width(4.dp))
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(20.dp), tint = scheme.onSurfaceVariant)
            }
        }
    }
}

private val MarkerRailX = 5.dp
private val MarkerTurn = 12.dp
private val MarkerCardStart = 24.dp
private val MarkerTop = 6.dp
private val MarkerBottom = 2.dp

/** The chat header's way into the branch map. [count] is how many other chats the family holds. */
@Composable
fun BranchMapButton(count: Int, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val label = when {
        count <= 0 -> "Branch map"
        count == 1 -> "Branch map, 1 related chat"
        else -> "Branch map, $count related chats"
    }
    IconButton(onClick = onClick, modifier = modifier.semantics { contentDescription = label }) {
        BadgedBox(badge = { if (count > 0) Badge(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary) { Text(if (count > 99) "99+" else "$count") } }, modifier = Modifier.clearAndSetSemantics {}) {
            Icon(Icons.Rounded.AccountTree, null)
        }
    }
}
