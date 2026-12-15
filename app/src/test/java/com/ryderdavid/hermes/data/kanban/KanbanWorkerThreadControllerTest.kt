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
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class KanbanWorkerThreadControllerTest {

    private class FakeTransport : ChatTransport {
        val flow = MutableSharedFlow<ChatEvent>(extraBufferCapacity = 32)
        val boundSessions = mutableListOf<String?>()
        var boundSessionId: String? = null
        var bindError: Throwable? = null
        val steered = mutableListOf<String>()
        var steerResult = true
        var steerError: Throwable? = null
        var closed = false

        override suspend fun bind(storedSessionId: String?, model: String?, projectId: String?): String? {
            bindError?.let { throw it }
            boundSessionId = storedSessionId
            boundSessions += storedSessionId
            return storedSessionId
        }

        override suspend fun send(text: String, history: List<Pair<String, String>>, attachments: List<Attachment>, model: String?) = Unit
        override suspend fun interrupt() = Unit
        override suspend fun steer(text: String): Boolean {
            steerError?.let { throw it }
            steered += text
            return steerResult
        }

        override suspend fun answer(request: PendingRequest, answer: RequestAnswer) = Unit
        override suspend fun setModel(provider: String?, model: String) = Unit
        override fun events(): Flow<ChatEvent> = flow
        override fun close() {
            closed = true
        }
    }

    private class FakeKanbanSource(var detail: KanbanTaskDetail) : KanbanSource {
        var taskCalls = 0
        var taskError: Throwable? = null
        var terminatedRunId: Long? = null
        var terminatedReason: String? = null
        var terminateError: Throwable? = null
        val comments = mutableListOf<String>()

        override suspend fun boards() = KanbanBoards(emptyList(), null)
        override suspend fun board(board: String) = KanbanBoardSnapshot(emptyList(), 0, null)
        override suspend fun task(board: String, taskId: String): KanbanTaskDetail {
            taskCalls++
            taskError?.let { throw it }
            return detail
        }
        override suspend fun log(board: String, taskId: String, tailBytes: Int) = KanbanLog.NONE
        override suspend fun run(board: String, runId: Long) = detail.runs.first()
        override suspend fun activeWorkers(board: String) = emptyMap<String, KanbanWorker>()
        override suspend fun createTask(board: String, title: String, body: String?, assignee: String?, priority: Int, parents: List<String>, goalMode: Boolean, skills: List<String>, workspaceKind: String?, workspacePath: String?) = "t_new"
        override suspend fun comment(board: String, taskId: String, body: String) {
            comments += body
        }
        override suspend fun terminateRun(board: String, runId: Long, reason: String?) {
            terminateError?.let { throw it }
            terminatedRunId = runId
            terminatedReason = reason
            detail = detail.copy(task = detail.task.copy(status = "ready"))
        }
    }

    private fun runningDetail(
        runId: Long = 5,
        sessionId: String? = "sess-live-5",
        status: String = "running",
    ): KanbanTaskDetail {
        val task = KanbanTask(id = "t_1", title = "Live Task", status = status, assignee = "default", currentRunId = runId)
        val events = buildList {
            if (sessionId != null) {
                add(KanbanEvent(10, "t_1", runId, "owner_admitted", buildJsonObject { put("session_id", sessionId) }, 100))
            }
        }
        val runs = listOf(KanbanRun(runId, "t_1", "default", status, null, null, null, 100, null, 123, 100, null))
        return KanbanTaskDetail(task = task, comments = emptyList(), events = events, runs = runs)
    }

    // -------------------------------------------------------------------------
    // Model parsing & derived properties
    // -------------------------------------------------------------------------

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
    fun `activeSessionId and latestActivity fall back to activeRun when currentRunId is null`() {
        val task = KanbanTask(id = "t_1", title = "Work", status = "running", currentRunId = null, latestSummary = "Summary")
        val detail = KanbanTaskDetail(
            task = task,
            comments = emptyList(),
            events = listOf(
                KanbanEvent(1, "t_1", 7, "owner_admitted", buildJsonObject { put("session_id", "sess-7") }, 100),
                KanbanEvent(2, "t_1", 7, "heartbeat", buildJsonObject { put("note", "First note") }, 101),
                KanbanEvent(3, "t_1", 7, "heartbeat", buildJsonObject {}, 102),
                KanbanEvent(4, "t_1", 7, "heartbeat", buildJsonObject { put("note", "Latest note") }, 103),
            ),
            runs = listOf(KanbanRun(7, "t_1", "default", "running", null, null, null, 100, null, 123, 103, null)),
        )

        assertEquals("sess-7", detail.activeSessionId)
        assertEquals("Latest note", detail.latestActivity)
    }

    @Test
    fun `KanbanEvent and KanbanWorker parse session_id and note fields`() {
        val evJson = buildJsonObject {
            put("id", 42)
            put("task_id", "t_1")
            put("run_id", 9)
            put("kind", "owner_admitted")
            put("payload", buildJsonObject {
                put("session_id", "sess-42")
                put("note", "Admitted")
            })
            put("created_at", 1000)
        }
        val ev = KanbanEvent.parse(evJson)
        assertNotNull(ev)
        assertEquals("sess-42", ev!!.sessionId)
        assertEquals("Admitted", ev.note)

        val workerWithSession = KanbanWorker.parse(
            buildJsonObject {
                put("run_id", 9)
                put("task_id", "t_1")
                put("profile", "default")
                put("worker_pid", 999)
                put("started_at", 1000)
                put("last_heartbeat_at", 1050)
                put("session_id", "sess-worker-9")
            },
        )
        assertNotNull(workerWithSession)
        assertEquals("sess-worker-9", workerWithSession!!.sessionId)

        val workerWithoutSession = KanbanWorker.parse(
            buildJsonObject {
                put("run_id", 10)
                put("task_id", "t_2")
            },
        )
        assertNotNull(workerWithoutSession)
        assertNull(workerWithoutSession!!.sessionId)
    }

    // -------------------------------------------------------------------------
    // Live event streaming
    // -------------------------------------------------------------------------

    @Test
    fun `controller attaches to worker session, streams events, and dispatches mid-turn steer`() = runTest {
        val detail = runningDetail()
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
        val steerItem = controller.state.value.items.last() as WorkerThreadItem.Steer
        assertEquals("Skip the lint step for now", steerItem.text)
        assertEquals(1234L, steerItem.timestampMs)

        // When worker finishes, steering is disabled.
        source.detail = detail.copy(task = detail.task.copy(status = "done"))
        controller.refresh()
        assertFalse(controller.state.value.running)
        assertEquals("done", controller.state.value.terminalStatus)
        assertFalse(controller.steer("Too late"))

        controller.close()
        assertTrue(transport.closed)
    }

    @Test
    fun `streaming handles MessageStart dedup, Interim, MessageComplete, ToolUpdated, ToolFinished error, Status, Notice, TurnError, TurnEnd`() = runTest {
        val source = FakeKanbanSource(runningDetail())
        val transport = FakeTransport()
        val controller = KanbanWorkerThreadController(
            source = source,
            events = { _, _ -> emptyFlow() },
            transportFactory = { transport },
            board = "hermes-android",
            taskId = "t_1",
            scope = this,
        )

        controller.refresh()
        runCurrent()

        // Duplicate MessageStart does not add a second item; Interim with blank text drops empty streaming item
        transport.flow.emit(ChatEvent.MessageStart)
        transport.flow.emit(ChatEvent.MessageStart)
        runCurrent()
        assertEquals(1, controller.state.value.items.size)
        assertTrue((controller.state.value.items[0] as WorkerThreadItem.Assistant).streaming)

        transport.flow.emit(ChatEvent.Interim("   "))
        runCurrent()
        assertTrue(controller.state.value.items.isEmpty())

        // Interim with text when not streaming appends finalized Assistant item
        transport.flow.emit(ChatEvent.Interim("Interim thought"))
        runCurrent()
        val interimItem = controller.state.value.items.single() as WorkerThreadItem.Assistant
        assertEquals("Interim thought", interimItem.text)
        assertFalse(interimItem.streaming)

        // TextDelta without MessageStart starts streaming; MessageComplete finalizes & clears statusLine
        transport.flow.emit(ChatEvent.Status("Thinking..."))
        transport.flow.emit(ChatEvent.TextDelta("Hello"))
        runCurrent()
        assertEquals("Thinking...", controller.state.value.statusLine)
        assertTrue((controller.state.value.items.last() as WorkerThreadItem.Assistant).streaming)

        transport.flow.emit(ChatEvent.MessageComplete("Hello world"))
        runCurrent()
        val completed = controller.state.value.items.last() as WorkerThreadItem.Assistant
        assertEquals("Hello world", completed.text)
        assertFalse(completed.streaming)
        assertNull(controller.state.value.statusLine)

        // Consecutive tools group together; ToolUpdated updates preview/purpose; ToolFinished with error marks Failed
        transport.flow.emit(ChatEvent.ToolStarted(ToolActivity(id = "t1", name = "terminal", purpose = "Run tests")))
        transport.flow.emit(ChatEvent.ToolStarted(ToolActivity(id = "t2", name = "patch", purpose = "Edit file")))
        transport.flow.emit(ChatEvent.ToolUpdated(id = "t1", preview = "Running...", purpose = null))
        transport.flow.emit(ChatEvent.ToolFinished(id = "t1", summary = null, error = "exit 1", durationSeconds = 1.5))
        runCurrent()

        val toolsGroup = controller.state.value.items.last() as WorkerThreadItem.Tools
        assertEquals(2, toolsGroup.tools.size)
        val t1 = toolsGroup.tools[0]
        assertEquals("Running...", t1.preview)
        assertEquals("Run tests", t1.purpose)
        assertEquals("exit 1", t1.error)
        assertEquals(1.5, t1.durationSeconds!!, 0.001)
        assertEquals(ToolState.Failed, t1.state)

        // Notice, TurnError, Status, TurnEnd
        transport.flow.emit(ChatEvent.Notice("Info note", isError = false))
        transport.flow.emit(ChatEvent.Status("Working"))
        transport.flow.emit(ChatEvent.TurnError("Connection lost"))
        runCurrent()

        assertNull(controller.state.value.statusLine)
        val items = controller.state.value.items
        val infoNotice = items[items.size - 2] as WorkerThreadItem.Notice
        assertEquals("Info note", infoNotice.text)
        assertFalse(infoNotice.isError)
        val errNotice = items.last() as WorkerThreadItem.Notice
        assertEquals("Connection lost", errNotice.text)
        assertTrue(errNotice.isError)

        transport.flow.emit(ChatEvent.Status("Finishing"))
        runCurrent()
        assertEquals("Finishing", controller.state.value.statusLine)
        transport.flow.emit(ChatEvent.TurnEnd)
        runCurrent()
        assertNull(controller.state.value.statusLine)

        controller.close()
    }

    // -------------------------------------------------------------------------
    // Session binding, initialSessionId, and error states
    // -------------------------------------------------------------------------

    @Test
    fun `initialSessionId takes precedence and refresh does not rebind same session`() = runTest {
        val source = FakeKanbanSource(runningDetail(sessionId = "sess-from-detail"))
        val transport = FakeTransport()
        val controller = KanbanWorkerThreadController(
            source = source,
            events = { _, _ -> emptyFlow() },
            transportFactory = { transport },
            board = "hermes-android",
            taskId = "t_1",
            initialSessionId = "sess-initial",
            scope = this,
        )

        controller.refresh()
        controller.refresh()
        runCurrent()

        assertEquals(listOf("sess-initial"), transport.boundSessions)
        assertEquals("sess-initial", controller.state.value.sessionId)
        assertTrue(controller.state.value.attached)

        controller.close()
    }

    @Test
    fun `refresh error sets error state and clears on recovery`() = runTest {
        val source = FakeKanbanSource(runningDetail())
        source.taskError = IOException("network down")
        val controller = KanbanWorkerThreadController(
            source = source,
            events = { _, _ -> emptyFlow() },
            transportFactory = { null },
            board = "hermes-android",
            taskId = "t_1",
            scope = this,
        )

        controller.refresh()
        assertFalse(controller.state.value.loading)
        assertNotNull(controller.state.value.error)

        source.taskError = null
        controller.refresh()
        assertNull(controller.state.value.error)
        assertNotNull(controller.state.value.detail)
        assertFalse(controller.state.value.attached)

        controller.close()
    }

    @Test
    fun `attach failure sets attached false and surfaces snackbar`() = runTest {
        val source = FakeKanbanSource(runningDetail())
        val transport = FakeTransport().apply { bindError = IOException("ws refused") }
        val controller = KanbanWorkerThreadController(
            source = source,
            events = { _, _ -> emptyFlow() },
            transportFactory = { transport },
            board = "hermes-android",
            taskId = "t_1",
            scope = this,
        )

        controller.refresh()
        runCurrent()

        assertFalse(controller.state.value.attached)
        assertTrue(controller.state.value.snackbarMessage!!.startsWith("Couldn't attach live stream:"))

        controller.clearSnackbar()
        assertNull(controller.state.value.snackbarMessage)

        controller.close()
    }

    // -------------------------------------------------------------------------
    // Mid-turn steer edge cases & fallback
    // -------------------------------------------------------------------------

    @Test
    fun `steer ignores blank text, handles rejection and exception, and falls back to comment when unattached`() = runTest {
        val source = FakeKanbanSource(runningDetail())
        val transport = FakeTransport()
        val controller = KanbanWorkerThreadController(
            source = source,
            events = { _, _ -> emptyFlow() },
            transportFactory = { transport },
            board = "hermes-android",
            taskId = "t_1",
            scope = this,
            clock = { 5000L },
        )

        controller.refresh()
        runCurrent()

        // Blank text rejected immediately
        assertFalse(controller.steer("   "))
        assertTrue(transport.steered.isEmpty())

        // Transport rejects steer
        transport.steerResult = false
        assertFalse(controller.steer("  Try again  "))
        assertEquals(listOf("Try again"), transport.steered)
        assertTrue(controller.state.value.items.isEmpty())
        assertTrue(controller.state.value.snackbarMessage!!.contains("rejected"))
        assertFalse(controller.state.value.steering)

        // Transport throws
        transport.steerError = IOException("timeout")
        assertFalse(controller.steer("Retry"))
        assertTrue(controller.state.value.snackbarMessage!!.startsWith("Couldn't send steer:"))
        assertFalse(controller.state.value.steering)

        controller.close()

        // Fallback to Kanban comment when no transport is available
        val unattachedController = KanbanWorkerThreadController(
            source = source,
            events = { _, _ -> emptyFlow() },
            transportFactory = { null },
            board = "hermes-android",
            taskId = "t_1",
            scope = this,
            clock = { 6000L },
        )
        unattachedController.refresh()
        assertTrue(unattachedController.steer("  Leave a comment  "))
        assertEquals(listOf("Leave a comment"), source.comments)
        val steerItem = unattachedController.state.value.items.single() as WorkerThreadItem.Steer
        assertEquals("Leave a comment", steerItem.text)
        assertEquals(6000L, steerItem.timestampMs)
        assertEquals(KanbanWorkerThreadController.STEER_QUEUED_SNACKBAR, unattachedController.state.value.snackbarMessage)

        unattachedController.close()
    }

    // -------------------------------------------------------------------------
    // Stop worker run
    // -------------------------------------------------------------------------

    @Test
    fun `stop terminates active run, handles missing run, and surfaces errors`() = runTest {
        val source = FakeKanbanSource(runningDetail(runId = 5))
        val controller = KanbanWorkerThreadController(
            source = source,
            events = { _, _ -> emptyFlow() },
            transportFactory = { null },
            board = "hermes-android",
            taskId = "t_1",
            scope = this,
        )

        controller.refresh()

        // Error during terminateRun
        source.terminateError = IOException("boom")
        assertFalse(controller.stop())
        assertTrue(controller.state.value.snackbarMessage!!.startsWith("Couldn't stop the run:"))
        assertFalse(controller.state.value.stopping)

        // Successful terminateRun
        source.terminateError = null
        assertTrue(controller.stop())
        assertEquals(5L, source.terminatedRunId)
        assertEquals(KanbanCardController.STOP_REASON, source.terminatedReason)
        assertFalse(controller.state.value.stopping)
        assertEquals("ready", controller.state.value.detail?.task?.status)

        // No active run left
        source.detail = source.detail.copy(runs = emptyList(), task = source.detail.task.copy(currentRunId = null))
        controller.refresh()
        assertFalse(controller.stop())
        assertEquals("This card has no running worker.", controller.state.value.snackbarMessage)

        controller.close()
    }

    // -------------------------------------------------------------------------
    // Live Kanban events & reconnect polling
    // -------------------------------------------------------------------------

    @Test
    fun `live Kanban events debounce refresh for matching task and poll on disconnect until reconnect`() = runTest {
        val source = FakeKanbanSource(runningDetail())
        val liveFlow = MutableSharedFlow<KanbanLive>(extraBufferCapacity = 16)
        val controller = KanbanWorkerThreadController(
            source = source,
            events = { _, _ -> liveFlow },
            transportFactory = { null },
            board = "hermes-android",
            taskId = "t_1",
            scope = this,
            pollMs = 1_000,
            debounceMs = 200,
        )

        controller.refresh()
        controller.setVisible(true)
        runCurrent()
        assertEquals(1, source.taskCalls)

        // Event for another task does not trigger refresh
        liveFlow.emit(
            KanbanLive.Events(
                KanbanEventsFrame(
                    events = listOf(KanbanEvent(11, "t_other", 1, "heartbeat", null, 200)),
                    cursor = 11,
                ),
            ),
        )
        advanceTimeBy(300)
        runCurrent()
        assertEquals(1, source.taskCalls)

        // Event for matching task triggers debounced refresh
        liveFlow.emit(
            KanbanLive.Events(
                KanbanEventsFrame(
                    events = listOf(KanbanEvent(12, "t_1", 5, "heartbeat", null, 201)),
                    cursor = 12,
                ),
            ),
        )
        advanceTimeBy(250)
        runCurrent()
        assertEquals(2, source.taskCalls)

        // Disconnected starts polling every pollMs
        liveFlow.emit(KanbanLive.Disconnected)
        advanceTimeBy(1_050)
        runCurrent()
        assertEquals(3, source.taskCalls)

        // Connected cancels polling
        liveFlow.emit(KanbanLive.Connected)
        advanceTimeBy(2_500)
        runCurrent()
        assertEquals(3, source.taskCalls)

        controller.close()
    }
}
