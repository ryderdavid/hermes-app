package com.ryderdavid.hermes.data.threads

import com.ryderdavid.hermes.core.json.HermesJson
import com.ryderdavid.hermes.data.chat.ChatEvent
import com.ryderdavid.hermes.data.chat.mapGatewayEvent
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

internal fun json(s: String): JsonObject = HermesJson.parseToJsonElement(s).jsonObject

class ThreadWireTest {
    @Test fun subagentEventsBecomeThreadSignalsOnly() {
        val events = mapGatewayEvent("subagent.start", json("""{"subagent_id":"sa1","goal":"Read"}"""))
        assertEquals(1, events.size)
        val signal = events.single() as ChatEvent.ThreadSignal
        assertEquals("subagent.start", signal.type)
        assertEquals("unknown.event stays ignored", emptyList<ChatEvent>(), mapGatewayEvent("unknown.event", json("{}")))
    }

    @Test fun sessionInfoKeepsUsageAndAddsSignal() {
        val events = mapGatewayEvent("session.info", json("""{"usage":{"context_used":5,"context_max":10},"capabilities":["threads.roster"]}"""))
        assertEquals(ChatEvent.Usage(5, 10), events[0])
        assertTrue(events[1] is ChatEvent.ThreadSignal)
    }

    @Test fun capabilitiesMapToSupport() {
        val info = ThreadSessionInfo.parse(json("""{"capabilities":["threads.roster","threads.steer","threads.transcript"],"coordinator_mode":true}"""))!!
        val support = ThreadSupport.fromCapabilities(info.capabilities)
        assertFalse(support.messages)
        assertTrue(support.roster)
        assertTrue(support.steer)
        assertTrue(support.transcript)
        assertEquals(true, info.coordinatorMode)
    }

    @Test fun rosterParsesAllSections() {
        val roster = ThreadRosterSnapshot.parse(
            json(
                """{
                "subagents":[{"subagent_id":"sa1","goal":"Survey","depth":0,"started_at":1700000000,"tool_count":"3",
                  "pending_question":{"question_id":"q1","text":"Which?","options":["A","B"]}},
                  {"subagent_id":"child","depth":1}],
                "queued":[{"subagent_id":"sa2","goal":"Later"}],
                "finished":[{"subagent_id":"sa3","status":"completed","duration_seconds":4.5}],
                "delegations":[{"delegation_id":"d9","task_index":0,"status":"failed","error":"boom"}]
              }""",
            ),
        )
        val first = roster.threads.first()
        assertEquals(1_700_000_000_000L, first.startedAt)
        assertEquals(3, first.toolCount)
        assertEquals(listOf("A", "B"), first.pendingQuestion?.options)
        assertEquals(1, roster.threads[1].depth)
        assertEquals("sa2", roster.queued.single().subagentId)
        assertEquals(4.5, roster.finished.single().durationSeconds!!, 0.0)
        assertEquals("boom", roster.failed.single().error)
    }

    @Test fun progressEventFallsBackToTaskIndex() {
        val event = ThreadProgressEvent.parse("subagent.tool", json("""{"task_index":2,"tool_name":"terminal"}"""))!!
        assertEquals("task-2", event.subagentId)
        assertEquals("terminal", event.toolName)
        assertNull(ThreadProgressEvent.parse("subagent.message", json("{}")))
    }

    @Test fun outcomesMapToStates() {
        assertEquals(AgentThreadState.Done, ThreadOutcome.finishedState("completed"))
        assertEquals(AgentThreadState.Done, ThreadOutcome.finishedState(null))
        assertEquals(AgentThreadState.Stopped, ThreadOutcome.finishedState("interrupted"))
        assertEquals(AgentThreadState.Failed, ThreadOutcome.finishedState("timeout"))
    }

    @Test fun questionEventStatuses() {
        val pending = ThreadQuestionEvent.parse(json("""{"subagent_id":"s","question_id":"q","status":"pending","text":"Go?"}"""))!!
        assertEquals("Go?", pending.question?.text)
        val answered = ThreadQuestionEvent.parse(json("""{"subagent_id":"s","question_id":"q","status":"answered","answered_by":"coordinator","answer":"yes"}"""))!!
        assertEquals(ThreadAnsweredBy.Coordinator, answered.answeredBy)
        assertNull(ThreadQuestionEvent.parse(json("""{"subagent_id":"s","question_id":"q","status":"weird"}""")))
    }

    @Test fun kanbanThreadsNeedIdBoardAndStatus() {
        val page = KanbanThreadsPage.parse(
            json(
                """{"threads":[
                {"task_id":"t1","board":"main","status":"running","title":"Build","runs":[{"run_id":4,"transcript":true}]},
                {"task_id":"t2","board":"main","status":"nope"},
                {"board":"main","status":"done"}
              ],"next_cursor":"c2"}""",
            ),
        )
        assertEquals(1, page.threads.size)
        assertEquals("main/t1", page.threads.single().key)
        assertEquals("c2", page.nextCursor)
    }

    @Test fun wireValuesAreLenient() {
        assertEquals(7, JsonPrimitive("7").int())
        assertNull(JsonPrimitive("7").boolOrNull())
        assertEquals(2000L, JsonPrimitive(2).epochMs())
        assertNull(JsonPrimitive(0).epochMs())
        assertEquals("ab", JsonPrimitive(" a\u0000b ").text())
        assertFalse(JsonPrimitive("true").isTrue())
    }
}
