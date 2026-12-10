package com.ryderdavid.hermes.data.surfaces

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RendererWireTest {
    private val doc = obj("""{"schema":1,"elements":[{"id":"a","kind":"node","label":"A","parent":"g"},{"id":"g","kind":"group"},{"id":"b","kind":"node"},{"id":"e","kind":"edge","source":"a","target":"b"}]}""")
    private fun ops(json: String) = (obj("""{"o":$json}""")["o"] as JsonArray).map { it as JsonObject }
    private fun ids(d: JsonObject) = (d["elements"] as JsonArray).map { (it as JsonObject)["id"].str() }

    @Test fun proseDropsOnlyCardedMediaTags() {
        val text = "I wrote the report.\nMEDIA:/tmp/out/report.html\nAlso MEDIA:/tmp/data.csv stays."
        assertEquals("I wrote the report.\nAlso MEDIA:/tmp/data.csv stays.", HtmlArtifacts.prose(text))
        assertEquals("plain", HtmlArtifacts.prose("plain"))
    }

    @Test fun canvasOpsApply() {
        val created = CanvasOps.apply(doc, ops("""[{"op":"create","element":{"id":"c","kind":"note"}},{"op":"connect","id":"e2","source":"b","target":"c","label":"x"}]"""))!!
        assertEquals(listOf("a", "g", "b", "e", "c", "e2"), ids(created))
        // Deleting a node takes its edges, and frees its children.
        val deleted = CanvasOps.apply(doc, ops("""[{"op":"delete","id":"b"},{"op":"delete","id":"g"}]"""))!!
        assertEquals(listOf("a"), ids(deleted))
        assertNull(((deleted["elements"] as JsonArray)[0] as JsonObject)["parent"])
        // Hints change nothing; an op on a missing element does not apply.
        assertEquals(doc["elements"], CanvasOps.apply(doc, ops("""[{"op":"select","ids":["a"]}]"""))!!["elements"])
        assertNull(CanvasOps.apply(doc, ops("""[{"op":"update","id":"zz","patch":{}}]""")))
        assertNull(CanvasOps.apply(doc, ops("""[{"op":"create","element":{"id":"a","kind":"node"}}]""")))
    }

    @Test fun canvasPayloadIsReadForThePreview() {
        val p = CanvasPayload.parse(obj("""{"document":$doc,"facts":{}}"""))!!
        assertEquals(3, p.nodes.size)
        assertEquals(1, p.edges.size)
        assertNull(CanvasPayload.parse(obj("""{"facts":{}}""")))
    }

    @Test fun vegaLitePayloadNeedsProvenance() {
        val ok = VegaLitePayload.parse(obj("""{"provenance":"measured","unit":"ms","as_of":"today","spec":{"width":400,"height":100,"mark":"bar"}}"""))!!
        assertEquals(3.0, ok.aspect(), 0.0)
        assertEquals(1.5, VegaLitePayload.parse(obj("""{"provenance":"estimated","unit":"x","as_of":"t","spec":{}}"""))!!.aspect(), 0.0)
        assertNull(VegaLitePayload.parse(obj("""{"provenance":"guessed","unit":"ms","as_of":"t","spec":{}}""")))
        assertNull(VegaLitePayload.parse(obj("""{"provenance":"measured","unit":"${"x".repeat(25)}","as_of":"t","spec":{}}""")))
        val msg = VegaLitePayload.renderMessage("s1", 2, ok.raw, obj("{}"), poster = true)
        assertEquals("poster", msg["mode"].str())
    }

    @Test fun mcpAppWire() {
        val record = McpAppRecord.parse(obj("""{"server":"weather","tool":"forecast","resource_uri":"ui://w/f","display_mode":"fullscreen"}"""))!!
        assertEquals("fullscreen", record.displayMode)
        assertNull(McpAppRecord.parse(obj("""{"server":"weather","tool":"f","resource_uri":"https://evil"}""")))
        val res = McpResourceResult.parse(obj("""{"status":"ok","fallback_text":"F","html":"<p>","csp":{"connectDomains":["https://api.x"],"frameDomains":[""]}}"""))
        assertTrue(res.hostable)
        assertEquals(listOf("https://api.x"), res.csp["connectDomains"])
        assertEquals(emptyList<String>(), res.csp["frameDomains"])
        assertFalse(McpResourceResult.parse(obj("""{"status":"unavailable","fallback_text":"F"}""")).hostable)
        val d = McpViewDecision.parse(obj("""{"decision":"allowed","reply":{"id":1},"apply":{"kind":"open_link","url":"https://x"}}"""))
        assertEquals(McpViewApply.OpenLink("https://x"), d.apply)
        assertNotNull(d.reply)
        assertNull(parseViewMessage("[1]"))
    }

    @Test fun mockPayload() {
        val p = MockPayload.parse(obj("""{"pack":"ios-26","targets":["web-saas","bogus"],"tree":[],"rules":[]}"""))!!
        assertEquals(listOf("web-saas"), p.targets)
        assertEquals(listOf("ios-26"), MockPayload.parse(obj("""{"pack":"ios-26","tree":[]}"""))!!.targets)
        assertNull(MockPayload.parse(obj("""{"pack":"windows","tree":[]}""")))
        assertNull(MockPayload.parse(obj("""{"pack":"ios-26","tree":{}}""")))
    }

    @Test fun mockRenderMessageCarriesReducedMotion() {
        val p = MockPayload.parse(obj("""{"pack":"ios-26","tree":[]}"""))!!
        fun flag(o: kotlinx.serialization.json.JsonObject) = o["reduced_motion"].toString()
        assertEquals("true", flag(MockPayload.renderMessage("s1", 1, p, "ios-26", "populated", "compact", false, null, reducedMotion = true)))
        // Left out, it is the system setting as last read.
        val before = ReducedMotion.enabled
        try {
            ReducedMotion.enabled = true
            assertEquals("true", flag(MockPayload.renderMessage("s1", 1, p, "ios-26", "populated", "compact", false, null)))
            ReducedMotion.enabled = false
            assertEquals("false", flag(MockPayload.renderMessage("s1", 1, p, "ios-26", "populated", "compact", false, null)))
        } finally {
            ReducedMotion.enabled = before
        }
    }

    @Test fun htmlArtifactPaths() {
        val text = "Done.\n\nMEDIA:/tmp/out/report.html and MEDIA:`/home/a b/x.htm`, MEDIA:/tmp/pic.png MEDIA:notapath.html MEDIA:/tmp/out/report.html"
        assertEquals(listOf("/tmp/out/report.html", "/home/a b/x.htm"), HtmlArtifacts.paths(text))
        assertEquals("report.html", HtmlArtifacts.fileName("/tmp/out/report.html"))
        assertTrue(HtmlArtifacts.paths("no media here").isEmpty())
    }

    @Test fun mcpServerNames() {
        assertEquals(listOf("a", "b"), SurfaceDashboard.parseServerNames(obj("""{"servers":[{"name":"b"},{"name":" a "},{"name":""},{"x":1},{"name":"b"}]}""")))
        assertEquals(emptyList<String>(), SurfaceDashboard.parseServerNames(null))
    }
}
