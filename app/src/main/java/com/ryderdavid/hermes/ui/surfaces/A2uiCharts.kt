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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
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
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.ryderdavid.hermes.data.surfaces.a2ui.A2uiComponent
import com.ryderdavid.hermes.data.surfaces.a2ui.A2uiEval
import com.ryderdavid.hermes.data.surfaces.a2ui.A2uiScope
import com.ryderdavid.hermes.data.surfaces.a2ui.Bounds
import com.ryderdavid.hermes.data.surfaces.a2ui.ChartModel
import com.ryderdavid.hermes.data.surfaces.a2ui.ChartPlan
import com.ryderdavid.hermes.data.surfaces.a2ui.ChartPoint
import com.ryderdavid.hermes.data.surfaces.a2ui.ChartSeries
import com.ryderdavid.hermes.data.surfaces.a2ui.DiagramLayout
import com.ryderdavid.hermes.data.surfaces.a2ui.DiagramOutline
import com.ryderdavid.hermes.data.surfaces.a2ui.Frame
import com.ryderdavid.hermes.data.surfaces.a2ui.Honesty
import com.ryderdavid.hermes.data.surfaces.a2ui.Provenance
import com.ryderdavid.hermes.data.surfaces.a2ui.displayText
import com.ryderdavid.hermes.data.surfaces.str
import com.ryderdavid.hermes.ui.components.TooltipIconButton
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

/** The quiet line under a figure: how it was come by, its unit and its date. A label, never a control. */
@Composable
internal fun HonestyLabel(honesty: Honesty, modifier: Modifier = Modifier, withUnit: Boolean = true, spokenByFigure: Boolean = true) {
    Text(
        honesty.line(withUnit),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        // The figure's own description already says this; said twice it is noise.
        modifier = if (spokenByFigure) modifier.clearAndSetSemantics { } else modifier.semantics { contentDescription = honesty.spoken(withUnit) },
    )
}

/** The dash of a line that is not measured. */
private fun DrawScope.estimateDash() = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))

/**
 * An interval band along a line: a translucent fill between the low and
 * high bound with both edges stroked. [points] are (x, y of high, y of
 * low), null where a value has no bounds; a lone value gets a short bar.
 */
private fun DrawScope.drawBand(points: List<Triple<Float, Float, Float>?>, color: Color) {
    val fill = color.copy(alpha = 0.16f)
    val edge = color.copy(alpha = 0.6f)
    val stroke = Stroke(1.dp.toPx())
    var run = mutableListOf<Triple<Float, Float, Float>>()
    fun flush() {
        if (run.size == 1) {
            val (x, hi, lo) = run.first()
            val half = 3.dp.toPx()
            drawRect(fill, Offset(x - half, hi), Size(half * 2, lo - hi))
            drawLine(edge, Offset(x - half, hi), Offset(x + half, hi), stroke.width)
            drawLine(edge, Offset(x - half, lo), Offset(x + half, lo), stroke.width)
        } else if (run.size > 1) {
            val upper = Path(); val lower = Path(); val area = Path()
            run.forEachIndexed { i, (x, hi, lo) ->
                if (i == 0) { upper.moveTo(x, hi); lower.moveTo(x, lo); area.moveTo(x, hi) } else { upper.lineTo(x, hi); lower.lineTo(x, lo); area.lineTo(x, hi) }
            }
            run.asReversed().forEach { (x, _, lo) -> area.lineTo(x, lo) }
            area.close()
            drawPath(area, fill)
            drawPath(upper, edge, style = stroke)
            drawPath(lower, edge, style = stroke)
        }
        run = mutableListOf()
    }
    points.forEach { p -> if (p == null) flush() else run += p }
    flush()
}

@Composable
internal fun A2Sparkline(c: A2uiComponent, s: A2uiScope, modifier: Modifier) {
    val values = resolvedList(c.props["values"], s).mapNotNull { A2uiEval.toNumber(it) }.takeLast(500)
    val label = A2uiEval.stringOrNull(c.props["label"], s)
    val latest = A2uiEval.stringOrNull(c.props["latest"], s)
    val honesty = Honesty.of(c)
    val bounds = Bounds.perValue(c.props["interval"], values.size)
    val envelope = bounds.filterNotNull().reduceOrNull { a, b -> a + b }
    val dashed = honesty.provenance != null && honesty.provenance != Provenance.Measured
    val color = MaterialTheme.colorScheme.primary
    val description = listOfNotNull(
        listOfNotNull(label, latest).joinToString(", ").ifEmpty { "Trend" },
        honesty.spoken(),
        envelope?.let { "Interval ${honesty.spoken(it)}" },
    ).joinToString(". ") + "."
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            label?.let { Text(it, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            Canvas(Modifier.fillMaxWidth().height(40.dp).semantics { contentDescription = description }) {
                if (values.size < 2) return@Canvas
                // Room for the stroke, so the highest and lowest values are not cut.
                val pad = 2.dp.toPx()
                val lo = min(values.min(), envelope?.low ?: Double.MAX_VALUE); val hi = max(values.max(), envelope?.high ?: -Double.MAX_VALUE)
                val span = (hi - lo).takeIf { it > 0 } ?: 1.0
                fun xPx(i: Int) = size.width * i / (values.size - 1)
                fun yPx(v: Double) = pad + (size.height - pad * 2) * (1f - ((v - lo) / span).toFloat())
                drawBand(bounds.mapIndexed { i, b -> b?.let { Triple(xPx(i), yPx(it.high), yPx(it.low)) } }, color)
                val path = Path()
                values.forEachIndexed { i, v -> if (i == 0) path.moveTo(xPx(i), yPx(v)) else path.lineTo(xPx(i), yPx(v)) }
                drawPath(path, color, style = Stroke(2.dp.toPx(), cap = if (dashed) StrokeCap.Butt else StrokeCap.Round, pathEffect = if (dashed) estimateDash() else null))
            }
            HonestyLabel(honesty)
        }
        latest?.let {
            Spacer(Modifier.width(12.dp))
            Text(it, style = MaterialTheme.typography.titleMedium, maxLines = 1)
        }
    }
}

@Composable
internal fun A2Chart(ctx: A2uiCtx, c: A2uiComponent, s: A2uiScope, modifier: Modifier) {
    val honesty = Honesty.of(c)
    val series = ChartModel.series(resolvedList(c.props["series"], s), honesty.provenance, s)
    val summary = A2uiEval.string(c.props["summary"], s)
    val xLabel = A2uiEval.stringOrNull(c.props["xLabel"], s)
    val yLabel = A2uiEval.stringOrNull(c.props["yLabel"], s)
    when (val plan = ChartModel.plan(c.props["kind"].str(), series)) {
        is ChartPlan.Draw -> ChartDrawing(plan.kind, series, ChartModel.describe(summary, honesty, series), xLabel, yLabel, honesty, modifier)
        // Data that does not fit the kind asked for is shown as it is, not bent into a line.
        is ChartPlan.Table -> Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (summary.isNotBlank()) Text(summary, style = MaterialTheme.typography.bodyMedium)
            val (columns, rows) = ChartModel.table(series, xLabel)
            DataTable(ctx, c, s, columns, rows, caption = plan.why)
            HonestyLabel(honesty, spokenByFigure = false)
        }
        ChartPlan.Empty -> Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(summary.ifBlank { "No data to chart." }, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            HonestyLabel(honesty, spokenByFigure = false)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChartDrawing(kind: String, series: List<ChartSeries>, description: String, xLabel: String?, yLabel: String?, honesty: Honesty, modifier: Modifier) {
    val colors = seriesColors()
    val ink = MaterialTheme.colorScheme.onSurfaceVariant
    val strong = MaterialTheme.colorScheme.onSurface
    val grid = MaterialTheme.colorScheme.outlineVariant
    val measurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = ink)
    val surface = MaterialTheme.colorScheme.surfaceContainerLow
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        yLabel?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = ink) }
        Canvas(Modifier.fillMaxWidth().aspectRatio(if (kind == "pie") 1.6f else 1.7f).semantics { contentDescription = description }) {
            if (kind == "pie") {
                drawPie(series.first { it.points.isNotEmpty() }, colors, surface, ink)
                return@Canvas
            }
            val dash = estimateDash()
            val left = 40.dp.toPx(); val bottom = 20.dp.toPx(); val top = 6.dp.toPx(); val right = 8.dp.toPx()
            val w = size.width - left - right; val h = size.height - top - bottom
            // The scale holds the bounds too, so a band is never cut off.
            val ys = series.flatMap { sr -> sr.points.flatMap { p -> listOfNotNull(p.y, p.bounds?.low, p.bounds?.high) } }
            val yMin = min(0.0, ys.min()); val yMax = max(ys.max(), yMin + 1e-9)
            val numeric = kind != "bar" && series.all { sr -> sr.points.all { it.xNumber != null } }
            val categories = series.flatMap { it.points.map { p -> p.x } }.distinct()
            val slotOf = categories.withIndex().associate { (i, cat) -> cat to i }
            val xs = series.flatMap { sr -> sr.points.mapNotNull { it.xNumber } }
            val xMin = xs.minOrNull() ?: 0.0; val xMax = (xs.maxOrNull() ?: 1.0).let { if (it == xMin) xMin + 1 else it }
            fun yPx(v: Double) = top + h - ((v - yMin) / (yMax - yMin) * h).toFloat()
            fun xPx(p: ChartPoint): Float = if (numeric) left + ((p.xNumber!! - xMin) / (xMax - xMin) * w).toFloat()
                else left + w * (slotOf.getValue(p.x) + 0.5f) / categories.size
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
                        val r = CornerRadius(3.dp.toPx())
                        sr.points.forEach { p ->
                            val v = p.y ?: return@forEach
                            val x0 = left + slot * slotOf.getValue(p.x) + slot * 0.15f + barW * si
                            val y0 = yPx(max(v, 0.0)); val y1 = yPx(min(v, 0.0))
                            val bar = Size(barW * 0.92f, max(y1 - y0, 1f))
                            if (sr.dashed) {
                                // Not measured: a pale bar inside a dashed outline.
                                drawRoundRect(color.copy(alpha = 0.28f), Offset(x0, y0), bar, r)
                                drawRoundRect(color, Offset(x0, y0), bar, r, style = Stroke(1.5.dp.toPx(), pathEffect = dash))
                            } else drawRoundRect(color, Offset(x0, y0), bar, r)
                            p.bounds?.let { b ->
                                val bw = bar.width * 0.5f; val bx = x0 + (bar.width - bw) / 2
                                val hi = yPx(b.high); val lo = yPx(b.low)
                                drawRect(strong.copy(alpha = 0.16f), Offset(bx, hi), Size(bw, lo - hi))
                                drawLine(strong.copy(alpha = 0.7f), Offset(bx, hi), Offset(bx + bw, hi), 1.5.dp.toPx())
                                drawLine(strong.copy(alpha = 0.7f), Offset(bx, lo), Offset(bx + bw, lo), 1.5.dp.toPx())
                            }
                        }
                    }
                    "scatter" -> {
                        drawBand(sr.points.flatMap { p -> listOf(p.bounds?.let { Triple(xPx(p), yPx(it.high), yPx(it.low)) }, null) }, color)
                        sr.points.forEach { p ->
                            val o = Offset(xPx(p), yPx(p.y ?: return@forEach))
                            if (sr.dashed) drawCircle(color, 4.dp.toPx(), o, style = Stroke(1.5.dp.toPx())) else drawCircle(color, 4.dp.toPx(), o)
                        }
                    }
                    else -> {
                        val at = sr.points.mapNotNull { p -> p.y?.let { Offset(xPx(p), yPx(it)) } }
                        if (at.isEmpty()) return@forEachIndexed
                        drawBand(sr.points.map { p -> p.bounds?.let { Triple(xPx(p), yPx(it.high), yPx(it.low)) } }, color)
                        val path = Path()
                        at.forEachIndexed { i, o -> if (i == 0) path.moveTo(o.x, o.y) else path.lineTo(o.x, o.y) }
                        if (kind == "area") {
                            val base = yPx(0.0)
                            val area = Path().apply { addPath(path); lineTo(at.last().x, base); lineTo(at.first().x, base); close() }
                            drawPath(area, color.copy(alpha = 0.12f))
                        }
                        drawPath(path, color, style = Stroke(2.dp.toPx(), cap = if (sr.dashed) StrokeCap.Butt else StrokeCap.Round, pathEffect = if (sr.dashed) dash else null))
                        if (at.size <= 40) at.forEach { o ->
                            if (sr.dashed) {
                                drawCircle(surface, 3.dp.toPx(), o); drawCircle(color, 3.dp.toPx(), o, style = Stroke(1.5.dp.toPx()))
                            } else drawCircle(color, 3.dp.toPx(), o)
                        }
                    }
                }
            }
        }
        xLabel?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = ink, modifier = Modifier.align(Alignment.CenterHorizontally)) }
        // The legend says in words what the dash says in the drawing.
        val legend: List<Triple<Int, String, Boolean>> = if (kind == "pie") {
            series.first { it.points.isNotEmpty() }.let { sr -> sr.points.mapIndexed { i, p -> Triple(i, p.x, sr.dashed) } }
        } else series.mapIndexedNotNull { i, sr ->
            val note = sr.provenance?.takeIf { it != honesty.provenance }?.label?.lowercase()
            if (sr.name.isEmpty() && note == null) null else Triple(i, listOfNotNull(sr.name.ifEmpty { "Series ${i + 1}" }, note?.let { "($it)" }).joinToString(" "), sr.dashed)
        }
        if (legend.size > 1 || (legend.size == 1 && kind != "pie")) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                legend.forEach { (i, name, dashed) ->
                    val color = colors[i % colors.size]
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (dashed && kind != "pie") {
                            Canvas(Modifier.size(16.dp, 10.dp)) {
                                drawLine(color, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), 2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 3.dp.toPx())))
                            }
                        } else Box(Modifier.size(10.dp).clip(MaterialTheme.shapes.extraSmall).background(if (dashed) color.copy(alpha = 0.45f) else color))
                        Spacer(Modifier.width(6.dp))
                        Text(name, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
        HonestyLabel(honesty)
    }
}

private fun DrawScope.drawPie(series: ChartSeries, colors: List<Color>, gap: Color, ink: Color) {
    val total = series.points.sumOf { max(it.y ?: 0.0, 0.0) }.takeIf { it > 0 } ?: return
    val d = min(size.width, size.height)
    val topLeft = Offset((size.width - d) / 2, (size.height - d) / 2)
    var start = -90f
    series.points.forEachIndexed { i, p ->
        val sweep = (max(p.y ?: 0.0, 0.0) / total * 360).toFloat()
        // Not measured: pale slices inside a dashed rim.
        drawArc(colors[i % colors.size].copy(alpha = if (series.dashed) 0.45f else 1f), start, sweep, true, topLeft, Size(d, d))
        drawArc(gap, start, sweep, true, topLeft, Size(d, d), style = Stroke(2.dp.toPx()))
        start += sweep
    }
    if (series.dashed) drawCircle(ink, d / 2 - 1.dp.toPx(), Offset(size.width / 2, size.height / 2), style = Stroke(1.5.dp.toPx(), pathEffect = estimateDash()))
}

// ---------------------------------------------------------------- Diagram

private data class DNode(val id: String, val label: String, val tone: String?, val shape: String?)
private data class DEdge(val id: String?, val from: String, val to: String, val label: String?, val directed: Boolean)

/** How much of a part's ink is left when the current frame looks elsewhere. */
private const val DIMMED = 0.3f

private fun Color.dimmed(by: Float) = if (by == 1f) this else copy(alpha = alpha * by)

/**
 * The stepper under a Diagram or a Sequence that has frames: back, "2 of
 * 5", forward, and the step's note. It never plays by itself. Every note
 * is laid out and only the current one shown, so stepping does not change
 * the card's height.
 */
@Composable
internal fun FrameStepper(frames: List<Frame>, step: Int, enabled: Boolean, onStep: (Int) -> Unit, modifier: Modifier = Modifier) {
    val note = frames[step].note
    Column(modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TooltipIconButton(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "Previous step", { onStep(step - 1) }, enabled = enabled && step > 0)
            Text(
                "${step + 1} of ${frames.size}",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(min = 56.dp).clearAndSetSemantics { },
            )
            TooltipIconButton(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Next step", { onStep(step + 1) }, enabled = enabled && step < frames.lastIndex)
        }
        // Said as one line, and said again when the step changes.
        Box(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp).clearAndSetSemantics {
                liveRegion = LiveRegionMode.Polite
                contentDescription = "Step ${step + 1} of ${frames.size}" + if (note.isEmpty()) "" else ": $note"
            },
        ) {
            frames.forEachIndexed { i, f ->
                if (f.note.isNotEmpty()) Text(f.note, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.alpha(if (i == step) 1f else 0f))
            }
        }
    }
}

@Composable
internal fun A2Diagram(ctx: A2uiCtx, c: A2uiComponent, s: A2uiScope, modifier: Modifier) {
    val nodes = (c.props["nodes"] as? JsonArray)?.mapNotNull { it as? JsonObject }?.mapNotNull { o ->
        val id = o["id"].str() ?: return@mapNotNull null
        DNode(id, o["label"].str() ?: id, o["tone"].str(), o["shape"].str())
    }.orEmpty()
    val edges = (c.props["edges"] as? JsonArray)?.mapNotNull { it as? JsonObject }?.mapNotNull { o ->
        DEdge(o["id"].str(), o["from"].str() ?: return@mapNotNull null, o["to"].str() ?: return@mapNotNull null, o["label"].str(), (o["directed"] as? JsonPrimitive)?.content != "false")
    }.orEmpty()
    val summary = A2uiEval.string(c.props["summary"], s)
    if (nodes.isEmpty()) return
    if (nodes.size > DiagramOutline.MAX_DRAWN) {
        DiagramOutlineCard(ctx, c, s, nodes, edges, summary, modifier)
        return
    }
    val right = c.props["direction"].str() == "right"
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val style = MaterialTheme.typography.labelLarge.copy(color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Center)
    val edgeStyle = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    val scheme = MaterialTheme.colorScheme
    val h = LocalHermesColors.current
    val ids = nodes.map { it.id }
    val links = edges.map { it.from to it.to }
    // Each node keeps its layer and its place across revisions; only new nodes are placed.
    val held = ctx.placementOf(c, s)
    val placement = remember(ids, links, held) { DiagramLayout.place(ids, links, held) }
    if (placement != held) SideEffect { ctx.setPlacementOf(c, s, placement) }
    val tidy = remember(ids, links) { DiagramLayout.place(ids, links) }
    val layout = remember(nodes, placement, right, style, density) {
        with(density) {
            val maxText = 140.dp.roundToPx()
            val texts = nodes.associate { it.id to measurer.measure(it.label, style, constraints = Constraints(maxWidth = maxText), maxLines = 3) }
            val sizes = nodes.associate { n -> val t = texts.getValue(n.id); n.id to Size(t.size.width + 24.dp.toPx(), t.size.height + 16.dp.toPx()) }
            val cellW = sizes.values.maxOf { it.width } + 24.dp.toPx()
            val cellH = sizes.values.maxOf { it.height } + 40.dp.toPx()
            val centers = placement.slots.mapValues { (_, slot) ->
                val across = (slot.across + 1) / 2f
                if (right) Offset((slot.layer + 0.5f) * cellW, across * cellH * 0.7f) else Offset(across * cellW, (slot.layer + 0.5f) * cellH)
            }
            val total = if (right) Size(placement.layers * cellW, placement.span / 2f * cellH * 0.7f) else Size(placement.span / 2f * cellW, placement.layers * cellH)
            Triple(texts, sizes, centers) to total
        }
    }
    val (parts, total) = layout
    val (texts, sizes, centers) = parts
    // A walk through the diagram: the current frame's parts stay, the rest step back.
    val frames = remember(c.props["frames"]) { Frame.parse(c.props["frames"]) }
    val step = Frame.step(ctx.viewOf(c, s, "frame"), frames.size)
    val frame = frames.getOrNull(step)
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
                    val ink = if (frame?.showsLink(e.id, e.from, e.to) == false) DIMMED else 1f
                    drawLine(scheme.outline.dimmed(ink), start, end, 1.5.dp.toPx())
                    if (e.directed) arrowHead(end, start, scheme.outline.dimmed(ink))
                    e.label?.takeIf { it.isNotBlank() }?.let {
                        val t = measurer.measure(it, edgeStyle, maxLines = 1)
                        val mid = Offset((start.x + end.x) / 2, (start.y + end.y) / 2)
                        drawRect(scheme.surfaceContainerLow, Offset(mid.x - t.size.width / 2 - 2, mid.y - t.size.height / 2), Size(t.size.width + 4f, t.size.height.toFloat()))
                        drawText(t, topLeft = Offset(mid.x - t.size.width / 2, mid.y - t.size.height / 2), alpha = ink)
                    }
                }
                nodes.forEach { n ->
                    val center = centers.getValue(n.id); val sz = sizes.getValue(n.id)
                    val tl = Offset(center.x - sz.width / 2, center.y - sz.height / 2)
                    val ink = if (frame?.shows(n.id) == false) DIMMED else 1f
                    // A node the frame points at gets a heavier outline; the others step back.
                    val outline = Stroke((if (frame?.dims == true && ink == 1f) 2.5f else 1f).dp.toPx())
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
                            drawPath(p, fill.dimmed(ink)); drawPath(p, line.dimmed(ink), style = outline)
                        }
                        else -> {
                            val r = if (n.shape == "pill") CornerRadius(sz.height / 2) else CornerRadius(8.dp.toPx())
                            drawRoundRect(fill.dimmed(ink), tl, sz, r)
                            drawRoundRect(line.dimmed(ink), tl, sz, r, style = outline)
                        }
                    }
                    val t = texts.getValue(n.id)
                    drawText(t, topLeft = Offset(center.x - t.size.width / 2, center.y - t.size.height / 2), alpha = ink)
                }
            }
        }
        if (frames.isNotEmpty()) FrameStepper(frames, step, enabled = !ctx.provisional, onStep = { ctx.setViewOf(c, s, "frame", it.toString()) })
        // Offered only once the drawing has grown away from what a fresh layout would be.
        if (placement != tidy) {
            TextButton(onClick = { ctx.setPlacementOf(c, s, tidy) }, enabled = !ctx.provisional, modifier = Modifier.align(Alignment.End)) { Text("Tidy up") }
        }
    }
}

/** How many nodes of a listed diagram show before "Show all". */
private const val OUTLINE_SHORT = 6

/**
 * A diagram with more nodes than a card can draw legibly: its size, then
 * its nodes as a list with their links, a few at first and all on request.
 */
@Composable
private fun DiagramOutlineCard(ctx: A2uiCtx, c: A2uiComponent, s: A2uiScope, nodes: List<DNode>, edges: List<DEdge>, summary: String, modifier: Modifier) {
    val rows = remember(nodes, edges) { DiagramOutline.rows(nodes.map { it.id to it.label }, edges.map { DiagramOutline.Edge(it.from, it.to, it.directed) }) }
    val all = ctx.viewOf(c, s, "outline") == "all"
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (summary.isNotBlank()) Text(summary, style = MaterialTheme.typography.bodyMedium)
        Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp)) {
                Row(Modifier.semantics(mergeDescendants = true) { }, verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.AccountTree, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(DiagramOutline.counts(rows.size, edges.size), style = MaterialTheme.typography.titleSmall)
                        Text("Too many to draw in the card, so they are listed.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Spacer(Modifier.height(8.dp))
                (if (all) rows else rows.take(OUTLINE_SHORT)).forEach { row ->
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp).clearAndSetSemantics { contentDescription = row.spoken }) {
                        Text(row.label, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        val links = listOfNotNull(
                            row.to.takeIf { it.isNotEmpty() }?.let { "→ ${it.joinToString(", ")}" },
                            row.from.takeIf { it.isNotEmpty() }?.let { "← ${it.joinToString(", ")}" },
                        )
                        Text(
                            if (links.isEmpty()) "No links" else links.joinToString("   "),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 3, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                TextButton(onClick = { ctx.setViewOf(c, s, "outline", if (all) null else "all") }, enabled = !ctx.provisional, modifier = Modifier.align(Alignment.End)) {
                    Text(if (all) "Show fewer" else "Show all ${rows.size}")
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

private data class SMessage(val id: String?, val from: String?, val to: String?, val kind: String?, val label: String?)

@Composable
internal fun A2Sequence(ctx: A2uiCtx, c: A2uiComponent, s: A2uiScope, modifier: Modifier) {
    val actors = (c.props["actors"] as? JsonArray)?.mapNotNull { it as? JsonObject }?.mapNotNull { o ->
        val id = o["id"].str() ?: return@mapNotNull null
        id to (o["label"].str() ?: id)
    }?.take(8).orEmpty()
    val messages = (c.props["messages"] as? JsonArray)?.mapNotNull { it as? JsonObject }?.take(40)
        ?.map { m -> SMessage(m["id"].str(), m["from"].str(), m["to"].str(), m["kind"].str(), m["label"].str()) }.orEmpty()
    val summary = A2uiEval.string(c.props["summary"], s)
    if (actors.size < 2) return
    val measurer = rememberTextMeasurer()
    val scheme = MaterialTheme.colorScheme
    val headStyle = MaterialTheme.typography.labelLarge.copy(color = scheme.onSecondaryContainer, textAlign = TextAlign.Center)
    val msgStyle = MaterialTheme.typography.labelSmall.copy(color = scheme.onSurface, textAlign = TextAlign.Center)
    val colW = 112.dp; val rowH = 40.dp; val headH = 40.dp
    val width = colW * actors.size
    val height = headH + rowH * messages.size + 16.dp
    val index = actors.mapIndexed { i, a -> a.first to i }.toMap()
    // A walk through the exchange: the current frame's messages and their actors stay, the rest step back.
    val frames = remember(c.props["frames"]) { Frame.parse(c.props["frames"]) }
    val step = Frame.step(ctx.viewOf(c, s, "frame"), frames.size)
    val frame = frames.getOrNull(step)
    fun shown(m: SMessage) = frame?.showsLink(m.id, m.from, m.to) != false
    Column(modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
            Canvas(Modifier.size(width, height).semantics { contentDescription = summary.ifEmpty { "Sequence diagram" } }) {
                val cw = colW.toPx(); val rh = rowH.toPx(); val hh = headH.toPx()
                actors.forEachIndexed { i, (id, label) ->
                    val cx = cw * (i + 0.5f)
                    // An actor is in view when the frame names it, or names a message it sends or receives.
                    val ink = if (frame?.dims == true && !frame.shows(id) && messages.none { m -> shown(m) && (m.from == id || m.to == id) }) DIMMED else 1f
                    drawLine(scheme.outlineVariant, Offset(cx, hh), Offset(cx, size.height), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)))
                    drawRoundRect(scheme.secondaryContainer.dimmed(ink), Offset(cx - cw * 0.42f, 2f), Size(cw * 0.84f, hh - 8.dp.toPx()), CornerRadius(8.dp.toPx()))
                    val t = measurer.measure(label, headStyle, maxLines = 1, constraints = Constraints(maxWidth = (cw * 0.8f).toInt()))
                    drawText(t, topLeft = Offset(cx - t.size.width / 2, (hh - 8.dp.toPx()) / 2 + 2f - t.size.height / 2), alpha = ink)
                }
                messages.forEachIndexed { r, m ->
                    val from = index[m.from] ?: return@forEachIndexed
                    val to = index[m.to] ?: from
                    val kind = m.kind
                    val y = hh + rh * (r + 0.75f)
                    val x1 = cw * (from + 0.5f); val x2 = cw * (to + 0.5f)
                    val effect = if (kind == "reply") PathEffect.dashPathEffect(floatArrayOf(8f, 6f)) else null
                    val ink = if (shown(m)) 1f else DIMMED
                    val line = scheme.onSurfaceVariant.dimmed(ink)
                    if (from == to || kind == "self") {
                        val loop = 24.dp.toPx()
                        drawLine(line, Offset(x1, y - 10f), Offset(x1 + loop, y - 10f), 1.5.dp.toPx())
                        drawLine(line, Offset(x1 + loop, y - 10f), Offset(x1 + loop, y + 6f), 1.5.dp.toPx())
                        drawLine(line, Offset(x1 + loop, y + 6f), Offset(x1, y + 6f), 1.5.dp.toPx())
                        arrowHead(Offset(x1, y + 6f), Offset(x1 + loop, y + 6f), line)
                    } else {
                        drawLine(line, Offset(x1, y), Offset(x2, y), 1.5.dp.toPx(), pathEffect = effect)
                        arrowHead(Offset(x2, y), Offset(x1, y), line, open = kind == "async" || kind == "reply")
                    }
                    m.label?.let { label ->
                        val span = (if (from == to) cw else abs(x2 - x1)).coerceAtLeast(cw * 0.8f)
                        val t = measurer.measure(label, msgStyle, maxLines = 1, constraints = Constraints(maxWidth = span.toInt()))
                        val mid = if (from == to) x1 + cw / 2 else (x1 + x2) / 2
                        drawText(t, topLeft = Offset(mid - t.size.width / 2, y - t.size.height - 3.dp.toPx()), alpha = ink)
                    }
                }
            }
        }
        if (frames.isNotEmpty()) FrameStepper(frames, step, enabled = !ctx.provisional, onStep = { ctx.setViewOf(c, s, "frame", it.toString()) })
    }
}
