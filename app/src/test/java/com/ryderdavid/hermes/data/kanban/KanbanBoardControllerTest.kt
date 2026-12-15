package com.ryderdavid.hermes.data.kanban

import com.ryderdavid.hermes.core.json.HermesJson
import com.ryderdavid.hermes.core.json.obj
import com.ryderdavid.hermes.core.network.HttpException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The project board's state: which board, bead information or none, and live updates. */
@OptIn(ExperimentalCoroutinesApi::class)
class KanbanBoardControllerTest {
    private fun board(name: String = "board.json") = KanbanBoardSnapshot.parse(HermesJson.parseToJsonElement(KanbanFixtures.text(name)).obj!!)

    private class FakeSource(var snapshot: KanbanBoardSnapshot) : KanbanSource {
        var boardReads = 0
        var fail: Exception? = null
        /** Other boards' cards and workers, by slug (the shared default board). */
        var others: Map<String, KanbanBoardSnapshot> = emptyMap()
        var otherWorkers: Map<String, Map<String, KanbanWorker>> = emptyMap()
        override suspend fun boards() = KanbanBoards(emptyList(), "default")
        override suspend fun board(board: String): KanbanBoardSnapshot {
            others[board]?.let { return it }
            boardReads++
            fail?.let { throw it }
            return snapshot
        }
        override suspend fun task(board: String, taskId: String) = error("unused")
        override suspend fun log(board: String, taskId: String, tailBytes: Int) = KanbanLog.NONE
        override suspend fun run(board: String, runId: Long) = error("unused")
        override suspend fun activeWorkers(board: String) = otherWorkers[board]
            ?: mapOf("t_c78504ba" to KanbanWorker(4, "t_c78504ba", "default", 1, 1797198269, 1797198276))
        override suspend fun createTask(board: String, title: String, body: String?, assignee: String?, priority: Int, parents: List<String>, goalMode: Boolean, skills: List<String>, workspaceKind: String?, workspacePath: String?) = "t_new"
        override suspend fun comment(board: String, taskId: String, body: String) = Unit
        override suspend fun terminateRun(board: String, runId: Long, reason: String?) = Unit
    }

    private class FakeBeads(val beads: BoardBeads, val project: List<ProjectBead> = emptyList()) : BeadsSource {
        override suspend fun boardBeads(board: String) = beads
        override suspend fun cardBead(taskId: String) = CardBeadLookup.Absent
        override suspend fun projectBeads(board: String, store: String?) = project
    }

    private class Harness(scope: TestScope, val source: FakeSource, beads: BoardBeads, target: ProjectBoardTarget?, project: List<ProjectBead> = emptyList()) {
        val live = MutableSharedFlow<KanbanLive>(extraBufferCapacity = 16)
        val opened = mutableListOf<Pair<String, Long?>>()
        val controller = KanbanBoardController(
            source = source,
            beads = FakeBeads(beads, project),
            events = { b, since -> opened += b to since; live },
            resolve = { target },
            scope = scope.backgroundScope,
            pollMs = 10_000,
            debounceMs = 400,
            clock = { scope.testScheduler.currentTime },
        )
    }

    private val trial = ProjectBoardTarget("ext-trial", "Ext trial (scratch)")

    @Test fun withoutTheBridgeTheBoardWorksAndShowsNoBeads() = runTest {
        val h = Harness(this, FakeSource(board()), BoardBeads.Absent, trial)
        h.controller.refresh()
        val s = h.controller.state.value
        assertEquals(KanbanLoad.Ready, s.load)
        assertEquals(4, s.tasks.size)
        assertNull(s.bead("t_af5870a6"))
        assertEquals("default", s.worker("t_c78504ba")?.profile)
    }

    @Test fun withTheBridgeEachCardHasItsBead() = runTest {
        val links = BoardBeads.Present(mapOf("t_af5870a6" to BeadLink("t_af5870a6", "ext-trial-1lq", "ext-trial", "completed")))
        val h = Harness(this, FakeSource(board()), links, trial)
        h.controller.refresh()
        assertEquals("ext-trial-1lq", h.controller.state.value.bead("t_af5870a6")?.beadId)
        assertEquals(BeadState.Closed, h.controller.state.value.bead("t_af5870a6")?.state)
    }

    @Test fun aProjectWithoutABoardShowsTheEmptyState() = runTest {
        val h = Harness(this, FakeSource(board()), BoardBeads.Absent, null)
        h.controller.refresh()
        assertEquals(KanbanLoad.NoBoard, h.controller.state.value.load)
        assertEquals(0, h.source.boardReads)
    }

    @Test fun onTheActiveBoardOnlyTheProjectsCardsShow() = runTest {
        // None of the captured cards carry a project_id: for a project on the active board that is "no board".
        val h = Harness(this, FakeSource(board()), BoardBeads.Absent, ProjectBoardTarget("ext-trial", "x", cardsOfProject = "p1"))
        h.controller.refresh()
        assertEquals(KanbanLoad.NoBoard, h.controller.state.value.load)
        val mine = board().let { b -> b.copy(tasks = b.tasks.map { if (it.id == "t_418eb331") it.copy(projectId = "p1") else it }) }
        h.source.snapshot = mine
        h.controller.refresh()
        assertEquals(listOf("t_418eb331"), h.controller.state.value.tasks.map { it.id })
    }

    @Test fun eventsReReadTheBoardAndARefusedStreamPolls() = runTest {
        val h = Harness(this, FakeSource(board()), BoardBeads.Absent, trial)
        h.controller.refresh()
        h.controller.setVisible(true)
        runCurrent()
        // The stream starts after the snapshot's newest event.
        assertEquals(listOf("ext-trial" to 31L), h.opened)
        h.live.emit(KanbanLive.Connected)
        runCurrent()
        assertEquals(KanbanLiveMode.Streaming, h.controller.state.value.live)
        advanceTimeBy(500)
        val afterConnect = h.source.boardReads
        h.live.emit(KanbanLive.Events(KanbanEventsFrame(listOf(KanbanEvent(32, "t_c78504ba", 4, "commented", null, 0)), 32)))
        runCurrent()
        advanceTimeBy(500)
        assertEquals(afterConnect + 1, h.source.boardReads)
        assertEquals(32, h.controller.state.value.latestEventId)

        h.live.emit(KanbanLive.Refused)
        runCurrent()
        assertEquals(KanbanLiveMode.Polling, h.controller.state.value.live)
        val beforePoll = h.source.boardReads
        advanceTimeBy(10_001)
        assertEquals(beforePoll + 1, h.source.boardReads)

        h.controller.setVisible(false)
        advanceTimeBy(30_000)
        assertEquals(beforePoll + 1, h.source.boardReads)
        assertEquals(KanbanLiveMode.Off, h.controller.state.value.live)
    }

    @Test fun aFailedRefreshKeepsTheBoardAndMarksItStale() = runTest {
        val h = Harness(this, FakeSource(board()), BoardBeads.Absent, trial)
        h.controller.refresh()
        h.source.fail = java.io.IOException("down")
        h.controller.refresh()
        val s = h.controller.state.value
        assertEquals(KanbanLoad.Ready, s.load)
        assertEquals(4, s.tasks.size)
        assertTrue(s.staleSince != null)
    }

    @Test fun noKanbanPluginIsUnavailableNotAnError() = runTest {
        val h = Harness(this, FakeSource(board()), BoardBeads.Absent, trial)
        h.source.fail = HttpException(404, "Plugin not found")
        h.controller.refresh()
        assertEquals(KanbanLoad.Unavailable, h.controller.state.value.load)
    }

    // --- dev-loop cards on the shared default board (hermes-app-z2u) ------------------------------

    private val appBeads = listOf(ProjectBead("app-mhs", "Icon", status = "in_progress"), ProjectBead("app-jyn", "Contrast"))
    private val appTarget = ProjectBoardTarget("ext-trial", "Ext trial", folder = "/src/app", sharedBoard = "default")

    private fun devLoopCard(id: String, status: String, bead: String, workspace: String = "/src/app/") = KanbanTask(
        id, "Some request", status,
        body = "dev-loop request req_1 — card 1 of 2\nTarget: app\nBead: $bead (store: /src/app)\n",
        workspacePath = workspace,
    )

    @Test fun theDefaultBoardsCardsForTheProjectsFolderAndBeadsJoinTheProject() = runTest {
        val src = FakeSource(board())
        src.others = mapOf(
            "default" to KanbanBoardSnapshot(
                listOf(
                    devLoopCard("t_run", "running", "app-mhs"),
                    devLoopCard("t_q", "ready", "app-jyn"),
                    devLoopCard("t_other", "running", "app-mhs", workspace = "/src/elsewhere"),
                    devLoopCard("t_nobead", "running", "zzz-1"),
                ),
                latestEventId = 900, now = null,
            ),
        )
        src.otherWorkers = mapOf("default" to mapOf("t_run" to KanbanWorker(7, "t_run", "default", 1, 100, 100)))
        val h = Harness(this, src, BoardBeads.Absent, appTarget, appBeads)
        h.controller.refresh()
        val s = h.controller.state.value
        assertEquals(KanbanLoad.Ready, s.load)
        // The own board's 4 cards, plus the two that belong to this folder and its beads.
        assertEquals(6, s.tasks.size)
        assertEquals(setOf("t_run", "t_q"), s.tasks.filter { it.board == "default" }.map { it.id }.toSet())
        assertTrue(s.tasks.filter { it.board != "default" }.all { it.board == null })
        assertEquals(7L, s.worker("t_run")?.runId)
        assertEquals("default", s.worker("t_c78504ba")?.profile)
        // The own board's cursor is kept; the shared board's is not mixed in.
        assertEquals(31, s.latestEventId)
    }

    @Test fun onTheActiveBoardFallbackAFolderAndBeadCardCountsWithoutAProjectId() = runTest {
        val own = KanbanBoardSnapshot(listOf(devLoopCard("t_run", "running", "app-mhs"), devLoopCard("t_x", "running", "app-mhs", workspace = "/else")), 5, null)
        val h = Harness(this, FakeSource(own), BoardBeads.Absent, ProjectBoardTarget("default", "Default", cardsOfProject = "p1", folder = "/src/app"), appBeads)
        h.controller.refresh()
        assertEquals(KanbanLoad.Ready, h.controller.state.value.load)
        assertEquals(listOf("t_run"), h.controller.state.value.tasks.map { it.id })
        assertNull(h.controller.state.value.tasks.single().board)
    }

    @Test fun theSharedBoardsEventsAlsoReReadTheBoard() = runTest {
        val src = FakeSource(board())
        src.others = mapOf("default" to KanbanBoardSnapshot(emptyList(), 900, null))
        val h = Harness(this, src, BoardBeads.Absent, appTarget, appBeads)
        h.controller.refresh()
        h.controller.setVisible(true)
        runCurrent()
        assertEquals(listOf("ext-trial" to 31L, "default" to null), h.opened)
    }

    @Test fun anUnreadableSharedBoardStillShowsTheOwnBoard() = runTest {
        val ownSnapshot = board()
        val src = object : KanbanSource by FakeSource(ownSnapshot) {
            override suspend fun board(board: String): KanbanBoardSnapshot =
                if (board == "default") throw java.io.IOException("down") else ownSnapshot
        }
        val h = KanbanBoardController(src, FakeBeads(BoardBeads.Absent, appBeads), { _, _ -> MutableSharedFlow() }, { appTarget }, backgroundScope)
        h.refresh()
        assertEquals(KanbanLoad.Ready, h.state.value.load)
        assertEquals(4, h.state.value.tasks.size)
    }
}
