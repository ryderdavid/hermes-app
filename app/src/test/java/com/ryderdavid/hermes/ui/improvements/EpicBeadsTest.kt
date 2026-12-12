package com.ryderdavid.hermes.ui.improvements

import com.ryderdavid.hermes.data.selfbuild.EpicBead
import com.ryderdavid.hermes.data.selfbuild.Run
import com.ryderdavid.hermes.data.selfbuild.RunEpic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** An epic worked as one run (OpenSpec `selfbuild-all-work`, design §7): the card's line and the rows of "In this epic". */
class EpicBeadsTest {
    private fun bead(n: Int, state: String) = EpicBead("e-1.$n", "Bead $n", state)

    private fun run(epic: RunEpic? = null, target: String? = "app", attempt: Int = 1) =
        Run(id = "sb_1", stateWire = "working", targetWire = target, title = "Drafts and pins", request = "/epic start e-1", beadId = "e-1", attempt = attempt, epic = epic)

    @Test fun theCardSaysHowManyBeadsAreDoneWhereAFixSaysItsTarget() {
        assertEquals("Epic · 6 of 10 done", epicLine(6, 10))
        assertEquals("e-1 · Epic · 3 of 7 done", metaLine(run(RunEpic("e-1", "Drafts and pins", 3, 7))))
        assertEquals("e-1 · Epic · 3 of 7 done · Attempt 2", metaLine(run(RunEpic("e-1", "Drafts and pins", 3, 7), attempt = 2)))
        assertEquals("e-1 · App", metaLine(run()))
    }

    @Test fun eachBeadStateHasItsOwnMarkAndItsStateInWords() {
        assertEquals(MarkState.Done, beadMark("done"))
        assertEquals(MarkState.Doing, beadMark("working"))
        assertEquals(MarkState.Todo, beadMark("waiting"))
        assertEquals(MarkState.Unknown, beadMark("asked"))
        assertEquals(MarkState.NotTried, beadMark("left_out"))
        val states = listOf("done", "working", "waiting", "asked", "left_out")
        assertEquals(states.size, states.map { beadMark(it) }.toSet().size)
        assertEquals(listOf("Done", "Being worked on", "Not started", "Waiting for your answer", "Left out"), states.map { beadWords(it) })
        // The failed mark is never a bead's: a bead that cannot be done is asked, then left out.
        assertFalse(states.any { beadMark(it) == MarkState.Failed })
    }

    @Test fun theRowsAreInTheOrderSentWithLeftOutBeadsLastAndEachKeepsItsOwnNumber() {
        val rows = epicBeadRows(listOf(bead(1, "done"), bead(2, "left_out"), bead(3, "working"), bead(4, "left_out"), bead(5, "asked"), bead(6, "waiting")))
        assertEquals(listOf("e-1.1", "e-1.3", "e-1.5", "e-1.6", "e-1.2", "e-1.4"), rows.map { it.bead.id })
        assertEquals(listOf(1, 3, 5, 6, 2, 4), rows.map { it.number })
        // The ring of a bead that has not started shows the bead's own number in the epic.
        assertEquals(6, rows.single { it.mark == MarkState.Todo }.number)
    }

    @Test fun aRowIsReadAsTitleThenStateAndShowsTheIdWithTheState() {
        val row = epicBeadRows(listOf(bead(1, "working"))).single()
        assertEquals("Bead 1, Being worked on", row.sentence)
        assertEquals("e-1.1 · Being worked on", row.detail)
        assertFalse(row.asked)
    }

    @Test fun onlyABeadThatWaitsForAnAnswerIsAButton() {
        val rows = epicBeadRows(listOf("done", "working", "waiting", "asked", "left_out").mapIndexed { i, s -> bead(i + 1, s) })
        assertEquals(listOf("e-1.4"), rows.filter { it.asked }.map { it.bead.id })
        assertEquals("Bead 4, Waiting for your answer", rows.single { it.asked }.sentence)
    }

    @Test fun aStateThisAppDoesNotKnowHasNoRowAndTheOthersKeepTheirNumbers() {
        assertNull(beadMark("paused"))
        val rows = epicBeadRows(listOf(bead(1, "done"), bead(2, "paused"), bead(3, "waiting")))
        assertEquals(listOf(1, 3), rows.map { it.number })
        assertTrue(epicBeadRows(emptyList()).isEmpty())
    }
}
