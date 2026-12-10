package com.ryderdavid.hermes.data.surfaces

import com.ryderdavid.hermes.data.surfaces.a2ui.TableSort
import com.ryderdavid.hermes.data.surfaces.a2ui.displayText
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class TableSortTest {
    private val rows = (obj(
        """{"rows":[
            {"id":1,"service":"gateway","p95":212,"build":"run 10","owner":"Ada"},
            {"id":2,"service":"Auth","p95":"1200","build":"run 9","owner":""},
            {"id":3,"service":"billing","p95":88.5,"build":"run 9","owner":"grace"},
            {"id":4,"service":"cache","p95":null,"build":"Run 2"},
            {"id":5,"service":"docs","p95":"n/a","build":"run 100","owner":"Bob"}]}""",
    )["rows"] as JsonArray).map { it as JsonObject }

    private fun ids(key: String, descending: Boolean) = TableSort.sorted(rows, TableSort(key, descending)).map { it["id"].displayText().toInt() }

    @Test fun numbersSortByValueAndBlanksGoLastBothWays() {
        // 88.5 < 212 < "1200" (text holding a number), then text, then the empty cell.
        assertEquals(listOf(3, 1, 2, 5, 4), ids("p95", false))
        assertEquals(listOf(5, 2, 1, 3, 4), ids("p95", true))
    }

    @Test fun textSortsWithoutCaseAndWithItsNumbersByValue() {
        assertEquals(listOf(2, 3, 4, 5, 1), ids("service", false))
        // "Run 2" < "run 9" (twice, in the order given) < "run 10" < "run 100".
        assertEquals(listOf(4, 2, 3, 1, 5), ids("build", false))
        assertEquals(listOf(5, 1, 2, 3, 4), ids("build", true))
        assertTrue(TableSort.natural("item 2", "item 10") < 0)
        assertTrue(TableSort.natural("a", "ab") < 0)
        assertEquals(0, TableSort.natural("Run 07", "run 7"))
    }

    @Test fun aMissingCellCountsAsEmpty() {
        assertEquals(listOf(1, 5, 3, 2, 4), ids("owner", false))
        assertEquals(listOf(3, 5, 1, 2, 4), ids("owner", true))
    }

    @Test fun unsortedIsTheOrderGiven() {
        assertSame(rows, TableSort.sorted(rows, null))
        assertEquals(listOf(1, 2, 3, 4, 5), ids("no_such_column", false))
    }

    @Test fun aHeaderTapGoesUpThenDownThenBack() {
        val up = TableSort.next(null, "p95")
        assertEquals(TableSort("p95", false), up)
        val down = TableSort.next(up, "p95")
        assertEquals(TableSort("p95", true), down)
        assertNull(TableSort.next(down, "p95"))
        // Another column starts ascending whatever the last one was.
        assertEquals(TableSort("service", false), TableSort.next(down, "service"))
        assertEquals("Sorted ascending", up!!.spoken)
        assertEquals("Sorted descending", down!!.spoken)
    }

    @Test fun theSortIsKeptAsText() {
        assertEquals(TableSort("p95", true), TableSort.parse(TableSort("p95", true).kept))
        assertEquals(TableSort("a:b", false), TableSort.parse(TableSort("a:b", false).kept))
        assertNull(TableSort.parse(null))
        assertNull(TableSort.parse("x"))
        assertNull(TableSort.parse("z:key"))
    }
}
