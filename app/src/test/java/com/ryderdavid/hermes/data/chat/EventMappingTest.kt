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

    @Test fun unknownRequestIsNull() {
        assertNull(parseServerRequest("w", "mystery", json("{}")))
    }
}
