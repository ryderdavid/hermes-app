package com.ryderdavid.hermes.ui.chat

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.ryderdavid.hermes.core.model.PendingRequest
import com.ryderdavid.hermes.core.model.TranscriptItem
import com.ryderdavid.hermes.data.chat.RequestAnswer
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class, qualifiers = "w420dp-h2000dp")
class RequestCardsTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val question = PendingRequest.Clarify.Question(
        id = "q1",
        text = "How should the device check run?",
        choices = listOf("I drive the phone over ADB", "You do it on the phone", "Skip it"),
        recommended = "I drive the phone over ADB",
        multiSelect = false,
    )
    private val clarify = TranscriptItem.Request("r1", PendingRequest.Clarify("r1", null, listOf(question)))
    private val approval = TranscriptItem.Request(
        "r2",
        PendingRequest.Approval("r2", null, "adb install -r app.apk", "Install the build", "terminal", allowPermanent = true, cardOnly = false),
    )

    private val answers = mutableListOf<Pair<RequestAnswer, String>>()
    private var opened = 0

    private fun show(item: TranscriptItem.Request, context: String? = null) {
        composeRule.setContent {
            MaterialTheme {
                RequestCard(
                    item = item,
                    enabled = true,
                    onAnswer = { a, label -> answers += a to label },
                    context = context,
                    onOpenContext = if (context != null) ({ opened++ }) else null,
                )
            }
        }
    }

    @Test fun choiceThenSendAnswersWithThatChoice() {
        show(clarify)
        composeRule.onNodeWithText("Send answer").assertIsNotEnabled()
        composeRule.onNodeWithText("You do it on the phone").performClick()
        assertEquals(0, answers.size)
        composeRule.onNodeWithText("Send answer").assertIsEnabled().performClick()
        assertEquals(RequestAnswer.Clarify(mapOf("q1" to "You do it on the phone")), answers.single().first)
        assertEquals("Answered · You do it on the phone", answers.single().second)
    }

    @Test fun typedAnswerReplacesTheChoice() {
        show(clarify)
        composeRule.onNodeWithText("Skip it").performClick()
        composeRule.onNode(hasSetTextAction()).performTextInput("Wait until tomorrow")
        composeRule.onNodeWithText("Send answer").performClick()
        assertEquals(RequestAnswer.Clarify(mapOf("q1" to "Wait until tomorrow")), answers.single().first)
    }

    @Test fun recommendedChoiceIsTaggedSuggested() {
        show(clarify)
        composeRule.onNodeWithText("Suggested").assertExists()
    }

    @Test fun headerShowsTheChatAndOpensIt() {
        show(clarify, context = "Device check: model switch")
        composeRule.onNodeWithText("Device check: model switch").performClick()
        assertEquals(1, opened)
        assertEquals(0, answers.size)
    }

    @Test fun skipSendsEmptyAnswers() {
        show(clarify)
        composeRule.onNodeWithText("Skip").performClick()
        assertEquals(RequestAnswer.Clarify(mapOf("q1" to "")) to "Skipped", answers.single())
    }

    @Test fun approvalButtonsAnswer() {
        show(approval)
        composeRule.onNodeWithText("Approve once").performClick()
        composeRule.onNodeWithText("Deny").performClick()
        assertEquals(listOf<RequestAnswer>(RequestAnswer.Approval("once"), RequestAnswer.Approval("deny")), answers.map { it.first })
    }

    @Test fun choiceTextLinesUpWithTheFreeTextRow() {
        show(clarify)
        val choice = composeRule.onNodeWithText("Skip it", useUnmergedTree = true).getUnclippedBoundsInRoot().left
        val other = composeRule.onNodeWithText("Something else…", useUnmergedTree = true).getUnclippedBoundsInRoot().left
        assertEquals(other.value, choice.value, 0.5f)
    }

    @Test fun clarifyAnswerRules() {
        val multi = question.copy(multiSelect = true)
        assertEquals("Skip it", clarifyAnswer(question, setOf("Skip it"), "", otherActive = false))
        assertEquals("typed", clarifyAnswer(question, emptySet(), " typed ", otherActive = true))
        assertEquals("", clarifyAnswer(question, emptySet(), "typed", otherActive = false))
        // Multi-select keeps the choices' own order, then adds typed text.
        assertEquals(
            "I drive the phone over ADB, Skip it, also this",
            clarifyAnswer(multi, setOf("Skip it", "I drive the phone over ADB"), "also this", otherActive = true),
        )
        assertEquals("Skip it", clarifyAnswer(multi, setOf("Skip it"), "  ", otherActive = true))
    }
}
