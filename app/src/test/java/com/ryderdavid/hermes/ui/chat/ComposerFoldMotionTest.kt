package com.ryderdavid.hermes.ui.chat

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.text.input.TextFieldValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The composer grows and shrinks between folded and expanded over several frames. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class ComposerFoldMotionTest {

    @get:Rule
    val composeRule = createComposeRule()

    private var folded by mutableStateOf(true)

    private fun height(): Float = composeRule.onNodeWithTag("composer").getBoundsInRoot().let { (it.bottom - it.top).value }

    private fun setUp() {
        composeRule.setContent {
            MaterialTheme {
                Composer(
                    text = TextFieldValue(), onTextChange = {}, attachments = emptyList(),
                    attaching = false, running = false, canSend = false, sendOnEnter = false,
                    modelLabel = "Opus 5.5", onSend = {}, onStop = {}, onPickImages = {},
                    onPickFiles = {}, onRemoveAttachment = {}, onOpenModels = {},
                    folded = folded, onUnfold = { folded = false },
                    modifier = Modifier.testTag("composer"),
                )
            }
        }
        composeRule.waitForIdle()
    }

    /** Heights over the next 60 frames (~1 s) after [change]. */
    private fun framesAfter(change: () -> Unit): List<Float> {
        composeRule.mainClock.autoAdvance = false
        composeRule.runOnUiThread(change)
        return (0 until 60).map { composeRule.mainClock.advanceTimeByFrame(); height() }
    }

    @Test
    fun unfoldingGrowsOverSeveralFrames() {
        setUp()
        val start = height()
        val hs = framesAfter { folded = false }
        val end = hs.last()
        assertTrue("expands: $start -> $end", end > start + 40f)
        val between = hs.count { it > start + 1f && it < end - 1f }
        assertTrue("at least 4 in-between frames, got $between: $hs", between >= 4)
    }

    @Test
    fun foldingShrinksOverSeveralFrames() {
        folded = false
        setUp()
        val start = height()
        val hs = framesAfter { folded = true }
        val end = hs.last()
        assertTrue("folds: $start -> $end", end < start - 40f)
        val between = hs.count { it < start - 1f && it > end + 1f }
        assertTrue("at least 4 in-between frames, got $between: $hs", between >= 4)
    }

    @Test
    fun foldedHeightIsUnchangedAtRest() {
        // The pill keeps its 52 dp row + 4 dp padding (56 dp) look once the motion settles.
        setUp()
        assertEquals(56f, height(), 0.5f)
    }
}
