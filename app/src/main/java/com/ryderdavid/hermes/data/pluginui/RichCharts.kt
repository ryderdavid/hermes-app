package com.ryderdavid.hermes.data.pluginui

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneOffset

/**
 * A rich-ui `Chart` read into drawable shapes (pure Kotlin). Kinds: bar, line, area, scatter,
 * histogram (bins supplied, never computed), waterfall (running balance computed here) and
 * range (low–high bands). Nulls are gaps, never zero.
 */
sealed interface RichChart {
    val kind: String

    /** Bars per category, one value per series. Histogram bins come here too, labelled `low–high`. */
    data class Bars(
        override val kind: String,
        val categories: List<String>,
        val series: List<Pair<String, List<Double?>>>,
        val stacked: Boolean,
    ) : RichChart

    /** Lines, areas and scatter: x is a number or a time (epoch ms) with its label. */
    data class Xy(override val kind: String, val series: List<XySeries>, val timeX: Boolean) : RichChart

    /** Bars that float between [FloatBar.low] and [FloatBar.high]: waterfall steps and ranges. */
    data class Floating(override val kind: String, val bars: List<FloatBar>) : RichChart

    data object Empty : RichChart {
        override val kind = "empty"
    }
}

data class XyPoint(val x: Double, val xLabel: String, val y: Double?, val label: String? = null)

data class XySeries(val label: String, val points: List<XyPoint>)

/** One floating bar. Both ends null: "unavailable". [total] marks a waterfall total; [delta] is a step's signed change. */
data class FloatBar(val label: String, val low: Double?, val high: Double?, val total: Boolean = false, val delta: Double? = null)

object RichCharts {
    val KINDS = setOf("bar", "line", "histogram", "scatter", "area", "waterfall", "range")

    fun read(c: RichComponent, model: JsonElement): RichChart {
        val kind = (c.props["kind"] as? JsonPrimitive)?.content ?: return RichChart.Empty
        val series = RichUi.objects(c.props["series"], model).take(4).map { s ->
            ((s["label"] as? JsonPrimitive)?.content.orEmpty()) to RichUi.objects(s["data"], model).take(512)
        }
        if (series.all { it.second.isEmpty() }) return RichChart.Empty
        return when (kind) {
            "bar" -> bars(series, sortDesc = RichUi.bool(c.props["sortDesc"]) == true, stacked = RichUi.bool(c.props["stack"]) == true)
            "histogram" -> histogram(series.first().second, sortDesc = RichUi.bool(c.props["sortDesc"]) == true)
            "line", "area", "scatter" -> xy(kind, series)
            "waterfall" -> RichChart.Floating(kind, waterfall(series.first().second))
            "range" -> RichChart.Floating(kind, series.first().second.map { p ->
                val lo = num(p["low"]); val hi = num(p["high"])
                FloatBar(str(p["label"]).orEmpty(), lo?.let { a -> hi?.let { minOf(a, it) } ?: a }, hi?.let { b -> lo?.let { maxOf(b, it) } ?: b })
            })
            else -> RichChart.Empty
        }
    }

    private fun bars(series: List<Pair<String, List<JsonObject>>>, sortDesc: Boolean, stacked: Boolean): RichChart {
        val categories = series.flatMap { (_, pts) -> pts.mapNotNull { str(it["label"]) } }.distinct().toMutableList()
        val values = series.map { (label, pts) ->
            val byLabel = pts.associate { str(it["label"]).orEmpty() to num(it["value"]) }
            label to categories.map { byLabel[it] }
        }
        if (sortDesc && values.isNotEmpty()) {
            val first = values.first().second
            val order = categories.indices.sortedWith(compareBy<Int> { first[it] == null }.thenByDescending { first[it] ?: 0.0 })
            return RichChart.Bars("bar", order.map { categories[it] }, values.map { (l, v) -> l to order.map { v[it] } }, stacked)
        }
        return RichChart.Bars("bar", categories, values, stacked)
    }

    private fun histogram(bins: List<JsonObject>, sortDesc: Boolean): RichChart {
        val rows = bins.mapNotNull { b ->
            val lo = num(b["low"]) ?: return@mapNotNull null
            val hi = num(b["high"]) ?: return@mapNotNull null
            "${RichUi.formatNumber(lo)}–${RichUi.formatNumber(hi)}" to num(b["count"])
        }.let { if (sortDesc) it.sortedByDescending { r -> r.second ?: -1.0 } else it }
        if (rows.isEmpty()) return RichChart.Empty
        return RichChart.Bars("histogram", rows.map { it.first }, listOf("Count" to rows.map { it.second }), stacked = false)
    }

    private fun xy(kind: String, series: List<Pair<String, List<JsonObject>>>): RichChart {
        var time = false
        val out = series.map { (label, pts) ->
            XySeries(label, pts.mapNotNull { p ->
                val raw = p["x"] as? JsonPrimitive ?: return@mapNotNull null
                val y = num(p["y"])
                if (!raw.isString) {
                    val x = raw.doubleOrNull?.takeIf { it.isFinite() } ?: return@mapNotNull null
                    XyPoint(x, RichUi.formatNumber(x), y, str(p["label"]))
                } else {
                    val ms = parseTime(raw.content) ?: return@mapNotNull null
                    time = true
                    XyPoint(ms.toDouble(), shortDate(raw.content), y, str(p["label"]))
                }
            }.sortedBy { if (kind == "scatter") 0.0 else it.x })
        }
        return if (out.all { it.points.isEmpty() }) RichChart.Empty else RichChart.Xy(kind, out, time)
    }

    /**
     * The running balance of a waterfall. A first point with `total: true` and a value opens the
     * balance at that value; a later total shows the balance so far (its own value is ignored).
     * Every other point is a signed step from the balance. A null step is unavailable and does not
     * move the balance.
     */
    fun waterfall(points: List<JsonObject>): List<FloatBar> {
        var running = 0.0
        return points.mapIndexed { i, p ->
            val label = str(p["label"]).orEmpty()
            val total = (p["total"] as? JsonPrimitive)?.booleanOrNull == true
            val value = num(p["value"])
            when {
                total && i == 0 && value != null -> { running = value; FloatBar(label, minOf(0.0, value), maxOf(0.0, value), total = true) }
                total -> FloatBar(label, minOf(0.0, running), maxOf(0.0, running), total = true)
                value == null -> FloatBar(label, null, null)
                else -> {
                    val start = running
                    running += value
                    FloatBar(label, minOf(start, running), maxOf(start, running), delta = value)
                }
            }
        }
    }

    /** ISO-8601 (a trailing `Z` allowed, or a date alone) as epoch milliseconds, UTC for local times. */
    fun parseTime(text: String): Long? = runCatching { Instant.parse(text).toEpochMilli() }.getOrNull()
        ?: runCatching { OffsetDateTime.parse(text).toInstant().toEpochMilli() }.getOrNull()
        ?: runCatching { LocalDateTime.parse(text).toInstant(ZoneOffset.UTC).toEpochMilli() }.getOrNull()
        ?: runCatching { LocalDate.parse(text).atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli() }.getOrNull()

    private fun shortDate(text: String): String = if (text.length >= 10 && text[4] == '-') text.substring(0, 10) else text

    private fun num(e: JsonElement?): Double? = (e as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull?.takeIf { it.isFinite() }

    private fun str(e: JsonElement?): String? = (e as? JsonPrimitive)?.takeIf { it.isString }?.content

    /** Nice axis bounds: the scale of [values] with zero always in view for bars. */
    fun bounds(values: List<Double>, includeZero: Boolean): Pair<Double, Double> {
        if (values.isEmpty()) return 0.0 to 1.0
        var lo = values.min(); var hi = values.max()
        if (includeZero) { lo = minOf(lo, 0.0); hi = maxOf(hi, 0.0) }
        if (hi == lo) { hi += if (hi == 0.0) 1.0 else kotlin.math.abs(hi) * 0.1; if (!includeZero) lo -= kotlin.math.abs(lo) * 0.1 }
        return lo to hi
    }
}

/** HeatMap colour scale: where [value] sits between the observed min and max, 0..1; null for a missing cell. */
object RichHeat {
    fun shade(value: Double?, min: Double, max: Double): Float? {
        if (value == null) return null
        if (max <= min) return 0.5f
        return ((value - min) / (max - min)).toFloat().coerceIn(0f, 1f)
    }
}
