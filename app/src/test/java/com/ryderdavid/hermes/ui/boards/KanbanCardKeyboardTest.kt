package com.ryderdavid.hermes.ui.boards

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasScrollToKeyAction
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The card's composer stays above the keyboard (hermes-app-ua0). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class, qualifiers = "w400dp-h800dp")
class KanbanCardKeyboardTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test fun keyboardOverlapLeavesOutWhatIsAlreadyPadded() {
        assertEquals(0.dp, keyboardOverlap(ime = 0.dp, alreadyPadded = 48.dp))
        assertEquals(252.dp, keyboardOverlap(ime = 300.dp, alreadyPadded = 48.dp))
        assertEquals(0.dp, keyboardOverlap(ime = 30.dp, alreadyPadded = 48.dp))
    }

    @Test fun composerEndsAboveAKeyboardThatOpensAfterFocus() {
        val viewport = 800.dp
        var keyboard by mutableStateOf(0.dp)
        composeRule.setContent {
            MaterialTheme {
                Box(Modifier.height(viewport)) {
                    CardList(keyboard = keyboard, modifier = Modifier) {
                        item(key = "filler") { Spacer(Modifier.fillMaxWidth().height(1400.dp)) }
                        item(key = "composer") {
                            Composer(sending = false, running = true, keyboard = keyboard, modifier = Modifier.fillMaxWidth(), send = { true })
                        }
                    }
                }
            }
        }
        // Scroll down to the field and tap it (it is at the bottom of the full-height viewport), then the keyboard opens.
        composeRule.onNode(hasScrollToKeyAction()).performScrollToKey("composer")
        composeRule.onNode(hasSetTextAction()).performClick()
        composeRule.waitForIdle()
        keyboard = 300.dp
        composeRule.waitForIdle()
        val bottom: Dp = composeRule.onNode(hasSetTextAction()).getBoundsInRoot().bottom
        assertTrue("composer bottom $bottom is under the keyboard top ${viewport - keyboard}", bottom <= viewport - keyboard)
    }
}
