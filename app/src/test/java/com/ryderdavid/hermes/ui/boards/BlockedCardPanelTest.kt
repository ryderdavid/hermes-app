package com.ryderdavid.hermes.ui.boards

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.ryderdavid.hermes.data.kanban.BlockedAction
import com.ryderdavid.hermes.data.kanban.BlockedKind
import com.ryderdavid.hermes.data.kanban.BlockedPanel
import com.ryderdavid.hermes.data.kanban.KanbanLinkedTask
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The Blocked panel on a card: the full reason and real taps on its per-reason buttons. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class, qualifiers = "w600dp-h1600dp")
class BlockedCardPanelTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val log = mutableListOf<String>()

    private val longReason = "Which colour should the banner use? " + "This sentence makes the reason long. ".repeat(8) + "Options: red / blue."

    private fun show(panel: BlockedPanel) = composeRule.setContent {
        MaterialTheme {
            BlockedCardPanel(
                panel = panel,
                acting = false,
                onResume = { log += "resume:$it" },
                onRetry = { log += "retry" },
                onRetryOnOpus = { log += "opus" },
                onClose = { log += "close" },
                onOpenCard = { log += "open:${it.id}" },
            )
        }
    }

    @Test fun needsYouShowsTheWholeReasonAndResume() {
        show(BlockedPanel(BlockedKind.NeedsYou, "Needs you", longReason, listOf(BlockedAction.Resume)))
        composeRule.onNodeWithText(longReason).assertExists()
        composeRule.onNodeWithText("Resume").performClick()
        assertEquals(listOf("resume:"), log)
    }

    @Test fun aTypedNoteTurnsResumeIntoSendAndResume() {
        show(BlockedPanel(BlockedKind.NeedsYou, "Needs you", "Which colour?", listOf(BlockedAction.Resume)))
        composeRule.onNodeWithText("Note for the worker (optional)").performTextInput("blue")
        composeRule.onAllNodesWithText("Resume").assertCountEquals(0)
        composeRule.onNodeWithText("Send & resume").performClick()
        assertEquals(listOf("resume:blue"), log)
    }

    @Test fun aFailedRunOffersRetryOpusAndClose() {
        show(BlockedPanel(BlockedKind.Failed, "The worker crashed", "exit 1", listOf(BlockedAction.Retry, BlockedAction.RetryOnOpus, BlockedAction.Close)))
        composeRule.onNodeWithText("Retry").performClick()
        composeRule.onNodeWithText("Retry on Opus 5.5").performClick()
        composeRule.onNodeWithText("Close card").performClick()
        assertEquals(listOf("retry", "opus", "close"), log)
        composeRule.onAllNodesWithText("Resume").assertCountEquals(0)
    }

    @Test fun aDependencyWaitLinksTheParentAndHasNoButton() {
        show(BlockedPanel(BlockedKind.Waiting, "Waiting on another card", null, emptyList(), listOf(KanbanLinkedTask("t_p1", "Build the API", "running"))))
        composeRule.onAllNodesWithText("Retry").assertCountEquals(0)
        composeRule.onAllNodesWithText("Resume").assertCountEquals(0)
        composeRule.onNodeWithText("Build the API").performClick()
        assertEquals(listOf("open:t_p1"), log)
    }

    @Test fun resumeLabelFollowsTheNote() {
        assertEquals("Resume", resumeLabel("  "))
        assertEquals("Send & resume", resumeLabel("x"))
    }
}
