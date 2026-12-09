package com.ryderdavid.hermes.data.threads

import com.ryderdavid.hermes.core.network.RpcException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private class FakeGateway : ThreadsGateway {
    var roster = ThreadRosterSnapshot()
    var listError: Exception? = null
    var listCalls = 0
    var interruptFound = true
    var replyError: Exception? = null
    val steered = mutableListOf<Pair<String, String>>()
    var kanban: List<KanbanThread>? = null

    override suspend fun listThreads(): ThreadRosterSnapshot {
        listCalls++
        listError?.let { throw it }
        return roster
    }
    override suspend fun delegationStatus() = DelegationStatusSnapshot(activeCount = 1, paused = false, maxConcurrent = 3)
    override suspend fun setPaused(paused: Boolean) = paused
    override suspend fun tail(subagentId: String) = ThreadTailSnapshot(available = true, text = "tail")
    override suspend fun transcript(subagentId: String) = ThreadTranscriptSnapshot(available = false)
    override suspend fun steer(subagentId: String, text: String): Boolean {
        steered += subagentId to text
        return true
    }
    override suspend fun interrupt(subagentId: String) = interruptFound
    override suspend fun reply(subagentId: String, questionId: String, text: String) {
        replyError?.let { throw it }
    }
    override suspend fun continueThread(subagentId: String, text: String) =
        ThreadContinueResult(ThreadContinueStatus.Dispatched, delegationId = "d2")
    override suspend fun setCoordinatorMode(coordinator: Boolean) = coordinator
    override suspend fun listKanbanThreads() = kanban
    override suspend fun kanbanTranscript(board: String, taskId: String, runId: Int?) = KanbanTranscriptSnapshot(available = false)
}

@OptIn(ExperimentalCoroutinesApi::class)
class AgentThreadsControllerTest {
    private var now = 1_000_000L

    private fun TestScope.controller(gateway: FakeGateway) = AgentThreadsController(gateway, backgroundScope) { now }

    @Test fun probeSeedsStockSupportAndRoster() = runTest {
        val gw = FakeGateway().apply {
            roster = ThreadRosterSnapshot(threads = listOf(ThreadRosterRow("sa1", goal = "Survey", depth = 0, startedAt = 500L)))
        }
        val c = controller(gw)
        c.onSessionBound(null)
        runCurrent()
        val s = c.state.value
        assertTrue(s.support.roster)
        assertEquals(AgentThreadState.Running, s.thread("sa1")?.state)
        assertEquals(1, s.slotsInUse)
        assertEquals(3, s.slotLimit)
    }

    @Test fun unknownMethodMeansNoSupport() = runTest {
        val gw = FakeGateway().apply { listError = RpcException(-32601, "Method not found") }
        val c = controller(gw)
        c.onSessionBound(null)
        runCurrent()
        assertFalse(c.state.value.support.roster)
        assertTrue(c.state.value.support.known)
        c.seed()
        runCurrent()
        assertEquals("probed only once", 1, gw.listCalls)
    }

    @Test fun eventsDriveLifecycle() = runTest {
        val gw = FakeGateway()
        val c = controller(gw)
        c.applyEvent("subagent.start", json("""{"subagent_id":"sa1","goal":"Build it"}"""))
        c.applyEvent("subagent.tool", json("""{"subagent_id":"sa1","tool_name":"terminal"}"""))
        c.applyEvent("subagent.tool", json("""{"subagent_id":"sa1","tool_name":"read_file"}"""))
        var t = c.state.value.thread("sa1")!!
        assertEquals(2, t.toolCount)
        assertEquals("read_file", t.lastTool)
        assertEquals(AgentThreadState.Running, t.state)

        now += 5_000
        c.applyEvent("subagent.complete", json("""{"subagent_id":"sa1","status":"completed","summary":"Built."}"""))
        t = c.state.value.thread("sa1")!!
        assertEquals(AgentThreadState.Done, t.state)
        assertEquals("Built.", t.summary)
        assertEquals(now, t.endedAt)

        // A late progress event does not revive it.
        c.applyEvent("subagent.tool", json("""{"subagent_id":"sa1","tool_name":"late"}"""))
        assertEquals(AgentThreadState.Done, c.state.value.thread("sa1")!!.state)
        assertFalse(c.applyEvent("message.delta", json("{}")))
    }

    @Test fun questionsAndReplies() = runTest {
        val gw = FakeGateway()
        val c = controller(gw)
        c.applyEvent("subagent.start", json("""{"subagent_id":"sa1"}"""))
        c.applyEvent("subagent.question", json("""{"subagent_id":"sa1","question_id":"q1","status":"pending","text":"Which?","options":["A","B"]}"""))
        assertEquals(AgentThreadState.NeedsYou, c.state.value.thread("sa1")!!.state)
        assertEquals(1, c.state.value.needsYouCount)

        c.reply("sa1", "q1", "A")
        val s = c.state.value
        assertEquals(ThreadQuestionState.Answered, s.questions["q1"]?.state)
        assertEquals(ThreadAnsweredBy.User, s.questions["q1"]?.answeredBy)
        assertEquals(AgentThreadState.Running, s.thread("sa1")!!.state)
        assertNull(s.thread("sa1")!!.pendingQuestion)
    }

    @Test fun closedReplyMarksQuestionClosed() = runTest {
        val gw = FakeGateway().apply { replyError = RpcException(ThreadReplyWire.CLOSED_CODE, "expired") }
        val c = controller(gw)
        c.applyEvent("subagent.start", json("""{"subagent_id":"sa1"}"""))
        c.applyEvent("subagent.question", json("""{"subagent_id":"sa1","question_id":"q1","status":"pending","text":"?"}"""))
        try {
            c.reply("sa1", "q1", "x")
            throw AssertionError("expected closed")
        } catch (_: ThreadQuestionClosedException) {
        }
        assertEquals(ThreadQuestionState.Closed, c.state.value.questions["q1"]?.state)
    }

    @Test fun steerIsAcknowledgedByNextStep() = runTest {
        val gw = FakeGateway()
        val c = controller(gw)
        c.applyEvent("subagent.start", json("""{"subagent_id":"sa1"}"""))
        assertEquals(ThreadSteerStatus.Sent, c.steer("sa1", " focus on tests ").status)
        assertEquals("focus on tests", gw.steered.single().second)
        c.applyEvent("subagent.thinking", json("""{"subagent_id":"sa1","text":"ok"}"""))
        assertEquals(ThreadSteerStatus.Acknowledged, c.state.value.steers["sa1"]?.status)
    }

    @Test fun stopMarksStoppedAndCompletionKeepsIt() = runTest {
        val gw = FakeGateway()
        val c = controller(gw)
        c.applyEvent("subagent.start", json("""{"subagent_id":"sa1"}"""))
        assertTrue(c.stop("sa1"))
        assertEquals(AgentThreadState.Stopped, c.state.value.thread("sa1")!!.state)
        c.applyEvent("subagent.complete", json("""{"subagent_id":"sa1","status":"failed"}"""))
        assertEquals(AgentThreadState.Stopped, c.state.value.thread("sa1")!!.state)
    }

    @Test fun rosterEndsThreadsItNoLongerLists() = runTest {
        val gw = FakeGateway()
        val c = controller(gw)
        c.applyEvent("subagent.start", json("""{"subagent_id":"sa1"}"""))
        gw.roster = ThreadRosterSnapshot(finished = listOf(ThreadFinishedRow("sa1", status = "timeout", completedAt = 9L)))
        c.seed()
        runCurrent()
        val t = c.state.value.thread("sa1")!!
        assertEquals(AgentThreadState.Failed, t.state)
        assertEquals(9L, t.endedAt)
    }

    @Test fun liveMessagesDedupAndRaiseQuestion() = runTest {
        val gw = FakeGateway()
        val c = controller(gw)
        c.applyEvent("subagent.start", json("""{"subagent_id":"sa1"}"""))
        val payload = json("""{"subagent_id":"sa1","kind":"question","question_id":"q2","message_id":"m1","text":"Proceed?"}""")
        c.applyEvent("subagent.message", payload)
        c.applyEvent("subagent.message", payload)
        val s = c.state.value
        assertEquals(1, s.liveMessages.size)
        assertEquals(AgentThreadState.NeedsYou, s.thread("sa1")!!.state)
        assertEquals("q2", s.thread("sa1")!!.pendingQuestion?.questionId)
    }

    @Test fun continueDispatchesAFinishedThread() = runTest {
        val gw = FakeGateway()
        val c = controller(gw)
        c.rememberFinished("sa1", "Goal", "completed", 2, 3.0, "Done", null)
        assertEquals(AgentThreadState.Done, c.state.value.thread("sa1")!!.state)
        c.continueThread("sa1", "one more")
        val t = c.state.value.thread("sa1")!!
        assertEquals(AgentThreadState.Running, t.state)
        assertEquals("d2", t.delegationId)
        assertNull(t.summary)
    }

    @Test fun kanbanSortsByStatusThenNewest() {
        val rows = listOf(
            KanbanThread("a", "b", "A", KanbanThreadStatus.Done, updatedAt = 5),
            KanbanThread("c", "b", "C", KanbanThreadStatus.Queued, updatedAt = 1),
            KanbanThread("d", "b", "D", KanbanThreadStatus.Running, updatedAt = 1),
            KanbanThread("e", "b", "E", KanbanThreadStatus.Running, updatedAt = 9),
        )
        assertEquals(listOf("e", "d", "c", "a"), AgentThreadsController.sortKanban(rows).map { it.taskId })
    }
}
