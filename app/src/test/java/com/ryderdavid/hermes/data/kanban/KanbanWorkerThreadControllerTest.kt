package com.ryderdavid.hermes.data.kanban

import com.ryderdavid.hermes.core.model.PendingRequest
import com.ryderdavid.hermes.core.model.ToolActivity
import com.ryderdavid.hermes.core.model.ToolState
import com.ryderdavid.hermes.data.chat.Attachment
import com.ryderdavid.hermes.data.chat.ChatEvent
import com.ryderdavid.hermes.data.chat.ChatTransport
import com.ryderdavid.hermes.data.chat.RequestAnswer
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class KanbanWorkerThreadControllerTest {

    private class FakeTransport : ChatTransport {
        val flow = MutableSharedFlow<ChatEvent>(extraBufferCapacity = 32)
        var boundSessionId: String? = null
        val steered = mutableListOf<String>()
        var steerResult = true

        override suspend fun bind(storedSessionId: String?, model: String?, projectId: String?): String? {
            boundSessionId = storedSessionId
            return storedSessionId
        }

        override suspend fun send(text: String, history: List<Pair<String, String>>, attachments: List<Attachment>, model: String?) = Unit
        override suspend fun interrupt() = Unit
        override suspend fun steer(text: String): Boolean {
            steered += text
            return steerResult
        }

        override suspend fun answer(request: PendingRequest, answer: RequestAnswer) = Unit
        override suspend fun setModel(provider: String?, model: String) = Unit
        override fun events(): Flow<ChatEvent> = flow
        override fun close() = Unit
    }

    private class FakeKanbanSource(var detail: KanbanTaskDetail) : KanbanSource {
        var terminatedRunId: Long? = null
        override suspend fun boards() = KanbanBoards(emptyList(), null)
        override suspend fun board(board: String) = KanbanBoardSnapshot(emptyList(), 0, null)
        override suspend fun task(board: String, taskId: String) = detail
        override suspend fun log(board: String, taskId: String, tailBytes: Int) = KanbanLog.NONE
        override suspend fun run(board: String, runId: Long) = detail.runs.first()
        override suspend fun activeWorkers(board: String) = emptyMap<String, KanbanWorker>()
        override suspend fun createTask(board: String, title: String, body: String?, assignee: String?, priority: Int, parents: List<String>) = "t_new"
        override suspend fun comment(board: String, taskId: String, body: String) = Unit
        override suspend fun terminateRun(board: String, runId: Long, reason: String?) {
            terminatedRunId = runId
            detail = detail.copy(task = detail.task.copy(status = "ready"))
        }
    }

    @Test
    fun `activeSessionId extracts newest owner_admitted for current run`() {
        val task = KanbanTask(id = "t_1", title = "Work", status = "running", currentRunId = 5)
        val detail = KanbanTaskDetail(
            task = task,
            comments = emptyList(),
            events = listOf(
                KanbanEvent(1, "t_1", 4, "owner_admitted", buildJsonObject { put("session_id", "old-run-session") }, 100),
                KanbanEvent(2, "t_1", 5, "owner_admitted", buildJsonObject { put("session_id", "run-5-first") }, 101),
                KanbanEvent(3, "t_1", 5, "owner_admitted", buildJsonObject { put("session_id", "run-5-latest") }, 102),
                KanbanEvent(4, "t_1", 5, "heartbeat", buildJsonObject { put("note", "Running unit tests") }, 103),
            ),
            runs = listOf(KanbanRun(5, "t_1", "default", "running", null, null, null, 100, null, 123, 103, null)),
        )

        assertEquals("run-5-latest", detail.activeSessionId)
        assertEquals("Running unit tests", detail.latestActivity)
    }

    @Test
    fun `activeSessionId is null when no owner_admitted exists for current run`() {
        val task = KanbanTask(id = "t_1", title = "Work", status = "running", currentRunId = 6, latestSummary = "Fallback summary")
        val detail = KanbanTaskDetail(
            task = task,
            comments = emptyList(),
            events = listOf(
                KanbanEvent(1, "t_1", 5, "owner_admitted", buildJsonObject { put("session_id", "old-session") }, 100),
            ),
            runs = emptyList(),
        )

        assertNull(detail.activeSessionId)
        assertEquals("Fallback summary", detail.latestActivity)
    }

    @Test
    fun `controller attaches to worker session, streams events, and dispatches mid-turn steer`() = runTest {
        val task = KanbanTask(id = "t_1", title = "Live Task", status = "running", assignee = "default", currentRunId = 5)
        val detail = KanbanTaskDetail(
            task = task,
            comments = emptyList(),
            events = listOf(
                KanbanEvent(10, "t_1", 5, "owner_admitted", buildJsonObject { put("session_id", "sess-live-5") }, 100),
            ),
            runs = listOf(KanbanRun(5, "t_1", "default", "running", null, null, null, 100, null, 123, 100, null)),
        )
        val source = FakeKanbanSource(detail)
        val transport = FakeTransport()
        val controller = KanbanWorkerThreadController(
            source = source,
            events = { _, _ -> emptyFlow() },
            transportFactory = { transport },
            board = "hermes-android",
            taskId = "t_1",
            scope = this,
            clock = { 1234L },
        )

        controller.refresh()
        runCurrent()

        assertEquals("sess-live-5", transport.boundSessionId)
        assertTrue(controller.state.value.attached)

        transport.flow.emit(ChatEvent.MessageStart)
        transport.flow.emit(ChatEvent.TextDelta("Checking "))
        transport.flow.emit(ChatEvent.TextDelta("files..."))
        transport.flow.emit(ChatEvent.ToolStarted(ToolActivity(id = "tc1", name = "read_file", purpose = "Read file")))
        transport.flow.emit(ChatEvent.ToolFinished(id = "tc1", summary = "OK", error = null, durationSeconds = 0.2))
        runCurrent()

        val items = controller.state.value.items
        assertEquals(2, items.size)
        assertEquals("Checking files...", (items[0] as WorkerThreadItem.Assistant).text)
        val tool = (items[1] as WorkerThreadItem.Tools).tools.single()
        assertEquals(ToolState.Done, tool.state)

        val queued = controller.steer("Skip the lint step for now")
        assertTrue(queued)
        assertEquals(listOf("Skip the lint step for now"), transport.steered)
        assertEquals(KanbanWorkerThreadController.STEER_QUEUED_SNACKBAR, controller.state.value.snackbarMessage)
        assertTrue(controller.state.value.items.last() is WorkerThreadItem.Steer)

        // When worker finishes, steering is disabled.
        source.detail = detail.copy(task = task.copy(status = "done"))
        controller.refresh()
        assertFalse(controller.state.value.running)
        assertEquals("done", controller.state.value.terminalStatus)
        assertFalse(controller.steer("Too late"))

        controller.close()
    }
}
