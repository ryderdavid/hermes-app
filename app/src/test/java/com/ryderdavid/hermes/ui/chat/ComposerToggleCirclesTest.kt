package com.ryderdavid.hermes.ui.chat

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Autopilot and Visual are 40dp icon-only circles beside the model pill (hermes-app-t2m). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class ComposerToggleCirclesTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun setComposer(autopilot: () -> Boolean?, visual: () -> Boolean?, onAutopilot: () -> Unit, onVisual: () -> Unit) {
        composeRule.setContent {
            MaterialTheme {
                Composer(
                    text = TextFieldValue(),
                    onTextChange = {},
                    attachments = emptyList(),
                    attaching = false,
                    running = false,
                    canSend = false,
                    sendOnEnter = false,
                    modelLabel = "Gemini 2.5 Pro",
                    modelProvider = "google",
                    onSend = {},
                    onStop = {},
                    onPickImages = {},
                    onPickFiles = {},
                    onRemoveAttachment = {},
                    onOpenModels = {},
                    autopilot = autopilot(),
                    onToggleAutopilot = onAutopilot,
                    visualMode = visual(),
                    onToggleVisualMode = onVisual,
                )
            }
        }
    }

    @Test
    fun autopilotIsA40dpCircleWithNoTextAndTogglesItsLabel() {
        var on by mutableStateOf(false)
        setComposer({ on }, { null }, { on = !on }, {})

        composeRule.onNodeWithContentDescription("Autopilot off")
            .assertWidthIsEqualTo(40.dp)
            .assertHeightIsEqualTo(40.dp)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch))
            .assertIsOff()
        assertEquals(0, composeRule.onAllNodesWithText("Autopilot off", useUnmergedTree = true).fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithText("Autopilot", useUnmergedTree = true).fetchSemanticsNodes().size)

        composeRule.onNodeWithContentDescription("Autopilot off").performClick()
        assertTrue(on)
        composeRule.onNodeWithContentDescription("Autopilot on").assertIsOn()
    }

    @Test
    fun visualIsA40dpCircleWithNoTextAndTogglesItsLabel() {
        var on by mutableStateOf(true)
        setComposer({ null }, { on }, {}, { on = !on })

        composeRule.onNodeWithContentDescription("Visual mode on")
            .assertWidthIsEqualTo(40.dp)
            .assertHeightIsEqualTo(40.dp)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch))
            .assertIsOn()
        assertEquals(0, composeRule.onAllNodesWithText("Visual", useUnmergedTree = true).fetchSemanticsNodes().size)

        composeRule.onNodeWithContentDescription("Visual mode on").performClick()
        assertFalse(on)
        composeRule.onNodeWithContentDescription("Visual mode off").assertIsOff()
    }

    @Test
    fun modelPillCompactsOnlyWhenTheRowIsCrowded() {
        assertFalse(modelPillCompact(starters = false, toggles = 0))
        assertFalse(modelPillCompact(starters = false, toggles = 1))
        assertFalse(modelPillCompact(starters = true, toggles = 0))
        assertTrue(modelPillCompact(starters = true, toggles = 1))
        assertTrue(modelPillCompact(starters = false, toggles = 2))
    }
}
