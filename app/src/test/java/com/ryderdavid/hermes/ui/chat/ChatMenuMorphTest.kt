package com.ryderdavid.hermes.ui.chat

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.ryderdavid.hermes.ui.components.MarkConnection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs

/** Pure geometry of the title pill → chat menu morph. */
class ChatMenuMorphGeometryTest {
    @Test
    fun phaseMapsProgressIntoAWindow() {
        assertEquals(0f, morphPhase(0.2f, 0.35f, 1f), 0f)
        assertEquals(0f, morphPhase(0.35f, 0.35f, 1f), 0f)
        assertEquals(0.5f, morphPhase(0.675f, 0.35f, 1f), 1e-4f)
        assertEquals(1f, morphPhase(1.08f, 0.35f, 1f), 0f) // spring overshoot stays clamped
    }

    @Test
    fun cardStartsAtThePillAndEndsAtTheOpenCard() {
        val start = morphCardBox(0f, pillLeft = 120, pillWidth = 300, openWidth = 1032)
        assertEquals(MorphBox(left = 120, width = 300), start)
        val end = morphCardBox(1f, pillLeft = 120, pillWidth = 300, openWidth = 1032)
        assertEquals(MorphBox(left = 0, width = 1032), end)
        val mid = morphCardBox(0.5f, pillLeft = 120, pillWidth = 300, openWidth = 1032)
        assertEquals(MorphBox(left = 60, width = 666), mid)
    }

    @Test
    fun cardHeightGrowsFromThePillToItsContent() {
        assertEquals(120, morphCardHeight(0f, pillHeight = 120, contentHeight = 600))
        assertEquals(600, morphCardHeight(1f, pillHeight = 120, contentHeight = 600))
        assertEquals(360, morphCardHeight(0.5f, pillHeight = 120, contentHeight = 600))
    }

    @Test
    fun openWidthKeepsSideMarginsAndACap() {
        assertEquals(1080 - 2 * 32, chatMenuOpenWidthPx(1080, sideMarginPx = 32, maxWidthPx = 1500))
        assertEquals(1500, chatMenuOpenWidthPx(2400, sideMarginPx = 32, maxWidthPx = 1500))
    }

    @Test
    fun menuCardsCastALighterShadowThanTheSmallChrome() {
        // Large cards at the chrome's 2dp read darker and wider than the pills (see MenuCardShadow).
        assertTrue(MenuCardShadow < androidx.compose.ui.unit.Dp(2f))
        assertTrue(MenuCardShadow > androidx.compose.ui.unit.Dp(0f))
    }

    @Test
    fun pillMarkGapIsTheClearanceFromThePillsRoundEnd() {
        // 45dp pill, 30dp mark at 6dp start: centre (21, 22.5), end cap centre (22.5, 22.5).
        assertEquals(6f, pillMarkGap(pillHeight = 45f, markCenterX = 21f, markRadius = 15f), 1e-4f)
        // A mark centred on the cap clears it by radius - mark radius.
        assertEquals(7f, pillMarkGap(pillHeight = 44f, markCenterX = 22f, markRadius = 15f), 1e-4f)
    }

    @Test
    fun markNotNudgedAtThePillsRadius() {
        val (dx, dy) = markCornerNudge(cornerRadius = 22.5f, markCenterX = 21f, markCenterY = 22.5f, markRadius = 15f, gap = 6f)
        assertEquals(0f, dx, 1e-4f)
        assertEquals(0f, dy, 1e-4f)
    }

    @Test
    fun markKeepsThePillsClearanceFromTheGrownCorner() {
        val (dx, dy) = markCornerNudge(cornerRadius = 28f, markCenterX = 21f, markCenterY = 22.5f, markRadius = 15f, gap = 6f)
        assertTrue(dx > 0f && dy > 0f)
        // The nudged centre is exactly R - r - g from the corner arc's centre: the clearance is 6dp.
        val d = kotlin.math.hypot(28f - (21f + dx), 28f - (22.5f + dy))
        assertEquals(28f - 15f - 6f, d, 1e-3f)
    }

    @Test
    fun markNeverPushedOutward() {
        // Already well inside the corner (small radius): no nudge.
        val (dx, dy) = markCornerNudge(cornerRadius = 8f, markCenterX = 21f, markCenterY = 22.5f, markRadius = 15f, gap = 6f)
        assertEquals(0f, dx, 0f)
        assertEquals(0f, dy, 0f)
    }

    @Test
    fun pillHandsOffToTheCardOnceTheMorphMoves() {
        assertFalse(titlePillHidden(0f))
        assertTrue(titlePillHidden(0.1f))
        assertTrue(titlePillHidden(1f))
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class, qualifiers = "w411dp-h900dp")
// Native graphics: Robolectric's legacy graphics cannot hit-test Path outlines, so taps on menu
// items clipped to MenuDefaults.itemShape never land there (they do on a device).
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
class ChatMenuMorphTest {
    @get:Rule
    val composeRule = createComposeRule()

    private var open by mutableStateOf(false)
    private var refreshed = false

    private fun setBar() {
        composeRule.setContent {
            MaterialTheme {
                SymmetricalChatTopBar(
                    navigationIcon = { Text("<") },
                    markId = "s1",
                    title = "Fix title pill",
                    meta = chatHeaderMeta(null, "hermes-app", MetaSegment.Branch("fix/title-pill-ring", true)),
                    menu = ChatMenuModel(
                        title = "Fix title pill",
                        folderPath = "/Users/r/Code/hermes-app",
                        model = "Opus 5.5",
                        contextLine = "68k of 200k tokens used · 66% left",
                        onNewChat = {}, onRename = null, onRefresh = { refreshed = true }, onShare = {}, onInsertFile = {},
                    ),
                    busy = false,
                    connection = MarkConnection.Ok,
                    menuOpen = open,
                    onMenuOpenChange = { open = it },
                    threadsCount = 0,
                    threadsRunning = false,
                    onOpenThreads = {},
                )
            }
        }
    }

    private fun SemanticsNode.screenBounds(): Rect = Rect(positionOnScreen, size.let { androidx.compose.ui.geometry.Size(it.width.toFloat(), it.height.toFloat()) })

    private fun near(a: Float, b: Float, tol: Float = 3f) = abs(a - b) <= tol

    @Test
    fun detailsCardStartsAtThePillAndActionsAppearBelowIt() {
        setBar()
        val pill = composeRule.onNodeWithContentDescription("Chat menu, Fix title pill").fetchSemanticsNode().screenBounds()

        composeRule.mainClock.autoAdvance = false
        open = true
        val frames = mutableListOf<Rect>()
        val areaHeights = mutableListOf<Int>()
        repeat(60) {
            composeRule.mainClock.advanceTimeByFrame()
            runCatching { composeRule.onNodeWithTag(ChatMenuDetailsTag).fetchSemanticsNode().screenBounds() }
                .getOrNull()?.let { frames += it }
            runCatching { composeRule.onNodeWithTag(ChatMenuScrollTag).fetchSemanticsNode().size.height }
                .getOrNull()?.let { areaHeights += it }
        }
        // The popup is its full height from the first frame: a growing popup window lags its
        // content and clipped the growing card on the phone.
        assertEquals("popup height changed during the morph: ${areaHeights.distinct()}", 1, areaHeights.distinct().size)
        // The popup measures where it sits on its first frame (drawn invisible), then starts on the pill.
        val first = frames.take(2).last()
        assertTrue("first card frame $first is not the pill $pill",
            near(first.left, pill.left) && near(first.top, pill.top) && near(first.width, pill.width) && near(first.height, pill.height))
        // It animates: several distinct in-between widths on the way to the open card.
        val widths = frames.map { it.width.toInt() }.distinct()
        assertTrue("only ${widths.size} distinct widths", widths.size >= 4)

        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        val card = composeRule.onNodeWithTag(ChatMenuDetailsTag).fetchSemanticsNode().screenBounds()
        val actions = composeRule.onNodeWithTag(ChatMenuActionsTag).fetchSemanticsNode().screenBounds()
        assertTrue("open card $card is not wider than the pill $pill", card.width > pill.width + 20f)
        assertTrue("open card top ${card.top} moved off the pill's top ${pill.top}", near(card.top, pill.top))
        assertTrue("actions $actions not below the card $card", actions.top >= card.bottom)
        composeRule.onNodeWithText("Share transcript").assertExists()
    }

    @Test
    fun reducedMotionSwitchesAtOnce() {
        android.provider.Settings.Global.putFloat(
            androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>().contentResolver,
            android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 0f,
        )
        setBar()
        composeRule.mainClock.autoAdvance = false
        open = true
        val widths = mutableListOf<Int>()
        repeat(20) {
            composeRule.mainClock.advanceTimeByFrame()
            runCatching { composeRule.onNodeWithTag(ChatMenuDetailsTag).fetchSemanticsNode().size.width }
                .getOrNull()?.let { widths += it }
        }
        assertTrue("menu never showed", widths.size >= 2)
        // The popup's first frame only measures where it sits (drawn invisible); from the first
        // visible frame on, the menu is at its full size.
        assertEquals("reduced motion animated through $widths", 1, widths.drop(1).distinct().size)
        assertTrue("not open at once: $widths", widths[1] > widths[0])
        open = false
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.onNodeWithTag(ChatMenuDetailsTag).assertDoesNotExist()
    }

    @Test
    fun closingShrinksBackIntoThePill() {
        setBar()
        val pill = composeRule.onNodeWithContentDescription("Chat menu, Fix title pill").fetchSemanticsNode().screenBounds()
        open = true
        composeRule.waitForIdle()
        // An action closes the menu and runs.
        composeRule.onNodeWithText("Refresh").performClick()
        assertFalse("action tap did not close the menu", open)
        assertTrue("action did not run", refreshed)
        open = true
        composeRule.waitForIdle()
        // The card's header (the pill's row) closes it, shrinking back into the pill.
        composeRule.mainClock.autoAdvance = false
        composeRule.onNodeWithContentDescription("Close chat menu").performClick()
        composeRule.mainClock.advanceTimeByFrame()
        assertFalse("header tap did not close the menu", open)
        val frames = mutableListOf<Rect>()
        repeat(90) {
            composeRule.mainClock.advanceTimeByFrame()
            runCatching { composeRule.onNodeWithTag(ChatMenuDetailsTag).fetchSemanticsNode().screenBounds() }
                .getOrNull()?.let { frames += it }
        }
        assertTrue("close did not animate", frames.map { it.width.toInt() }.distinct().size >= 4)
        val last = frames.last()
        assertTrue("last card frame $last is not back at the pill $pill", near(last.left, pill.left) && near(last.width, pill.width))
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(ChatMenuDetailsTag).assertDoesNotExist()
    }
}
