package com.ryderdavid.hermes.ui.pluginui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.TrendingDown
import androidx.compose.material.icons.rounded.TrendingFlat
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.ryderdavid.hermes.data.pluginui.FloatBar
import com.ryderdavid.hermes.data.pluginui.RichChart
import com.ryderdavid.hermes.data.pluginui.RichCharts
import com.ryderdavid.hermes.data.pluginui.RichComponent
import com.ryderdavid.hermes.data.pluginui.RichUi
import com.ryderdavid.hermes.data.pluginui.text
import com.ryderdavid.hermes.ui.surfaces.seriesColors
import com.ryderdavid.hermes.ui.theme.LocalHermesColors
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull

/**
 * A rich-ui Chart drawn on a Compose canvas in the app's series colours: bars (grouped or
 * stacked), histograms, lines, areas, scatter, waterfalls and ranges. A tap shows the values at
 * that point; the legend chips hide and show series.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RichChartView(c: RichComponent, m: JsonElement, modifier: Modifier) {
    val chart = remember(c, m) { RichCharts.read(c, m) }
    val title = c.props.text("title")
    val unit = c.props.text("unit")
    val height = (RichUi.int(c.props["height"]) ?: 240).coerceIn(120, 480).dp * 0.8f
    val colors = seriesColors()
    var hidden by remember(c.id) { mutableStateOf(emptySet<Int>()) }
    var picked by remember(c.id) { mutableStateOf<Int?>(null) }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        title?.let { Text(it, style = MaterialTheme.typography.titleSmall) }
        c.props.text("yLabel")?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        when (chart) {
            RichChart.Empty -> Text("No data to chart.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            is RichChart.Bars -> {
                picked?.let { i -> chart.categories.getOrNull(i)?.let { cat ->
                    Readout(cat + ": " + chart.series.filterIndexed { si, _ -> si !in hidden }.joinToString(" · ") { (name, v) ->
                        (if (chart.series.size > 1) "$name " else "") + RichUi.formatNumber(v.getOrNull(i), null, unit)
                    })
                } }
                BarsCanvas(chart, hidden, colors, unit, height, describe(chart, title)) { picked = it }
            }
            is RichChart.Xy -> {
                picked?.let { i ->
                    val lines = chart.series.filterIndexed { si, _ -> si !in hidden }.mapNotNull { s ->
                        s.points.getOrNull(i)?.let { p -> (if (chart.series.size > 1) s.label + " " else "") + p.xLabel + ": " + RichUi.formatNumber(p.y, null, unit) + (p.label?.let { " ($it)" } ?: "") }
                    }
                    if (lines.isNotEmpty()) Readout(lines.joinToString(" · "))
                }
                XyCanvas(chart, hidden, colors, height, describe(chart, title)) { picked = it }
            }
            is RichChart.Floating -> {
                picked?.let { i -> chart.bars.getOrNull(i)?.let { b -> Readout(floatText(chart, b, unit)) } }
                FloatingCanvas(chart, height, describe(chart, title)) { picked = it }
            }
        }
        c.props.text("xLabel")?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.align(Alignment.CenterHorizontally)) }
        val names = when (chart) {
            is RichChart.Bars -> chart.series.map { it.first }
            is RichChart.Xy -> chart.series.map { it.label }
            else -> emptyList()
        }
        if (names.size > 1) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            names.forEachIndexed { i, name ->
                FilterChip(
                    selected = i !in hidden,
                    onClick = { hidden = if (i in hidden) hidden - i else if (hidden.size < names.size - 1) hidden + i else hidden },
                    label = { Text(name.ifBlank { "Series ${i + 1}" }) },
                    leadingIcon = { Canvas(Modifier.size(10.dp)) { drawCircle(colors[i % colors.size]) } },
                )
            }
        }
        c.props.text("caveat")?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

@Composable
private fun Readout(text: String) {
    Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
}

private fun floatText(chart: RichChart.Floating, b: FloatBar, unit: String?): String = when {
    b.low == null || b.high == null -> "${b.label}: ${RichUi.UNAVAILABLE}"
    chart.kind == "range" -> "${b.label}: ${RichUi.formatNumber(b.low, null, unit)} – ${RichUi.formatNumber(b.high, null, unit)}"
    b.total -> "${b.label}: ${RichUi.formatNumber(if (b.low < 0) b.low else b.high, null, unit)}"
    else -> "${b.label}: " + (if ((b.delta ?: 0.0) > 0) "+" else "") + RichUi.formatNumber(b.delta, null, unit)
}

private fun describe(chart: RichChart, title: String?): String = buildString {
    append(title ?: "Chart")
    when (chart) {
        is RichChart.Bars -> append(", ${chart.kind} chart of ${chart.categories.size} categories")
        is RichChart.Xy -> append(", ${chart.kind} chart, ${chart.series.size} series")
        is RichChart.Floating -> append(", ${chart.kind} chart of ${chart.bars.size} bars")
        RichChart.Empty -> append(", no data")
    }
    append(". Tap the chart to read values.")
}

@Composable
private fun axisStyle() = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun BarsCanvas(chart: RichChart.Bars, hidden: Set<Int>, colors: List<Color>, unit: String?, height: androidx.compose.ui.unit.Dp, description: String, onPick: (Int) -> Unit) {
    val measurer = rememberTextMeasurer()
    val style = axisStyle()
    val grid = MaterialTheme.colorScheme.outlineVariant
    val visible = chart.series.withIndex().filter { it.index !in hidden }
    val values = if (chart.stacked) chart.categories.indices.flatMap { i ->
        listOf(visible.sumOf { it.value.second.getOrNull(i)?.coerceAtLeast(0.0) ?: 0.0 }, visible.sumOf { it.value.second.getOrNull(i)?.coerceAtMost(0.0) ?: 0.0 })
    } else visible.flatMap { it.value.second.filterNotNull() }
    val (lo, hi) = RichCharts.bounds(values, includeZero = true)
    Canvas(
        Modifier.fillMaxWidth().height(height).semantics { contentDescription = description }
            .pointerInput(chart) {
                detectTapGestures { o ->
                    val left = 44.dp.toPx(); val w = size.width - left - 8.dp.toPx()
                    if (chart.categories.isNotEmpty() && o.x >= left) onPick(((o.x - left) / w * chart.categories.size).toInt().coerceIn(0, chart.categories.size - 1))
                }
            },
    ) {
        val left = 44.dp.toPx(); val right = 8.dp.toPx(); val top = 6.dp.toPx(); val bottom = 20.dp.toPx()
        val w = size.width - left - right; val h = size.height - top - bottom
        fun y(v: Double) = top + h - ((v - lo) / (hi - lo) * h).toFloat()
        for (k in 0..4) {
            val v = lo + (hi - lo) * k / 4
            drawLine(grid, Offset(left, y(v)), Offset(left + w, y(v)), 1f)
            val t = measurer.measure(RichUi.formatNumber(v, null, null), style)
            drawText(t, topLeft = Offset(left - t.size.width - 4.dp.toPx(), y(v) - t.size.height / 2))
        }
        val n = chart.categories.size.coerceAtLeast(1)
        val slot = w / n
        val step = ((n + 5) / 6).coerceAtLeast(1)
        chart.categories.forEachIndexed { i, cat ->
            if (i % step == 0) {
                val t = measurer.measure(cat, style, maxLines = 1, constraints = Constraints(maxWidth = (slot * step).toInt().coerceAtLeast(1)))
                drawText(t, topLeft = Offset((left + slot * (i + 0.5f) - t.size.width / 2).coerceIn(0f, size.width - t.size.width), top + h + 4.dp.toPx()))
            }
        }
        val r = CornerRadius(3.dp.toPx())
        chart.categories.indices.forEach { i ->
            if (chart.stacked) {
                var pos = 0.0; var neg = 0.0
                visible.forEach { (si, s) ->
                    val v = s.second.getOrNull(i) ?: return@forEach
                    val (a, b) = if (v >= 0) pos to (pos + v).also { pos = it } else neg to (neg + v).also { neg = it }
                    val x0 = left + slot * i + slot * 0.18f
                    drawRect(colors[si % colors.size], Offset(x0, y(maxOf(a, b))), Size(slot * 0.64f, maxOf(y(minOf(a, b)) - y(maxOf(a, b)), 1f)))
                }
            } else {
                val barW = slot * 0.7f / visible.size.coerceAtLeast(1)
                visible.forEachIndexed { k, (si, s) ->
                    val v = s.second.getOrNull(i) ?: return@forEachIndexed
                    val x0 = left + slot * i + slot * 0.15f + barW * k
                    val y0 = y(maxOf(v, 0.0)); val y1 = y(minOf(v, 0.0))
                    drawRoundRect(colors[si % colors.size], Offset(x0, y0), Size(barW * 0.92f, maxOf(y1 - y0, 1f)), r)
                }
            }
        }
    }
}

@Composable
private fun XyCanvas(chart: RichChart.Xy, hidden: Set<Int>, colors: List<Color>, height: androidx.compose.ui.unit.Dp, description: String, onPick: (Int) -> Unit) {
    val measurer = rememberTextMeasurer()
    val style = axisStyle()
    val grid = MaterialTheme.colorScheme.outlineVariant
    val visible = chart.series.withIndex().filter { it.index !in hidden }
    val xs = visible.flatMap { it.value.points.map { p -> p.x } }
    val ys = visible.flatMap { it.value.points.mapNotNull { p -> p.y } }
    val (xLo, xHi) = RichCharts.bounds(xs, includeZero = false)
    val (yLo, yHi) = RichCharts.bounds(ys, includeZero = chart.kind == "area")
    val longest = visible.maxByOrNull { it.value.points.size }?.value
    Canvas(
        Modifier.fillMaxWidth().height(height).semantics { contentDescription = description }
            .pointerInput(chart, hidden) {
                detectTapGestures { o ->
                    val pts = longest?.points ?: return@detectTapGestures
                    val left = 44.dp.toPx(); val w = size.width - left - 8.dp.toPx()
                    val x = xLo + (o.x - left) / w * (xHi - xLo)
                    pts.indices.minByOrNull { kotlin.math.abs(pts[it].x - x) }?.let(onPick)
                }
            },
    ) {
        val left = 44.dp.toPx(); val right = 8.dp.toPx(); val top = 6.dp.toPx(); val bottom = 20.dp.toPx()
        val w = size.width - left - right; val h = size.height - top - bottom
        fun px(x: Double) = left + ((x - xLo) / (xHi - xLo) * w).toFloat()
        fun py(v: Double) = top + h - ((v - yLo) / (yHi - yLo) * h).toFloat()
        for (k in 0..4) {
            val v = yLo + (yHi - yLo) * k / 4
            drawLine(grid, Offset(left, py(v)), Offset(left + w, py(v)), 1f)
            val t = measurer.measure(RichUi.formatNumber(v), style)
            drawText(t, topLeft = Offset(left - t.size.width - 4.dp.toPx(), py(v) - t.size.height / 2))
        }
        // X labels: the first, middle and last point of the longest series.
        longest?.points?.let { pts ->
            listOfNotNull(pts.firstOrNull(), pts.getOrNull(pts.size / 2), pts.lastOrNull()).distinct().forEach { p ->
                val label = if (chart.timeX) p.xLabel else RichUi.formatNumber(p.x)
                val t = measurer.measure(label, style, maxLines = 1)
                drawText(t, topLeft = Offset((px(p.x) - t.size.width / 2).coerceIn(0f, size.width - t.size.width), top + h + 4.dp.toPx()))
            }
        }
        visible.forEach { (si, s) ->
            val color = colors[si % colors.size]
            if (chart.kind == "scatter") {
                s.points.forEach { p -> p.y?.let { drawCircle(color, 4.dp.toPx(), Offset(px(p.x), py(it))) } }
                return@forEach
            }
            // A null splits the line.
            val runs = mutableListOf(mutableListOf<Offset>())
            s.points.forEach { p -> if (p.y == null) runs.add(mutableListOf()) else runs.last() += Offset(px(p.x), py(p.y)) }
            runs.filter { it.isNotEmpty() }.forEach { run ->
                val path = Path().apply { run.forEachIndexed { i, o -> if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) } }
                if (chart.kind == "area" && run.size > 1) {
                    val base = py(maxOf(yLo, minOf(0.0, yHi)))
                    drawPath(Path().apply { addPath(path); lineTo(run.last().x, base); lineTo(run.first().x, base); close() }, color.copy(alpha = 0.16f))
                }
                drawPath(path, color, style = Stroke(2.dp.toPx()))
                if (run.size <= 40) run.forEach { drawCircle(color, 3.dp.toPx(), it) }
            }
        }
    }
}

@Composable
private fun FloatingCanvas(chart: RichChart.Floating, height: androidx.compose.ui.unit.Dp, description: String, onPick: (Int) -> Unit) {
    val measurer = rememberTextMeasurer()
    val style = axisStyle()
    val grid = MaterialTheme.colorScheme.outlineVariant
    val up = LocalHermesColors.current.success
    val down = MaterialTheme.colorScheme.error
    val total = MaterialTheme.colorScheme.primary
    val band = MaterialTheme.colorScheme.tertiary
    val missing = MaterialTheme.colorScheme.onSurfaceVariant
    val values = chart.bars.flatMap { listOfNotNull(it.low, it.high) }
    val (lo, hi) = RichCharts.bounds(values, includeZero = chart.kind == "waterfall")
    Canvas(
        Modifier.fillMaxWidth().height(height).semantics { contentDescription = description }
            .pointerInput(chart) {
                detectTapGestures { o ->
                    val left = 44.dp.toPx(); val w = size.width - left - 8.dp.toPx()
                    if (chart.bars.isNotEmpty() && o.x >= left) onPick(((o.x - left) / w * chart.bars.size).toInt().coerceIn(0, chart.bars.size - 1))
                }
            },
    ) {
        val left = 44.dp.toPx(); val right = 8.dp.toPx(); val top = 6.dp.toPx(); val bottom = 20.dp.toPx()
        val w = size.width - left - right; val h = size.height - top - bottom
        fun y(v: Double) = top + h - ((v - lo) / (hi - lo) * h).toFloat()
        for (k in 0..4) {
            val v = lo + (hi - lo) * k / 4
            drawLine(grid, Offset(left, y(v)), Offset(left + w, y(v)), 1f)
            val t = measurer.measure(RichUi.formatNumber(v), style)
            drawText(t, topLeft = Offset(left - t.size.width - 4.dp.toPx(), y(v) - t.size.height / 2))
        }
        val slot = w / chart.bars.size.coerceAtLeast(1)
        chart.bars.forEachIndexed { i, b ->
            val t = measurer.measure(b.label, style, maxLines = 1, constraints = Constraints(maxWidth = slot.toInt().coerceAtLeast(1)))
            drawText(t, topLeft = Offset((left + slot * (i + 0.5f) - t.size.width / 2).coerceIn(0f, size.width - t.size.width), top + h + 4.dp.toPx()))
            val x0 = left + slot * i + slot * 0.18f
            if (b.low == null || b.high == null) {
                drawLine(missing, Offset(x0, y(lo)), Offset(x0 + slot * 0.64f, y(lo)), 1.5.dp.toPx())
                return@forEachIndexed
            }
            val color = when {
                chart.kind == "range" -> band
                b.total -> total
                (b.delta ?: 0.0) >= 0 -> up
                else -> down
            }
            drawRoundRect(color, Offset(x0, y(b.high)), Size(slot * 0.64f, maxOf(y(b.low) - y(b.high), 2f)), CornerRadius(3.dp.toPx()))
        }
    }
}

/** A tiny trend strip; nulls are gaps; the chip says up, down or flat from the first to the last value. */
@Composable
internal fun RichSparkline(c: RichComponent, m: JsonElement, modifier: Modifier) {
    val values = RichUi.list(c.props["values"] ?: c.props["series"], m).take(512).map { (it as? JsonPrimitive)?.takeIf { p -> !p.isString }?.doubleOrNull }
    val known = values.filterNotNull()
    val h = LocalHermesColors.current
    val color = when (c.props.text("tone")) {
        "success" -> h.success
        "danger" -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.primary
    }
    val trend = if (known.size < 2) 0 else known.last().compareTo(known.first())
    val width = (RichUi.int(c.props["width"]) ?: 120).coerceIn(48, 320).dp
    val height = (RichUi.int(c.props["height"]) ?: 28).coerceIn(16, 96).dp
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.width(width).height(height).semantics {
            contentDescription = "Trend " + when { trend > 0 -> "up"; trend < 0 -> "down"; else -> "flat" } +
                (known.lastOrNull()?.let { ", latest ${RichUi.formatNumber(it)}" } ?: "")
        }) {
            if (known.isEmpty()) return@Canvas
            val lo = known.min(); val hi = known.max().let { if (it == lo) lo + 1 else it }
            val pad = 2.dp.toPx()
            fun y(v: Double) = pad + (size.height - 2 * pad) * (1f - ((v - lo) / (hi - lo)).toFloat())
            if (c.props.text("direction") == "bar") {
                val slot = size.width / values.size
                values.forEachIndexed { i, v -> if (v != null) drawRect(color, Offset(slot * i + slot * 0.15f, y(v)), Size(slot * 0.7f, size.height - pad - y(v) + 1f)) }
            } else {
                val step = if (values.size > 1) size.width / (values.size - 1) else 0f
                var path: Path? = null
                values.forEachIndexed { i, v ->
                    if (v == null) { path?.let { drawPath(it, color, style = Stroke(1.5.dp.toPx())) }; path = null; return@forEachIndexed }
                    val o = Offset(step * i, y(v))
                    path = (path ?: Path().apply { moveTo(o.x, o.y) }).apply { lineTo(o.x, o.y) }
                }
                path?.let { drawPath(it, color, style = Stroke(1.5.dp.toPx())) }
            }
        }
        Spacer(Modifier.width(6.dp))
        Icon(
            when { trend > 0 -> Icons.Rounded.TrendingUp; trend < 0 -> Icons.Rounded.TrendingDown; else -> Icons.Rounded.TrendingFlat },
            null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
