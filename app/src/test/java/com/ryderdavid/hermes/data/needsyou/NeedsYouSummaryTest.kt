package com.ryderdavid.hermes.data.needsyou

import com.ryderdavid.hermes.data.needsyou.NeedsYouFixtures.building
import com.ryderdavid.hermes.data.needsyou.NeedsYouFixtures.failed
import com.ryderdavid.hermes.data.needsyou.NeedsYouFixtures.installed
import com.ryderdavid.hermes.data.needsyou.NeedsYouFixtures.offerCard
import com.ryderdavid.hermes.data.needsyou.NeedsYouFixtures.questionChat
import com.ryderdavid.hermes.data.needsyou.NeedsYouFixtures.ready
import com.ryderdavid.hermes.data.needsyou.NeedsYouFixtures.waiting
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The one Needs you count the Home tab badge and Home's section header share
 * (spec chat-needs-you, change home-badge-counts-needs-you): one per row Home lists.
 */
class NeedsYouSummaryTest {
    private val none = NeedsYouState()

    @Test fun nothingCountsZero() {
        val s = needsYouSummary(none, emptyList(), emptyList(), null)
        assertEquals(0, s.count)
        assertTrue(s.isEmpty)
    }

    @Test fun chatsAloneCountOncePerChat() {
        val chats = mergeNeedsYou(
            questions = listOf(QuestionEntry("s1", "Ship it?", 1.0)),
            // Two requests in one chat, and an autopilot entry for the same session: one chat.
            prompts = listOf(PromptChat("k2", "s2", "Approve"), PromptChat("k2", "s2", "Pick"), PromptChat("s2", "s2", null)),
            waiting = setOf("s3"),
            working = emptySet(),
            handled = emptyMap(),
        )
        val s = needsYouSummary(chats, emptyList(), emptyList(), null)
        assertEquals(3, s.count)
        assertEquals(listOf("s2", "s3", "s1"), s.chats.map { it.id })
    }

    @Test fun workersAloneCountOncePerChat() {
        val s = needsYouSummary(none, listOf(WorkerAsk("k1", "s1", questions = 3), WorkerAsk("k2", null, questions = 1)), emptyList(), null)
        assertEquals(2, s.count)
    }

    @Test fun aChatWithNoWorkerQuestionIsNotAWorkerRow() {
        val s = needsYouSummary(none, listOf(WorkerAsk("k1", "s1", questions = 0)), emptyList(), null)
        assertEquals(0, s.count)
    }

    @Test fun offersAloneCountEach() {
        val s = needsYouSummary(none, emptyList(), listOf(offerCard("a"), offerCard("b")), null)
        assertEquals(2, s.count)
    }

    @Test fun thePendingBuildCountsOnlyWhileItWaitsOnTheOwner() {
        mapOf(waiting to 1, failed to 1, installed to 1, building to 0, ready to 0).forEach { (state, n) ->
            val s = needsYouSummary(none, emptyList(), emptyList(), state)
            assertEquals(state::class.simpleName, n, s.count)
            // The card is listed in every state.
            assertFalse(state::class.simpleName, s.isEmpty)
            assertEquals(state, s.pending)
        }
    }

    @Test fun everySourceCombined() {
        val chats = questionChat("s1")
        val s = needsYouSummary(chats, listOf(WorkerAsk("k2", "s2", 1)), listOf(offerCard()), waiting)
        assertEquals(4, s.count)
    }

    @Test fun aBuildAQuestionChatAndAWorkerQuestionCountThree() {
        val s = needsYouSummary(questionChat("s1"), listOf(WorkerAsk("k2", "s2", 1)), emptyList(), waiting)
        assertEquals(3, s.count)
    }

    @Test fun aChatInTwoSourcesCountsOnce() {
        // A chat with a pending request whose worker also asks: listed and counted once.
        val chats = mergeNeedsYou(emptyList(), listOf(PromptChat("k1", "s1", "Approve")), emptySet(), emptySet(), emptyMap())
        val byKey = needsYouSummary(chats, listOf(WorkerAsk("k1", null, 2)), emptyList(), null)
        assertEquals(1, byKey.count)
        assertTrue(byKey.workers.isEmpty())
        // A question chat whose worker also asks, matched by session id.
        val bySession = needsYouSummary(questionChat("s1"), listOf(WorkerAsk("k9", "s1", 1)), emptyList(), null)
        assertEquals(1, bySession.count)
        // The same worker chat reported twice.
        val twice = needsYouSummary(none, listOf(WorkerAsk("k1", "s1", 1), WorkerAsk("k1", "s1", 1)), emptyList(), null)
        assertEquals(1, twice.count)
    }

    @Test fun theCountEqualsTheRowsListed() {
        val s = needsYouSummary(questionChat("s1"), listOf(WorkerAsk("k2", "s2", 2)), listOf(offerCard()), building)
        val rows = s.chats.size + s.workers.size + s.offers.size + (if (s.pending != null) 1 else 0)
        // Every row but the building card, which is listed and not counted.
        assertEquals(rows - 1, s.count)
    }
}
