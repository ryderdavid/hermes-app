package com.ryderdavid.hermes.data.kanban

import com.ryderdavid.hermes.data.kanban.KanbanFixtures.json
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** beads-bridge is optional: without it the board shows no bead information and no error. */
class BeadsBridgeClientTest {
    private lateinit var server: MockWebServer
    private lateinit var bridge: BeadsBridgeClient

    @Before fun start() {
        server = MockWebServer()
        server.start()
        bridge = BeadsBridgeClient(KanbanFixtures.dashboard(server).requester())
    }

    @After fun stop() = server.shutdown()

    /** What stock Hermes answers for a plugin that is not installed. */
    private fun pluginMissing() = MockResponse().setResponseCode(404).setBody("""{"detail":"Plugin not found"}""")

    @Test fun noBridgeMeansNoBeadsAndNoMoreCalls() = runBlocking {
        server.enqueue(pluginMissing())
        assertEquals(BoardBeads.Absent, bridge.boardBeads("ext-trial"))
        assertEquals("/api/plugins/beads-bridge/links?board=ext-trial&limit=1000", server.takeRequest().path)
        // Remembered for this server: the card screen does not ask again.
        assertEquals(CardBeadLookup.Absent, bridge.cardBead("t_af5870a6"))
        assertEquals(BoardBeads.Absent, bridge.boardBeads("ext-trial"))
        assertEquals(1, server.requestCount)
    }

    @Test fun aCardScreenWithoutTheBridgeShowsNothing() = runBlocking {
        server.enqueue(pluginMissing())
        assertEquals(CardBeadLookup.Absent, bridge.cardBead("t_af5870a6"))
    }

    @Test fun aBridgeThatFailsIsTreatedAsAbsent() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(500).setBody("""{"detail":"boom"}"""))
        assertEquals(BoardBeads.Absent, bridge.boardBeads("ext-trial"))
        server.enqueue(MockResponse().setResponseCode(502))
        assertEquals(CardBeadLookup.Absent, bridge.cardBead("t_af5870a6"))
    }

    @Test fun linksGiveEachCardItsBead() = runBlocking {
        server.enqueue(json("bridge-links.json"))
        val beads = bridge.boardBeads("ext-trial")
        assertTrue(beads is BoardBeads.Present)
        val done = beads.forTask("t_af5870a6")!!
        assertEquals("ext-trial-1lq", done.beadId)
        assertEquals(BeadState.Closed, done.state)
        val blocked = beads.forTask("t_418eb331")!!
        assertEquals("ext-trial-wui", blocked.beadId)
        assertEquals(BeadState.Blocked, blocked.state)
        assertEquals("need staging hostname", blocked.lastNote)
        assertEquals(null, beads.forTask("t_57965d31"))
    }

    @Test fun aLinkedCardReadsItsLiveBead() = runBlocking {
        server.enqueue(json("bridge-card.json"))
        val lookup = bridge.cardBead("t_af5870a6")
        assertEquals("/api/plugins/beads-bridge/cards/t_af5870a6", server.takeRequest().path)
        val bead = (lookup as CardBeadLookup.Linked).bead
        assertEquals("ext-trial-1lq", bead.link.beadId)
        assertEquals("closed", bead.status)
        assertEquals(BeadState.Closed, bead.state)
        assertTrue(bead.closeReason!!.startsWith("Completed by Kanban card t_af5870a6"))
        assertEquals(3, bead.comments.size)
    }

    @Test fun aCardWithoutABeadIsNotLinkedNotAbsent() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(404).setBody("""{"detail":"this card is not linked to a bead"}"""))
        assertEquals(CardBeadLookup.NotLinked, bridge.cardBead("t_57965d31"))
        // The bridge is there: the next card is asked.
        server.enqueue(json("bridge-card.json"))
        assertTrue(bridge.cardBead("t_af5870a6") is CardBeadLookup.Linked)
    }

    @Test fun projectBeadParsePreservesLabelsAndFiltersOpenSpecFromDisplayLabels() {
        val obj = Json.parseToJsonElement(
            """
            {
              "id": "hermes-app-5c3.1",
              "title": "Add label pills",
              "status": "in_progress",
              "priority": 1,
              "labels": ["ready-to-merge", "openspec:board-m3e", "ready-to-merge", "ui"]
            }
            """.trimIndent(),
        ).jsonObject
        val bead = ProjectBead.parse(obj)!!
        assertEquals("board-m3e", bead.openspecChange)
        assertEquals(listOf("ready-to-merge", "openspec:board-m3e", "ui"), bead.labels)
        assertEquals(listOf("ready-to-merge", "ui"), bead.displayLabels)
    }
}
