package com.ryderdavid.hermes.data.pluginui

import com.ryderdavid.hermes.core.json.HermesJson
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class RichUiRecordTest {
    private fun fixture(name: String): JsonElement =
        HermesJson.parseToJsonElement(javaClass.classLoader!!.getResource("richui/$name")!!.readText())

    @Test fun liveRouteAnswerParses() {
        val card = RichUi.parse(fixture("live-ru-333804e9c4c6.json"))
        assertEquals("ru-333804e9c4c6", card.cardId)
        assertEquals(RichUi.CATALOG_ID, card.catalogId)
        assertNotNull(card.root)
        assertTrue(card.components.values.any { it.type == "DataTable" })
        assertTrue(card.components.values.any { it.type == "Metric" })
    }

    @Test fun allComponentTypesFixtureCoversTheCatalog() {
        val card = RichUi.parse(fixture("surface-all-types.json"))
        val types = card.components.values.map { it.type }.toSet()
        assertEquals(RichUi.COMPONENTS, types)
        // Every child id a container names exists.
        card.components.values.forEach { c -> RichUi.childIds(c).forEach { assertTrue("$it of ${c.id}", it in card.components) } }
        // Every table and chart reads without throwing.
        card.components.values.filter { it.type == "DataTable" }.forEach { assertTrue(RichTable.read(it, card.model).columns.isNotEmpty()) }
        card.components.values.filter { it.type == "Chart" }.forEach { RichCharts.read(it, card.model) }
    }

    @Test fun savedRecordsAndExamplesParse() {
        listOf("ru-000000000022.json", "ru-97cb020cd21b.json", "ru-c69fc582e9a9.json", "ru-f3af0e45428d.json",
            "example-research.json", "example-explanation.json").forEach { name ->
            val card = RichUi.parse(fixture(name))
            assertNotNull(name, card.root)
            assertTrue(name, card.components.values.all { it.type in RichUi.COMPONENTS })
        }
    }

    @Test fun researchExampleHasSources() {
        val card = RichUi.parse(fixture("example-research.json"))
        assertTrue(card.sources.isNotEmpty())
        assertTrue(card.sources.all { it.label.isNotBlank() })
    }

    @Test fun notFoundAnswerIsRefused() {
        try {
            RichUi.parse(HermesJson.parseToJsonElement("""{"ok":false,"error":"not found"}"""))
            fail("expected a refusal")
        } catch (_: RichUiProblem) {
        }
    }

    @Test fun bindingsResolveOnlyIntoDataAndMeta() {
        val model = HermesJson.parseToJsonElement("""{"data":{"n":4,"s":"x"},"meta":{"title":"T"},"other":{"k":"no"}}""")
        assertEquals(4.0, RichUi.number(HermesJson.parseToJsonElement("""{"path":"/data/n"}"""), model))
        assertEquals("T", RichUi.string(HermesJson.parseToJsonElement("""{"path":"/meta/title"}"""), model))
        assertEquals(null, RichUi.string(HermesJson.parseToJsonElement("""{"path":"/other/k"}"""), model))
        assertEquals("lit", RichUi.string(JsonPrimitive("lit"), model))
    }

    @Test fun numbersFormatLikeThePlugin() {
        assertEquals("Unavailable", RichUi.formatNumber(null))
        assertEquals("1,234", RichUi.formatNumber(1234.0))
        assertEquals("12.5%", RichUi.formatNumber(0.125, "fraction", null, 1))
        assertTrue(RichUi.formatNumber(-3.0).startsWith("−"))
        assertTrue(RichUi.formatNumber(2_500_000.0).contains("M"))
    }

    @Test fun tableFixtureReadsColumnsSortAndCells() {
        val props = fixture("table-basic.json") as JsonObject
        val table = RichTable.read(RichComponent("t", "DataTable", props), JsonObject(emptyMap()))
        assertEquals("Offers", table.title)
        assertEquals(5, table.pageSize)
        val rent = table.columns.first { it.key == "rent" }
        assertTrue(rent.numeric)
        assertEquals("—", RichTable.cellText(null, rent))
    }

    @Test fun rowsOnlyTablesInferColumns() {
        val rows = listOf(HermesJson.parseToJsonElement("""{"fruit_name":"apple","count":3}""") as JsonObject)
        val cols = RichTable.infer(rows)
        assertEquals(listOf("Fruit name", "Count"), cols.map { it.label })
        assertEquals("number", cols[1].type)
    }

    private fun chart(name: String): RichChart =
        RichCharts.read(RichComponent("c", "Chart", fixture(name) as JsonObject), JsonObject(emptyMap()))

    @Test fun chartFixturesReadIntoTheirShapes() {
        assertTrue(chart("chart-bar.json") is RichChart.Bars)
        assertTrue(chart("chart-histogram.json") is RichChart.Bars)
        assertTrue(chart("chart-line.json") is RichChart.Xy)
        assertTrue(chart("chart-area.json") is RichChart.Xy)
        assertTrue(chart("chart-scatter.json") is RichChart.Xy)
        assertTrue(chart("chart-range.json") is RichChart.Floating)
        assertEquals(RichChart.Empty, chart("chart-empty.json"))
    }

    @Test fun waterfallRunsTheBalance() {
        val bars = (chart("chart-waterfall.json") as RichChart.Floating).bars
        assertEquals(listOf(0.0 to 100.0, 60.0 to 100.0, 60.0 to 85.0, 0.0 to 85.0), bars.map { it.low!! to it.high!! })
        assertTrue(bars.last().total)
    }
}
