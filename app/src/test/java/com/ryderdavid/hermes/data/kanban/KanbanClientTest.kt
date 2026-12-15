package com.ryderdavid.hermes.data.kanban

import com.ryderdavid.hermes.core.json.HermesJson
import com.ryderdavid.hermes.core.json.obj
import com.ryderdavid.hermes.core.json.str
import com.ryderdavid.hermes.data.kanban.KanbanFixtures.json
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** The stock Kanban plugin's REST, read from replies captured on a live stock gateway. */
class KanbanClientTest {
    private lateinit var server: MockWebServer
    private lateinit var client: KanbanClient

    @Before fun start() {
        server = MockWebServer()
        server.start()
        client = KanbanClient(KanbanFixtures.dashboard(server))
    }

    @After fun stop() = server.shutdown()

    @Test fun boardsAndTheirProjects() = runBlocking {
        server.enqueue(json("boards.json"))
        val boards = client.boards()
        assertEquals("/api/plugins/kanban/boards", server.takeRequest().path)
        assertEquals("default", boards.current)
        val trial = boards.boards.single { it.slug == "ext-trial" }
        assertEquals("Ext trial (scratch)", trial.name)
        assertEquals("/work/ext-trial", trial.defaultWorkdir)
        assertNull(trial.projectId)
        assertEquals(3, trial.total)
    }

    @Test fun aBoardWithARunningCard() = runBlocking {
        server.enqueue(json("board.json"))
        val board = client.board("ext-trial")
        assertEquals("/api/plugins/kanban/board?board=ext-trial", server.takeRequest().path)
        assertEquals(31, board.latestEventId)
        assertEquals(listOf("t_c78504ba"), board.column(KanbanColumn.InProgress).map { it.id })
        assertEquals(listOf("t_418eb331"), board.column(KanbanColumn.Blocked).map { it.id })
        assertEquals(listOf("t_af5870a6", "t_57965d31"), board.column(KanbanColumn.Done).map { it.id })
        val running = board.tasks.first { it.id == "t_c78504ba" }
        assertTrue(running.running)
        assertEquals(4L, running.currentRunId)
        assertEquals(1797198269L, running.currentRunStartedAt)
        assertEquals("default", running.assignee)
        val blocked = board.tasks.first { it.id == "t_418eb331" }
        assertEquals("need staging hostname", blocked.latestSummary)
        assertEquals("needs_input", blocked.blockKind)
        assertEquals("beads-bridge:ext-trial-wui", blocked.idempotencyKey)
    }

    @Test fun aCardWithItsRunsAndComments() = runBlocking {
        server.enqueue(json("task-done.json"))
        val done = client.task("ext-trial", "t_af5870a6")
        assertEquals("/api/plugins/kanban/tasks/t_af5870a6?board=ext-trial", server.takeRequest().path)
        assertEquals("done", done.task.status)
        val run = done.runs.single()
        assertEquals(2L, run.id)
        assertEquals("completed", run.outcome)
        assertEquals("dd7c072", run.commit)
        assertEquals(listOf("hello.txt"), run.changedFiles)
        assertFalse(run.active)
        assertNull(done.activeRun)
        assertEquals("completed", done.events.first { it.kind == "completed" }.kind)
        assertTrue(done.task.body!!.contains("Linked bead: ext-trial-1lq"))

        server.enqueue(json("task-running.json"))
        val running = client.task("ext-trial", "t_c78504ba")
        assertEquals(4L, running.activeRun?.id)

        server.enqueue(json("task-after-stop.json"))
        val stopped = client.task("ext-trial", "t_c78504ba")
        assertEquals("ready", stopped.task.status)
        assertNull(stopped.activeRun)
        assertEquals("manual_reclaim: Stopped from the Hermes app", stopped.runs.single().error)
        assertEquals("owner", stopped.comments.single().author)
    }

    @Test fun theWorkerLogAndALogThatDoesNotExist() = runBlocking {
        server.enqueue(json("log-done.json"))
        val log = client.log("ext-trial", "t_af5870a6")
        assertEquals("/api/plugins/kanban/tasks/t_af5870a6/log?board=ext-trial&tail=65536", server.takeRequest().path)
        assertTrue(log.exists)
        assertTrue(log.content.contains("[kanban-worker-exit] rc=0"))
        server.enqueue(MockResponse().setResponseCode(404).setBody("""{"detail":"task t_x not found"}"""))
        assertEquals(KanbanLog.NONE, client.log("ext-trial", "t_x"))
    }

    @Test fun oneRunAndTheActiveWorkers() = runBlocking {
        server.enqueue(json("run.json"))
        val run = client.run("ext-trial", 2)
        assertEquals("/api/plugins/kanban/runs/2?board=ext-trial", server.takeRequest().path)
        assertEquals("done", run.status)
        server.enqueue(json("workers-active.json"))
        val workers = client.activeWorkers("ext-trial")
        assertEquals("/api/plugins/kanban/workers/active?board=ext-trial", server.takeRequest().path)
        val w = workers.getValue("t_c78504ba")
        assertEquals(4L, w.runId)
        assertEquals("default", w.profile)
        assertEquals(1797198276L, w.lastHeartbeatAt)
    }

    @Test fun createCommentAndStopSendWhatThePluginExpects() = runBlocking {
        server.enqueue(MockResponse().setBody(KanbanFixtures.text("task-running.json").let { full ->
            // POST /tasks answers {"task": {...}} (plus an optional "warning").
            val task = HermesJson.parseToJsonElement(full).obj!!["task"]
            """{"task": $task}"""
        }))
        assertEquals("t_c78504ba", client.createTask("ext-trial", "App trial: slow card", "Run sleep 50", assignee = "default"))
        val create = server.takeRequest()
        assertEquals("POST", create.method)
        assertEquals("/api/plugins/kanban/tasks?board=ext-trial", create.path)
        val body = HermesJson.parseToJsonElement(create.body.readUtf8()).obj!!
        assertEquals("App trial: slow card", body.str("title"))
        assertEquals("Run sleep 50", body.str("body"))
        assertEquals("default", body.str("assignee"))

        server.enqueue(json("comment.json"))
        client.comment("ext-trial", "t_c78504ba", "please also mention banana")
        val comment = server.takeRequest()
        assertEquals("/api/plugins/kanban/tasks/t_c78504ba/comments?board=ext-trial", comment.path)
        assertEquals(JsonPrimitive("please also mention banana"), HermesJson.parseToJsonElement(comment.body.readUtf8()).obj!!["body"]!!.jsonPrimitive)

        server.enqueue(json("terminate.json"))
        client.terminateRun("ext-trial", 4, KanbanCardController.STOP_REASON)
        val stop = server.takeRequest()
        assertEquals("/api/plugins/kanban/runs/4/terminate?board=ext-trial", stop.path)
        assertEquals("Stopped from the Hermes app", HermesJson.parseToJsonElement(stop.body.readUtf8()).obj!!.str("reason"))
    }

    private fun taskReply() = MockResponse().setBody(KanbanFixtures.text("task-running.json").let { full ->
        """{"task": ${HermesJson.parseToJsonElement(full).obj!!["task"]}}"""
    })

    @Test fun aGoalModeCardCarriesItsSkillsAndWorkspace() = runBlocking {
        server.enqueue(taskReply())
        client.createTask(
            "hermes-android", "Bead id in the header", "[autopilot] ...",
            goalMode = true, skills = listOf("superpowers:brainstorming", "dev-loop:app-worker"), workspaceKind = "dir",
            workspacePath = "/Users/me/Code/hermes-app",
        )
        val body = HermesJson.parseToJsonElement(server.takeRequest().body.readUtf8()).obj!!
        assertEquals("true", body["goal_mode"]!!.jsonPrimitive.content)
        assertEquals("/Users/me/Code/hermes-app", body.str("workspace_path"))
        assertEquals(
            listOf("superpowers:brainstorming", "dev-loop:app-worker"),
            (body["skills"] as kotlinx.serialization.json.JsonArray).map { it.jsonPrimitive.content },
        )
        assertEquals("dir", body.str("workspace_kind"))
    }

    @Test fun aPlainCardSendsNoGoalFields() = runBlocking {
        server.enqueue(taskReply())
        client.createTask("ext-trial", "Plain", null)
        val body = HermesJson.parseToJsonElement(server.takeRequest().body.readUtf8()).obj!!
        assertNull(body["goal_mode"])
        assertNull(body["skills"])
        assertNull(body["workspace_kind"])
        assertNull(body["workspace_path"])
    }

    @Test fun setStatusPatchesTheCard() = runBlocking {
        server.enqueue(taskReply())
        client.setStatus("ext-trial", "t_c78504ba", "blocked", blockReason = "Stopped from the chat")
        val patch = server.takeRequest()
        assertEquals("PATCH", patch.method)
        assertEquals("/api/plugins/kanban/tasks/t_c78504ba?board=ext-trial", patch.path)
        val body = HermesJson.parseToJsonElement(patch.body.readUtf8()).obj!!
        assertEquals("blocked", body.str("status"))
        assertEquals("Stopped from the chat", body.str("block_reason"))
    }

    @Test fun updateTaskPatchesTheCard() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"task": null}"""))
        client.updateTask("ext-trial", "t_c78504ba", KanbanTaskUpdate(status = "ready", modelOverride = "claude-opus-5-5", providerOverride = "anthropic"))
        val patch = server.takeRequest()
        assertEquals("PATCH", patch.method)
        assertEquals("/api/plugins/kanban/tasks/t_c78504ba?board=ext-trial", patch.path)
        val body = HermesJson.parseToJsonElement(patch.body.readUtf8()).obj!!
        assertEquals("ready", body.str("status"))
        assertEquals("claude-opus-5-5", body.str("model_override"))
        assertEquals("anthropic", body.str("provider_override"))

        server.enqueue(MockResponse().setBody("""{"task": null}"""))
        client.updateTask("ext-trial", "t_c78504ba", KanbanTaskUpdate(status = "archived"))
        val close = HermesJson.parseToJsonElement(server.takeRequest().body.readUtf8()).obj!!
        assertEquals(setOf("status"), close.keys)
    }

    @Test fun aRunCarriesItsOfferAndCalls() {
        val run = KanbanRun.parse(
            HermesJson.parseToJsonElement(
                """{"id": 7, "metadata": {"offer": "off_abc", "version": "3.0.0-compose.83", "calls": ["Chip after the title", "Hidden without a bead"]}}""",
            ).obj!!,
        )!!
        assertEquals("off_abc", run.offerId)
        assertEquals("3.0.0-compose.83", run.version)
        assertEquals(listOf("Chip after the title", "Hidden without a bead"), run.calls)
    }

    @Test fun theEventFramesParse() {
        val history = KanbanEventsFrame.parse(HermesJson.parseToJsonElement(KanbanFixtures.text("events-history-frame.json")).obj!!)
        assertEquals(24, history.cursor)
        assertEquals("created", history.events.first().kind)
        assertEquals("blocked", history.events.first { it.id == 23L }.kind)
        assertEquals("need staging hostname", history.events.first { it.id == 23L }.payload?.str("reason"))
        val live = HermesJson.parseToJsonElement(KanbanFixtures.text("events-live-frames.json")) as kotlinx.serialization.json.JsonArray
        val frames = live.map { KanbanEventsFrame.parse(it.obj!!) }
        assertEquals(listOf(25L, 28L, 29L, 30L, 31L, 32L, 33L, 34L), frames.map { it.cursor })
        assertEquals(listOf("commented"), frames[5].events.map { it.kind })
        assertEquals(4L, frames[1].events.first().runId)
    }
}
