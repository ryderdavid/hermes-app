package com.ryderdavid.hermes.ui.home

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import com.ryderdavid.hermes.data.needsyou.NeedsYouFixtures
import com.ryderdavid.hermes.data.needsyou.NeedsYouSummary
import com.ryderdavid.hermes.data.needsyou.WorkerAsk
import com.ryderdavid.hermes.data.needsyou.needsYouSummary
import com.ryderdavid.hermes.ui.navigation.ChatsRoute
import com.ryderdavid.hermes.ui.shell.HermesNavBar
import com.ryderdavid.hermes.ui.shell.HOME_BADGE_TAG
import com.ryderdavid.hermes.ui.shell.TabIcon
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The Home tab badge and Home's Needs you header read one count (spec chat-needs-you, change
 * home-badge-counts-needs-you). The bar is shown with Chats selected: the badge shows from any tab.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class NeedsYouBadgeTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun show(summary: NeedsYouSummary) {
        composeRule.setContent {
            MaterialTheme {
                Column {
                    NeedsYouSection(
                        summary = summary,
                        chatRow = { Text("chat ${it.id}") },
                        pendingRow = { Text("pending ${it::class.simpleName}") },
                        offerRow = { Text("offer ${it.offer.id}") },
                        workerRow = { Text("worker ${it.chatKey}") },
                    )
                    HermesNavBar(
                        current = ChatsRoute,
                        showLabels = true,
                        icon = { d -> TabIcon(d, selected = d.route == ChatsRoute, homeBadge = summary.count) },
                        onSelect = {},
                    )
                }
            }
        }
    }

    @Test fun aWaitingBuildAloneBadgesHomeWithOne() {
        show(needsYouSummary(com.ryderdavid.hermes.data.needsyou.NeedsYouState(), emptyList(), emptyList(), NeedsYouFixtures.waiting))
        composeRule.onNodeWithTag(HOME_BADGE_TAG, useUnmergedTree = true).assertTextEquals("1")
        composeRule.onNodeWithTag(NEEDS_YOU_COUNT_TAG).assertTextEquals("1")
        composeRule.onNodeWithText("pending Waiting").assertExists()
    }

    @Test fun aBuildingBuildShowsNoBadgeButStaysListed() {
        show(needsYouSummary(com.ryderdavid.hermes.data.needsyou.NeedsYouState(), emptyList(), emptyList(), NeedsYouFixtures.building))
        composeRule.onAllNodesWithTag(HOME_BADGE_TAG, useUnmergedTree = true).assertCountEquals(0)
        composeRule.onAllNodesWithTag(NEEDS_YOU_COUNT_TAG).assertCountEquals(0)
        composeRule.onNodeWithText("Needs you").assertExists()
        composeRule.onNodeWithText("pending Building").assertExists()
    }

    @Test fun aBuildAQuestionChatAndAWorkerQuestionShowThreeOnBoth() {
        show(
            needsYouSummary(
                NeedsYouFixtures.questionChat("s1"),
                listOf(WorkerAsk("k2", "s2", 1)),
                emptyList(),
                NeedsYouFixtures.waiting,
            ),
        )
        composeRule.onNodeWithTag(HOME_BADGE_TAG, useUnmergedTree = true).assertTextEquals("3")
        composeRule.onNodeWithTag(NEEDS_YOU_COUNT_TAG).assertTextEquals("3")
        composeRule.onNodeWithText("chat s1").assertExists()
        composeRule.onNodeWithText("worker k2").assertExists()
        composeRule.onNodeWithText("pending Waiting").assertExists()
    }
}
