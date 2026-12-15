package com.ryderdavid.hermes.ui.boards

import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.ryderdavid.hermes.data.kanban.KanbanBoardState
import com.ryderdavid.hermes.data.kanban.KanbanLoad
import com.ryderdavid.hermes.data.kanban.ProjectBead
import com.ryderdavid.hermes.data.kanban.ProjectBoardTarget
import com.ryderdavid.hermes.ui.components.HermesIcons
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Work section header row is one even height; bead tiles carry the ticket-stub icon. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class, qualifiers = "w400dp-h3000dp")
class WorkSectionBeadIconTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val actions = BoardSectionActions(
        refresh = {}, selectBeadKind = {}, selectStage = {}, openCard = {}, watchLive = {},
        openBead = {}, workBeadInChat = {}, runBeadInKanban = {}, openFullBoard = {}, askToSetUpBoard = {},
    )

    private val state = KanbanBoardState(
        load = KanbanLoad.Ready,
        target = ProjectBoardTarget("p1-board", "P1 board"),
        projectBeads = listOf(
            ProjectBead("app-a", "First ticket"),
            ProjectBead("app-b", "Second ticket"),
        ),
        tasks = emptyList(),
        readAt = 0L,
    )

    private fun show() {
        composeRule.setContent {
            MaterialTheme {
                LazyColumn { boardSection(state = state, stage = null, wide = false, now = 0L, actions = actions) }
            }
        }
    }

    @Test fun beadIconIsTheMaterialTicketStub() {
        assertTrue(HermesIcons.Bead.name, HermesIcons.Bead.name.endsWith("ConfirmationNumber"))
    }

    @Test fun splitButtonMatchesStagePillHeight() {
        show()
        val split = composeRule.onNodeWithTag(WorkTestTags.BeadKindSplit).getUnclippedBoundsInRoot()
        val pills = composeRule.onAllNodesWithTag(WorkTestTags.StagePill).fetchSemanticsNodes()
        assertTrue("stage pills shown", pills.isNotEmpty())
        val splitHeight = split.bottom - split.top
        assertTrue("split button $splitHeight >= 48dp", splitHeight >= 48.dp)
        composeRule.onAllNodesWithTag(WorkTestTags.StagePill).apply {
            for (i in pills.indices) {
                val b = get(i).getUnclippedBoundsInRoot()
                assertEquals("pill $i height", splitHeight.value, (b.bottom - b.top).value, 0.5f)
            }
        }
    }

    @Test fun beadTilesRenderTheTicketIcon() {
        show()
        val icons = composeRule.onAllNodesWithTag(WorkTestTags.BeadTicketIcon, useUnmergedTree = true).fetchSemanticsNodes()
        assertEquals(2, icons.size)
    }
}
