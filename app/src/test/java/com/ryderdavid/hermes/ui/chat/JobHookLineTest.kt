package com.ryderdavid.hermes.ui.chat

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasProgressBarRangeInfo
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.ryderdavid.hermes.data.threads.ChatJob
import com.ryderdavid.hermes.data.threads.ChatJobView
import com.ryderdavid.hermes.data.threads.KanbanThread
import com.ryderdavid.hermes.data.threads.KanbanThreadStatus
import com.ryderdavid.hermes.ui.navigation.KanbanCardRoute
import com.ryderdavid.hermes.ui.threads.kanbanJobSupporting
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class JobHookLineTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun job(status: KanbanThreadStatus, result: String? = null) = ChatJobView(
        ChatJob("t_e4e91285", "req_79ca9a499a", "hermes-android", "hermes-app-1vt", "m-15117"),
        "Appearance: 'Show tab labels' switch",
        status,
        "hermes-android",
        "hermes-app-1vt",
        result,
    )

    @Test fun aRunningJobShimmersWithNoLoadingIndicatorOrMark() {
        composeRule.setContent { MaterialTheme { JobHookLine(job(KanbanThreadStatus.Running), onOpen = {}) } }
        composeRule.onAllNodesWithTag(JobHookShimmerTag).assertCountEquals(1)
        composeRule.onAllNodes(hasProgressBarRangeInfo(ProgressBarRangeInfo.Indeterminate), useUnmergedTree = true).assertCountEquals(0)
        composeRule.onAllNodesWithContentDescription("Running", useUnmergedTree = true).assertCountEquals(0)
    }

    @Test fun aMergedJobShowsTheCheckAndOpensItsCard() {
        val opened = mutableListOf<KanbanCardRoute>()
        composeRule.setContent { MaterialTheme { JobHookLine(job(KanbanThreadStatus.Done, "merged into main; pending build has 2 changes"), onOpen = { opened += it }) } }
        composeRule.onAllNodesWithTag(JobHookShimmerTag).assertCountEquals(0)
        composeRule.onAllNodesWithContentDescription("Merged", useUnmergedTree = true).assertCountEquals(1)
        composeRule.onNodeWithText("Appearance: 'Show tab labels' switch", useUnmergedTree = true).performClick()
        assertEquals(listOf(KanbanCardRoute("hermes-android", "t_e4e91285", "Appearance: 'Show tab labels' switch")), opened)
    }

    @Test fun aDoneJobWithoutAMergeShowsDoneAndABlockedOnePause() {
        composeRule.setContent {
            MaterialTheme {
                androidx.compose.foundation.layout.Column {
                    JobHookLine(job(KanbanThreadStatus.Done), onOpen = {})
                    JobHookLine(job(KanbanThreadStatus.Blocked), onOpen = {})
                    JobHookLine(job(KanbanThreadStatus.Closed), onOpen = {})
                }
            }
        }
        composeRule.onAllNodesWithContentDescription("Done", useUnmergedTree = true).assertCountEquals(1)
        composeRule.onAllNodesWithContentDescription("Blocked", useUnmergedTree = true).assertCountEquals(1)
        composeRule.onNodeWithText("Closed", useUnmergedTree = true).assertExists()
    }

    @Test fun tappingAnUnknownJobWithNoBoardDoesNotNavigate() {
        val opened = mutableListOf<KanbanCardRoute>()
        // What the reader gives a card it could not find on any board it guessed.
        val unknown = ChatJobView(ChatJob("t_0ccbca75", "req_782853a012", replyKey = "m-1"), "t_0ccbca75", KanbanThreadStatus.Unknown, null)
        composeRule.setContent { MaterialTheme { JobHookLine(unknown, onOpen = { opened += it }) } }
        composeRule.onNodeWithText("t_0ccbca75", useUnmergedTree = true).performClick()
        assertEquals(emptyList<KanbanCardRoute>(), opened)
        composeRule.onAllNodesWithContentDescription("Kanban job, t_0ccbca75", useUnmergedTree = false).assertCountEquals(1)
        composeRule.onNodeWithText("Closed", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test fun threadsRowsReadStatusBoardBead() {
        val merged = KanbanThread("t_1", "hermes-android", "T", KanbanThreadStatus.Done, update = "merged into main", bead = "hermes-app-1vt")
        assertEquals("Merged · hermes-android · hermes-app-1vt", kanbanJobSupporting(merged))
        assertEquals("Running · hermes-android", kanbanJobSupporting(merged.copy(status = KanbanThreadStatus.Running, bead = null)))
        assertEquals("hermes-app-1vt", kanbanJobSupporting(merged.copy(status = KanbanThreadStatus.Unknown, board = "")))
    }

    @Test fun threadsBadgeCountsOpenJobsAndTurnsOrangeWhenBlocked() {
        val s = KanbanThreadStatus.entries
        assertEquals(2, kanbanBadgeCount(listOf(KanbanThreadStatus.Running, KanbanThreadStatus.Blocked, KanbanThreadStatus.Done)))
        assertEquals(3, kanbanBadgeCount(listOf(KanbanThreadStatus.Done, KanbanThreadStatus.Done, KanbanThreadStatus.Closed)))
        assertEquals(0, kanbanBadgeCount(emptyList()))
        assertEquals(ThreadsBadgeTone.Blocked, threadsBadgeTone(running = true, blocked = true))
        assertEquals(ThreadsBadgeTone.Running, threadsBadgeTone(running = true, blocked = false))
        assertEquals(ThreadsBadgeTone.Done, threadsBadgeTone(running = false, blocked = false))
        assertEquals(7, s.size)
    }
}
