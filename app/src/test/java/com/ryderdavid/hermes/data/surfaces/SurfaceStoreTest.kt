package com.ryderdavid.hermes.data.surfaces

import com.ryderdavid.hermes.core.network.RpcException
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SurfaceStoreTest {
    private fun snapshot(revision: Int, messages: String = """[{"version":"1.0","createSurface":{"surfaceId":"s1"}}]""") =
        obj("""{"surface":${envelopeJson(revision = revision, payload = """{"messages":$messages}""")}}""")

    private fun TestScope.store(reads: MutableList<String> = mutableListOf(), answer: (String) -> SurfaceEnvelope = { SurfaceEnvelope.parse(obj(envelopeJson(it, revision = 9)))!! }) =
        SurfaceStore(backgroundScope) { id -> reads += id; answer(id) }.also { it.setReady(true) }

    @Test fun aSnapshotIsHeldAndPlaced() = runTest(UnconfinedTestDispatcher()) {
        val s = store()
        assertEquals("s1", s.apply("ui.surface.snapshot", snapshot(1)))
        assertEquals(1, s.entry("s1")!!.envelope!!.revision)
        // An older or equal snapshot changes nothing.
        s.apply("ui.surface.snapshot", snapshot(1, "[]"))
        assertEquals(1, s.entry("s1")!!.envelope!!.a2uiMessages!!.size)
    }

    @Test fun aPatchAppliesOnlyOnItsBase() = runTest(UnconfinedTestDispatcher()) {
        val reads = mutableListOf<String>()
        val s = store(reads)
        s.apply("ui.surface.snapshot", snapshot(1))
        s.apply("ui.surface.patch", obj("""{"surface_id":"s1","base_revision":1,"revision":2,"messages":[{"version":"1.0","updateDataModel":{"surfaceId":"s1","path":"/a","value":1}}]}"""))
        val held = s.entry("s1")!!.envelope!!
        assertEquals(2, held.revision)
        assertEquals(2, held.a2uiMessages!!.size)
        assertTrue(reads.isEmpty())
        // A duplicate is ignored; a gap is repaired by a read.
        s.apply("ui.surface.patch", obj("""{"surface_id":"s1","base_revision":1,"revision":2,"messages":[]}"""))
        assertTrue(reads.isEmpty())
        s.apply("ui.surface.patch", obj("""{"surface_id":"s1","base_revision":5,"revision":6,"messages":[]}"""))
        assertEquals(listOf("s1"), reads)
        assertEquals(9, s.entry("s1")!!.envelope!!.revision)
    }

    @Test fun statusAndRemovedNeedTheRevisionBefore() = runTest(UnconfinedTestDispatcher()) {
        val reads = mutableListOf<String>()
        val s = store(reads)
        s.apply("ui.surface.snapshot", snapshot(1))
        s.apply("ui.surface.status", obj("""{"surface_id":"s1","revision":2,"status":"answered","answer":{"action":"submit","context":{}}}"""))
        val held = s.entry("s1")!!.envelope!!
        assertEquals(SurfaceStatus.Answered, held.status)
        assertEquals("submit", SurfaceAnswer.ofPayload(held.payload)!!.action)
        s.apply("ui.surface.removed", obj("""{"surface_id":"s1","revision":3}"""))
        assertEquals(SurfaceStatus.Removed, s.entry("s1")!!.envelope!!.status)
        assertTrue(reads.isEmpty())
        s.apply("ui.surface.status", obj("""{"surface_id":"s1","revision":7,"status":"ready"}"""))
        assertEquals(listOf("s1"), reads)
    }

    @Test fun anEventForAnUnknownSurfaceIsRead() = runTest(UnconfinedTestDispatcher()) {
        val reads = mutableListOf<String>()
        val s = store(reads)
        s.apply("ui.surface.patch", obj("""{"surface_id":"s2","base_revision":1,"revision":2,"messages":[]}"""))
        assertEquals(listOf("s2"), reads)
        assertEquals(9, s.entry("s2")!!.envelope!!.revision)
    }

    @Test fun readsWaitUntilTheChatIsBound() = runTest(UnconfinedTestDispatcher()) {
        val reads = mutableListOf<String>()
        val s = SurfaceStore(backgroundScope) { id -> reads += id; SurfaceEnvelope.parse(obj(envelopeJson(id)))!! }
        s.seedFromRow(SurfaceRowAnnotation("s3", "", "a2ui", 1, "Title", SurfaceStatus.Ready, "Fallback"))
        assertTrue(reads.isEmpty())
        assertEquals("Title", s.entry("s3")!!.title)
        s.setReady(true)
        assertEquals(listOf("s3"), reads)
        assertTrue(s.entry("s3")!!.envelope!!.hasPayload)
    }

    @Test fun aFailedReadSaysWhy() = runTest(UnconfinedTestDispatcher()) {
        val s = store(answer = { throw RpcException(4004, "gone", "unknown_surface") })
        s.ensureLoaded("s4")
        assertEquals(SurfaceLoadFailure.UnknownSurface, s.entry("s4")!!.failure)
        assertFalse(s.entry("s4")!!.loading)
    }

    @Test fun streamedPartsStayBesideTheCommittedRevision() = runTest(UnconfinedTestDispatcher()) {
        val s = store()
        assertEquals("s5", s.apply("ui.surface.stream", obj("""{"surface_id":"s5","revision":1,"seq":0,"messages":[{"a":1}]}""")))
        s.apply("ui.surface.stream", obj("""{"surface_id":"s5","revision":1,"seq":1,"messages":[{"b":2}]}"""))
        // A gap waits for the snapshot.
        s.apply("ui.surface.stream", obj("""{"surface_id":"s5","revision":1,"seq":5,"messages":[{"c":3}]}"""))
        assertEquals(2, s.entry("s5")!!.stream!!.messages.size)
        assertNull(s.entry("s5")!!.envelope)
        s.apply("ui.surface.stream_abort", obj("""{"surface_id":"s5","revision":1,"reason":"withdrawn"}"""))
        assertTrue(s.entry("s5")!!.withdrawn)
    }

    @Test fun aCanvasPatchAppliesItsOps() = runTest(UnconfinedTestDispatcher()) {
        val s = store()
        val doc = """{"document":{"schema":1,"elements":[{"id":"a","kind":"node","label":"A"}]},"facts":{}}"""
        s.apply("ui.surface.snapshot", obj("""{"surface":${envelopeJson(payload = doc).replace("\"renderer\":\"a2ui\"", "\"renderer\":\"canvas\"")}}"""))
        s.apply("ui.surface.patch", obj("""{"surface_id":"s1","base_revision":1,"revision":2,"ops":[{"op":"update","id":"a","patch":{"label":"B"}}]}"""))
        val elements = (s.entry("s1")!!.envelope!!.payload!!["document"] as JsonObject)["elements"] as JsonArray
        assertEquals("B", (elements[0] as JsonObject)["label"].str())
        s.apply("ui.canvas.facts", obj("""{"surface_id":"s1","facts":{"a":{"stale":false}}}"""))
        assertTrue("a" in s.entry("s1")!!.canvasFacts!!)
    }
}
