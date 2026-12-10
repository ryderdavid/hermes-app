package com.ryderdavid.hermes.data.surfaces

import com.ryderdavid.hermes.data.surfaces.a2ui.A2uiComponent
import com.ryderdavid.hermes.data.surfaces.a2ui.A2uiScope
import com.ryderdavid.hermes.data.surfaces.a2ui.Bounds
import com.ryderdavid.hermes.data.surfaces.a2ui.ChartModel
import com.ryderdavid.hermes.data.surfaces.a2ui.ChartPlan
import com.ryderdavid.hermes.data.surfaces.a2ui.Honesty
import com.ryderdavid.hermes.data.surfaces.a2ui.Provenance
import com.ryderdavid.hermes.data.surfaces.a2ui.displayText
import kotlinx.serialization.json.JsonArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChartModelTest {
    private val scope = A2uiScope(obj("""{"latest":212}"""))

    private fun component(json: String) = obj(json).let { A2uiComponent("c", "Chart", it) }

    private fun series(json: String, chart: Provenance? = null) =
        ChartModel.series((obj("""{"series":$json}""")["series"] as JsonArray), chart, scope)

    @Test fun provenanceIsOneOfThreeWordsOrNotStated() {
        assertEquals(Provenance.Measured, Provenance.parse(obj("""{"p":"measured"}""")["p"]))
        assertEquals(Provenance.Estimated, Provenance.parse(obj("""{"p":"Estimated"}""")["p"]))
        assertNull(Provenance.parse(obj("""{"p":"guessed"}""")["p"]))
        assertNull(Provenance.parse(null))
    }

    @Test fun theHonestyLineSaysWhenTheSourceIsNotStated() {
        val stated = Honesty.of(component("""{"provenance":"measured","unit":"ms","as_of":"10:42"}"""))
        assertEquals("Measured · ms · as of 10:42", stated.line())
        assertEquals("Measured · as of 10:42", stated.line(withUnit = false))
        assertEquals("Measured, in ms, as of 10:42", stated.spoken())
        val silent = Honesty.of(component("""{"unit":"ms"}"""))
        assertEquals("Source not stated · ms", silent.line())
        assertEquals("Source not stated", Honesty.of(component("{}")).line())
        assertEquals("190 to 240 ms", stated.spoken(Bounds(190.0, 240.0)))
    }

    @Test fun boundsReadAsAPairOrAnObject() {
        assertEquals(Bounds(1.0, 3.0), Bounds.parse(obj("""{"i":{"low":1,"high":3}}""")["i"]))
        assertEquals(Bounds(1.0, 3.0), Bounds.parse(obj("""{"i":[3,1]}""")["i"]))
        assertNull(Bounds.parse(obj("""{"i":{"low":1}}""")["i"]))
        assertNull(Bounds.parse(obj("""{"i":[1,2,3]}""")["i"]))
        assertEquals(listOf(Bounds(1.0, 2.0), null, Bounds(5.0, 6.0)), Bounds.perValue(obj("""{"i":[[1,2],null,{"low":5,"high":6}]}""")["i"], 3))
        assertEquals(listOf(Bounds(1.0, 4.0), Bounds(2.0, 5.0)), Bounds.perValue(obj("""{"i":{"low":[1,2],"high":[4,5]}}""")["i"], 2))
        assertEquals(listOf(Bounds(0.0, 9.0), Bounds(0.0, 9.0)), Bounds.perValue(obj("""{"i":{"low":0,"high":9}}""")["i"], 2))
        assertEquals(listOf(null, null), Bounds.perValue(null, 2))
    }

    @Test fun seriesCarryTheirBoundsAndProvenance() {
        val read = series(
            """[{"name":"p95","points":[{"x":1,"y":260},{"x":2,"y":{"@path":"/latest"}}]},
                {"name":"forecast","provenance":"estimated","interval":{"low":[180,170],"high":[240,250]},"points":[{"x":3,"y":200},{"x":4,"y":205,"low":190,"high":215}]}]""",
            chart = Provenance.Measured,
        )
        assertEquals(212.0, read[0].points[1].y)
        assertFalse(read[0].dashed)
        assertNull(read[0].envelope)
        assertTrue(read[1].dashed)
        assertEquals(Bounds(180.0, 240.0), read[1].points[0].bounds)
        // A point's own bounds win over the series' list.
        assertEquals(Bounds(190.0, 215.0), read[1].points[1].bounds)
        assertEquals(Bounds(180.0, 240.0), read[1].envelope)
        // No provenance anywhere is not "measured", and is not dashed either: it is labelled.
        assertFalse(series("""[{"points":[{"x":1,"y":1}]}]""").single().dashed)
    }

    @Test fun aChartThatFitsItsKindIsDrawn() {
        val lines = series("""[{"name":"a","points":[{"x":"Mon","y":1},{"x":"Tue","y":2}]}]""")
        assertEquals(ChartPlan.Draw("line"), ChartModel.plan(null, lines))
        assertEquals(ChartPlan.Draw("bar"), ChartModel.plan("bar", lines))
        assertEquals(ChartPlan.Draw("area"), ChartModel.plan("area", lines))
        assertEquals(ChartPlan.Draw("pie"), ChartModel.plan("pie", lines))
        assertEquals(ChartPlan.Draw("scatter"), ChartModel.plan("scatter", series("""[{"points":[{"x":1,"y":2}]}]""")))
        assertEquals(ChartPlan.Empty, ChartModel.plan("line", series("""[{"name":"a","points":[]}]""")))
        assertEquals(ChartPlan.Empty, ChartModel.plan("line", emptyList()))
    }

    @Test fun aChartThatDoesNotFitFallsBackToATable() {
        val lines = series("""[{"name":"a","points":[{"x":"Mon","y":1},{"x":"Tue","y":2}]}]""")
        assertTrue(ChartModel.plan("radar", lines) is ChartPlan.Table)
        assertTrue(ChartModel.plan("scatter", lines) is ChartPlan.Table)
        assertTrue(ChartModel.plan("line", series("""[{"points":[{"x":1,"y":"n/a"}]}]""")) is ChartPlan.Table)
        assertTrue(ChartModel.plan("pie", series("""[{"points":[{"x":"a","y":1}]},{"points":[{"x":"a","y":2}]}]""")) is ChartPlan.Table)
        assertTrue(ChartModel.plan("pie", series("""[{"points":[{"x":"a","y":-1},{"x":"b","y":2}]}]""")) is ChartPlan.Table)
    }

    @Test fun theFallbackTableHoldsTheSameData() {
        val (columns, rows) = ChartModel.table(
            series("""[{"name":"p95","points":[{"x":"Mon","y":260},{"x":"Tue","y":"n/a"}]},{"points":[{"x":"Tue","y":99,"interval":[90,110]}]}]"""),
            xLabel = "Day",
        )
        assertEquals(listOf("Day", "p95", "Series 2", "Series 2 range"), columns.map { it.label })
        assertEquals(listOf("Mon", "Tue"), rows.map { it["x"].displayText() })
        assertEquals("260", rows[0]["s0"].displayText())
        assertNull(rows[0]["s1"])
        assertEquals("n/a", rows[1]["s0"].displayText())
        assertEquals("99", rows[1]["s1"].displayText())
        assertEquals("90 – 110", rows[1]["b1"].displayText())
        // No axis label: a heading that says what the column holds.
        assertEquals("Item", ChartModel.table(series("""[{"points":[{"x":"Mon","y":1}]}]"""), null).first.first().label)
        assertEquals("x", ChartModel.table(series("""[{"points":[{"x":1,"y":1}]}]"""), null).first.first().label)
    }

    @Test fun theDescriptionSpeaksProvenanceUnitDateAndBounds() {
        val honesty = Honesty(Provenance.Measured, "ms", "today")
        val read = series(
            """[{"name":"p95","points":[{"x":1,"y":260}]},{"name":"forecast","provenance":"estimated","points":[{"x":2,"y":200,"interval":[180,240]}]}]""",
            chart = Provenance.Measured,
        )
        assertEquals(
            "Latency fell. Measured, in ms, as of today. forecast: estimated, interval 180 to 240 ms.",
            ChartModel.describe("Latency fell.", honesty, read),
        )
        assertEquals("Chart. Source not stated.", ChartModel.describe("", Honesty(null, null, null), emptyList()))
    }
}
