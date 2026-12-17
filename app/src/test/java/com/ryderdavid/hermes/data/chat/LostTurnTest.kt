package com.ryderdavid.hermes.data.chat

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The lost turn the gateway holds behind an `unknown_execution` pause, read from a `session.resume` snapshot. */
class LostTurnTest {
    private fun snapshot(raw: String): JsonObject = Json.parseToJsonElement(raw).jsonObject

    private fun row(id: String, status: String, generation: Long? = 7) =
        """{"admission_id":"$id","ref":{"profile_id":"default","session_id":"s"},"sequence":1,"status":"$status",""" +
            """"outcome":null,"authority_epoch":3,"execution_generation":${generation ?: "null"}}"""

    @Test fun anUnknownRowPausesTheChatAndCountsTheQueuedRowsHeldBehindIt() {
        val lost = parseLostTurn(snapshot("""{"running":false,"execution_generation":7,"pending":[${row("lost", "unknown")},${row("q1", "queued", null)},${row("q2", "queued", null)}]}"""))
        assertEquals(LostTurn(admissionId = "lost", generation = 7, held = 2), lost)
    }

    @Test fun noUnknownRowIsNotPaused() {
        assertNull(parseLostTurn(snapshot("""{"running":true,"pending":[${row("a", "started")},${row("b", "queued")}]}""")))
        assertNull(parseLostTurn(snapshot("""{"running":false,"pending":[]}""")))
    }

    @Test fun anOldGatewayWithoutPendingIsNotPaused() {
        assertNull(parseLostTurn(snapshot("""{"running":false}""")))
    }

    @Test fun aRowWithoutItsGenerationTakesTheSessionGeneration() {
        val lost = parseLostTurn(snapshot("""{"running":false,"execution_generation":12,"pending":[${row("lost", "unknown", null)}]}"""))
        assertEquals(LostTurn("lost", 12, 0), lost)
    }

    @Test fun aRowWithNoGenerationAnywhereCannotBeDiscardedSoItIsStillShownWithZero() {
        val lost = parseLostTurn(snapshot("""{"pending":[${row("lost", "unknown", null)}]}"""))
        assertEquals(LostTurn("lost", 0, 0), lost)
    }
}
