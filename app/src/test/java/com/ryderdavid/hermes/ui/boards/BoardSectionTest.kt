package com.ryderdavid.hermes.ui.boards

import com.ryderdavid.hermes.data.boards.BeadRow
import com.ryderdavid.hermes.data.boards.BoardColumn
import com.ryderdavid.hermes.data.boards.BoardLoad
import com.ryderdavid.hermes.data.boards.BoardState
import com.ryderdavid.hermes.data.boards.ProjectBoard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The project page's inline board (hc-81a): which column a phone shows, and the section subtitle. */
class BoardSectionTest {
    private fun row(id: String, column: BoardColumn) = BeadRow(id, "Issue $id", "open", column)

    private fun ready(vararg rows: BeadRow, readAt: Long = 1_000L) = BoardState(
        load = BoardLoad.Ready,
        board = ProjectBoard("p1", readAt, true, rows.toList(), doneTotal = 0, truncated = false),
        readAt = readAt,
    )

    @Test fun phoneShowsTheFirstColumnWithIssues() {
        val state = ready(row("b-1", BoardColumn.Blocked), row("b-2", BoardColumn.Done))
        assertEquals(BoardColumn.Blocked, defaultColumn(state, null))
    }

    @Test fun aChosenColumnWins() {
        val state = ready(row("b-1", BoardColumn.Blocked))
        assertEquals(BoardColumn.Done, defaultColumn(state, BoardColumn.Done))
    }

    @Test fun emptyOrMissingBoardFallsBackToReady() {
        assertEquals(BoardColumn.Ready, defaultColumn(null, null))
        assertEquals(BoardColumn.Ready, defaultColumn(ready(), null))
    }

    @Test fun subtitleCountsOpenIssuesAndAge() {
        val state = ready(row("b-1", BoardColumn.Ready), row("b-2", BoardColumn.InProgress), row("b-3", BoardColumn.Done), readAt = 0L)
        assertEquals("2 open · updated 3 min ago", boardSubtitle(state, now = 3 * 60_000L))
    }

    @Test fun noSubtitleUntilTheBoardIsRead() {
        assertNull(boardSubtitle(BoardState(load = BoardLoad.Loading), now = 0L))
        assertNull(boardSubtitle(null, now = 0L))
        assertNull(boardSubtitle(BoardState(load = BoardLoad.NoBeads), now = 0L))
    }
}
