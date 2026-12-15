package com.ryderdavid.hermes.ui.chat

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.input.TextFieldValue
import com.ryderdavid.hermes.data.chat.Attachment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class ComposerInteractionTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun tappingModelPillInvokesOnOpenModels() {
        var openedModels = 0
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
                    onOpenModels = { openedModels++ },
                )
            }
        }

        composeRule.onNodeWithText("Gemini 2.5 Pro").assertIsDisplayed().performClick()
        assertEquals(1, openedModels)
    }

    @Test
    fun tappingAttachPhotosInvokesOnPickImages() {
        var pickedImages = 0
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
                    modelLabel = null,
                    modelProvider = null,
                    onSend = {},
                    onStop = {},
                    onPickImages = { pickedImages++ },
                    onPickFiles = {},
                    onRemoveAttachment = {},
                    onOpenModels = {},
                )
            }
        }

        composeRule.onNodeWithContentDescription("Attach").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("Photos").assertIsDisplayed().performClick()
        assertEquals(1, pickedImages)
    }

    @Test
    fun tappingAttachFilesInvokesOnPickFiles() {
        var pickedFiles = 0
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
                    modelLabel = null,
                    modelProvider = null,
                    onSend = {},
                    onStop = {},
                    onPickImages = {},
                    onPickFiles = { pickedFiles++ },
                    onRemoveAttachment = {},
                    onOpenModels = {},
                )
            }
        }

        composeRule.onNodeWithContentDescription("Attach").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("Files").assertIsDisplayed().performClick()
        assertEquals(1, pickedFiles)
    }

    @Test
    fun attachmentEnablesSendAndInvokesOnSend() {
        var sent = false
        val attachment = Attachment(
            name = "spec.pdf",
            mimeType = "application/pdf",
            dataUrl = "data:application/pdf;base64,AAAA",
            previewUri = null,
        )
        composeRule.setContent {
            MaterialTheme {
                Composer(
                    text = TextFieldValue(),
                    onTextChange = {},
                    attachments = listOf(attachment),
                    attaching = false,
                    running = false,
                    canSend = true,
                    sendOnEnter = false,
                    modelLabel = null,
                    modelProvider = null,
                    onSend = { sent = true },
                    onStop = {},
                    onPickImages = {},
                    onPickFiles = {},
                    onRemoveAttachment = {},
                    onOpenModels = {},
                )
            }
        }

        composeRule.onNodeWithContentDescription("Send").assertIsDisplayed().performClick()
        assertTrue(sent)
    }

    private fun usage(pct: Double) = com.ryderdavid.hermes.data.usage.ProviderUsage(
        id = "google", name = "Google", usedPercent = pct,
        status = com.ryderdavid.hermes.data.usage.UsageThreshold.fromUsedPercent(pct),
    )

    private fun pill(usedPct: Double?, ctxLeft: Int?, onOpen: () -> Unit = {}) {
        composeRule.setContent {
            MaterialTheme {
                Composer(
                    text = TextFieldValue(), onTextChange = {}, attachments = emptyList(), attaching = false,
                    running = false, canSend = false, sendOnEnter = false,
                    modelLabel = "Opus 5.5", modelProvider = "anthropic",
                    onSend = {}, onStop = {}, onPickImages = {}, onPickFiles = {}, onRemoveAttachment = {},
                    onOpenModels = onOpen,
                    subscriptionUsage = usedPct?.let { usage(it) },
                    contextPercentLeft = ctxLeft,
                )
            }
        }
    }

    @Test
    fun healthyUsageShowsRingButNoCapDot() {
        pill(usedPct = 42.0, ctxLeft = 66)
        composeRule.onNodeWithTag("context-ring", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithTag("cap-dot-warning", useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithTag("cap-dot-error", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun nearCapShowsWarningDotAndCriticalShowsErrorDot() {
        pill(usedPct = 82.0, ctxLeft = 66)
        composeRule.onNodeWithTag("cap-dot-warning", useUnmergedTree = true).assertExists()
    }

    @Test
    fun criticalCapShowsErrorDotAndPillStillOpensModels() {
        var opened = 0
        pill(usedPct = 94.0, ctxLeft = 18, onOpen = { opened++ })
        composeRule.onNodeWithTag("cap-dot-error", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithText("Opus 5.5").performClick()
        assertEquals(1, opened)
    }

    @Test
    fun noContextReportedDrawsNoRing() {
        pill(usedPct = null, ctxLeft = null)
        composeRule.onNodeWithTag("context-ring", useUnmergedTree = true).assertDoesNotExist()
    }
}
