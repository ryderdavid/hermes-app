package com.ryderdavid.hermes.data.needsyou

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which chats need the owner: prompts, gateway waiting, and question replies, merged. */
class NeedsYouMergeTest {
    private val q1 = QuestionEntry("s1", "Ship it?", 10.0)
    private val q2 = QuestionEntry("s2", "Which one?", 20.0)

    @Test fun questionsPromptsAndWaitingMerge() {
        val state = mergeNeedsYou(
            questions = listOf(q1, q2),
            prompts = listOf(PromptChat(chatKey = "draft-1", sessionId = "s3", text = "Approve: rm -rf build")),
            waiting = setOf("s4"),
            working = emptySet(),
            handled = emptyMap(),
        )
        assertEquals(NeedsYouReason.Question("Ship it?"), state.reason("s1"))
        assertEquals(NeedsYouReason.Prompt("Approve: rm -rf build"), state.reason("s3"))
        assertEquals(NeedsYouReason.Prompt("Approve: rm -rf build"), state.reason("draft-1"))
        assertEquals(NeedsYouReason.Waiting, state.reason("s4"))
        assertNull(state.reason("s5"))
        assertEquals(4, state.count)
        assertEquals(setOf("s1", "s2", "s3", "s4"), state.sessionIds)
    }

    @Test fun aPromptOutranksAQuestionInTheSameChat() {
        val state = mergeNeedsYou(listOf(q1), listOf(PromptChat("k", "s1", "Pick one")), emptySet(), emptySet(), emptyMap())
        assertEquals(NeedsYouReason.Prompt("Pick one"), state.reason("s1"))
        assertEquals(1, state.count)
    }

    @Test fun aWorkingChatIsNotWaitingOnItsOldQuestion() {
        val state = mergeNeedsYou(listOf(q1), emptyList(), emptySet(), working = setOf("s1"), handled = emptyMap())
        assertFalse(state.has("s1"))
    }

    @Test fun markedHandledHidesThatQuestionButNotANewerOne() {
        val handled = mapOf("s1" to 10.0)
        assertFalse(mergeNeedsYou(listOf(q1), emptyList(), emptySet(), emptySet(), handled).has("s1"))
        assertTrue(mergeNeedsYou(listOf(q1.copy(askedAt = 30.0)), emptyList(), emptySet(), emptySet(), handled).has("s1"))
    }
}
