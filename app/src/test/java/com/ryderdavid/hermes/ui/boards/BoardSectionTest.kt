package com.ryderdavid.hermes.ui.boards

import com.ryderdavid.hermes.data.kanban.BeadBucket
import com.ryderdavid.hermes.data.kanban.KanbanBoardState
import com.ryderdavid.hermes.data.kanban.KanbanColumn
import com.ryderdavid.hermes.data.kanban.KanbanLiveMode
import com.ryderdavid.hermes.data.kanban.KanbanLoad
import com.ryderdavid.hermes.data.kanban.KanbanTask
import com.ryderdavid.hermes.data.kanban.ProjectBead
import com.ryderdavid.hermes.data.kanban.ProjectBoardTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The project page's inline board (hc-81a): which column a phone shows, and the section subtitle. */
class BoardSectionTest {
    private fun card(id: String, status: String) = KanbanTask(id, "Card $id", status)

    private fun ready(vararg cards: KanbanTask, readAt: Long = 1_000L, live: KanbanLiveMode = KanbanLiveMode.Polling) = KanbanBoardState(
        load = KanbanLoad.Ready,
        target = ProjectBoardTarget("p1-board", "P1 board"),
        tasks = cards.toList(),
        readAt = readAt,
        live = live,
    )

    @Test fun phoneShowsTheFirstColumnWithCards() {
        val state = ready(card("t_1", "blocked"), card("t_2", "done"))
        assertEquals(KanbanColumn.Blocked, defaultColumn(state, null))
    }

    @Test fun aChosenColumnWins() {
        val state = ready(card("t_1", "blocked"))
        assertEquals(KanbanColumn.Done, defaultColumn(state, KanbanColumn.Done))
    }

    @Test fun emptyOrMissingBoardFallsBackToReady() {
        assertEquals(KanbanColumn.Ready, defaultColumn(null, null))
        assertEquals(KanbanColumn.Ready, defaultColumn(ready(), null))
    }

    @Test fun subtitleNamesTheBoardCountsOpenCardsAndAge() {
        val state = ready(card("t_1", "ready"), card("t_2", "running"), card("t_3", "done"), card("t_4", "review"), readAt = 0L)
        assertEquals("P1 board · 3 open · updated 3 min ago", boardSubtitle(state, now = 3 * 60_000L))
    }

    @Test fun aStreamingBoardSaysLive() {
        val state = ready(card("t_1", "running"), live = KanbanLiveMode.Streaming)
        assertEquals("P1 board · 1 open · live", boardSubtitle(state, now = 0L))
    }

    @Test fun noSubtitleUntilTheBoardIsRead() {
        assertNull(boardSubtitle(KanbanBoardState(load = KanbanLoad.Loading), now = 0L))
        assertNull(boardSubtitle(null, now = 0L))
        assertNull(boardSubtitle(KanbanBoardState(load = KanbanLoad.NoBoard), now = 0L))
    }

    @Test fun statusesLandInTheAppsColumns() {
        val state = ready(card("a", "running"), card("b", "ready"), card("c", "blocked"), card("d", "todo"), card("e", "triage"), card("f", "review"), card("g", "done"))
        assertEquals(listOf("a"), state.cards(KanbanColumn.InProgress).map { it.id })
        assertEquals(listOf("b"), state.cards(KanbanColumn.Ready).map { it.id })
        assertEquals(listOf("c"), state.cards(KanbanColumn.Blocked).map { it.id })
        assertEquals(listOf("d", "e", "f"), state.cards(KanbanColumn.Other).map { it.id })
        assertEquals(listOf("g"), state.cards(KanbanColumn.Done).map { it.id })
    }

    @Test fun runLineSaysWhatTheCardWaitsOn() {
        assertEquals("Blocked: need staging hostname", runLine(KanbanTask("t", "x", "blocked", latestSummary = "need staging hostname"), null, 0))
        assertEquals("Waiting for a worker", runLine(KanbanTask("t", "x", "ready", assignee = "default"), null, 0))
        assertEquals("Worker default · running 2 min · heartbeat 10 s ago", runLine(KanbanTask("t", "x", "running", assignee = "default", currentRunStartedAt = 1000, lastHeartbeatAt = 1110), null, 1_120_000))
    }

    @Test fun compactLayoutPinsInProgressIntoReadyAndOmitsInProgressPill() {
        val state = KanbanBoardState(
            load = KanbanLoad.Ready,
            projectBeads = listOf(
                ProjectBead("b-ready", "Ready ticket", status = "open", priority = 1),
                ProjectBead("b-wip", "Active ticket", status = "in_progress", priority = 2),
                ProjectBead("b-epic", "Epic", status = "in_progress", issueType = "epic"),
            ),
        )
        assertEquals(listOf(BeadBucket.Ready, BeadBucket.Blocked, BeadBucket.Closed), CompactBeadBucketOrder)
        assertEquals(
            listOf("b-wip", "b-ready"),
            state.filteredBeads(BeadBucket.Ready, BeadKindFilter.Tickets, wide = false).map { it.id },
        )
        assertEquals(
            BeadBucket.Ready,
            defaultBeadBucket(state, chosen = BeadBucket.InProgress, wide = false, kind = BeadKindFilter.Tickets),
        )
    }

    @Test fun wideLayoutSeparatesInProgressFromReady() {
        val state = KanbanBoardState(
            load = KanbanLoad.Ready,
            projectBeads = listOf(
                ProjectBead("b-ready", "Ready ticket", status = "open", priority = 1),
                ProjectBead("b-wip", "Active ticket", status = "in_progress", priority = 2),
                ProjectBead("b-epic", "Epic", status = "in_progress", issueType = "epic"),
            ),
        )
        assertEquals(listOf(BeadBucket.InProgress, BeadBucket.Ready, BeadBucket.Blocked, BeadBucket.Closed), WideBeadBucketOrder)
        assertEquals(
            listOf("b-wip"),
            state.filteredBeads(BeadBucket.InProgress, BeadKindFilter.Tickets, wide = true).map { it.id },
        )
        assertEquals(
            listOf("b-ready"),
            state.filteredBeads(BeadBucket.Ready, BeadKindFilter.Tickets, wide = true).map { it.id },
        )
        assertEquals(
            listOf("b-epic"),
            state.filteredBeads(BeadBucket.InProgress, BeadKindFilter.Epics, wide = true).map { it.id },
        )
        assertEquals(
            BeadBucket.InProgress,
            defaultBeadBucket(state, chosen = null, wide = true, kind = BeadKindFilter.Tickets),
        )
    }

    @Test fun childSuffixExtractsCompactEpicChildSuffix() {
        assertEquals(".1", childSuffixOf("hermes-app-5c3.1", "hermes-app-5c3"))
        assertEquals(".12", childSuffixOf("other-id.12", "hermes-app-5c3"))
        assertEquals("standalone", childSuffixOf("standalone", "hermes-app-5c3"))
    }
}
