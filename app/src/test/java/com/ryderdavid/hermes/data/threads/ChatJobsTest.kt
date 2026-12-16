package com.ryderdavid.hermes.data.threads

import com.ryderdavid.hermes.core.json.HermesJson
import com.ryderdavid.hermes.core.model.ToolActivity
import com.ryderdavid.hermes.core.model.ToolState
import com.ryderdavid.hermes.core.network.HttpException
import com.ryderdavid.hermes.data.chat.HistoryMapper
import com.ryderdavid.hermes.data.devloop.DevRequest
import com.ryderdavid.hermes.data.devloop.DevRequestCard
import com.ryderdavid.hermes.data.kanban.KanbanTask
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatJobsTest {
    private fun rows(s: String) = HermesJson.parseToJsonElement(s).jsonArray.map { it.jsonObject }

    /**
     * The owner chat local-2ca6bdf3… ('Add setting to hide navigation bar tab labels'), as stored:
     * each dev_request went through the `tool_call` wrapper; the tool row is named dev_request.
     * Message ids and results are the real rows 15113-15117 and 15344-15346 (bodies shortened).
     */
    private val ownerChat = rows(
        """[
          {"id":15112,"role":"user","content":"In settings related to appearance, I would like an option to hide the text legends"},
          {"id":15113,"role":"assistant","content":"","tool_calls":[{"id":"toolu_01R6X9MqP2NqXGbUhtGDcJ42","call_id":"toolu_01R6X9MqP2NqXGbUhtGDcJ42","type":"function","function":{"name":"tool_call","arguments":"{\"calls\": [{\"name\": \"dev_request\", \"arguments\": {\"reason\": \"App target\", \"items\": [{\"target\": \"app\", \"title\": \"Appearance: 'Show tab labels' switch for the bottom nav bar\", \"body\": \"...\"}]}}]}"}}]},
          {"id":15114,"role":"tool","tool_name":"dev_request","tool_call_id":"toolu_01R6X9MqP2NqXGbUhtGDcJ42","content":"{\"ok\": true, \"request_id\": \"req_79ca9a499a\", \"cards\": [{\"card\": \"t_e4e91285\", \"target\": \"app\", \"bead\": \"hermes-app-1vt\", \"bead_reused\": false}]}"},
          {"id":15115,"role":"assistant","content":"","tool_calls":[{"id":"toolu_ack","function":{"name":"mock_review_ack","arguments":"{}"}}]},
          {"id":15116,"role":"tool","tool_name":"mock_review_ack","tool_call_id":"toolu_ack","content":"{\"error\": \"round 1 has no submitted feedback to acknowledge\"}"},
          {"id":15117,"role":"assistant","content":"I've started the build: Kanban card t_e4e91285 on the hermes-android board, tracked as bead hermes-app-1vt."},
          {"id":15343,"role":"user","content":"Check feedback for mock review chat-pill-no-project-move-to"},
          {"id":15344,"role":"assistant","content":"","tool_calls":[{"id":"toolu_01BJoeUVEZW9oYNLGuds3wLm","call_id":"toolu_01BJoeUVEZW9oYNLGuds3wLm","type":"function","function":{"name":"tool_call","arguments":"{\"calls\": [{\"arguments\": {\"items\": [{\"body\": \"...\", \"target\": \"app\", \"title\": \"Chat pill: 'No project' line\"}], \"reason\": \"App target\"}, \"name\": \"dev_request\"}]}"}}]},
          {"id":15345,"role":"tool","tool_name":"dev_request","tool_call_id":"toolu_01BJoeUVEZW9oYNLGuds3wLm","content":"{\"ok\": true, \"request_id\": \"req_0e84f01e99\", \"cards\": [{\"card\": \"t_8586e37b\", \"target\": \"app\", \"bead\": \"hermes-app-req\", \"bead_reused\": false}]}"},
          {"id":15346,"role":"assistant","content":"I've started the approved \"No project\" + \"Move to project…\" change: Kanban card t_8586e37b."},
          {"id":15347,"role":"user","content":"Combine both into one build."},
          {"id":15694,"role":"assistant","content":"","tool_calls":[{"id":"toolu_ixf","function":{"name":"tool_call","arguments":"{\"calls\": [{\"name\": \"dev_request\", \"arguments\": {}}]}"}}]},
          {"id":15695,"role":"tool","tool_name":"dev_request","tool_call_id":"toolu_ixf","content":"{\"ok\": true, \"request_id\": \"req_3001ef8931\", \"cards\": [{\"card\": \"t_3c0f1993\", \"target\": \"app\", \"bead\": \"hermes-app-ixf\", \"bead_reused\": false}]}"},
          {"id":15696,"role":"assistant","content":"Now updating the watcher so it waits for all three cards.","tool_calls":[{"id":"toolu_pm","function":{"name":"process_manage","arguments":"{}"}}]},
          {"id":15697,"role":"tool","tool_name":"process_manage","tool_call_id":"toolu_pm","content":"{\"status\": \"already_exited\"}"},
          {"id":15699,"role":"assistant","content":"The first two cards have already merged into main.","tool_calls":[{"id":"toolu_t","function":{"name":"terminal","arguments":"{}"}}]},
          {"id":15700,"role":"tool","tool_name":"terminal","tool_call_id":"toolu_t","content":"{\"output\": \"Background process started\"}"},
          {"id":15701,"role":"assistant","content":"I've started the Kanban jobs card, t_3c0f1993 (bead hermes-app-ixf), on the hermes-android board."},
          {"id":15702,"role":"user","content":"Stop."}
        ]""",
    )

    @Test fun ownerChatsRealDevRequestRowsBecomeJobsUnderTheRepliesThatNameThem() {
        val jobs = ChatJobs.fromTranscript(HistoryMapper.map(ownerChat))
        assertEquals(
            listOf(
                ChatJob("t_e4e91285", "req_79ca9a499a", null, "hermes-app-1vt", "m-15117"),
                ChatJob("t_8586e37b", "req_0e84f01e99", null, "hermes-app-req", "m-15346"),
                // Not the interim "Now updating the watcher" right after the call: the reply naming the card.
                ChatJob("t_3c0f1993", "req_3001ef8931", null, "hermes-app-ixf", "m-15701"),
            ),
            jobs,
        )
    }

    @Test fun withNoReplyNamingTheCardTheTurnsLastReplyHoldsIt() {
        val items = HistoryMapper.map(
            rows(
                """[
                  {"id":1,"role":"user","content":"go"},
                  {"id":2,"role":"assistant","content":"","tool_calls":[{"id":"c1","function":{"name":"kanban_create","arguments":"{\"board\":\"b\"}"}}]},
                  {"id":3,"role":"tool","tool_call_id":"c1","content":"{\"ok\": true, \"task_id\": \"t_9\", \"gated\": false}"},
                  {"id":4,"role":"assistant","content":"Checking one thing.","tool_calls":[{"id":"c2","function":{"name":"terminal","arguments":"{}"}}]},
                  {"id":5,"role":"tool","tool_call_id":"c2","content":"ok"},
                  {"id":6,"role":"assistant","content":"Done: the card is on the board."},
                  {"id":7,"role":"user","content":"thanks"}
                ]""",
            ),
        )
        assertEquals(listOf(ChatJob("t_9", null, "b", null, "m-6")), ChatJobs.fromTranscript(items))
    }

    @Test fun aWrappedToolCallResultIsFoundInsideItsWrapper() {
        // A live tool.complete for the wrapper: the inner results sit in a list.
        val tool = ToolActivity(
            id = "c1", name = "tool_call", state = ToolState.Done,
            result = """{"results":[{"name":"dev_request","result":{"ok":true,"request_id":"req_3001ef8931","cards":[{"card":"t_3c0f1993","target":"app","bead":"hermes-app-ixf","board":"hermes-android"},{"card":"t_2","target":"skill","bead":null}]}}]}""",
        )
        assertEquals(
            listOf(
                ChatJob("t_3c0f1993", "req_3001ef8931", "hermes-android", "hermes-app-ixf", "r"),
                ChatJob("t_2", "req_3001ef8931", null, null, "r"),
            ),
            ChatJobs.fromTool(tool, replyKey = "r"),
        )
    }

    @Test fun kanbanCreateIsMatchedByItsResultShapeWithTheBoardFromItsArguments() {
        val wrapped = ToolActivity(
            id = "c2", name = "tool_call", state = ToolState.Done,
            args = """{"calls":[{"name":"kanban_create","arguments":{"title":"Fix it","assignee":"default","board":"hermes-android"}}]}""",
            summary = """{"ok": true, "task_id": "t_abc", "status": "ready", "gated": false, "subscribed": true}""",
        )
        assertEquals(listOf(ChatJob("t_abc", null, "hermes-android")), ChatJobs.fromTool(wrapped))
        // Other Kanban tools answer ok + task_id too: they start nothing.
        val complete = ToolActivity("c3", "kanban_complete", state = ToolState.Done, summary = """{"ok": true, "task_id": "t_abc", "run_id": 4}""")
        assertEquals(emptyList<ChatJob>(), ChatJobs.fromTool(complete))
        val failed = ToolActivity("c4", "dev_request", state = ToolState.Failed, summary = """{"ok": true, "request_id": "req_1", "cards": [{"card": "t_x"}]}""")
        assertEquals(emptyList<ChatJob>(), ChatJobs.fromTool(failed))
    }

    @Test fun mergeKeepsOneJobPerCardAndTheNewerAnchor() {
        val older = listOf(ChatJob("t_1", "req_1", null, "b-1", null))
        val now = listOf(ChatJob("t_1", null, "hermes-android", null, "m-9"), ChatJob("t_2", replyKey = "m-10"))
        assertEquals(
            listOf(ChatJob("t_1", "req_1", "hermes-android", "b-1", "m-9"), ChatJob("t_2", replyKey = "m-10")),
            ChatJobs.merge(older, now),
        )
    }

    @Test fun statusesAndTitles() {
        assertEquals(KanbanThreadStatus.Queued, ChatJobs.status("ready"))
        assertEquals(KanbanThreadStatus.Queued, ChatJobs.status("todo"))
        assertEquals(KanbanThreadStatus.Closed, ChatJobs.status("archived"))
        assertEquals(KanbanThreadStatus.Unknown, ChatJobs.status("unknown"))
        assertEquals(KanbanThreadStatus.Unknown, ChatJobs.status(null))
        assertEquals("Appearance: 'Show tab labels' switch", ChatJobs.displayTitle("[hermes-app-1vt] Appearance: 'Show tab labels' switch"))
        assertTrue(KanbanThreadStatus.Closed.finished)
        assertTrue(!KanbanThreadStatus.Unknown.finished)
        assertNull(KanbanThreadStatus.parse(HermesJson.parseToJsonElement("\"\"")))
    }

    private fun card(id: String, status: String, board: String? = "hermes-android", result: String? = null) =
        DevRequestCard(id, "app", "Title $id", status, "bead-$id", null, board, result)

    @Test fun devLoopCardsReadFromRequestsOthersFromTheKanbanPlugin() = runBlocking {
        val asked = mutableListOf<Pair<String, String>>()
        val reader = ChatJobStatusReader(
            devLoopRequests = { listOf(DevRequest("req_1", null, null, listOf(card("t_1", "done", result = "merged into main; pending build has 2 changes"), card("t_2", "running", board = null)))) },
            kanbanTask = { board, id ->
                asked += board to id
                if (id == "t_gone") throw HttpException(404, "no such task")
                KanbanTask(id, "[hermes-app-x] Made by kanban_create", "blocked", latestSummary = "waiting on input")
            },
            defaultBoard = { "default" },
        )
        val views = reader.read(
            listOf(
                ChatJob("t_1", "req_1", replyKey = "m-1"),
                ChatJob("t_2", "req_1", replyKey = "m-1"),
                ChatJob("t_3", null, "hermes-android"),
                ChatJob("t_gone", null, null),
            ),
        )
        // t_gone named no board: missing from the guessed one is not Closed, and gets no board.
        assertEquals(listOf("Merged", "Running", "Blocked", null), views.map { it.statusLabel })
        assertEquals(listOf("hermes-android", "default", "hermes-android", null), views.map { it.board })
        assertEquals("Made by kanban_create", views[2].title)
        assertEquals(listOf("hermes-android" to "t_3", "default" to "t_gone"), asked)
    }

    @Test fun aCardMissingFromAGuessedBoardIsUnknownWithNoBoardToOpen() = runBlocking {
        val reader = ChatJobStatusReader(
            devLoopRequests = { null },
            kanbanTask = { _, _ -> throw HttpException(404, "no such task") },
            defaultBoard = { "default" },
        )
        val view = reader.read(listOf(ChatJob("t_0ccbca75", "req_782853a012"))).single()
        assertEquals(KanbanThreadStatus.Unknown, view.status)
        assertNull(view.statusLabel)
        assertNull(view.board)
    }

    @Test fun aCardMissingFromItsNamedBoardIsClosed() = runBlocking {
        val reader = ChatJobStatusReader(
            devLoopRequests = { null },
            kanbanTask = { _, _ -> throw HttpException(404, "no such task") },
            defaultBoard = { "default" },
        )
        val view = reader.read(listOf(ChatJob("t_1", "req_1", "hermes-android"))).single()
        assertEquals(KanbanThreadStatus.Closed, view.status)
        assertEquals("hermes-android", view.board)
    }

    @Test fun aCardWithNoNamedBoardIsFoundOnTheChatsProjectBoard() = runBlocking {
        val asked = mutableListOf<String>()
        val reader = ChatJobStatusReader(
            devLoopRequests = { null },
            kanbanTask = { board, id ->
                asked += board
                if (board != "hermes-android") throw HttpException(404, "no such task")
                KanbanTask(id, "[hermes-app-hk3.1] Layer 1", "running")
            },
            defaultBoard = { "default" },
            projectBoard = { "hermes-android" },
        )
        val view = reader.read(listOf(ChatJob("t_0ccbca75", "req_782853a012"))).single()
        assertEquals(KanbanThreadStatus.Running, view.status)
        assertEquals("hermes-android", view.board)
        assertEquals("Layer 1", view.title)
        assertEquals(listOf("hermes-android"), asked)
        // Not on the project board, then the current board: the first that has it wins.
        val onCurrent = ChatJobStatusReader(
            devLoopRequests = { null },
            kanbanTask = { board, id -> if (board == "default") KanbanTask(id, "T", "ready") else throw HttpException(404, "no") },
            defaultBoard = { "default" },
            projectBoard = { "hermes-android" },
        ).read(listOf(ChatJob("t_2"))).single()
        assertEquals(KanbanThreadStatus.Queued, onCurrent.status)
        assertEquals("default", onCurrent.board)
    }

    @Test fun aFailedRequestsReadKeepsTheLastAnswerInsteadOfGuessing() = runBlocking {
        var answer: List<DevRequest>? = listOf(DevRequest("req_1", null, null, listOf(card("t_1", "running"))))
        val reader = ChatJobStatusReader(
            devLoopRequests = { answer },
            kanbanTask = { _, _ -> throw HttpException(404, "no such task") },
            defaultBoard = { "default" },
        )
        val jobs = listOf(ChatJob("t_1", "req_1"))
        assertEquals(KanbanThreadStatus.Running, reader.read(jobs).single().status)
        answer = null
        val again = reader.read(jobs).single()
        assertEquals(KanbanThreadStatus.Running, again.status)
        assertEquals("hermes-android", again.board)
    }

    @Test fun aDevRequestResultNamesEachCardsBoard() {
        // dev-loop 0.5.8: every card carries its board (null for the current board).
        val tool = ToolActivity(
            id = "c1", name = "dev_request", state = ToolState.Done,
            result = """{"ok": true, "request_id": "req_a7f9852351", "cards": [{"card": "t_b01a10cc", "target": "extension", "bead": "hermes-dev-loop-eob", "bead_reused": false, "board": null}, {"card": "t_8fcb09fd", "target": "app", "bead": "hermes-app-ybs", "bead_reused": true, "board": "hermes-android"}]}""",
        )
        assertEquals(
            listOf(
                ChatJob("t_b01a10cc", "req_a7f9852351", null, "hermes-dev-loop-eob"),
                ChatJob("t_8fcb09fd", "req_a7f9852351", "hermes-android", "hermes-app-ybs"),
            ),
            ChatJobs.fromTool(tool),
        )
    }

    @Test fun aFinishedDevLoopCardWithoutAResultTakesItsHandOffFromTheKanbanPlugin() = runBlocking {
        val reader = ChatJobStatusReader(
            devLoopRequests = { listOf(DevRequest("req_1", null, null, listOf(card("t_1", "done"), card("t_2", "running")))) },
            kanbanTask = { _, id -> KanbanTask(id, "T", "done", latestSummary = "merged into main; pending build has 2 changes") },
            defaultBoard = { "default" },
        )
        val views = reader.read(listOf(ChatJob("t_1", "req_1"), ChatJob("t_2", "req_1")))
        assertEquals(listOf("Merged", "Running"), views.map { it.statusLabel })
        assertNull(views[1].result)
    }

    @Test fun withoutDevLoopEveryCardIsLookedUpByIdAndAFailedReadKeepsNoStatus() = runBlocking {
        val reader = ChatJobStatusReader(
            devLoopRequests = { null },
            kanbanTask = { _, _ -> throw java.io.IOException("offline") },
            defaultBoard = { null },
        )
        val views = reader.read(listOf(ChatJob("t_1", "req_1", "hermes-android"), ChatJob("t_2", "req_1")))
        assertEquals(listOf(KanbanThreadStatus.Unknown, KanbanThreadStatus.Unknown), views.map { it.status })
        assertEquals(listOf(null, null), views.map { it.statusLabel })
        // Board unknown: the title alone, and no card screen to open.
        assertNull(views[1].board)
    }

    @Test fun jobsFillTheThreadsKanbanSectionOnlyWhenTheGatewayGaveNone() {
        val jobs = listOf(
            ChatJobView(ChatJob("t_done"), "Done one", KanbanThreadStatus.Done, "hermes-android", "b1", "merged into main"),
            ChatJobView(ChatJob("t_run"), "Running one", KanbanThreadStatus.Running, "hermes-android", "b2"),
        )
        val filled = ThreadsState().withChatJobs(jobs)
        assertEquals(listOf("t_run", "t_done"), filled.kanban.map { it.taskId })
        assertEquals("hermes-android/t_run", filled.kanban[0].key)
        assertEquals("b2", filled.kanban[0].bead)
        assertEquals(1, filled.runningCount)
        val fork = ThreadsState(kanban = listOf(KanbanThread("t_f", "b", "Fork row", KanbanThreadStatus.Queued)))
        assertSame(fork, fork.withChatJobs(jobs))
    }

    @Test fun devRequestCardsParseBoardAndResult() {
        val o = HermesJson.parseToJsonElement(
            """{"requests":[{"id":"req_1","reason":"r","created_at":1.0,"cards":[{"card":"t_1","target":"app","title":"T","board":"hermes-android","status":"done","result":"merged into main; pending build has 1 change","bead":"b"}]}]}""",
        ).jsonObject
        val c = DevRequest.parseList(o).single().cards.single()
        assertEquals("hermes-android", c.board)
        assertEquals("merged into main; pending build has 1 change", c.result)
    }
}
