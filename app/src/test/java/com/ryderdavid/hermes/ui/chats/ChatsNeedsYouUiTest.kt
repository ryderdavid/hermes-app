package com.ryderdavid.hermes.ui.chats

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.ryderdavid.hermes.core.model.Session
import com.ryderdavid.hermes.data.needsyou.NeedsYouReason
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class, qualifiers = "w1000dp-h3000dp")
class ChatsNeedsYouUiTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val session = Session(
        id = "s1", title = "Needs-you filter", model = null, source = "local", messageCount = 4,
        preview = "Anytime a chat ends an agent round with a question", startedAt = 1.0, endedAt = null,
        lastActive = 2.0, pinned = false, archived = false, isActiveFlag = false,
    )

    @Test
    fun needsYouChipShowsCountAndSelects() {
        val picked = mutableListOf<ChatFilter>()
        composeRule.setContent {
            MaterialTheme { ChatFilterRow(selected = ChatFilter.All, needsYouCount = 3, onSelect = { picked += it }) }
        }
        composeRule.onNodeWithContentDescription("Needs you, 3").assertIsDisplayed()
        composeRule.onNodeWithText("Needs you").performClick()
        assertEquals(listOf(ChatFilter.NeedsYou), picked)
    }

    @Test
    fun selectedNeedsYouChipIsSelectedAndHidesZeroCount() {
        composeRule.setContent {
            MaterialTheme { ChatFilterRow(selected = ChatFilter.NeedsYou, needsYouCount = 0, onSelect = {}) }
        }
        composeRule.onNodeWithText("Needs you").assertIsSelected()
        assert(composeRule.onAllNodes(androidx.compose.ui.test.hasContentDescription("Needs you, 0")).fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun questionRowShowsTheQuestionAndMarksHandled() {
        var handled = 0
        composeRule.setContent {
            MaterialTheme {
                SessionRowContent(
                    s = session, shape = RoundedCornerShape(20.dp),
                    status = SessionRowStatus(needsYou = NeedsYouReason.Question("Which detection should I build?")),
                    showQuestion = true, onOpen = {}, onRename = null, onDelete = null,
                    onMarkHandled = { handled++ },
                )
            }
        }
        composeRule.onNodeWithText("Which detection should I build?").assertIsDisplayed()
        composeRule.onNodeWithText("Needs you").assertIsDisplayed()
        composeRule.onNodeWithText("Needs-you filter").performTouchInput { longClick() }
        composeRule.onNodeWithText("Mark as handled").performClick()
        assertEquals(1, handled)
    }

    @Test
    fun underAllTheRowKeepsItsFirstMessage() {
        composeRule.setContent {
            MaterialTheme {
                SessionRowContent(
                    s = session, shape = RoundedCornerShape(20.dp),
                    status = SessionRowStatus(needsYou = NeedsYouReason.Question("Which detection should I build?")),
                    showQuestion = false, onOpen = {}, onRename = null, onDelete = null, onMarkHandled = {},
                )
            }
        }
        composeRule.onNodeWithText("Anytime a chat ends an agent round with a question").assertIsDisplayed()
    }

    @Test
    fun emptyStateSaysNothingNeedsYou() {
        composeRule.setContent { MaterialTheme { NeedsYouEmpty() } }
        composeRule.onNodeWithText("Nothing needs you").assertIsDisplayed()
    }
}
