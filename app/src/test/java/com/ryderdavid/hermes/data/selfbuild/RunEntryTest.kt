package com.ryderdavid.hermes.data.selfbuild

import com.ryderdavid.hermes.core.json.HermesJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** `entry`, `epic` and `beads` (protocol §16): read when sent, absent on a request and on an older gateway. */
class RunEntryTest {
    private fun runOf(json: String): Run =
        SelfBuildWire.list(HermesJson.parseToJsonElement("""{"runs":[$json]}""")).runs.single()

    private val head = """"id":"x","created_at":1,"updated_at":1,"request":"r","state":"working""""

    @Test fun aRequestAndAnOlderGatewaySendNoneOfThem() {
        val run = runOf("{$head}")
        assertNull(run.entry)
        assertNull(run.epic)
        assertTrue(run.beads.isEmpty())
    }

    @Test fun aSubmittedRunSaysSo() {
        assertEquals("submit", runOf("""{$head,"entry":"submit"}""").entry)
    }

    @Test fun anEpicRunCarriesTheEpicAndItsBeadsInOrder() {
        val run = runOf(
            """{$head,"entry":"epic","epic":{"id":"e-1","title":"Drafts","done":1,"total":3},
               "beads":[{"id":"e-1.1","title":"One","state":"done"},{"id":"e-1.2","title":"Two","state":"working"},
                        {"id":"e-1.3","title":"Three","state":"left_out"}]}""",
        )
        assertEquals("epic", run.entry)
        assertEquals(RunEpic("e-1", "Drafts", 1, 3), run.epic)
        assertEquals(listOf("done", "working", "left_out"), run.beads.map { it.stateWire })
        assertEquals(listOf("e-1.1", "e-1.2", "e-1.3"), run.beads.map { it.id })
    }

    @Test fun aStateOrAnEntryThisAppDoesNotKnowIsKeptAsSentAndBreaksNothing() {
        val run = runOf("""{$head,"entry":"someday","beads":[{"id":"e-1.1","title":"One","state":"paused"}]}""")
        assertEquals("someday", run.entry)
        assertEquals("paused", run.beads.single().stateWire)
    }
}
