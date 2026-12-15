package com.ryderdavid.hermes.data.autopilot

import com.ryderdavid.hermes.data.devloop.DevOffer
import com.ryderdavid.hermes.data.kanban.KanbanBoardSnapshot
import com.ryderdavid.hermes.data.kanban.KanbanBoards
import com.ryderdavid.hermes.data.kanban.KanbanLog
import com.ryderdavid.hermes.data.kanban.KanbanRun
import com.ryderdavid.hermes.data.kanban.KanbanSource
import com.ryderdavid.hermes.data.kanban.KanbanTask
import com.ryderdavid.hermes.data.kanban.KanbanTaskDetail
import com.ryderdavid.hermes.data.kanban.KanbanWorker
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.cancel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AutopilotTrackerTest {
    private class FakeSource : KanbanSource {
        val calls = mutableListOf<String>()
        var created: Map<String, Any?> = emptyMap()
        var status = "ready"
        var blockKind: String? = null
        var summary: String? = null

        override suspend fun boards() = KanbanBoards(emptyList(), null)
        override suspend fun board(board: String) = KanbanBoardSnapshot(emptyList(), 0, null)
        override suspend fun task(board: String, taskId: String) =
            KanbanTaskDetail(KanbanTask(taskId, "t", status, blockKind = blockKind, latestSummary = summary), emptyList(), emptyList(), emptyList<KanbanRun>())
        override suspend fun log(board: String, taskId: String, tailBytes: Int) = KanbanLog.NONE
        override suspend fun run(board: String, runId: Long) = throw UnsupportedOperationException()
        override suspend fun activeWorkers(board: String) = emptyMap<String, KanbanWorker>()
        override suspend fun createTask(
            board: String, title: String, body: String?, assignee: String?, priority: Int, parents: List<String>,
            goalMode: Boolean, skills: List<String>, workspaceKind: String?, workspacePath: String?
        ): String {
            created = mapOf("board" to board, "title" to title, "body" to body, "goalMode" to goalMode, "skills" to skills,
                "assignee" to assignee, "workspaceKind" to workspaceKind, "workspacePath" to workspacePath)
            return "t_new"
        }
        override suspend fun comment(board: String, taskId: String, body: String) { calls += "comment $taskId $body" }
        override suspend fun terminateRun(board: String, runId: Long, reason: String?) { calls += "terminate $runId" }
        override suspend fun setStatus(board: String, taskId: String, status: String, blockReason: String?) {
            calls += "status $taskId $status ${blockReason.orEmpty()}".trim()
        }
    }

    private fun tracker(source: FakeSource, store: AutopilotLinkStore, scope: TestScope) =
        AutopilotTracker(source, "conn", store, scope.backgroundScope, MutableStateFlow(emptyList<DevOffer>()), clock = { 42L })

    @Test fun sendingCreatesAGoalCardAndLinksTheChat() = runTest(UnconfinedTestDispatcher()) {
        val source = FakeSource()
        val store = MemoryAutopilotLinkStore()
        val t = tracker(source, store, this)
        val link = t.start("sess-1", "hermes-android", "hermes-app", "Bead id in the header\nTapping opens it", "/Users/me/Code/hermes-app")
        assertEquals("t_new", link.taskId)
        // Assigned and in the project's folder, or no worker ever starts it.
        assertEquals(Autopilot.WORKER, source.created["assignee"])
        assertEquals("dir", source.created["workspaceKind"])
        assertEquals("/Users/me/Code/hermes-app", source.created["workspacePath"])
        assertTrue("dev_offer_app_build" !in (source.created["body"] as String))
        assertEquals("hermes-android", source.created["board"])
        assertEquals("Bead id in the header", source.created["title"])
        assertEquals(true, source.created["goalMode"])
        assertEquals(Autopilot.SKILLS, source.created["skills"])
        assertTrue((source.created["body"] as String).startsWith("[autopilot]"))
        // Kept on the phone, and the chat now routes to the card.
        assertEquals(listOf(link), store.links)
        assertEquals("t_new", t.linkFor("sess-1")?.taskId)
        assertEquals(AutopilotPhase.Queued, t.cards.value["sess-1"]?.phase)
        // A second tracker (an app restart) reads the same link.
        assertEquals("t_new", tracker(source, store, this).linkFor("sess-1")?.taskId)
    }

    @Test fun laterMessagesAreCommentsAndShowInTheChat() = runTest(UnconfinedTestDispatcher()) {
        val source = FakeSource()
        val t = tracker(source, MemoryAutopilotLinkStore(), this)
        t.start("s", "b", null, "Do it")
        t.comment("s", "  also the tablet layout ")
        assertEquals(listOf("comment t_new also the tablet layout"), source.calls)
        assertEquals(listOf("also the tablet layout"), t.cards.value["s"]?.link?.notes)
    }

    @Test fun answeringCommentsThenUnblocks() = runTest(UnconfinedTestDispatcher()) {
        val source = FakeSource()
        val t = tracker(source, MemoryAutopilotLinkStore(), this)
        t.start("s", "b", null, "Do it")
        source.status = "blocked"; source.blockKind = "needs_input"; source.summary = "Backfill?"
        t.refresh()
        assertEquals(AutopilotPhase.NeedsInput("Backfill?"), t.cards.value["s"]?.phase)
        assertTrue(t.cards.value["s"]!!.phase.needsYou)
        source.status = "ready"; source.blockKind = null
        t.answer("s", "Only new ones")
        assertEquals(listOf("comment t_new Only new ones", "status t_new ready"), source.calls)
        assertEquals(AutopilotPhase.Queued, t.cards.value["s"]?.phase)
    }

    @Test fun stopParksTheCardWithTheStopReason() = runTest(UnconfinedTestDispatcher()) {
        val source = FakeSource()
        val t = tracker(source, MemoryAutopilotLinkStore(), this)
        t.start("s", "b", null, "Do it")
        t.stop("s")
        assertEquals(listOf("status t_new blocked ${Autopilot.STOP_REASON}"), source.calls)
    }

    @Test fun anUnlinkedChatHasNoCard() = runTest(UnconfinedTestDispatcher()) {
        val t = tracker(FakeSource(), MemoryAutopilotLinkStore(), this)
        assertNull(t.linkFor("nope"))
        assertNull(t.linkFor(null))
    }

    @Test fun finishedCardsAreNotWatched() {
        assertTrue(AutopilotTracker.watching(null))
        assertTrue(AutopilotTracker.watching(AutopilotPhase.Working(2)))
        assertTrue(AutopilotTracker.watching(AutopilotPhase.ReadyToTest("o", null, emptyList(), stillOffered = true)))
        assertFalse(AutopilotTracker.watching(AutopilotPhase.ReadyToTest("o", null, emptyList(), stillOffered = false)))
        assertFalse(AutopilotTracker.watching(AutopilotPhase.Done(null)))
        assertFalse(AutopilotTracker.watching(AutopilotPhase.Stopped))
    }
}
