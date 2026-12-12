package com.ryderdavid.hermes.ui.improvements

import com.ryderdavid.hermes.data.selfbuild.Run
import org.junit.Assert.assertEquals
import org.junit.Test

class TimelineWaitingStepTest {
    private fun waiting(target: String? = "app", beadId: String? = "hc-a1b", entry: String? = null) =
        Run(id = "sb_1", stateWire = "needs_input", targetWire = target, beadId = beadId, entry = entry)

    private fun assertWaitsAt(index: Int, run: Run) {
        val steps = timeline(run)
        for (i in 0 until index) {
            assertEquals(StepMark.Done, steps[i].mark)
        }
        assertEquals(StepMark.Current, steps[index].mark)
        assertEquals("Waiting for your answer", steps[index].note)
    }

    @Test
    fun aRequestWaitsAtMakeTheChange() {
        val steps = timeline(waiting())
        assertEquals("Make the change", steps[1].label)
        assertWaitsAt(1, waiting())
    }

    @Test
    fun aSubmitWaitsAtRunTheChecks() {
        val steps = timeline(waiting(entry = "submit"))
        assertEquals("Run the checks", steps[2].label)
        assertWaitsAt(2, waiting(entry = "submit"))
    }

    @Test
    fun anEpicWaitsAtRunTheChecks() {
        assertWaitsAt(2, waiting(entry = "epic"))
    }

    @Test
    fun aRunWithNoBeadWaitsAtFileTheIssue() {
        val steps = timeline(waiting(beadId = null))
        assertEquals("File the issue", steps[0].label)
        assertWaitsAt(0, waiting(beadId = null))
    }

    @Test
    fun aRunWithNoTargetWaitsAtFileTheIssue() {
        assertWaitsAt(0, waiting(target = null))
    }
}
