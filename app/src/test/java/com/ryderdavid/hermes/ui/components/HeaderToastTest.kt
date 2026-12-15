package com.ryderdavid.hermes.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ryderdavid.hermes.ui.chat.ChatMenuModel
import com.ryderdavid.hermes.ui.chat.SymmetricalChatTopBar
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs

/**
 * Snackbars and toasts take over the floating header's title pill (toast-in-title-pill,
 * hermes-app-128): plain notices sit in the title pill's slot, notices with an action widen to
 * the full header, X / swipe up dismiss, a Short notice expires on its own.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class, qualifiers = "w400dp-h800dp")
class HeaderToastTest {
    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var scope: CoroutineScope
    private val host = SnackbarHostState()

    private fun settingsScreen() {
        composeRule.setContent {
            MaterialTheme {
                scope = rememberCoroutineScope()
                Box(Modifier.size(400.dp, 800.dp)) {
                    HermesScaffold(title = "Notifications", onBack = {}, collapsible = false, snackbarHostState = host) {
                        Box(Modifier.fillMaxSize()) { Text("Replies") }
                    }
                }
            }
        }
    }

    private fun show(message: String, action: String? = null, duration: SnackbarDuration = SnackbarDuration.Indefinite, onResult: (SnackbarResult) -> Unit = {}) {
        composeRule.runOnUiThread {
            scope.launch { onResult(host.showSnackbar(message, actionLabel = action, duration = duration)) }
        }
    }

    private fun near(a: Dp, b: Dp) = abs(a.value - b.value) <= 1.5f

    @Test
    fun plainNoticeRendersInsideTheHeaderPillAndXRestoresTheTitle() {
        settingsScreen()
        show("Notification settings saved")
        composeRule.waitForIdle()

        val toast = composeRule.onNodeWithTag(HeaderToastTag).getBoundsInRoot()
        val text = composeRule.onNodeWithText("Notification settings saved").getBoundsInRoot()
        val back = composeRule.onNodeWithContentDescription("Back").getBoundsInRoot()
        // The header row: 8dp below the (zero) status bar, 52dp tall, 12dp side margins.
        assertTrue("toast top ${toast.top}", toast.top >= 7.5.dp)
        assertTrue("toast bottom ${toast.bottom}", toast.bottom <= 60.5.dp)
        // The whole header morphs into the notice: it covers Back and reaches both row edges.
        assertTrue("left ${toast.left}", near(toast.left, 12.dp))
        assertTrue("right ${toast.right}", near(toast.right, 388.dp))
        assertTrue("toast covers Back: ${toast.left} vs ${back.left}", toast.left <= back.left)
        assertTrue("message inside the pill", text.top >= toast.top && text.bottom <= toast.bottom && text.left >= toast.left && text.right <= toast.right)

        composeRule.onNodeWithContentDescription("Dismiss").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Notification settings saved").assertDoesNotExist()
        assertNull(host.currentSnackbarData)
        composeRule.onNodeWithText("Notifications").assertIsDisplayed()
    }

    @Test
    fun noticeWithAnActionWidensToTheFullHeaderAndReportsTheAction() {
        settingsScreen()
        var result: SnackbarResult? = null
        show("Message didn't send", action = "Retry") { result = it }
        composeRule.waitForIdle()

        val toast = composeRule.onNodeWithTag(HeaderToastTag).getBoundsInRoot()
        assertTrue("left ${toast.left}", near(toast.left, 12.dp))
        assertTrue("right ${toast.right}", near(toast.right, 388.dp))

        composeRule.onNodeWithText("Retry").performClick()
        composeRule.waitForIdle()
        assertEquals(SnackbarResult.ActionPerformed, result)
        composeRule.onNodeWithTag(HeaderToastTag).assertDoesNotExist()
    }

    @Test
    fun chatHeaderHostsThePlainNoticeBetweenBackAndThreads() {
        composeRule.setContent {
            MaterialTheme {
                scope = rememberCoroutineScope()
                Box(Modifier.size(400.dp, 200.dp)) {
                    SymmetricalChatTopBar(
                        navigationIcon = { Text("<") },
                        markId = "s1",
                        title = "Toast redesign",
                        meta = emptyList(),
                        menu = ChatMenuModel(title = "Toast redesign", folderPath = null, model = null, contextLine = null, onNewChat = {}, onRename = null, onRefresh = {}, onShare = {}, onInsertFile = {}),
                        busy = false,
                        connection = MarkConnection.Ok,
                        menuOpen = false,
                        onMenuOpenChange = {},
                        threadsCount = 0,
                        threadsRunning = false,
                        onOpenThreads = {},
                        toast = rememberHeaderToast(host),
                    )
                }
            }
        }
        show("Copied to clipboard")
        composeRule.waitForIdle()
        val toast = composeRule.onNodeWithTag(HeaderToastTag).getBoundsInRoot()
        // Back and Threads morph into it: the bar spans the 12dp-inset row.
        assertTrue("left ${toast.left}", near(toast.left, 12.dp))
        assertTrue("right ${toast.right}", near(toast.right, 388.dp))
        composeRule.onNodeWithContentDescription("Dismiss").assertExists()
    }

    @Test
    fun barMorphsBackIntoTheHeaderBeforeItGoes() {
        settingsScreen()
        composeRule.mainClock.autoAdvance = false
        show("Notification settings saved")
        composeRule.mainClock.advanceTimeBy(3_000)
        composeRule.onNodeWithTag(HeaderToastTag).assertExists()

        composeRule.onNodeWithContentDescription("Dismiss").performClick()
        composeRule.mainClock.advanceTimeBy(48)
        // Content fading, then the bar retracting: still drawn although the notice is already dismissed.
        assertNull(host.currentSnackbarData)
        composeRule.onNodeWithTag(HeaderToastTag).assertExists()

        composeRule.mainClock.advanceTimeBy(3_000)
        composeRule.onNodeWithTag(HeaderToastTag).assertDoesNotExist()
        composeRule.onNodeWithText("Notifications").assertIsDisplayed()
    }

    @Test
    fun barStartsAtTheTitleSlotAndStretchesToTheRowEdges() {
        settingsScreen()
        composeRule.mainClock.autoAdvance = false
        show("Notification settings saved")
        composeRule.mainClock.advanceTimeBy(32)
        val early = composeRule.onNodeWithTag(HeaderToastTag).getBoundsInRoot()
        composeRule.mainClock.advanceTimeBy(3_000)
        val formed = composeRule.onNodeWithTag(HeaderToastTag).getBoundsInRoot()
        assertTrue("starts inside the row: ${early.left} vs ${formed.left}", early.left > formed.left + 4.dp)
        assertTrue("formed left ${formed.left}", near(formed.left, 12.dp))
        assertTrue("formed right ${formed.right}", near(formed.right, 388.dp))
    }

    @Test
    fun repeatedCopyNoticesShowOnce() {
        settingsScreen()
        composeRule.mainClock.autoAdvance = false
        composeRule.runOnUiThread { scope.postHeaderNotice(host, CopiedNotice) }
        composeRule.mainClock.advanceTimeBy(500)
        composeRule.runOnUiThread { scope.postHeaderNotice(host, CopiedNotice) }
        composeRule.mainClock.advanceTimeBy(100)
        composeRule.onNodeWithContentDescription("Dismiss").performClick()
        composeRule.mainClock.advanceTimeBy(100)
        // Nothing was queued behind the first notice.
        assertNull(host.currentSnackbarData)
    }

    @Test
    fun swipeUpDismisses() {
        settingsScreen()
        show("Notification settings saved")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(HeaderToastTag).performTouchInput { swipeUp() }
        composeRule.waitForIdle()
        assertNull(host.currentSnackbarData)
        composeRule.onNodeWithTag(HeaderToastTag).assertDoesNotExist()
    }

    @Test
    fun shortNoticeExpiresAfterItsDuration() {
        settingsScreen()
        composeRule.mainClock.autoAdvance = false
        show("Copied to clipboard", duration = SnackbarDuration.Short)
        composeRule.mainClock.advanceTimeBy(1_500)
        composeRule.onNodeWithText("Copied to clipboard").assertExists()
        composeRule.mainClock.advanceTimeBy(4_000)
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        assertNull(host.currentSnackbarData)
        composeRule.onNodeWithText("Copied to clipboard").assertDoesNotExist()
    }
}
