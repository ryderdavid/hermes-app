package com.ryderdavid.hermes.ui.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.input.TextFieldValue
import com.ryderdavid.hermes.ui.theme.HermesShapes
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class HermesTextFieldTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun typingReachesTheCallbackAndLabelShows() {
        var value by mutableStateOf("")
        composeRule.setContent {
            MaterialTheme { HermesTextField(value, { value = it }, label = { Text("Steer the worker") }) }
        }
        composeRule.onNodeWithText("Steer the worker").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("Steer the worker").performTextInput("go left")
        composeRule.waitForIdle()
        assertEquals("go left", value)
    }

    @Test
    fun textFieldValueOverloadEditsAndDisabledBlocksInput() {
        var value by mutableStateOf(TextFieldValue("draft"))
        composeRule.setContent {
            MaterialTheme {
                HermesTextField(value, { value = it }, placeholder = { Text("Reply") })
                HermesTextField("locked", {}, enabled = false, label = { Text("Locked") })
            }
        }
        composeRule.onNodeWithText("draft").performTextInput(" more")
        composeRule.waitForIdle()
        assertTrue(value.text, value.text.contains("more"))
        composeRule.onNodeWithText("locked").assertIsNotEnabled()
    }

    @Test
    fun singleLineFieldsArePillsAndMultiLineAreLarge() {
        assertEquals(HermesShapes.extraLarge, hermesTextFieldShape(HermesShapes, singleLine = true, maxLines = 1))
        assertEquals(HermesShapes.extraLarge, hermesTextFieldShape(HermesShapes, singleLine = false, maxLines = 1))
        assertEquals(HermesShapes.large, hermesTextFieldShape(HermesShapes, singleLine = false, maxLines = 6))
    }

    @Test
    fun ringShowsOnFocusInAccentAndAlwaysOnError() {
        val accent = Color.Blue
        val error = Color.Red
        assertEquals(Color.Transparent, hermesTextFieldRingColor(focused = false, isError = false, enabled = true, accent, error))
        assertEquals(accent, hermesTextFieldRingColor(focused = true, isError = false, enabled = true, accent, error))
        assertEquals(error, hermesTextFieldRingColor(focused = false, isError = true, enabled = true, accent, error))
        assertEquals(Color.Transparent, hermesTextFieldRingColor(focused = true, isError = false, enabled = false, accent, error))
    }

    @Test
    fun noStockOutlinedTextFieldsRemainInTheApp() {
        val src = listOf(File("src/main/java"), File("app/src/main/java")).first { it.isDirectory }
        val offenders = src.walkTopDown()
            .filter { it.isFile && it.extension == "kt" && it.name != "HermesTextField.kt" }
            .filter { f -> f.readLines().any { "OutlinedTextField(" in it } }
            .map { it.name }
            .toList()
        assertTrue("Use HermesTextField instead of OutlinedTextField in: $offenders", offenders.isEmpty())
    }
}
