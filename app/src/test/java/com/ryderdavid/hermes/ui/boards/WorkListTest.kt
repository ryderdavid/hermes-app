package com.ryderdavid.hermes.ui.boards

import com.ryderdavid.hermes.data.kanban.BeadLink
import com.ryderdavid.hermes.data.kanban.BoardBeads
import com.ryderdavid.hermes.data.kanban.KanbanBoardState
import com.ryderdavid.hermes.data.kanban.KanbanLiveMode
import com.ryderdavid.hermes.data.kanban.KanbanLoad
import com.ryderdavid.hermes.data.kanban.KanbanTask
import com.ryderdavid.hermes.data.kanban.ProjectBead
import com.ryderdavid.hermes.data.kanban.ProjectBoardTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The Project page's one Work list: how cards join beads and which stage each row lands in. */
class WorkListTest {
    private fun bead(id: String, status: String = "open", priority: Int = 2, type: String? = null, linkedTaskId: String? = null) =
        ProjectBead(id, "Bead $id", status = status, priority = priority, issueType = type, linkedTaskId = linkedTaskId)

    private fun card(id: String, status: String, title: String = "Card $id", body: String? = null, createdAt: Long? = null) =
        KanbanTask(id, title, status, body = body, createdAt = createdAt)

    private fun state(
        beads: List<ProjectBead> = emptyList(),
        cards: List<KanbanTask> = emptyList(),
        links: Map<String, String> = emptyMap(),
        live: KanbanLiveMode = KanbanLiveMode.Streaming,
    ) = KanbanBoardState(
        load = KanbanLoad.Ready,
        target = ProjectBoardTarget("p1-board", "P1 board"),
        tasks = cards,
        projectBeads = beads,
        beads = if (links.isEmpty()) BoardBeads.Absent else BoardBeads.Present(links.mapValues { (task, b) -> BeadLink(task, b, "p1-board", "carded") }),
        readAt = 0L,
        live = live,
    )

    private fun List<WorkItem>.row(beadId: String) = single { it.bead?.id == beadId }

    // --- joining -------------------------------------------------------------------------------

    @Test fun aBeadAndItsBridgeLinkedCardAreOneRow() {
        val items = workItems(state(beads = listOf(bead("app-1")), cards = listOf(card("t_1", "running")), links = mapOf("t_1" to "app-1")))
        assertEquals(1, items.size)
        assertEquals("t_1", items.row("app-1").task?.id)
        assertEquals(WorkPhase.Running, items.row("app-1").phase)
    }

    @Test fun aCardJoinsByTheBeadsLinkedTaskId() {
        val items = workItems(state(beads = listOf(bead("app-1", linkedTaskId = "t_9")), cards = listOf(card("t_9", "review"))))
        assertEquals("t_9", items.single().task?.id)
    }

    @Test fun aHandedOffCardJoinsByItsTitlePrefix() {
        val items = workItems(state(beads = listOf(bead("app-2")), cards = listOf(card("t_2", "ready", title = "[app-2] Fix the thing"))))
        assertEquals(1, items.size)
        assertEquals(WorkPhase.Queued, items.row("app-2").phase)
    }

    @Test fun aCardJoinsByItsBodysBeadLine() {
        val items = workItems(state(beads = listOf(bead("app-2")), cards = listOf(card("t_2", "ready", body = "Bead: app-2\nOpenSpec: x\n\nDo it"))))
        assertEquals("t_2", items.single().task?.id)
    }

    @Test fun aDevLoopCardJoinsByABeadLineLaterInItsBody() {
        // dev-loop request cards: the Bead line is not first and names the store after the id.
        val body = "dev-loop request req_1 — card 1 of 2\nTarget: app\nWorkspace: /src/app\n" +
            "Bead: app-mhs (store: /src/app)\nSpec for the bead's close reason: none"
        val items = workItems(state(beads = listOf(bead("app-mhs", status = "in_progress")), cards = listOf(card("t_r", "running", title = "Beads icon", body = body))))
        assertEquals(1, items.size)
        assertEquals("t_r", items.row("app-mhs").task?.id)
        assertEquals(WorkPhase.Running, items.row("app-mhs").phase)
    }

    @Test fun aPrefixNamingNoProjectBeadLeavesTheCardOnItsOwn() {
        val items = workItems(state(beads = listOf(bead("app-2")), cards = listOf(card("t_2", "ready", title = "[WIP] Tidy up"))))
        assertEquals(2, items.size)
        assertNull(items.single { it.task?.id == "t_2" }.bead)
        assertNull(items.row("app-2").task)
    }

    @Test fun aCardWithNoBeadIsItsOwnRow() {
        val items = workItems(state(cards = listOf(card("t_1", "running"))))
        assertNull(items.single().bead)
        assertEquals(WorkStage.Active, items.single().stage)
    }

    @Test fun theMostAliveCardWinsWhenABeadHasSeveral() {
        val cards = listOf(
            card("t_old", "done", title = "[app-3] x", createdAt = 1),
            card("t_run", "running", title = "[app-3] x", createdAt = 2),
            card("t_q", "ready", title = "[app-3] x", createdAt = 3),
        )
        val items = workItems(state(beads = listOf(bead("app-3")), cards = cards))
        assertEquals(1, items.size)
        assertEquals("t_run", items.single().task?.id)
    }

    @Test fun theNewestCardWinsAmongEquals() {
        val cards = listOf(card("t_a", "ready", title = "[app-3] x", createdAt = 1), card("t_b", "ready", title = "[app-3] x", createdAt = 5))
        assertEquals("t_b", workItems(state(beads = listOf(bead("app-3")), cards = cards)).single().task?.id)
    }

    // --- stages --------------------------------------------------------------------------------

    @Test fun cardStatusesDecideTheStageOfAnOpenBead() {
        fun phaseFor(status: String) =
            workItems(state(beads = listOf(bead("app-1")), cards = listOf(card("t", status, title = "[app-1] x")))).single().phase
        assertEquals(WorkPhase.Running, phaseFor("running"))
        assertEquals(WorkPhase.Review, phaseFor("review"))
        assertEquals(WorkPhase.Queued, phaseFor("ready"))
        assertEquals(WorkPhase.Queued, phaseFor("todo"))
        assertEquals(WorkPhase.Queued, phaseFor("triage"))
        assertEquals(WorkPhase.Queued, phaseFor("scheduled"))
        assertEquals(WorkPhase.Blocked, phaseFor("blocked"))
    }

    @Test fun beadsWithoutACardUseTheirOwnState() {
        val items = workItems(state(beads = listOf(bead("a"), bead("b", "in_progress"), bead("c", "blocked"), bead("d", "closed"))))
        assertEquals(WorkPhase.UpNext, items.row("a").phase)
        assertEquals(WorkPhase.InChat, items.row("b").phase)
        assertEquals(WorkPhase.Blocked, items.row("c").phase)
        assertEquals(WorkPhase.Done, items.row("d").phase)
        assertEquals(listOf(WorkStage.UpNext, WorkStage.Active, WorkStage.Blocked, WorkStage.Done), listOf("a", "b", "c", "d").map { items.row(it).stage })
    }

    @Test fun aClosedBeadIsDoneWhateverItsCardSays() {
        val items = workItems(state(beads = listOf(bead("app-1", "closed")), cards = listOf(card("t", "running", title = "[app-1] x"))))
        assertEquals(WorkStage.Done, items.single().stage)
    }

    @Test fun aDoneCardOnAnOpenBeadFallsBackToTheBead() {
        val items = workItems(state(beads = listOf(bead("app-1"), bead("app-2", "in_progress")), cards = listOf(card("t1", "done", title = "[app-1] x"), card("t2", "archived", title = "[app-2] x"))))
        assertEquals(WorkPhase.UpNext, items.row("app-1").phase)
        assertEquals(WorkPhase.InChat, items.row("app-2").phase)
    }

    @Test fun aDoneCardWithNoBeadIsDone() {
        assertEquals(WorkStage.Done, workItems(state(cards = listOf(card("t", "done")))).single().stage)
    }

    @Test fun activeIsOrderedRunningReviewInChatQueuedThenPriority() {
        val beads = listOf(bead("q", priority = 0), bead("chat", "in_progress"), bead("rev"), bead("run2", priority = 3), bead("run1", priority = 1))
        val cards = listOf(
            card("t1", "ready", title = "[q] x"), card("t2", "review", title = "[rev] x"),
            card("t3", "running", title = "[run2] x"), card("t4", "running", title = "[run1] x"),
        )
        val active = workItems(state(beads = beads, cards = cards)).inStage(WorkStage.Active, BeadKindFilter.Tickets)
        assertEquals(listOf("run1", "run2", "rev", "chat", "q"), active.map { it.bead?.id })
    }

    // --- filters, counts, defaults -------------------------------------------------------------

    @Test fun stageCountsMatchTheSpecScenario() {
        val beads = listOf(bead("run"), bead("q"), bead("n1"), bead("n2"))
        val cards = listOf(card("t1", "running", title = "[run] x"), card("t2", "ready", title = "[q] x"), card("t3", "blocked"))
        val items = workItems(state(beads = beads, cards = cards))
        assertEquals(listOf(2, 2, 1, 0), WorkStageOrder.map { items.inStage(it, BeadKindFilter.Tickets).size })
    }

    @Test fun epicsAreFilteredApartAndCardOnlyRowsAreTickets() {
        val items = workItems(state(beads = listOf(bead("e", type = "epic"), bead("t")), cards = listOf(card("c", "ready"))))
        assertEquals(listOf("e"), items.inStage(WorkStage.UpNext, BeadKindFilter.Epics).map { it.bead?.id })
        assertEquals(listOf("t"), items.inStage(WorkStage.UpNext, BeadKindFilter.Tickets).map { it.bead?.id })
        assertEquals(listOf("c"), items.inStage(WorkStage.Active, BeadKindFilter.Tickets).map { it.task?.id })
        assertEquals(emptyList<WorkItem>(), items.inStage(WorkStage.Active, BeadKindFilter.Epics))
    }

    @Test fun theListOpensOnTheFirstStageWithRows() {
        val onlyNext = workItems(state(beads = listOf(bead("a"))))
        assertEquals(WorkStage.UpNext, defaultWorkStage(onlyNext, null, BeadKindFilter.Tickets))
        val withActive = workItems(state(beads = listOf(bead("a"), bead("b", "in_progress"))))
        assertEquals(WorkStage.Active, defaultWorkStage(withActive, null, BeadKindFilter.Tickets))
        assertEquals(WorkStage.Active, defaultWorkStage(emptyList(), null, BeadKindFilter.Tickets))
    }

    @Test fun aChosenStageWins() {
        assertEquals(WorkStage.Done, defaultWorkStage(workItems(state(beads = listOf(bead("a")))), WorkStage.Done, BeadKindFilter.Tickets))
    }

    @Test fun rowKeysAreUnique() {
        val items = workItems(state(beads = listOf(bead("a"), bead("b")), cards = listOf(card("t1", "ready", title = "[a] x"), card("t2", "ready"))))
        assertEquals(items.size, items.map { it.key }.toSet().size)
    }

    // --- subtitle ------------------------------------------------------------------------------

    @Test fun subtitleCountsOpenRowsAndRunningWorkers() {
        val s = state(beads = listOf(bead("run"), bead("n1"), bead("d", "closed")), cards = listOf(card("t1", "running", title = "[run] x"), card("t2", "blocked")))
        assertEquals("P1 board · 3 open · 1 running · live", workSubtitle(s, now = 0L))
    }

    @Test fun subtitleOmitsRunningWhenNoneAndSaysAgeWhenPolled() {
        val s = state(beads = listOf(bead("n1")), live = KanbanLiveMode.Polling)
        assertEquals("P1 board · 1 open · updated 3 min ago", workSubtitle(s, now = 3 * 60_000L))
        assertNull(workSubtitle(KanbanBoardState(load = KanbanLoad.Loading), now = 0L))
    }

    // --- the worker strip's line --------------------------------------------------------------

    private fun lineFor(bead: ProjectBead?, card: KanbanTask?, nowMs: Long = 0L): String? {
        val item = workItems(state(beads = listOfNotNull(bead), cards = listOfNotNull(card))).single()
        return workerLine(item, null, nowMs)
    }

    @Test fun aRunningRowSaysHowLongAndWho() {
        val running = KanbanTask("t", "[a] x", "running", assignee = "default", currentRunStartedAt = 0)
        assertEquals("Running 4 min · worker default", lineFor(bead("a"), running, nowMs = 240_000L))
        assertEquals("Running", lineFor(bead("a"), KanbanTask("t", "[a] x", "running")))
    }

    @Test fun aReviewRowAsksForTheOwner() {
        assertEquals("Needs your review", lineFor(bead("a"), card("t", "review", title = "[a] x")))
    }

    @Test fun aQueuedRowSaysWhatItWaitsOn() {
        assertEquals("Queued · waiting for a worker", lineFor(bead("a"), card("t", "ready", title = "[a] x")))
        assertEquals("Queued · waits on 1 card", lineFor(bead("a"), KanbanTask("t", "[a] x", "todo", parents = 1)))
        assertEquals("Queued · waits on 2 cards", lineFor(bead("a"), KanbanTask("t", "[a] x", "todo", parents = 2)))
    }

    @Test fun aBeadInProgressWithNoCardIsInAChat() {
        assertEquals("In progress in a chat", lineFor(bead("a", "in_progress"), null))
    }

    @Test fun aBlockedCardSaysWhy() {
        assertEquals("Blocked: need staging hostname", lineFor(bead("a"), KanbanTask("t", "[a] x", "blocked", latestSummary = "need staging hostname")))
        assertEquals("Blocked · open the card to see why", lineFor(bead("a"), KanbanTask("t", "[a] x", "blocked")))
    }

    @Test fun rowsWithNothingToReportHaveNoLine() {
        assertNull(lineFor(bead("a"), null))
        assertNull(lineFor(bead("a", "blocked"), null))
        assertNull(lineFor(bead("a", "closed"), card("t", "done", title = "[a] x")))
    }
}
