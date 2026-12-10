package com.ryderdavid.hermes.data.surfaces.a2ui

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/**
 * How the person sorted a table on their own screen: by one column, up or
 * down. Nothing is sent; the rows the agent gave keep their order and a
 * third tap on the header shows it again.
 */
data class TableSort(val key: String, val descending: Boolean) {
    /** The form kept with the card's view state. */
    val kept: String get() = (if (descending) "d:" else "a:") + key

    /** What a screen reader says of the sorted column. */
    val spoken: String get() = if (descending) "Sorted descending" else "Sorted ascending"

    companion object {
        const val NOT_SORTED = "Not sorted"

        fun parse(kept: String?): TableSort? = when {
            kept == null || kept.length < 3 -> null
            kept.startsWith("a:") -> TableSort(kept.substring(2), false)
            kept.startsWith("d:") -> TableSort(kept.substring(2), true)
            else -> null
        }

        /** A tap on the header of [key]: ascending, then descending, then the order the rows came in. */
        fun next(current: TableSort?, key: String): TableSort? = when {
            current?.key != key -> TableSort(key, false)
            !current.descending -> TableSort(key, true)
            else -> null
        }

        /**
         * [rows] in the order [sort] asks for. Numbers sort as numbers
         * (and text holding a number counts as one), before text; text
         * sorts without regard to case, with the numbers inside it by
         * value ("run 9" before "run 10"). An empty cell goes last both
         * ways, and rows that tie keep the order they came in.
         */
        fun sorted(rows: List<JsonObject>, sort: TableSort?): List<JsonObject> {
            sort ?: return rows
            val cells = rows.map { Cell.of(it[sort.key]) }
            val order = rows.indices.sortedWith { a, b ->
                val x = cells[a]; val y = cells[b]
                when {
                    x.rank == BLANK || y.rank == BLANK -> x.rank.compareTo(y.rank)
                    else -> compare(x, y).let { if (sort.descending) -it else it }
                }
            }
            return order.map { rows[it] }
        }

        private const val NUMBER = 0
        private const val TEXT = 1
        private const val BLANK = 2

        private class Cell(val rank: Int, val number: Double, val text: String) {
            companion object {
                fun of(value: JsonElement?): Cell {
                    val text = value.displayText().trim()
                    val number = A2uiEval.toNumber(value)?.takeIf { value !is JsonObject && text != "true" && text != "false" }
                    return when {
                        text.isEmpty() -> Cell(BLANK, 0.0, "")
                        number != null -> Cell(NUMBER, number, text)
                        else -> Cell(TEXT, 0.0, text)
                    }
                }
            }
        }

        private fun compare(x: Cell, y: Cell): Int = when {
            x.rank != y.rank -> x.rank.compareTo(y.rank)
            x.rank == NUMBER -> x.number.compareTo(y.number)
            else -> natural(x.text, y.text)
        }

        /** Text compared chunk by chunk: runs of digits by value, the rest ignoring case. */
        internal fun natural(a: String, b: String): Int {
            var i = 0; var j = 0
            while (i < a.length && j < b.length) {
                if (a[i].isDigit() && b[j].isDigit()) {
                    val si = i; val sj = j
                    while (i < a.length && a[i].isDigit()) i++
                    while (j < b.length && b[j].isDigit()) j++
                    val x = a.substring(si, i).trimStart('0'); val y = b.substring(sj, j).trimStart('0')
                    val byValue = if (x.length != y.length) x.length.compareTo(y.length) else x.compareTo(y)
                    if (byValue != 0) return byValue
                } else {
                    val byLetter = a[i].lowercaseChar().compareTo(b[j].lowercaseChar())
                    if (byLetter != 0) return byLetter
                    i++; j++
                }
            }
            return (a.length - i).compareTo(b.length - j)
        }
    }
}
