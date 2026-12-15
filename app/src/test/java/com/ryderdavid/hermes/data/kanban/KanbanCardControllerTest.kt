package com.ryderdavid.hermes.data.kanban

import com.ryderdavid.hermes.core.json.HermesJson
import com.ryderdavid.hermes.core.json.obj
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A card's screen: its log keeps up while the worker runs; a comment steers it; Stop ends the run. */
@OptIn(ExperimentalCoroutinesApi::class)
class KanbanCardControllerTest {
    private fun detail(name: String) = KanbanTaskDetail.parse(HermesJson.parseToJsonElement(KanbanFixtures.text(name)).obj!!)

    private class FakeSource(var detail: KanbanTaskDetail) : KanbanSource {
        var logReads = 0
        var logText = "Session: s\n"
        val comments = mutableListOf<String>()
        val stopped = mutableListOf<Pair<Long, String?>>()
        override suspend fun boards() = error("unused")
        override suspend fun board(board: String) = error("unused")
        override suspend fun task(board: String, taskId: String) = detail
        override suspend fun log(board: String, taskId: String, tailBytes: Int): KanbanLog {
            logReads++
            return KanbanLog(true, logText, logText.length.toLong(), false)
        }
        override suspend fun run(board: String, runId: Long) = error("unused")
        override suspend fun activeWorkers(board: String) = emptyMap<String, KanbanWorker>()
        override suspend fun createTask(board: String, title: String, body: String?, assignee: String?, priority: Int, parents: List<String>, goalMode: Boolean, skills: List<String>, workspaceKind: String?) = "t"
        override suspend fun comment(board: String, taskId: String, body: String) {
            comments += body
        }
        override suspend fun terminateRun(board: String, runId: Long, reason: String?) {
            stopped += runId to reason
        }
    }

    private class Beads(val lookup: CardBeadLookup) : BeadsSource {
        override suspend fun boardBeads(board: String) = BoardBeads.Absent
        override suspend fun cardBead(taskId: String) = lookup
    }

    private fun controller(scope: TestScope, source: FakeSource, live: MutableSharedFlow<KanbanLive>, bead: CardBeadLookup = CardBeadLookup.Absent) =
        KanbanCardController(source, Beads(bead), { _, _ -> live }, "ext-trial", "t_c78504ba", scope.backgroundScope)

    @Test fun aRunningCardsLogUpdatesWithoutARefresh() = runTest {
        val source = FakeSource(detail("task-running.json"))
        val live = MutableSharedFlow<KanbanLive>(extraBufferCapacity = 8)
        val c = controller(this, source, live)
        c.refresh()
        c.setVisible(true)
        runCurrent()
        val reads = source.logReads
        source.logText = "Session: s\nworking on it\n"
        advanceTimeBy(3_001)
        assertEquals(reads + 1, source.logReads)
        assertEquals("Session: s\nworking on it\n", c.state.value.log.content)
        // An event for this card re-reads the card.
        source.detail = detail("task-after-stop.json")
        live.emit(KanbanLive.Events(KanbanEventsFrame(listOf(KanbanEvent(33, "t_c78504ba", 4, "reclaimed", null, 0)), 33)))
        runCurrent()
        advanceTimeBy(400)
        assertFalse(c.state.value.running)
        // Not running any more: the log poll stops.
        val after = source.logReads
        advanceTimeBy(10_000)
        assertEquals(after, source.logReads)
    }

    @Test fun aCommentIsPostedAndStopEndsTheActiveRun() = runTest {
        val source = FakeSource(detail("task-running.json"))
        val c = controller(this, source, MutableSharedFlow())
        c.refresh()
        assertTrue(c.comment("  mention banana  "))
        assertEquals(listOf("mention banana"), source.comments)
        assertTrue(c.stop())
        assertEquals(listOf(4L to KanbanCardController.STOP_REASON), source.stopped)
    }

    @Test fun withoutTheBridgeTheCardHasNoBead() = runTest {
        val source = FakeSource(detail("task-done.json"))
        val c = controller(this, source, MutableSharedFlow())
        c.refresh()
        assertEquals(CardBeadLookup.Absent, c.state.value.bead)
        assertEquals("done", c.state.value.detail?.task?.status)
        assertFalse(c.stop())
    }
}
