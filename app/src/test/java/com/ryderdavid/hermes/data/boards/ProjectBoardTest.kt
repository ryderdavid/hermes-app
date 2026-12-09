package com.ryderdavid.hermes.data.boards

import com.ryderdavid.hermes.core.json.HermesJson
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private fun json(s: String): JsonObject = HermesJson.parseToJsonElement(s).jsonObject

private val BOARD = json(
    """{"project_id":"p1","read_at":1700000000,"beads_present":true,"done_total":12,"truncated":true,
    "issues":[
      {"id":"b-1","title":"Wire login","status":"in_progress","board_status":"in_progress","priority":1,"labels":["ui",""],"waiting_on":0,"unlocks":2},
      {"id":"b-2","title":"Write docs","status":"open","board_status":"ready","priority":"2"},
      {"id":"b-3","title":"Ship","status":"open","board_status":"blocked","waiting_on":1},
      {"id":"b-4","title":"Old","status":"closed","board_status":"done"},
      {"id":"b-5","title":"Odd","status":"deferred","board_status":"later"}
    ]}""",
)

private fun live(cursor: Int, phase: String = "running", liveFlag: Boolean = true) = json(
    """{"cursor":$cursor,"runs":[{"run_id":"r1","epic_id":"b-0","status":"running","total":3,"done":1,"live":1,"needs_you":0}],
    "cards":[{"run_id":"r1","issue_id":"b-1","phase":"$phase","phase_label":"Working","live":$liveFlag,"attempt":2,
      "route":{"provider":"anthropic","model":"claude"}}]}""",
)

private class FakeSource : ProjectBoardSource {
    var board: () -> ProjectBoard = { ProjectBoard.parse(BOARD) }
    var live: () -> LiveRuns = { LiveRuns.parse(live(5)) }
    var boardCalls = 0
    override suspend fun board(projectId: String): ProjectBoard {
        boardCalls++
        return board.invoke()
    }
    override suspend fun issue(projectId: String, issueId: String) = throw UnsupportedOperationException()
    override suspend fun live(projectId: String) = live.invoke()
    override suspend fun card(projectId: String, runId: String, issueId: String) = throw UnsupportedOperationException()
}

@OptIn(ExperimentalCoroutinesApi::class)
class ProjectBoardTest {
    @Test fun boardParsesColumns() {
        val b = ProjectBoard.parse(BOARD)
        assertEquals(1, b.column(BoardColumn.InProgress).size)
        assertEquals(listOf("ui"), b.issues[0].labels)
        assertNull("a string priority is not an int", b.issues[1].priority)
        assertEquals(BoardColumn.Other, b.issues[4].column)
        assertEquals(12, b.doneTotal)
        assertTrue(b.truncated)
    }

    @Test(expected = BoardFormatException::class)
    fun missingRequiredFieldThrows() {
        BeadRow.parse(json("""{"id":"x","status":"open"}"""))
    }

    @Test fun liveAndPhases() {
        val l = LiveRuns.parse(live(3))
        val card = l.cards.getValue("b-1")
        assertEquals(LivePhase.Working, card.phase)
        assertEquals(RunRoute("anthropic", "claude"), card.route)
        assertEquals(LivePhase.Landing, livePhaseOf("integrating"))
        assertEquals(LivePhase.NeedsYou, livePhaseOf("parked"))
        assertEquals(-1L, LiveRuns.EMPTY.cursor)
    }

    @Test fun detailAndJourney() {
        val d = BeadDetail.parse(
            json(
                """{"issue":{"id":"b-1","title":"T","status":"open","acceptance_items":["A","B"],
                "waiting_on_issues":[{"id":"b-9","title":"Dep"}],"parent":{"id":"b-0"}}}""",
            ),
        )
        assertEquals(listOf("A", "B"), d.acceptanceItems)
        assertEquals("b-9", d.waitingOnIssues.single().id)
        assertEquals("b-0", d.parent?.id)

        val j = CardJourney.parse(
            json(
                """{"run_id":"r1","issue_id":"b-1","phase":"verifying","picked_up":{"state":"done","at":10,"base_sha":"abc"},
                "attempts":[{"n":1,"status":"failed","error":"lint"},{"n":2,"status":"done"}],
                "handoff":{"state":"done","summary":"Did it","evidence":[{"criterion":"A","evidence":"test"}],"changed_paths":4},
                "verification":{"state":"active","checks":[{"name":"unit","passed":true}],"probes":[{"criterion":"A","passed":null}]},
                "landing":{"state":"pending"},"cursor":9}""",
            ),
        )
        assertEquals(JourneyState.Done, j.pickedUp)
        assertEquals(2, j.attempts.size)
        assertEquals("test", j.evidence.single().evidence)
        assertEquals("unit" to true, j.checks.single())
        assertNull(j.probes.single().second)
        assertEquals(JourneyState.NotReported, j.closed)
    }

    private fun TestScope.controller(src: FakeSource) = ProjectBoardController(src, "p1", backgroundScope, intervalMs = 15_000) { 42L }

    @Test fun refreshLoadsAndFilters() = runTest {
        val c = controller(FakeSource())
        c.refresh()
        val s = c.state.value
        assertEquals(BoardLoad.Ready, s.load)
        assertEquals(42L, s.readAt)
        assertTrue(s.hasLiveCards)
        c.setRunFilter("r1")
        assertEquals(listOf("b-1"), c.state.value.issues(BoardColumn.InProgress).map { it.id })
        assertTrue(c.state.value.issues(BoardColumn.Ready).isEmpty())
    }

    @Test fun failedRefreshKeepsBoardAndMarksStale() = runTest {
        val src = FakeSource()
        val c = controller(src)
        c.refresh()
        src.board = { throw ProjectBoardError("projects.beads", 5064, "read failed") }
        c.refresh()
        val s = c.state.value
        assertNotNull(s.board)
        assertEquals(42L, s.staleSince)
        assertEquals("read failed", s.error)
    }

    @Test fun unsupportedAndNoBeads() = runTest {
        val src = FakeSource().apply { board = { throw ProjectBoardUnsupported("projects.beads") } }
        val c = controller(src)
        c.refresh()
        assertEquals(BoardLoad.Unsupported, c.state.value.load)
        src.board = { ProjectBoard("p1", 0, false, emptyList(), 0, false) }
        c.refresh()
        assertEquals(BoardLoad.NoBeads, c.state.value.load)
    }

    @Test fun olderLiveCursorIsDropped() = runTest {
        val src = FakeSource()
        val c = controller(src)
        c.refresh()
        src.live = { LiveRuns.parse(live(2, phase = "waiting")) }
        c.refresh()
        assertEquals(LivePhase.Working, c.state.value.cardFor("b-1")?.phase)
    }

    @Test fun pollsOnlyWhileVisibleWithLiveCards() = runTest {
        val src = FakeSource()
        val c = controller(src)
        c.refresh()
        assertEquals(1, src.boardCalls)
        c.setVisible(true)
        advanceTimeBy(15_001)
        runCurrent()
        assertEquals(2, src.boardCalls)
        c.setVisible(false)
        advanceTimeBy(60_000)
        runCurrent()
        assertEquals(2, src.boardCalls)
        src.live = { LiveRuns.parse(live(9, liveFlag = false)) }
        c.refresh()
        c.setVisible(true)
        advanceTimeBy(60_000)
        runCurrent()
        assertFalse(c.state.value.hasLiveCards)
        assertEquals(3, src.boardCalls)
    }
}
