package com.ryderdavid.hermes.ui.chat

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Dp
import com.ryderdavid.hermes.ui.components.MarkConnection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs

/**
 * The title pill's content (mark, title, chevron) is vertically centred in the 44dp pill
 * (hermes-app-2ck). A chat with no meta line has a row shorter than the pill; the toast
 * wrapper around it used to pin it to the top, 3dp high.
 */
@RunWith(RobolectricTestRunner::class)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = android.app.Application::class, qualifiers = "w400dp-h800dp")
class TitlePillCentringTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun menu() = ChatMenuModel(
        title = "Release 3.0.0",
        folderPath = null,
        model = "Opus 5.5",
        contextLine = null,
        onNewChat = {}, onRename = null, onRefresh = {}, onShare = {}, onInsertFile = {},
    )

    private fun centre(top: Dp, bottom: Dp) = (top.value + bottom.value) / 2f

    @Test
    fun titleWithoutMetaIsVerticallyCentredInThePill() {
        val opens = mutableListOf<Boolean>()
        composeRule.setContent {
            MaterialTheme {
                SymmetricalChatTopBar(
                    navigationIcon = { Text("<") },
                    markId = "s1",
                    title = "Release 3.0.0",
                    meta = emptyList(),
                    menu = menu(),
                    busy = false,
                    connection = MarkConnection.Ok,
                    menuOpen = false,
                    onMenuOpenChange = { opens += it },
                    threadsCount = 0,
                    threadsRunning = false,
                    onOpenThreads = {},
                )
            }
        }
        val pill = composeRule.onNodeWithContentDescription("Chat menu, Release 3.0.0").getBoundsInRoot()
        // The mark is a fixed 30dp, unlike the title text whose Robolectric height varies.
        val mark = composeRule.onNodeWithTag(TitlePillMarkTag, useUnmergedTree = true).getBoundsInRoot()
        val pillMid = centre(pill.top, pill.bottom)
        val markMid = centre(mark.top, mark.bottom)
        assertTrue(
            "mark centre $markMid dp vs pill centre $pillMid dp (pill ${pill.top}..${pill.bottom}, mark ${mark.top}..${mark.bottom})",
            abs(markMid - pillMid) <= 0.5f,
        )
        // The pill still opens the chat menu.
        composeRule.onNodeWithContentDescription("Chat menu, Release 3.0.0").performClick()
        composeRule.waitForIdle()
        assertEquals(listOf(true), opens)
    }
}
