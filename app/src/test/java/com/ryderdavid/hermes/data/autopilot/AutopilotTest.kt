package com.ryderdavid.hermes.data.autopilot

import com.ryderdavid.hermes.core.json.HermesJson
import com.ryderdavid.hermes.core.json.obj
import com.ryderdavid.hermes.data.devloop.DevOffer
import com.ryderdavid.hermes.data.devloop.OfferState
import com.ryderdavid.hermes.data.kanban.KanbanBoardInfo
import com.ryderdavid.hermes.data.kanban.KanbanBoards
import com.ryderdavid.hermes.data.kanban.KanbanComment
import com.ryderdavid.hermes.data.kanban.KanbanEvent
import com.ryderdavid.hermes.data.kanban.KanbanRun
import com.ryderdavid.hermes.data.kanban.KanbanTask
import com.ryderdavid.hermes.data.kanban.KanbanTaskDetail
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AutopilotTest {
    // ── Routing ─────────────────────────────────────────────────────────────

    @Test fun anArmedNewChatSendsToAWorker() {
        assertEquals(AutopilotRoute.CreateCard, Autopilot.route(armed = true, linkedTask = null, hasMessages = false, board = "b"))
    }

    @Test fun aLinkedChatPostsComments() {
        assertEquals(AutopilotRoute.Comment, Autopilot.route(armed = false, linkedTask = "t_1", hasMessages = false, board = null))
        assertEquals(AutopilotRoute.Comment, Autopilot.route(armed = true, linkedTask = "t_1", hasMessages = true, board = "b"))
    }

    @Test fun otherwiseItIsAChatTurn() {
        assertEquals(AutopilotRoute.Chat, Autopilot.route(armed = false, linkedTask = null, hasMessages = false, board = "b"))
        // Armed but the chat already talked, or no board: never a card.
        assertEquals(AutopilotRoute.Chat, Autopilot.route(armed = true, linkedTask = null, hasMessages = true, board = "b"))
        assertEquals(AutopilotRoute.Chat, Autopilot.route(armed = true, linkedTask = null, hasMessages = false, board = null))
    }

    // ── Kickoff from the project page's message box (hermes-app-5nz) ────────

    @Test fun anAutopilotKickoffCreatesACard() {
        assertEquals(AutopilotRoute.CreateCard, Autopilot.kickoffRoute(autopilot = true, board = "b", sessionId = "s", prompt = "Fix the pill"))
    }

    @Test fun aKickoffWithoutAutopilotIsAChatTurn() {
        assertEquals(AutopilotRoute.Chat, Autopilot.kickoffRoute(autopilot = false, board = "b", sessionId = "s", prompt = "Fix the pill"))
    }

    @Test fun anAutopilotKickoffFallsBackToAChatTurnWhenNoCardCanBeMade() {
        // No board of the project's own, no session yet, or nothing to say: the message is never lost.
        assertEquals(AutopilotRoute.Chat, Autopilot.kickoffRoute(autopilot = true, board = null, sessionId = "s", prompt = "Fix the pill"))
        assertEquals(AutopilotRoute.Chat, Autopilot.kickoffRoute(autopilot = true, board = "b", sessionId = null, prompt = "Fix the pill"))
        assertEquals(AutopilotRoute.Chat, Autopilot.kickoffRoute(autopilot = true, board = "b", sessionId = "s", prompt = "  "))
    }

    @Test fun aKickoffCarriesAutopilot() {
        val token = com.ryderdavid.hermes.data.extensions.Kickoffs.put("Fix the pill", autopilot = true)
        assertTrue(com.ryderdavid.hermes.data.extensions.Kickoffs.take(token)!!.autopilot)
        assertFalse(com.ryderdavid.hermes.data.extensions.Kickoffs.take(com.ryderdavid.hermes.data.extensions.Kickoffs.put("x"))!!.autopilot)
    }

    @Test fun thePillShowsOnlyInANewProjectChatWithABoard() {
        assertTrue(Autopilot.offered(projectId = "p", board = "b", hasMessages = false, linkedTask = null))
        assertFalse(Autopilot.offered(projectId = null, board = "b", hasMessages = false, linkedTask = null))
        assertFalse(Autopilot.offered(projectId = "p", board = null, hasMessages = false, linkedTask = null))
        assertFalse(Autopilot.offered(projectId = "p", board = "b", hasMessages = true, linkedTask = null))
        assertFalse(Autopilot.offered(projectId = "p", board = "b", hasMessages = false, linkedTask = "t_1"))
    }

    @Test fun onlyADedicatedProjectBoardCounts() {
        val boards = KanbanBoards(
            listOf(
                KanbanBoardInfo("default", "Default", isCurrent = true, total = 9),
                KanbanBoardInfo("hermes-android", "Hermes Android", defaultWorkdir = "/Users/r/Code/hermes-app/", total = 3),
            ),
            current = "default",
        )
        assertEquals("hermes-android", Autopilot.boardFor("p1", "/Users/r/Code/hermes-app", boards))
        // The active-board fallback (cards filtered by project) is not a board of the project's own.
        assertNull(Autopilot.boardFor("p2", "/Users/r/Code/other", boards))
    }

    // ── The card ────────────────────────────────────────────────────────────

    @Test fun theTitleIsTheRequestsFirstLine() {
        assertEquals("Bead id in the header", Autopilot.cardTitle("  Bead id in the header\nand tapping opens it"))
        val long = "x".repeat(200)
        assertEquals(Autopilot.TITLE_MAX, Autopilot.cardTitle(long).length)
        assertTrue(Autopilot.cardTitle(long).endsWith("…"))
    }

    @Test fun theBodyStartsWithTheAutopilotPreambleAndKeepsTheOwnersWords() {
        val body = Autopilot.cardBody("Show the bead id.\nTapping opens it.", project = "hermes-app")
        assertTrue(body.startsWith("[autopilot]"))
        assertTrue(body.contains("hermes-app"))
        assertTrue(body.endsWith("Show the bead id.\nTapping opens it."))
    }

    @Test fun theCardPinsTheProcessSkills() {
        assertEquals(
            listOf("superpowers:brainstorming", "openspec:openspec-propose", "merge-queue:project-worker"),
            Autopilot.SKILLS,
        )
    }

    // ── State mapping ───────────────────────────────────────────────────────

    private fun detail(
        status: String,
        blockKind: String? = null,
        events: List<KanbanEvent> = emptyList(),
        runs: List<KanbanRun> = emptyList(),
        comments: List<KanbanComment> = emptyList(),
        summary: String? = null,
    ) = KanbanTaskDetail(
        KanbanTask("t_1", "Bead id", status, blockKind = blockKind, latestSummary = summary),
        comments, events, runs,
    )

    private fun event(id: Long, kind: String, payload: String = "{}") =
        KanbanEvent(id, "t_1", null, kind, HermesJson.parseToJsonElement(payload).obj as JsonObject, null)

    private fun run(id: Long, meta: String? = null, summary: String? = null, ended: Boolean = true) = KanbanRun.parse(
        HermesJson.parseToJsonElement(
            """{"id": $id, "summary": ${summary?.let { "\"$it\"" } ?: "null"}, "ended_at": ${if (ended) 1 else "null"}${meta?.let { ", \"metadata\": $it" } ?: ""}}""",
        ).obj!!,
    )!!

    private fun offer(id: String, state: OfferState) = DevOffer(
        id = id, state = state, version = "3.0.0-compose.83", versionCode = 83, packageName = "com.x", commit = "abc",
        tag = null, summary = "s", changes = emptyList(), sha256 = "00", size = null, createdAt = null,
        decidedAt = null, decidedBy = null, note = null, dryRun = false,
    )

    @Test fun aWaitingCardIsQueued() {
        assertEquals(AutopilotPhase.Queued, Autopilot.phase(detail("ready"), emptyList()))
        assertEquals(AutopilotPhase.Queued, Autopilot.phase(detail("todo"), emptyList()))
    }

    @Test fun aRunningCardWorksThroughTheSteps() {
        assertEquals(AutopilotPhase.Working(0), Autopilot.phase(detail("running"), emptyList()))
        val specced = detail("running", events = listOf(event(1, "heartbeat", """{"note": "wrote the OpenSpec change"}""")))
        assertEquals(AutopilotPhase.Working(1), Autopilot.phase(specced, emptyList()))
        val building = detail(
            "running",
            events = listOf(event(1, "heartbeat", """{"note": "claimed bead hermes-app-k7q"}"""), event(2, "heartbeat", """{"note": "running gradle checks"}""")),
        )
        assertEquals(AutopilotPhase.Working(3), Autopilot.phase(building, emptyList()))
    }

    @Test fun aNeedsInputBlockAsksTheOwner() {
        val asked = detail(
            "blocked", blockKind = "needs_input",
            events = listOf(event(5, "blocked", """{"kind": "needs_input", "reason": "Backfill the old cards? Options: a / b"}""")),
        )
        val phase = Autopilot.phase(asked, emptyList())
        assertEquals(AutopilotPhase.NeedsInput("Backfill the old cards? Options: a / b"), phase)
        assertTrue(phase.needsYou)
    }

    @Test fun aStopIsNotAQuestion() {
        val stopped = detail("blocked", events = listOf(event(5, "blocked", """{"reason": "${Autopilot.STOP_REASON}"}""")))
        assertEquals(AutopilotPhase.Stopped, Autopilot.phase(stopped, emptyList()))
        assertFalse(AutopilotPhase.Stopped.needsYou)
    }

    @Test fun anotherBlockShowsItsReasonWithoutNeedsYou() {
        val failed = detail("blocked", blockKind = "capability", summary = "gradle: lint failed")
        val phase = Autopilot.phase(failed, emptyList())
        assertEquals(AutopilotPhase.Blocked("gradle: lint failed"), phase)
        assertFalse(phase.needsYou)
    }

    @Test fun aDoneCardWithAnOfferIsReadyToTest() {
        val done = detail(
            "done",
            runs = listOf(run(3, """{"offer": "off_9", "version": "3.0.0-compose.83", "calls": ["Chip after the title", "Hidden without a bead"]}""")),
        )
        val phase = Autopilot.phase(done, listOf(offer("off_9", OfferState.Offered)))
        assertEquals(
            AutopilotPhase.ReadyToTest("off_9", "3.0.0-compose.83", listOf("Chip after the title", "Hidden without a bead"), stillOffered = true),
            phase,
        )
        assertTrue(phase.needsYou)
        // Once approved or refused, the chat no longer needs the owner.
        assertFalse(Autopilot.phase(done, listOf(offer("off_9", OfferState.Approved))).needsYou)
    }

    @Test fun callsFallBackToTheSummary() {
        val done = detail("done", runs = listOf(run(3, """{"offer": "off_9"}""", summary = "offered 3.0.0-compose.83 (abc); owner approves in the app. Calls: Chip; Hidden; Opens sheet")))
        val phase = Autopilot.phase(done, emptyList()) as AutopilotPhase.ReadyToTest
        assertEquals(listOf("Chip", "Hidden", "Opens sheet"), phase.calls)
        // Not yet in the offers list: shown, but it does not claim Needs you on a guess.
        assertFalse(phase.stillOffered)
    }

    @Test fun aDoneCardWithoutAnOfferIsDone() {
        assertEquals(AutopilotPhase.Done("all good"), Autopilot.phase(detail("done", summary = "all good"), emptyList()))
    }

    @Test fun stepsNeverGoBackwards() {
        assertEquals(4, Autopilot.step(listOf("offered the test build", "running tests again")))
        assertEquals(0, Autopilot.step(listOf("reading the code")))
    }
}
