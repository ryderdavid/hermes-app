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
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import com.ryderdavid.hermes.data.chat.ChatBead
import com.ryderdavid.hermes.ui.components.MarkConnection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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

    @Test
    fun menuStaysAboveTheComposerAndScrolls() {
        var floorPx by mutableStateOf(0)
        var density = 1f
        composeRule.setContent {
            density = androidx.compose.ui.platform.LocalDensity.current.density
            MaterialTheme {
                SymmetricalChatTopBar(
                    navigationIcon = { Text("<") },
                    markId = "s1",
                    title = "Fix title pill",
                    meta = emptyList(),
                    menu = menu(),
                    busy = false,
                    connection = MarkConnection.Ok,
                    menuOpen = floorPx > 0,
                    onMenuOpenChange = {},
                    threadsCount = 0,
                    threadsRunning = false,
                    onOpenThreads = {},
                    menuFloorPx = floorPx,
                )
            }
        }
        val pillBounds = composeRule.onNodeWithContentDescription("Chat menu, Fix title pill").getBoundsInRoot()
        val pillBottomPx = (pillBounds.bottom.value * density).toInt()
        val pillHeightPx = ((pillBounds.bottom - pillBounds.top).value * density).toInt()
        val roomPx = 200
        // The floor is the composer's top; the menu keeps 8dp clear of it.
        floorPx = pillBottomPx + roomPx + (8 * density).toInt()
        composeRule.waitForIdle()
        val menuHeightPx = composeRule.onNodeWithTag(ChatMenuScrollTag).fetchSemanticsNode().size.height
        // The last card ends at least 8dp above the composer: the scroll area (whose bottom padding
        // is that card's shadow room) ends at or above the floor.
        val area = composeRule.onNodeWithTag(ChatMenuScrollTag).fetchSemanticsNode()
        val areaBottom = area.positionOnScreen.y + area.size.height
        val shadowRoomPx = (8 * density).toInt()
        assertTrue("menu bottom $areaBottom px > floor $floorPx px", menuHeightPx > 0 && areaBottom <= floorPx + 1)
        composeRule.onNodeWithText("Insert server file").performScrollTo().assertIsDisplayed()
        // Scrolled to the end, the last group's shadow still has room inside the scroll area.
        composeRule.onNodeWithTag(ChatMenuScrollTag).performTouchInput { swipeUp() }
        composeRule.onNodeWithTag(ChatMenuScrollTag).performTouchInput { swipeUp() }
        composeRule.waitForIdle()
        assertShadowRoomBelowLastGroup()
    }

    private fun topBar(open: Boolean, floorPx: Int = 0) {
        composeRule.setContent {
            MaterialTheme {
                SymmetricalChatTopBar(
                    navigationIcon = { Text("<") },
                    markId = "s1",
                    title = "Fix title pill",
                    meta = emptyList(),
                    menu = menu(),
                    busy = false,
                    connection = MarkConnection.Ok,
                    menuOpen = open,
                    onMenuOpenChange = {},
                    threadsCount = 0,
                    threadsRunning = false,
                    onOpenThreads = {},
                    menuFloorPx = floorPx,
                )
            }
        }
    }

    private fun assertShadowRoomBelowLastGroup() {
        val area = composeRule.onNodeWithTag(ChatMenuScrollTag).getBoundsInRoot()
        val last = composeRule.onNodeWithTag(ChatMenuActionsTag).getBoundsInRoot()
        assertTrue("room below last group ${(area.bottom - last.bottom)}", area.bottom - last.bottom >= 8.dp)
    }

    @Test
    @Config(qualifiers = "w411dp-h1000dp")
    fun menuThatFitsLeavesRoomForGroupShadows() {
        topBar(open = true)
        composeRule.waitForIdle()
        val area = composeRule.onNodeWithTag(ChatMenuScrollTag).getBoundsInRoot()
        val first = composeRule.onNodeWithTag(ChatMenuDetailsTag).getBoundsInRoot()
        assertTrue("room above first group ${(first.top - area.top)}", first.top - area.top >= 8.dp)
        assertShadowRoomBelowLastGroup()
    }
}
