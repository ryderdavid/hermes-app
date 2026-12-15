package com.ryderdavid.hermes.ui.boards

import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.ryderdavid.hermes.data.kanban.KanbanBoardState
import com.ryderdavid.hermes.data.kanban.KanbanLoad
import com.ryderdavid.hermes.data.kanban.KanbanTask
import com.ryderdavid.hermes.data.kanban.ProjectBead
import com.ryderdavid.hermes.data.kanban.ProjectBoardTarget
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The Work section on the Project page: real taps on its pills and row actions. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class, qualifiers = "w1000dp-h3000dp")
class WorkSectionInteractionTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val log = mutableListOf<String>()

    private val actions = BoardSectionActions(
        refresh = { log += "refresh" },
        selectBeadKind = { log += "kind:$it" },
        selectStage = { log += "stage:$it" },
        openCard = { log += "card:${it.id}" },
        watchLive = { log += "live:${it.id}" },
        openBead = { log += "bead:${it.id}" },
        workBeadInChat = { log += "chat:${it.id}" },
        runBeadInKanban = { log += "hand:${it.id}" },
        openFullBoard = { log += "full" },
        askToSetUpBoard = { log += "setup" },
    )

    private val state = KanbanBoardState(
        load = KanbanLoad.Ready,
        target = ProjectBoardTarget("p1-board", "P1 board"),
        projectBeads = listOf(
            ProjectBead("app-run", "Running bead"),
            ProjectBead("app-rev", "Review bead"),
            ProjectBead("app-q", "Queued bead"),
            ProjectBead("app-next", "Next bead"),
            ProjectBead("app-epic", "Next epic", issueType = "epic"),
        ),
        tasks = listOf(
            KanbanTask("t_run", "[app-run] Running bead", "running", assignee = "default", currentRunStartedAt = 0),
            KanbanTask("t_rev", "[app-rev] Review bead", "review"),
            KanbanTask("t_q", "[app-q] Queued bead", "ready"),
            KanbanTask("t_loose", "Loose blocked card", "blocked"),
        ),
        readAt = 0L,
    )

    private fun show(stage: WorkStage?, wide: Boolean = false, submitting: String? = null, openingChat: String? = null) {
        composeRule.setContent {
            MaterialTheme {
                LazyColumn {
                    boardSection(state = state, stage = stage, wide = wide, now = 240_000L, actions = actions, submittingBeadId = submitting, openingChatBeadId = openingChat)
                }
            }
        }
    }

    @Test fun workInChatKeepsItsLabelAndIgnoresTapsWhileItLooks() {
        show(WorkStage.UpNext, openingChat = "app-next")
        composeRule.onNodeWithText("Work in chat").assertExists().performClick()
        assertEquals(emptyList<String>(), log)
    }

    @Test fun thereIsOneWorkListAndNoSwitcher() {
        show(null)
        composeRule.onNodeWithText("Work").assertExists()
        composeRule.onAllNodesWithText("Kanban", substring = true).assertCountEquals(0)
        composeRule.onAllNodesWithText("Beads", substring = true).assertCountEquals(0)
    }

    @Test fun pillsShowCountsAndChooseTheStage() {
        show(null)
        composeRule.onNodeWithContentDescription("Active, 3").assertExists()
        composeRule.onNodeWithContentDescription("Blocked, 1").assertExists()
        composeRule.onNodeWithContentDescription("Done, 0").assertExists()
        composeRule.onNodeWithContentDescription("Up next, 1").performClick()
        assertEquals(listOf("stage:UpNext"), log)
    }

    @Test fun aRunningRowSaysSoAndOpensTheLiveThread() {
        show(WorkStage.Active)
        composeRule.onNodeWithText("Running 4 min · worker default").assertExists()
        composeRule.onNodeWithText("Watch live").performClick()
        assertEquals(listOf("live:t_run"), log)
    }

    @Test fun aRowNeedingReviewOpensItsCard() {
        show(WorkStage.Active)
        composeRule.onNodeWithText("Needs your review").assertExists()
        composeRule.onNodeWithText("Review").performClick()
        assertEquals(listOf("card:t_rev"), log)
    }

    @Test fun tappingABeadRowOpensTheBead() {
        show(WorkStage.Active)
        composeRule.onNodeWithText("Queued bead").performClick()
        assertEquals(listOf("bead:app-q"), log)
    }

    @Test fun anUpNextBeadCanBeWorkedInChatOrHandedToAWorker() {
        show(WorkStage.UpNext)
        composeRule.onNodeWithText("Hand to a worker").performClick()
        composeRule.onNodeWithText("Work in chat").performClick()
        assertEquals(listOf("hand:app-next", "chat:app-next"), log)
    }

    @Test fun aCardWithNoBeadIsARowThatOpensTheCard() {
        show(WorkStage.Blocked)
        composeRule.onNodeWithText("Loose blocked card").performClick()
        assertEquals(listOf("card:t_loose"), log)
    }

    @Test fun wideShowsTheThreeLanesTogether() {
        show(null, wide = true)
        composeRule.onNodeWithText("Running bead").assertExists()
        composeRule.onNodeWithText("Next bead").assertExists()
        composeRule.onNodeWithText("Loose blocked card").assertExists()
        composeRule.onNodeWithText("Show done (0)").performClick()
        assertEquals(listOf("stage:Done"), log)
    }
}
