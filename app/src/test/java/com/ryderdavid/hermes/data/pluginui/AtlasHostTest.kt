package com.ryderdavid.hermes.data.pluginui

import com.ryderdavid.hermes.core.json.HermesJson
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AtlasHostTest {
    @Test fun readyHeightActionFullscreen() {
        assertEquals(AtlasEvent.Ready("cv-1", 4, "Plan"),
            AtlasHost.parse("""{"source":"atlas-canvas","version":1,"type":"ready","id":"cv-1","revision":4,"title":"Plan","atlas":"1.0"}"""))
        assertEquals(AtlasEvent.Height(640), AtlasHost.parse("""{"source":"atlas-canvas","version":1,"type":"height","height":640}"""))
        assertEquals(AtlasEvent.Action("Compare the two options"),
            AtlasHost.parse("""{"source":"atlas-canvas","version":1,"type":"action","text":"  Compare the two options "}"""))
        assertEquals(AtlasEvent.Fullscreen, AtlasHost.parse("""{"source":"atlas-canvas","version":1,"type":"fullscreen"}"""))
    }

    @Test fun stateCarriesCanvasAndChanges() {
        val e = AtlasHost.parse("""{"source":"atlas-canvas","version":1,"type":"state","canvas":{"id":"cv-1","title":"Plan","summary":"s"},"changes":["Moved a card"],"changed":true}""")
        e as AtlasEvent.State
        assertTrue(e.changed)
        assertEquals(listOf("Moved a card"), e.changes)
        val quiet = AtlasHost.parse("""{"source":"atlas-canvas","version":1,"type":"state","canvas":{"id":"cv-1"},"changes":[],"changed":false}""") as AtlasEvent.State
        assertFalse(quiet.changed)
    }

    @Test fun foreignOrMalformedMessagesAreDropped() {
        assertNull(AtlasHost.parse("""{"source":"atlas-host","version":1,"type":"hello"}"""))
        assertNull(AtlasHost.parse("""{"source":"atlas-canvas","version":2,"type":"ready"}"""))
        assertNull(AtlasHost.parse("""{"source":"atlas-canvas","version":1,"type":"evil"}"""))
        assertNull(AtlasHost.parse("""{"source":"atlas-canvas","version":1,"type":"action","text":"   "}"""))
        assertNull(AtlasHost.parse("""{"source":"atlas-canvas","version":1,"type":"state","canvas":{"title":"no id"}}"""))
        assertNull(AtlasHost.parse("""{"source":"atlas-canvas","version":1,"type":"height","height":-5}"""))
        assertNull(AtlasHost.parse("not json"))
        assertNull(AtlasHost.parse("x".repeat(AtlasHost.MAX_MESSAGE_CHARS + 1)))
    }

    @Test fun draftBodyDropsSummaryAndKeepsRevision() {
        val canvas = HermesJson.parseToJsonElement("""{"id":"cv-1","title":"Plan","summary":"for hosts"}""") as JsonObject
        val body = Atlas.draftBody(canvas, 3)
        assertEquals(3, body["base_revision"]!!.jsonPrimitive.int)
        val sent = body["canvas"] as JsonObject
        assertFalse("summary" in sent)
        assertEquals("Plan", (sent["title"] as JsonPrimitive).content)
    }

    @Test fun helloAndHostPage() {
        val state = HermesJson.parseToJsonElement("""{"id":"cv-1","title":"</script><script>alert(1)</script>"}""") as JsonObject
        val hello = AtlasHost.hello(dark = true, state = state)
        assertEquals("atlas-host", hello["source"]!!.jsonPrimitive.content)
        assertEquals("dark", hello["theme"]!!.jsonPrimitive.content)
        assertEquals("en", hello["locale"]!!.jsonPrimitive.content)
        val page = AtlasHost.hostPage(hello, "#112233")
        assertFalse("a title cannot close the script", page.contains("</script><script>alert"))
        assertTrue(page.contains("sandbox=\"allow-scripts"))
        assertFalse(page.contains("allow-same-origin"))
        assertTrue(page.contains("frame-src ${AtlasHost.CANVAS_ORIGIN}"))
        assertTrue(page.contains("background:#112233"))
        assertTrue(AtlasHost.hostPage(hello, "red;}</style>").contains("background:#ffffff"))
    }

    @Test fun canvasInfoAndDraftReadings() {
        val info = Atlas.info(HermesJson.parseToJsonElement("""{"id":"cv-1","revision":2,"canvas":{"title":"Plan"}}""") as JsonObject, "x")
        assertEquals(AtlasCanvasInfo("cv-1", "Plan", 2), info)
        assertNull(Atlas.draft(kotlinx.serialization.json.JsonNull))
        assertEquals(2, Atlas.draft(HermesJson.parseToJsonElement("""{"id":"cv-1","base_revision":2,"canvas":{"id":"cv-1"},"token":"t"}"""))!!.baseRevision)
    }

    @Test fun onlyHostAndCanvasOriginsAreInternal() {
        assertTrue(AtlasHost.isInternal(AtlasHost.HOST_URL))
        assertTrue(AtlasHost.isInternal(AtlasHost.CANVAS_URL))
        assertFalse(AtlasHost.isInternal("https://www.openstreetmap.org/"))
        assertFalse(AtlasHost.isInternal("https://atlas-host.hermes.invalid.evil.com/"))
    }
}
