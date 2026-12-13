package com.ryderdavid.hermes.data.chat

import com.ryderdavid.hermes.core.json.HermesJson
import com.ryderdavid.hermes.core.model.PendingRequest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private fun json(s: String): JsonObject = HermesJson.parseToJsonElement(s).jsonObject

class SessionFencesTest {
    @Test fun snapshotSetsBothFences() {
        val f = SessionFences()
        f.adoptSnapshot(json("""{"revision":3,"execution_generation":2,"queue_held":false}"""))
        assertEquals(3L, f.revision)
        assertEquals(2L, f.generation)
        assertTrue(f.holdQueueSupported)
    }

    @Test fun generationNeverMovesBackwards() {
        val f = SessionFences()
        assertTrue(f.adoptEvent("message.start", 4, json("{}")))
        assertFalse("a late frame of an earlier turn", f.adoptEvent("message.delta", 3, json("""{"text":"x"}""")))
        assertEquals(4L, f.generation)
        f.adoptReceipt(json("""{"revision":1,"execution_generation":2}"""))
        assertEquals(4L, f.generation)
    }

    @Test fun sessionInfoStatesTheRevision() {
        val f = SessionFences()
        f.adoptSnapshot(json("""{"revision":5,"execution_generation":1}"""))
        f.adoptEvent("session.info", 1, json("""{"revision":6}"""))
        assertEquals(6L, f.revision)
        // A tool's todo revision on another event is not the session's.
        f.adoptEvent("tool.complete", 1, json("""{"revision":99}"""))
        assertEquals(6L, f.revision)
    }

    @Test fun refusalAndReceiptRaiseFences() {
        val f = SessionFences()
        f.adoptSnapshot(json("""{"revision":1,"execution_generation":1}"""))
        f.adoptRefusal(json("""{"reason":"revision_conflict","revision":4,"execution_generation":3}"""))
        assertEquals(4L, f.revision)
        assertEquals(3L, f.generation)
        f.adoptReceipt(json("""{"revision":5,"execution_generation":3}"""))
        assertEquals(5L, f.revision)
    }

    @Test fun promptsKeepTheGenerationTheyWereAskedIn() {
        val f = SessionFences()
        f.adoptEvent("approval.request", 2, json("""{"prompt_id":"p","execution_generation":2}"""))
        f.adoptEvent("message.start", 3, json("{}"))
        assertEquals(2L, f.promptGeneration("p"))
        assertEquals(3L, f.promptGeneration("unknown"))
        f.adoptEvent("approval.settled", 3, json("""{"prompt_id":"p"}"""))
        assertEquals(3L, f.promptGeneration("p"))
    }
}

/** Stock's event shapes (Hermes v1.0.3), as a turn with a tool call and an approval emits them. */
class StockEventMappingTest {
    @Test fun approvalRequestIsACard() {
        val e = mapGatewayEvent(
            "approval.request",
            json("""{"kind":"approval","prompt_id":"fa74","execution_generation":1,"command":"rm -rf /tmp/x","description":"delete in root path","choices":["once","deny","session","always"],"timeout_s":300}"""),
        ).single() as ChatEvent.Request
        val r = e.request as PendingRequest.Approval
        assertEquals("fa74", r.requestId)
        assertEquals(null, r.wireId)
        assertEquals("rm -rf /tmp/x", r.command)
        assertTrue(r.allowPermanent)
    }

    @Test fun settledAndCancelledPromptsCloseTheirCards() {
        assertEquals(listOf(ChatEvent.RequestCancelled("fa74")), mapGatewayEvent("approval.settled", json("""{"prompt_id":"fa74","execution_generation":1}""")))
        assertEquals(listOf(ChatEvent.RequestCancelled("c1")), mapGatewayEvent("clarify.settled", json("""{"prompt_id":"c1"}""")))
        assertEquals(
            listOf(ChatEvent.RequestCancelled("a"), ChatEvent.RequestCancelled("b")),
            mapGatewayEvent("approval.cancelled", json("""{"session_id":"s","stored_session_id":"s","reason":"interrupt","cancelled_count":2,"request_ids":["a","b"]}""")),
        )
    }

    @Test fun clarifyRequestIsAOneQuestionCard() {
        val r = (mapGatewayEvent(
            "clarify.request",
            json("""{"kind":"clarify","prompt_id":"162d","execution_generation":2,"question":"Pick a fruit","choices":["apple (Recommended)","pear"],"multi_select":false}"""),
        ).single() as ChatEvent.Request).request as PendingRequest.Clarify
        val q = r.questions.single()
        assertEquals("162d", q.id)
        assertEquals("Pick a fruit", q.text)
        assertEquals(listOf("apple", "pear"), q.choices)
        assertEquals("apple", q.recommended)
    }

    @Test fun deniedToolFailsWithItsReason() {
        val e = mapGatewayEvent(
            "tool.complete",
            json("""{"tool_id":"call_9","name":"terminal","is_error":true,"result":"{\"output\": \"\", \"exit_code\": -1, \"error\": \"BLOCKED: Command denied by user.\"}","duration_s":0.2}"""),
        ).single() as ChatEvent.ToolFinished
        assertEquals("BLOCKED: Command denied by user.", e.error)
        val ok = mapGatewayEvent("tool.complete", json("""{"tool_id":"t","name":"clarify","is_error":false,"result":"{\"responses\": []}"}""")).single() as ChatEvent.ToolFinished
        assertEquals(null, ok.error)
    }

    @Test fun emptyThinkingClearsTheStatus() {
        assertEquals(listOf(ChatEvent.Status(null)), mapGatewayEvent("thinking.delta", json("""{"text":""}""")))
        assertEquals(listOf(ChatEvent.Status("ಠ_ಠ deliberating...")), mapGatewayEvent("thinking.delta", json("""{"text":"ಠ_ಠ deliberating..."}""")))
    }

    @Test fun noticeIsShown() {
        assertEquals(listOf(ChatEvent.Notice("Capabilities refreshed")), mapGatewayEvent("notice", json("""{"message":"Capabilities refreshed"}""")))
    }
}
