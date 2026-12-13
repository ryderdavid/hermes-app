package com.ryderdavid.hermes.data.pluginui

import com.ryderdavid.hermes.data.surfaces.a2ui.TableSort
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull

/** One DataTable column: the row key it reads, its heading and how its cells are written. */
data class RichColumn(val key: String, val label: String, val type: String, val unit: String? = null, val precision: Int? = null) {
    val numeric: Boolean get() = type in NUMERIC

    companion object {
        val NUMERIC = setOf("number", "currency", "percent", "bar", "fraction")
    }
}

/** A rich-ui DataTable read for drawing: columns, rows, the seed sort and a total row when asked. */
data class RichTableModel(
    val title: String?,
    val columns: List<RichColumn>,
    val rows: List<JsonObject>,
    val defaultSort: TableSort?,
    val pageSize: Int,
    val totals: Map<String, Double>?,
)

object RichTable {
    fun read(c: RichComponent, model: JsonElement): RichTableModel {
        val rows = RichUi.objects(c.props["rows"], model).take(100)
        val declared = (c.props["columns"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }.take(12).mapNotNull { col ->
            val key = col.text("key") ?: return@mapNotNull null
            RichColumn(key, col.text("label") ?: humanize(key), col.text("type") ?: "text", col.text("unit"), RichUi.int(col["precision"]))
        }
        val columns = declared.ifEmpty { infer(rows) }
        val sort = (c.props["defaultSort"] as? JsonObject)?.let { s ->
            val key = s.text("key")?.takeIf { k -> columns.any { it.key == k } } ?: return@let null
            TableSort(key, s.text("dir") == "desc")
        }
        val wantsTotals = RichUi.bool(c.props["totals"]) == true || RichUi.bool(c.props["aggregations"]) == true ||
            (c.props["aggregations"] as? JsonArray)?.isNotEmpty() == true
        val totals = if (!wantsTotals) null else columns.filter { it.type in setOf("number", "currency", "bar") }.associate { col ->
            col.key to rows.mapNotNull { number(it[col.key]) }.sum()
        }.takeIf { it.isNotEmpty() }
        return RichTableModel(
            (c.props["title"] as? JsonPrimitive)?.takeIf { it.isString }?.content,
            columns, rows, sort,
            RichUi.int(c.props["pageSize"])?.coerceIn(5, 50) ?: 10,
            totals,
        )
    }

    /** Rows-only tables: one column per key in first-seen order, typed by their cells. */
    fun infer(rows: List<JsonObject>): List<RichColumn> {
        val keys = LinkedHashSet<String>()
        rows.forEach { keys.addAll(it.keys) }
        return keys.take(12).map { key ->
            val cells = rows.mapNotNull { it[key] as? JsonPrimitive }
            val numeric = cells.isNotEmpty() && cells.all { !it.isString && it.doubleOrNull != null }
            RichColumn(key, humanize(key), if (numeric) "number" else "text")
        }
    }

    fun humanize(key: String): String =
        key.replace(Regex("([a-z])([A-Z])"), "$1 $2").replace('_', ' ').replace('-', ' ').trim()
            .replaceFirstChar { it.uppercase() }

    fun number(cell: JsonElement?): Double? = (cell as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull?.takeIf { it.isFinite() }

    /** A cell in its column's type. Null and missing cells print as "—". */
    fun cellText(cell: JsonElement?, col: RichColumn, sourceLabel: (String) -> String? = { null }): String {
        if (cell == null || cell is kotlinx.serialization.json.JsonNull) return "—"
        return when (col.type) {
            "number", "bar" -> number(cell)?.let { RichUi.formatNumber(it, null, col.unit, col.precision) } ?: (cell as? JsonPrimitive)?.content ?: "—"
            "currency" -> number(cell)?.let { RichUi.formatNumber(it, "currency", col.unit, col.precision) } ?: (cell as? JsonPrimitive)?.content ?: "—"
            "percent" -> number(cell)?.let { RichUi.formatNumber(it, "percent", col.unit, col.precision) } ?: (cell as? JsonPrimitive)?.content ?: "—"
            "fraction" -> number(cell)?.let { RichUi.formatNumber(it, "fraction", col.unit, col.precision) } ?: (cell as? JsonPrimitive)?.content ?: "—"
            "sources" -> (cell as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.content }?.joinToString(", ") { sourceLabel(it) ?: it } ?: "—"
            else -> (cell as? JsonPrimitive)?.content ?: cell.toString()
        }
    }

    /** [rows] in [sort]'s order; nulls last both ways, rows that tie keep their order. */
    fun sorted(rows: List<JsonObject>, sort: TableSort?): List<JsonObject> = TableSort.sorted(rows, sort)
}
