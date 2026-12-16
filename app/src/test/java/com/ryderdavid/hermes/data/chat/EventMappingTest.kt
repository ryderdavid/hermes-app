package com.ryderdavid.hermes.data.chat

import com.ryderdavid.hermes.core.json.HermesJson
import com.ryderdavid.hermes.core.model.PendingRequest
import com.ryderdavid.hermes.core.model.ToolState
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private fun json(s: String): JsonObject = HermesJson.parseToJsonElement(s).jsonObject

class EventMappingTest {
    @Test fun deltaAndComplete() {
        assertEquals(listOf(ChatEvent.TextDelta("Hi")), mapGatewayEvent("message.delta", json("""{"text":"Hi"}""")))
        assertEquals(
            listOf(ChatEvent.MessageComplete("Done"), ChatEvent.Usage(120, 8000), ChatEvent.TurnEnd),
            mapGatewayEvent("message.complete", json("""{"text":"Done","usage":{"context_used":120,"context_max":8000}}""")),
        )
    }

    @Test fun interruptedCompleteIsAnError() {
        val events = mapGatewayEvent("message.complete", json("""{"text":"x","status":"interrupted"}"""))
        assertTrue(events.last() is ChatEvent.TurnError)
    }

    @Test fun unknownEventsAreIgnored() {
        assertEquals(emptyList<ChatEvent>(), mapGatewayEvent("something.new", json("{}")))
        assertEquals(emptyList<ChatEvent>(), mapGatewayEvent("message.delta", json("{}")))
    }

    @Test fun toolLifecycle() {
        val start = mapGatewayEvent("tool.start", json("""{"tool_id":"t1","name":"terminal","args":{"cmd":"ls"},"purpose":"Listing"}"""))
        val tool = (start.single() as ChatEvent.ToolStarted).tool
        assertEquals("t1", tool.id)
        assertEquals("""{"cmd":"ls"}""", tool.args)
        assertEquals(ToolState.Running, tool.state)
        assertEquals(
            listOf(ChatEvent.ToolFinished("t1", "ok", null, 1.5)),
            mapGatewayEvent("tool.complete", json("""{"tool_call_id":"t1","summary":"ok","duration_s":1.5}""")),
        )
    }

    @Test fun toolCompleteKeepsAResultThatCanNameAKanbanJob() {
        val done = mapGatewayEvent(
            "tool.complete",
            json("""{"tool_id":"t2","name":"dev_request","summary":"done","result":{"ok":true,"request_id":"req_1","cards":[{"card":"t_1"}]}}"""),
        ).single() as ChatEvent.ToolFinished
        assertEquals("""{"ok":true,"request_id":"req_1","cards":[{"card":"t_1"}]}""", done.result)
        val other = mapGatewayEvent("tool.complete", json("""{"tool_id":"t3","name":"read_file","result":{"content":"a big file"}}""")).single() as ChatEvent.ToolFinished
        assertEquals(null, other.result)
    }

    @Test fun compactionStatus() {
        assertEquals(listOf(ChatEvent.Status("Compacting context…")), mapGatewayEvent("status.update", json("""{"kind":"compacting"}""")))
        assertEquals(listOf(ChatEvent.Status(null)), mapGatewayEvent("status.update", json("""{"kind":"compacted"}""")))
    }

    @Test fun approvalRequest() {
        val r = parseServerRequest("w1", "approval", json("""{"request_id":"r1","command":"rm -rf build","allow_permanent":false}"""))
        r as PendingRequest.Approval
        assertEquals("r1", r.requestId)
        assertEquals("w1", r.wireId)
        assertEquals("rm -rf build", r.command)
        assertEquals(false, r.allowPermanent)
    }

    @Test fun clarifyWithAndWithoutQuestionList() {
        val multi = parseServerRequest("w", "clarify", json("""{"questions":[{"qid":"a","question":"Which?","choices":["x",{"label":"y"}]}]}"""))
        multi as PendingRequest.Clarify
        assertEquals(listOf("x", "y"), multi.questions.single().choices)
        val single = parseServerRequest("w", "clarify", json("""{"question":"Sure?"}""")) as PendingRequest.Clarify
        assertEquals("Sure?", single.questions.single().text)
        assertEquals("w", single.requestId)
    }

    @Test fun clarifyRecommendedLabelBecomesTheSuggestion() {
        // The gateway's wire (tui_gateway/server.py _clarify_block) marks its suggestion in the choice text.
        val r = parseServerRequest("srq-1", "clarify", json("""{"questions":[{"qid":"q1","question":"Where?","choices":["staging (Recommended)","production"],"multi_select":false}]}""")) as PendingRequest.Clarify
        val q = r.questions.single()
        assertEquals(listOf("staging", "production"), q.choices)
        assertEquals("staging", q.recommended)
        assertEquals("srq-1", r.wireId)
    }

    @Test fun toolBlockedInsideItsResultIsAFailure() {
        val events = mapGatewayEvent("tool.complete", json("""{"tool_id":"t1","name":"terminal","result":{"output":"","exit_code":-1,"error":"BLOCKED: Command denied by user."}}"""))
        val done = events.single() as ChatEvent.ToolFinished
        assertEquals("BLOCKED: Command denied by user.", done.error)
        val ok = mapGatewayEvent("tool.complete", json("""{"tool_id":"t2","name":"terminal","result":{"output":"hi","exit_code":0,"error":null}}""")).single() as ChatEvent.ToolFinished
        assertNull(ok.error)
    }

    @Test fun scopeDecisionRequest() {
        // As agent/session_scope_confinement.py ScopeConsentRequest.to_wire sends it.
        val r = parseServerRequest("srq-9", "scope_decision", json("""{"session_id":"rt","request_id":"sd_1","stored_session_id":"s1","revision":3,
            "current_scope":{"mode":"unscoped","project_id":null,"project_name":null},
            "destination":{"project_id":"p1","project_name":"hermes-material","root":"/Users/r/Code/hermes-material"},
            "actor":"main","subagent_id":null,"subagent_goal":null,"operation":"write_file","access_mode":"write",
            "target_path":"/Users/r/Code/hermes-material/x.html","effect_summary":null,
            "allowed_decisions":["bind","allow_once","deny"],"expires_at":1.0}""")) as PendingRequest.Scope
        assertEquals("sd_1", r.requestId)
        assertEquals("srq-9", r.wireId)
        assertEquals(3, r.revision)
        assertEquals("Unassigned", r.currentLabel)
        assertEquals("hermes-material", r.destinationLabel)
        assertEquals("p1", r.destinationProjectId)
        assertEquals(listOf("bind", "allow_once", "deny"), r.allowedDecisions)
        assertEquals(false, r.crossProject)
    }

    @Test fun scopeDecisionWithoutProjectNamesTheFolder() {
        val r = parseServerRequest("srq-2", "scope_decision", json("""{"request_id":"sd_2","current_scope":{"mode":"project","project_name":"A"},
            "destination":{"root":"/tmp/other/"},"allowed_decisions":[]}""")) as PendingRequest.Scope
        assertEquals("other", r.destinationLabel)
        assertEquals(true, r.crossProject)
        assertEquals(listOf("deny"), r.allowedDecisions)
    }

    @Test fun unknownRequestIsNull() {
        assertNull(parseServerRequest("w", "mystery", json("{}")))
    }

    @Test fun aNotificationBecomesANotice() {
        assertEquals(listOf(ChatEvent.Notice("Saved", false)), mapGatewayEvent("notification.show", json("""{"text":"Saved","key":"k1"}""")))
        assertEquals(listOf(ChatEvent.Notice("Broke", true)), mapGatewayEvent("notification.show", json("""{"text":"Broke","level":"error"}""")))
    }
}
