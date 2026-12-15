package com.ryderdavid.hermes.ui.chat

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.input.TextFieldValue
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The folded composer pill takes taps across its whole shape, not just the text box. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class FoldedComposerTouchTest {

    @get:Rule
    val composeRule = createComposeRule()

    private var unfolded = 0
    private var sent = 0

    private fun folded(canSend: Boolean = false) {
        composeRule.setContent {
            MaterialTheme {
                Composer(
                    text = TextFieldValue(if (canSend) "hi" else ""), onTextChange = {},
                    attachments = emptyList(), attaching = false, running = false,
                    canSend = canSend, sendOnEnter = false, modelLabel = null,
                    onSend = { sent++ }, onStop = {}, onPickImages = {}, onPickFiles = {},
                    onRemoveAttachment = {}, onOpenModels = {},
                    folded = true, onUnfold = { unfolded++ },
                    modifier = Modifier.testTag("folded-composer"),
                )
            }
        }
    }

    @Test
    fun tappingThePillsTopEdgeUnfoldsIt() {
        folded()
        // 2 px from the top, mid-width: inside the pill's vertical padding, outside the old text box.
        composeRule.onNodeWithTag("folded-composer").performTouchInput {
            click(Offset(width * 0.5f, 2f))
        }
        assertEquals(1, unfolded)
    }

    @Test
    fun tappingSendOnTheFoldedPillOnlySends() {
        folded(canSend = true)
        composeRule.onNodeWithContentDescription("Send").performClick()
        assertEquals(1, sent)
        assertEquals(0, unfolded)
    }
}
