package com.ryderdavid.hermes.ui.surfaces

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.ryderdavid.hermes.data.surfaces.a2ui.A2uiComponent
import com.ryderdavid.hermes.data.surfaces.a2ui.A2uiEval
import com.ryderdavid.hermes.data.surfaces.a2ui.A2uiScope
import com.ryderdavid.hermes.data.surfaces.a2ui.displayText
import com.ryderdavid.hermes.data.surfaces.str
import com.ryderdavid.hermes.ui.theme.LocalHermesColors
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Series colours from the colour scheme, in a fixed order. */
@Composable
internal fun seriesColors(): List<Color> {
    val c = MaterialTheme.colorScheme
    val h = LocalHermesColors.current
    return listOf(c.primary, c.tertiary, h.success, h.warning, c.secondary, c.error)
}

@Composable
internal fun A2Sparkline(c: A2uiComponent, s: A2uiScope, modifier: Modifier) {
    val values = resolvedList(c.props["values"], s).mapNotNull { A2uiEval.toNumber(it) }.takeLast(500)
    val label = A2uiEval.stringOrNull(c.props["label"], s)
    val latest = A2uiEval.stringOrNull(c.props["latest"], s)
    val color = MaterialTheme.colorScheme.primary
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            label?.let { Text(it, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            Canvas(Modifier.fillMaxWidth().height(40.dp).semantics { contentDescription = listOfNotNull(label, latest).joinToString(", ").ifEmpty { "Trend" } }) {
                if (values.size < 2) return@Canvas
                val lo = values.min(); val hi = values.max()
                val span = (hi - lo).takeIf { it > 0 } ?: 1.0
                val path = Path()
                values.forEachIndexed { i, v ->
                    val x = size.width * i / (values.size - 1)
                    val y = size.height - ((v - lo) / span * size.height).toFloat()
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                drawPath(path, color, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
            }
            provenanceLine(c)?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        latest?.let {
            Spacer(Modifier.width(12.dp))
            Text(it, style = MaterialTheme.typography.titleMedium)
        }
    }
}

private data class ChartSeries(val name: String, val points: List<Pair<String, Double>>, val numericX: List<Double?>)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun A2Chart(c: A2uiComponent, s: A2uiScope, modifier: Modifier) {
    val kind = c.props["kind"].str() ?: "line"
    val series = resolvedList(c.props["series"], s).mapNotNull { it as? JsonObject }.take(6).map { o ->
        val pts = (o["points"] as? JsonArray)?.mapNotNull { it as? JsonObject }?.take(500).orEmpty()
        ChartSeries(
            name = o["name"].str().orEmpty(),
            points = pts.map { p -> p["x"].displayText() to (A2uiEval.number(p["y"], s) ?: 0.0) },
            numericX = pts.map { p -> (p["x"] as? JsonPrimitive)?.takeIf { !it.isString }?.content?.toDoubleOrNull() },
        )
    }
    val summary = A2uiEval.string(c.props["summary"], s)
    val colors = seriesColors()
    val ink = MaterialTheme.colorScheme.onSurfaceVariant
    val grid = MaterialTheme.colorScheme.outlineVariant
    val measurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = ink)
    val surface = MaterialTheme.colorScheme.surfaceContainerLow
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        A2uiEval.stringOrNull(c.props["yLabel"], s)?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = ink) }
        Canvas(
            Modifier.fillMaxWidth().aspectRatio(if (kind == "pie") 1.6f else 1.7f).semantics { contentDescription = summary.ifEmpty { "Chart" } },
        ) {
            if (series.isEmpty() || series.all { it.points.isEmpty() }) return@Canvas
            if (kind == "pie") {
                drawPie(series.first(), colors, surface)
                return@Canvas
            }
            val left = 40.dp.toPx(); val bottom = 20.dp.toPx(); val top = 6.dp.toPx(); val right = 8.dp.toPx()
            val w = size.width - left - right; val h = size.height - top - bottom
            val ys = series.flatMap { it.points.map { p -> p.second } }
            val yMin = min(0.0, ys.min()); val yMax = max(ys.max(), yMin + 1e-9)
            val numeric = kind != "bar" && series.all { sr -> sr.numericX.all { it != null } }
            val categories = series.flatMap { it.points.map { p -> p.first } }.distinct()
            val xs = series.flatMap { sr -> sr.numericX.filterNotNull() }
            val xMin = xs.minOrNull() ?: 0.0; val xMax = (xs.maxOrNull() ?: 1.0).let { if (it == xMin) xMin + 1 else it }
            fun yPx(v: Double) = top + h - ((v - yMin) / (yMax - yMin) * h).toFloat()
            fun xPx(sr: ChartSeries, i: Int): Float = if (numeric) left + ((sr.numericX[i]!! - xMin) / (xMax - xMin) * w).toFloat()
                else left + w * (categories.indexOf(sr.points[i].first) + 0.5f) / categories.size
            // Grid and y labels: four steps.
            for (k in 0..4) {
                val v = yMin + (yMax - yMin) * k / 4
                val y = yPx(v)
                drawLine(grid, Offset(left, y), Offset(left + w, y), 1f)
                val t = measurer.measure(A2uiEval.formatNumber(v, if (abs(yMax - yMin) < 10) 1 else 0, true), labelStyle)
                drawText(t, topLeft = Offset(left - t.size.width - 4.dp.toPx(), y - t.size.height / 2))
            }
            // X labels: at most six.
            val xLabels = if (numeric) (0..4).map { k -> xMin + (xMax - xMin) * k / 4 }.map { A2uiEval.formatNumber(it, null, true) to (left + w * (it - xMin) / (xMax - xMin)).toFloat() }
                else categories.mapIndexed { i, cat -> cat to left + w * (i + 0.5f) / categories.size }.let { all -> all.filterIndexed { i, _ -> i % ((all.size + 5) / 6).coerceAtLeast(1) == 0 } }
            xLabels.forEach { (text, x) ->
                val t = measurer.measure(text, labelStyle, maxLines = 1, constraints = Constraints(maxWidth = (w / 3).toInt().coerceAtLeast(1)))
                drawText(t, topLeft = Offset((x - t.size.width / 2).coerceIn(0f, size.width - t.size.width), top + h + 4.dp.toPx()))
            }
            series.forEachIndexed { si, sr ->
                val color = colors[si % colors.size]
                when (kind) {
                    "bar" -> {
                        val slot = w / categories.size
                        val barW = slot * 0.7f / series.size
                        sr.points.forEachIndexed { i, (cat, v) ->
                            val x0 = left + slot * categories.indexOf(cat) + slot * 0.15f + barW * si
                            val y0 = yPx(max(v, 0.0)); val y1 = yPx(min(v, 0.0))
                            drawRoundRect(color, Offset(x0, y0), Size(barW * 0.92f, max(y1 - y0, 1f)), CornerRadius(3.dp.toPx()))
                        }
                    }
                    "scatter" -> sr.points.indices.forEach { i -> drawCircle(color, 4.dp.toPx(), Offset(xPx(sr, i), yPx(sr.points[i].second))) }
                    else -> {
                        val path = Path()
                        sr.points.indices.forEach { i ->
                            val o = Offset(xPx(sr, i), yPx(sr.points[i].second))
                            if (i == 0) path.moveTo(o.x, o.y) else path.lineTo(o.x, o.y)
                        }
                        drawPath(path, color, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
                        if (sr.points.size <= 40) sr.points.indices.forEach { i -> drawCircle(color, 3.dp.toPx(), Offset(xPx(sr, i), yPx(sr.points[i].second))) }
                    }
                }
            }
        }
        A2uiEval.stringOrNull(c.props["xLabel"], s)?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = ink, modifier = Modifier.align(Alignment.CenterHorizontally)) }
        val legend = if (kind == "pie") series.firstOrNull()?.points?.map { it.first }.orEmpty() else series.map { it.name }.filter { it.isNotEmpty() }
        if (legend.size > 1 || (legend.size == 1 && kind != "pie")) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                legend.forEachIndexed { i, name ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(10.dp).clip(MaterialTheme.shapes.extraSmall).background(colors[i % colors.size]))
                        Spacer(Modifier.width(6.dp))
                        Text(name, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
        provenanceLine(c)?.let { Text(listOfNotNull(it, c.props["unit"].str()).joinToString(" · "), style = MaterialTheme.typography.labelSmall, color = ink) }
    }
}

private fun DrawScope.drawPie(series: ChartSeries, colors: List<Color>, gap: Color) {
    val total = series.points.sumOf { max(it.second, 0.0) }.takeIf { it > 0 } ?: return
    val d = min(size.width, size.height)
    val topLeft = Offset((size.width - d) / 2, (size.height - d) / 2)
    var start = -90f
    series.points.take(12).forEachIndexed { i, (_, v) ->
        val sweep = (max(v, 0.0) / total * 360).toFloat()
        drawArc(colors[i % colors.size], start, sweep, true, topLeft, Size(d, d))
        drawArc(gap, start, sweep, true, topLeft, Size(d, d), style = Stroke(2.dp.toPx()))
        start += sweep
    }
}

// ---------------------------------------------------------------- Diagram

private data class DNode(val id: String, val label: String, val tone: String?, val shape: String?)
private data class DEdge(val from: String, val to: String, val label: String?, val directed: Boolean)

/** Ranks of a layered layout: each node one past its deepest predecessor, cycles cut by a pass limit. */
internal fun layerRanks(ids: List<String>, edges: List<Pair<String, String>>): Map<String, Int> {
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

@Composable
internal fun A2Diagram(c: A2uiComponent, s: A2uiScope, modifier: Modifier) {
    val nodes = (c.props["nodes"] as? JsonArray)?.mapNotNull { it as? JsonObject }?.mapNotNull { o ->
        val id = o["id"].str() ?: return@mapNotNull null
        DNode(id, o["label"].str() ?: id, o["tone"].str(), o["shape"].str())
    }.orEmpty()
    val edges = (c.props["edges"] as? JsonArray)?.mapNotNull { it as? JsonObject }?.mapNotNull { o ->
        DEdge(o["from"].str() ?: return@mapNotNull null, o["to"].str() ?: return@mapNotNull null, o["label"].str(), (o["directed"] as? JsonPrimitive)?.content != "false")
    }.orEmpty()
    val summary = A2uiEval.string(c.props["summary"], s)
    if (nodes.isEmpty()) return
    if (nodes.size > 40) {
        Column(modifier) {
            Text(summary, style = MaterialTheme.typography.bodyMedium)
            Text("This diagram has ${nodes.size} nodes, too many to draw in the card.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    val right = c.props["direction"].str() == "right"
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val style = MaterialTheme.typography.labelLarge.copy(color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Center)
    val edgeStyle = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    val scheme = MaterialTheme.colorScheme
    val h = LocalHermesColors.current
    val layout = remember(nodes, edges, right, style, density) {
        with(density) {
            val maxText = 140.dp.roundToPx()
            val texts = nodes.associate { it.id to measurer.measure(it.label, style, constraints = Constraints(maxWidth = maxText), maxLines = 3) }
            val sizes = nodes.associate { n -> val t = texts.getValue(n.id); n.id to Size(t.size.width + 24.dp.toPx(), t.size.height + 16.dp.toPx()) }
            val ranks = layerRanks(nodes.map { it.id }, edges.map { it.from to it.to })
            val layers = nodes.groupBy { ranks.getValue(it.id) }.toSortedMap().values.toList()
            val cellW = sizes.values.maxOf { it.width } + 24.dp.toPx()
            val cellH = sizes.values.maxOf { it.height } + 40.dp.toPx()
            val widest = layers.maxOf { it.size }
            val centers = mutableMapOf<String, Offset>()
            layers.forEachIndexed { li, layer ->
                layer.forEachIndexed { i, n ->
                    val across = (i + (widest - layer.size) / 2f + 0.5f)
                    centers[n.id] = if (right) Offset((li + 0.5f) * cellW, across * cellH * 0.7f) else Offset(across * cellW, (li + 0.5f) * cellH)
                }
            }
            val total = if (right) Size(layers.size * cellW, widest * cellH * 0.7f) else Size(widest * cellW, layers.size * cellH)
            Triple(texts, sizes, centers) to total
        }
    }
    val (parts, total) = layout
    val (texts, sizes, centers) = parts
    Column(modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
            Canvas(
                Modifier.size(with(density) { total.width.toDp() }, with(density) { total.height.toDp() })
                    .semantics { contentDescription = summary.ifEmpty { "Diagram" } },
            ) {
                edges.forEach { e ->
                    val a = centers[e.from] ?: return@forEach
                    val b = centers[e.to] ?: return@forEach
                    val sa = sizes.getValue(e.from); val sb = sizes.getValue(e.to)
                    val start = boxEdge(a, b, sa); val end = boxEdge(b, a, sb)
                    drawLine(scheme.outline, start, end, 1.5.dp.toPx())
                    if (e.directed) arrowHead(end, start, scheme.outline)
                    e.label?.takeIf { it.isNotBlank() }?.let {
                        val t = measurer.measure(it, edgeStyle, maxLines = 1)
                        val mid = Offset((start.x + end.x) / 2, (start.y + end.y) / 2)
                        drawRect(scheme.surfaceContainerLow, Offset(mid.x - t.size.width / 2 - 2, mid.y - t.size.height / 2), Size(t.size.width + 4f, t.size.height.toFloat()))
                        drawText(t, topLeft = Offset(mid.x - t.size.width / 2, mid.y - t.size.height / 2))
                    }
                }
                nodes.forEach { n ->
                    val center = centers.getValue(n.id); val sz = sizes.getValue(n.id)
                    val tl = Offset(center.x - sz.width / 2, center.y - sz.height / 2)
                    val (fill, line) = when (n.tone) {
                        "ok" -> h.successContainer to h.success
                        "warn" -> h.warningContainer to h.warning
                        "bad" -> scheme.errorContainer to scheme.error
                        "info", "accent" -> scheme.primaryContainer to scheme.primary
                        else -> scheme.surfaceContainerHigh to scheme.outline
                    }
                    when (n.shape) {
                        "diamond" -> {
                            val p = Path().apply {
                                moveTo(center.x, tl.y - 6.dp.toPx()); lineTo(tl.x + sz.width + 8.dp.toPx(), center.y)
                                lineTo(center.x, tl.y + sz.height + 6.dp.toPx()); lineTo(tl.x - 8.dp.toPx(), center.y); close()
                            }
                            drawPath(p, fill); drawPath(p, line, style = Stroke(1.dp.toPx()))
                        }
                        else -> {
                            val r = if (n.shape == "pill") CornerRadius(sz.height / 2) else CornerRadius(8.dp.toPx())
                            drawRoundRect(fill, tl, sz, r)
                            drawRoundRect(line, tl, sz, r, style = Stroke(1.dp.toPx()))
                        }
                    }
                    val t = texts.getValue(n.id)
                    drawText(t, topLeft = Offset(center.x - t.size.width / 2, center.y - t.size.height / 2))
                }
            }
        }
    }
}

/** Where the segment from [from] toward [to] leaves a box of [size] centred on [from]. */
private fun boxEdge(from: Offset, to: Offset, size: Size): Offset {
    val dx = to.x - from.x; val dy = to.y - from.y
    if (dx == 0f && dy == 0f) return from
    val sx = if (dx != 0f) (size.width / 2) / abs(dx) else Float.MAX_VALUE
    val sy = if (dy != 0f) (size.height / 2) / abs(dy) else Float.MAX_VALUE
    val t = min(sx, sy)
    return Offset(from.x + dx * t, from.y + dy * t)
}

private fun DrawScope.arrowHead(tip: Offset, from: Offset, color: Color, open: Boolean = false) {
    val angle = atan2(tip.y - from.y, tip.x - from.x)
    val len = 8.dp.toPx()
    val a1 = Offset(tip.x - len * cos(angle - 0.45f), tip.y - len * sin(angle - 0.45f))
    val a2 = Offset(tip.x - len * cos(angle + 0.45f), tip.y - len * sin(angle + 0.45f))
    if (open) {
        drawLine(color, tip, a1, 1.5.dp.toPx()); drawLine(color, tip, a2, 1.5.dp.toPx())
    } else {
        drawPath(Path().apply { moveTo(tip.x, tip.y); lineTo(a1.x, a1.y); lineTo(a2.x, a2.y); close() }, color)
    }
}

// ---------------------------------------------------------------- Sequence

@Composable
internal fun A2Sequence(c: A2uiComponent, s: A2uiScope, modifier: Modifier) {
    val actors = (c.props["actors"] as? JsonArray)?.mapNotNull { it as? JsonObject }?.mapNotNull { o ->
        val id = o["id"].str() ?: return@mapNotNull null
        id to (o["label"].str() ?: id)
    }?.take(8).orEmpty()
    val messages = (c.props["messages"] as? JsonArray)?.mapNotNull { it as? JsonObject }?.take(40).orEmpty()
    val summary = A2uiEval.string(c.props["summary"], s)
    if (actors.size < 2) return
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val scheme = MaterialTheme.colorScheme
    val headStyle = MaterialTheme.typography.labelLarge.copy(color = scheme.onSecondaryContainer, textAlign = TextAlign.Center)
    val msgStyle = MaterialTheme.typography.labelSmall.copy(color = scheme.onSurface, textAlign = TextAlign.Center)
    val colW = 112.dp; val rowH = 40.dp; val headH = 40.dp
    val width = colW * actors.size
    val height = headH + rowH * messages.size + 16.dp
    val index = actors.mapIndexed { i, a -> a.first to i }.toMap()
    Box(modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
        Canvas(Modifier.size(width, height).semantics { contentDescription = summary.ifEmpty { "Sequence diagram" } }) {
            val cw = colW.toPx(); val rh = rowH.toPx(); val hh = headH.toPx()
            actors.forEachIndexed { i, (_, label) ->
                val cx = cw * (i + 0.5f)
                drawLine(scheme.outlineVariant, Offset(cx, hh), Offset(cx, size.height), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)))
                drawRoundRect(scheme.secondaryContainer, Offset(cx - cw * 0.42f, 2f), Size(cw * 0.84f, hh - 8.dp.toPx()), CornerRadius(8.dp.toPx()))
                val t = measurer.measure(label, headStyle, maxLines = 1, constraints = Constraints(maxWidth = (cw * 0.8f).toInt()))
                drawText(t, topLeft = Offset(cx - t.size.width / 2, (hh - 8.dp.toPx()) / 2 + 2f - t.size.height / 2))
            }
            messages.forEachIndexed { r, m ->
                val from = index[m["from"].str()] ?: return@forEachIndexed
                val to = index[m["to"].str()] ?: from
                val kind = m["kind"].str()
                val y = hh + rh * (r + 0.75f)
                val x1 = cw * (from + 0.5f); val x2 = cw * (to + 0.5f)
                val effect = if (kind == "reply") PathEffect.dashPathEffect(floatArrayOf(8f, 6f)) else null
                if (from == to || kind == "self") {
                    val loop = 24.dp.toPx()
                    drawLine(scheme.onSurfaceVariant, Offset(x1, y - 10f), Offset(x1 + loop, y - 10f), 1.5.dp.toPx())
                    drawLine(scheme.onSurfaceVariant, Offset(x1 + loop, y - 10f), Offset(x1 + loop, y + 6f), 1.5.dp.toPx())
                    drawLine(scheme.onSurfaceVariant, Offset(x1 + loop, y + 6f), Offset(x1, y + 6f), 1.5.dp.toPx())
                    arrowHead(Offset(x1, y + 6f), Offset(x1 + loop, y + 6f), scheme.onSurfaceVariant)
                } else {
                    drawLine(scheme.onSurfaceVariant, Offset(x1, y), Offset(x2, y), 1.5.dp.toPx(), pathEffect = effect)
                    arrowHead(Offset(x2, y), Offset(x1, y), scheme.onSurfaceVariant, open = kind == "async" || kind == "reply")
                }
                m["label"].str()?.let { label ->
                    val span = (if (from == to) cw else abs(x2 - x1)).coerceAtLeast(cw * 0.8f)
                    val t = measurer.measure(label, msgStyle, maxLines = 1, constraints = Constraints(maxWidth = span.toInt()))
                    val mid = if (from == to) x1 + cw / 2 else (x1 + x2) / 2
                    drawText(t, topLeft = Offset(mid - t.size.width / 2, y - t.size.height - 3.dp.toPx()))
                }
            }
        }
    }
}

