package com.ryderdavid.hermes.data.surfaces.a2ui

import com.ryderdavid.hermes.data.surfaces.num
import com.ryderdavid.hermes.data.surfaces.str
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.math.max
import kotlin.math.min

/*
 * What Chart, Metric and Sparkline say about their own figures, read from
 * the component, so the drawing can be honest about them: a figure that is
 * not measured is not drawn as if it were, a figure with bounds shows them,
 * and a chart whose data does not fit its kind is shown as a table instead
 * of being bent into a line. Pure Kotlin.
 */

/** How a figure was come by (`provenance`). */
enum class Provenance(val wire: String, val label: String) {
    Measured("measured", "Measured"),
    Estimated("estimated", "Estimated"),
    Illustrative("illustrative", "Illustrative");

    companion object {
        /** Null for a missing value and for a word this build does not know: neither is a stated source. */
        fun parse(raw: JsonElement?): Provenance? = raw.str()?.trim()?.lowercase()?.let { w -> entries.firstOrNull { it.wire == w } }
    }
}

/** The low and high bound of a value (`interval`). */
data class Bounds(val low: Double, val high: Double) {
    operator fun plus(other: Bounds?) = if (other == null) this else Bounds(min(low, other.low), max(high, other.high))

    companion object {
        /** `{"low": n, "high": n}` or `[low, high]`; a reversed pair is put right, anything else is null. */
        fun parse(raw: JsonElement?): Bounds? {
            val (a, b) = when (raw) {
                is JsonObject -> A2uiEval.toNumber(raw["low"]) to A2uiEval.toNumber(raw["high"])
                is JsonArray -> if (raw.size == 2) A2uiEval.toNumber(raw[0]) to A2uiEval.toNumber(raw[1]) else return null
                else -> return null
            }
            return if (a == null || b == null) null else Bounds(min(a, b), max(a, b))
        }

        /**
         * The bounds of each of [count] values, from a series' or a
         * sparkline's `interval`: a list with one pair per value, or
         * `{"low": [...], "high": [...]}`, or one `{low, high}` for them all.
         */
        fun perValue(raw: JsonElement?, count: Int): List<Bounds?> {
            val none = List<Bounds?>(count) { null }
            return when (raw) {
                is JsonArray -> List(count) { i -> parse(raw.getOrNull(i)) }
                is JsonObject -> {
                    val lows = raw["low"] as? JsonArray
                    val highs = raw["high"] as? JsonArray
                    if (lows != null && highs != null) {
                        List(count) { i ->
                            val a = A2uiEval.toNumber(lows.getOrNull(i)); val b = A2uiEval.toNumber(highs.getOrNull(i))
                            if (a == null || b == null) null else Bounds(min(a, b), max(a, b))
                        }
                    } else parse(raw)?.let { all -> List(count) { all } } ?: none
                }
                else -> none
            }
        }
    }
}

/** What a figure says about itself: its provenance, its unit and when it was read. */
data class Honesty(val provenance: Provenance?, val unit: String?, val asOf: String?) {
    private val source: String get() = provenance?.label ?: NOT_STATED

    /** The quiet line under the figure: "Measured · ms · as of 10:42". A missing source is said, not left out. */
    fun line(withUnit: Boolean = true): String =
        listOfNotNull(source, unit.takeIf { withUnit }, asOf?.let { "as of $it" }).joinToString(" · ")

    /** The same for a screen reader: "Measured, in ms, as of 10:42". */
    fun spoken(withUnit: Boolean = true): String =
        listOfNotNull(source, unit.takeIf { withUnit }?.let { "in $it" }, asOf?.let { "as of $it" }).joinToString(", ")

    /** "190 to 240 ms": bounds as a screen reader says them. */
    fun spoken(bounds: Bounds): String = "${number(bounds.low)} to ${number(bounds.high)}" + unit?.let { " $it" }.orEmpty()

    /** "190 – 240 ms": bounds as the card shows them. */
    fun shown(bounds: Bounds): String = "${number(bounds.low)} – ${number(bounds.high)}" + unit?.let { " $it" }.orEmpty()

    companion object {
        const val NOT_STATED = "Source not stated"

        fun of(c: A2uiComponent) = Honesty(
            Provenance.parse(c.props["provenance"]),
            c.props["unit"].str()?.takeIf { it.isNotBlank() },
            c.props["as_of"].str()?.takeIf { it.isNotBlank() },
        )

        private fun number(v: Double) = A2uiEval.formatNumber(v, null, true)
    }
}

/** One point of a chart series. [y] is null when the value given is not a number. */
data class ChartPoint(val x: String, val xNumber: Double?, val y: Double?, val yText: String, val bounds: Bounds?)

data class ChartSeries(val name: String, val points: List<ChartPoint>, val provenance: Provenance?) {
    /** Drawn dashed: the series is stated to be something other than measured. */
    val dashed: Boolean get() = provenance != null && provenance != Provenance.Measured

    /** The lowest low and highest high of the points that have bounds. */
    val envelope: Bounds? get() = points.mapNotNull { it.bounds }.reduceOrNull { a, b -> a + b }
}

/** What to do with a chart. */
sealed interface ChartPlan {
    /** Draw it as [kind]. */
    data class Draw(val kind: String) : ChartPlan

    /** Show the same data as a table, and say [why]. */
    data class Table(val why: String) : ChartPlan

    /** There is nothing to show. */
    data object Empty : ChartPlan
}

/** One column of a table: the key of its cells in each row, its heading and how its cells are written. */
data class TableColumn(val key: String, val label: String, val format: String? = null, val alignEnd: Boolean = false)

object ChartModel {
    /** The chart kinds this build draws. */
    val KINDS = setOf("line", "area", "bar", "scatter", "pie")

    const val MAX_SERIES = 6
    const val MAX_POINTS = 500
    const val MAX_SLICES = 12

    /**
     * Reads `series`. A point is `{x, y}` and may carry its bounds as
     * `interval` or as `low` and `high`; a series may carry `interval` for
     * all its points (see [Bounds.perValue]) and its own `provenance`,
     * which otherwise is the chart's ([chart]).
     */
    fun series(raw: List<JsonElement>, chart: Provenance?, s: A2uiScope): List<ChartSeries> =
        raw.mapNotNull { it as? JsonObject }.take(MAX_SERIES).map { o ->
            val pts = (o["points"] as? JsonArray)?.mapNotNull { it as? JsonObject }?.take(MAX_POINTS).orEmpty()
            val shared = Bounds.perValue(o["interval"], pts.size)
            ChartSeries(
                name = o["name"].str().orEmpty(),
                points = pts.mapIndexed { i, p ->
                    val y = A2uiEval.resolve(p["y"], s)
                    ChartPoint(
                        x = p["x"].displayText(),
                        xNumber = (p["x"] as? JsonPrimitive)?.takeIf { !it.isString }?.num(),
                        y = A2uiEval.toNumber(y),
                        yText = y.displayText(),
                        bounds = Bounds.parse(p["interval"]) ?: Bounds.parse(JsonObject(p.filterKeys { it == "low" || it == "high" })) ?: shared[i],
                    )
                },
                provenance = if ("provenance" in o) Provenance.parse(o["provenance"]) else chart,
            )
        }

    /**
     * Whether [series] can be drawn as [kind] (a missing kind is a line).
     * An unknown kind, a value that is not a number, a scatter without
     * numeric x, or a pie that is not one series of parts of a whole is
     * shown as a table: the reader gets the data, not a guess at a shape.
     */
    fun plan(kind: String?, series: List<ChartSeries>): ChartPlan {
        val k = kind ?: "line"
        val filled = series.filter { it.points.isNotEmpty() }
        if (filled.isEmpty()) return ChartPlan.Empty
        if (k !in KINDS) return ChartPlan.Table("Shown as a table: this build does not draw “$k” charts.")
        if (filled.any { sr -> sr.points.any { it.y == null } }) return ChartPlan.Table("Shown as a table: some values are not numbers.")
        if (k == "scatter" && filled.any { sr -> sr.points.any { it.xNumber == null } }) {
            return ChartPlan.Table("Shown as a table: a scatter chart needs numbers on both axes.")
        }
        if (k == "pie") {
            val parts = filled.first().points
            if (filled.size > 1 || parts.size > MAX_SLICES || parts.any { it.y!! < 0 } || parts.sumOf { it.y!! } <= 0) {
                return ChartPlan.Table("Shown as a table: the data is not one set of parts of a whole.")
            }
        }
        return ChartPlan.Draw(k)
    }

    /**
     * The chart's data as table columns and rows: one row per x in the
     * order first seen, one column per series, and a bounds column beside
     * each series that has any.
     */
    fun table(series: List<ChartSeries>, xLabel: String?): Pair<List<TableColumn>, List<JsonObject>> {
        // Without an axis label the first column still needs a heading a person can tap to sort by.
        val numericX = series.all { sr -> sr.points.all { it.xNumber != null } }
        val columns = mutableListOf(TableColumn("x", xLabel?.takeIf { it.isNotBlank() } ?: if (numericX) "x" else "Item", alignEnd = numericX))
        series.forEachIndexed { i, sr ->
            val name = sr.name.ifBlank { if (series.size == 1) "Value" else "Series ${i + 1}" }
            columns += TableColumn("s$i", name, alignEnd = true)
            if (sr.envelope != null) columns += TableColumn("b$i", "$name range", alignEnd = true)
        }
        val rows = LinkedHashMap<String, MutableMap<String, JsonElement>>()
        series.forEachIndexed { i, sr ->
            sr.points.forEach { p ->
                val row = rows.getOrPut(p.x) { mutableMapOf("x" to (p.xNumber?.let { JsonPrimitive(it) } ?: JsonPrimitive(p.x))) }
                row["s$i"] = p.y?.let { JsonPrimitive(it) } ?: JsonPrimitive(p.yText)
                p.bounds?.let { row["b$i"] = JsonPrimitive("${A2uiEval.formatNumber(it.low, null, true)} – ${A2uiEval.formatNumber(it.high, null, true)}") }
            }
        }
        return columns to rows.values.map { JsonObject(it) }
    }

    /**
     * What a screen reader says for the chart: its summary, then its
     * provenance, unit and date, then each series that is not what the
     * chart as a whole is, or that has bounds.
     */
    fun describe(summary: String, honesty: Honesty, series: List<ChartSeries>): String {
        val parts = mutableListOf(summary.trim().trimEnd('.').ifEmpty { "Chart" }, honesty.spoken())
        series.forEachIndexed { i, sr ->
            val notes = listOfNotNull(
                sr.provenance?.takeIf { it != honesty.provenance }?.label?.lowercase(),
                sr.envelope?.let { "interval ${honesty.spoken(it)}" },
            )
            if (notes.isNotEmpty()) parts += sr.name.ifBlank { "Series ${i + 1}" } + ": " + notes.joinToString(", ")
        }
        return parts.joinToString(". ") + "."
    }
}
