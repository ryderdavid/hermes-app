package com.ryderdavid.hermes.data.surfaces

import com.ryderdavid.hermes.core.json.HermesJson
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

internal fun obj(json: String): JsonObject = HermesJson.parseToJsonElement(json).jsonObject

internal fun envelopeJson(id: String = "s1", revision: Int = 1, payload: String? = """{"messages":[]}""", extra: String = "") =
    """{"schema":1,"surface_id":"$id","name":"form","renderer":"a2ui","renderer_version":"1.0","revision":$revision,
       "title":"Deploy","fallback_text":"A form","status":"waiting","actions":["submit"]${payload?.let { ",\"payload\":$it" } ?: ""}$extra}"""

class SurfaceWireTest {
    @Test fun parsesAnEnvelope() {
        val e = SurfaceEnvelope.parse(obj(envelopeJson(extra = ""","size_hint":{"v":1,"blocks":[{"kind":"text","lines":2},{"kind":"chart","aspect":1.5},{"kind":"bogus"}]}""")))!!
        assertEquals("s1", e.surfaceId)
        assertEquals(SurfaceStatus.Waiting, e.status)
        assertEquals(listOf("submit"), e.actions)
        assertTrue(e.hasPayload)
        assertEquals(emptyList<JsonObject>(), e.a2uiMessages)
        assertEquals(2, e.sizeHint!!.blocks.size)
        assertEquals(1.5, e.sizeHint!!.blocks[1].aspect!!, 0.0)
    }

    @Test fun refusesBrokenEnvelopes() {
        assertNull(SurfaceEnvelope.parse(obj(envelopeJson().replace("\"schema\":1", "\"schema\":2"))))
        assertNull(SurfaceEnvelope.parse(obj(envelopeJson(revision = 0))))
        assertNull(SurfaceEnvelope.parse(obj(envelopeJson().replace("\"actions\":[\"submit\"]", "\"actions\":[1]"))))
        assertNull(SurfaceEnvelope.parse(obj(envelopeJson(payload = "[1]"))))
    }

    @Test fun anEnvelopeWithoutPayloadMustBeRead() {
        val e = SurfaceEnvelope.parse(obj(envelopeJson(payload = null)))!!
        assertFalse(e.hasPayload)
    }

    @Test fun parsesEachEventKind() {
        assertTrue(SurfaceEvent.parse("ui.surface.snapshot", obj("""{"surface":${envelopeJson()}}""")) is SurfaceEvent.Snapshot)
        val patch = SurfaceEvent.parse("ui.surface.patch", obj("""{"surface_id":"s1","base_revision":1,"revision":2,"messages":[{"version":"1.0"}],"status":"ready"}""")) as SurfaceEvent.Patch
        assertEquals(SurfaceStatus.Ready, patch.status)
        assertNull(patch.ops)
        val canvas = SurfaceEvent.parse("ui.surface.patch", obj("""{"surface_id":"s1","base_revision":1,"revision":2,"ops":[{"op":"delete","id":"a"}]}""")) as SurfaceEvent.Patch
        assertEquals(1, canvas.ops!!.size)
        assertEquals(SurfaceEvent.Status("s1", 3, SurfaceStatus.Answered, null, null), SurfaceEvent.parse("ui.surface.status", obj("""{"surface_id":"s1","revision":3,"status":"answered"}""")))
        assertEquals(SurfaceEvent.Removed("s1", 4), SurfaceEvent.parse("ui.surface.removed", obj("""{"surface_id":"s1","revision":4}""")))
        assertTrue(SurfaceEvent.parse("ui.surface.stream", obj("""{"surface_id":"s1","revision":1,"seq":0,"messages":[]}""")) is SurfaceEvent.Stream)
        assertTrue(SurfaceEvent.parse("ui.surface.stream", obj("""{"surface_id":"s1","revision":1,"seq":-1,"messages":[]}""")) is SurfaceEvent.StreamIgnored)
        assertTrue((SurfaceEvent.parse("ui.surface.stream_abort", obj("""{"surface_id":"s1","revision":1,"reason":"invalid"}""")) as SurfaceEvent.StreamAbort).isFailure)
        assertEquals(SurfaceEvent.Unknown("ui.surface.future", "s1"), SurfaceEvent.parse("ui.surface.future", obj("""{"surface_id":"s1"}""")))
        assertNull(SurfaceEvent.parse("message.delta", obj("{}")))
    }

    @Test fun routesCanvasEventsToo() {
        assertTrue(SurfaceEventType.isRouted("ui.canvas.facts"))
        assertTrue(SurfaceEventType.isRouted("ui.surface.patch"))
        assertFalse(SurfaceEventType.isRouted("ui.other"))
    }

    @Test fun readsHistoryRowAnnotations() {
        val row = obj("""{"role":"tool","display_kind":"ui_surface","display_metadata":"{\"surface_id\":\"s9\",\"title\":\"T\",\"revision\":2,\"status\":\"ready\",\"fallback_text\":\"F\"}"}""")
        val a = SurfaceRowAnnotation.ofRow(row)!!
        assertEquals("s9", a.surfaceId)
        assertEquals(2, a.revision)
        assertEquals(SurfaceStatus.Ready, a.status)
        assertNull(SurfaceRowAnnotation.ofRow(obj("""{"display_kind":"ui_surface","display_metadata":{}}""")))
        assertNull(SurfaceRowAnnotation.ofRow(obj("""{"display_kind":"other"}""")))
    }

    @Test fun hidesFollowUpRows() {
        assertTrue(SurfaceFollowUpText.isHiddenRow("hidden", "anything"))
        assertTrue(SurfaceFollowUpText.isHiddenRow(null, "[surface action]\nsurface: s1\naction: submit"))
        assertFalse(SurfaceFollowUpText.isHiddenRow(null, "[surface action] is what I typed"))
    }

    @Test fun advertisesMcpOnlyWithOptedInServers() {
        val none = SurfaceClientCapabilities.advertisement()
        val renderers = none["renderers"]!!.jsonObject
        assertTrue("a2ui" in renderers && "vega_lite" in renderers && "canvas" in renderers && "mock" in renderers)
        assertFalse("mcp_app" in renderers)
        val some = SurfaceClientCapabilities.advertisement(listOf(" weather ", "", "github"))
        val servers = some["renderers"]!!.jsonObject["mcp_app"]!!.jsonObject["servers"] as JsonArray
        assertEquals(listOf("github", "weather"), servers.map { it.str() })
        assertEquals(262144, some["max_payload_bytes"].int()!!.toInt())
    }

    @Test fun readsActionResultsAndRefusals() {
        val r = SurfaceActionResult.parse(obj("""{"kind":"follow_up","revision":3,"turn_id":"t1","queued":true}"""))
        assertTrue(r.isFollowUp)
        assertEquals(3, r.revision)
        assertEquals(SurfaceRefusalReason.StaleRevision, SurfaceRefusalReason.parse("stale_revision"))
        assertEquals(SurfaceRefusalReason.Other, SurfaceRefusalReason.parse("nope"))
        assertNotNull(SurfaceAnswer.ofPayload(obj("""{"answer":{"action":"submit","context":{"a":1}}}""")))
        assertEquals("Weather", SurfaceSource.ofPayload(obj("""{"source":{"kind":"mcp","server":"weather","label":"Weather"}}"""))!!.label)
        assertNull(SurfaceSource.ofPayload(obj("""{"source":{"kind":"web","server":"x"}}""")))
    }
}
