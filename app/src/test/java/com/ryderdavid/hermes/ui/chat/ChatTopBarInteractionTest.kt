package com.ryderdavid.hermes.ui.chat

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.ryderdavid.hermes.data.chat.ChatBead
import com.ryderdavid.hermes.ui.components.MarkConnection
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class ChatTopBarInteractionTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun menu() = ChatMenuModel(
        title = "Fix title pill",
        folderPath = "/Users/r/Code/hermes-app",
        model = "Opus 5.5",
        contextLine = "68k of 200k tokens used · 66% left",
        onNewChat = {}, onRename = null, onRefresh = {}, onShare = {}, onInsertFile = {},
        branchLine = "fix/title-pill-ring · worktree title-pill-ring",
        beads = listOf(ChatBead("hermes-app-9yb", "Title pill popup", "in_progress"), ChatBead("hermes-app-old", null, "closed")),
    )

    @Test
    fun pillShowsFolderAndBranchOnlyAndMenuListsBeads() {
        val opens = mutableListOf<Boolean>()
        composeRule.setContent {
            var open by androidx.compose.runtime.remember { mutableStateOf(false) }
            MaterialTheme {
                SymmetricalChatTopBar(
                    navigationIcon = { Text("<") },
                    markId = "s1",
                    title = "Fix title pill",
                    meta = chatHeaderMeta(null, "hermes-app", MetaSegment.Branch("fix/title-pill-ring", true)),
                    menu = menu(),
                    busy = false,
                    connection = MarkConnection.Ok,
                    menuOpen = open,
                    onMenuOpenChange = { opens += it; open = it },
                    threadsCount = 0,
                    threadsRunning = false,
                    onOpenThreads = {},
                )
            }
        }
        composeRule.onNodeWithContentDescription("folder hermes-app, worktree branch fix/title-pill-ring").assertExists()
        composeRule.onNodeWithText("9yb").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Chat menu, Fix title pill").performClick()
        composeRule.waitForIdle()
        assertEquals(listOf(true), opens)
        composeRule.onNodeWithText("fix/title-pill-ring · worktree title-pill-ring").assertIsDisplayed()
        composeRule.onNodeWithText("hermes-app-9yb (in progress) · Title pill popup").assertIsDisplayed()
        composeRule.onNodeWithText("hermes-app-old (closed)").assertIsDisplayed()
    }
}
