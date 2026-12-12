package com.ryderdavid.hermes.data.selfbuild

import com.ryderdavid.hermes.core.model.Role
import com.ryderdavid.hermes.core.model.TranscriptItem
import com.ryderdavid.hermes.service.ImprovementNotifications
import com.ryderdavid.hermes.service.ImprovementSync
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SelfBuildNoticesTest {
    @Test fun onlyFourStatesNotify() {
        val kinds = RunState.entries.associateWith { SelfBuildNotices.kindOf(run("a", it.wire)) }
        assertEquals(NoticeKind.Ready, kinds[RunState.Ready])
        assertEquals(NoticeKind.Failed, kinds[RunState.Failed])
        assertEquals(NoticeKind.NeedsInput, kinds[RunState.NeedsInput])
        assertEquals(NoticeKind.Promoted, kinds[RunState.Promoted])
        assertEquals(4, kinds.values.count { it != null })
    }

    @Test fun diffLeavesOutWhatWasSeenAndOrdersOldestFirst() {
        val runs = listOf(
            run("new", "ready", updated = 30.0), run("mid", "failed", updated = 20.0), run("busy", "working", updated = 40.0), run("told", "promoted", updated = 10.0),
        )
        val seen = SelfBuildNotices.keys(listOf(runs[3]))
        assertEquals(listOf("mid", "new"), SelfBuildNotices.diff(runs, seen).map { it.run.id })
        assertTrue(SelfBuildNotices.diff(runs, SelfBuildNotices.keys(runs)).isEmpty())
    }

    @Test fun aSecondQuestionOnTheSameRunIsNew() {
        val first = run("a", "needs_input", question = RunQuestion("App or gateway?"))
        val second = run("a", "needs_input", question = RunQuestion("Which screen?"))
        assertEquals(1, SelfBuildNotices.diff(listOf(second), SelfBuildNotices.keys(listOf(first))).size)
    }

    @Test fun theSeenSetForgetsRunsThatLeftTheList() {
        val seen = SelfBuildNotices.keys(listOf(run("gone", "ready"), run("a", "failed")))
        val next = SelfBuildNotices.nextSeen(listOf(run("a", "failed"), run("b", "ready")), seen)
        assertEquals(setOf("a:1:failed", "b:1:ready"), next)
    }

    @Test fun aPollDecidesNoticesAndTheFirstPollTellsOnlyWhatWaits() {
        val runs = listOf(run("a", "ready"), run("b", "working"), run("old", "failed"))
        val first = ImprovementSync.decide(runs, seen = null)
        assertEquals(listOf("a"), first.notices.map { it.run.id })
        assertEquals(setOf("a:1:ready", "old:1:failed"), first.seen)
        val later = ImprovementSync.decide(runs + run("c", "failed", updated = 300.0), first.seen)
        assertEquals(listOf("c"), later.notices.map { it.run.id })
        assertEquals(setOf("a:1:ready", "old:1:failed", "c:1:failed"), later.seen)
        assertTrue(ImprovementSync.decide(runs, later.seen).notices.isEmpty())
    }

    private fun notice(run: Run) = SelfBuildNotice(SelfBuildNotices.kindOf(run)!!, run, SelfBuildNotices.keyOf(run)!!)

    @Test fun readySaysWhatChangedAndOffersInstallAndReview() {
        val n = ImprovementNotifications.describe(notice(run("a", "ready", title = "Model picker flickers", build = appBuild(), bead = "hc-a1b")), silentInstall = true, mainBehind = false, hideContent = false)
        assertEquals("Update ready on dev", n.title)
        assertEquals("Model picker flickers", n.text)
        assertTrue(n.bigText.contains("- The list keeps its rows."))
        assertTrue(n.bigText.endsWith("From hc-a1b"))
        assertEquals(listOf("Install", "Review"), n.actions.map { it.label })
        assertFalse(n.actions[0].opensApp) // silent: runs from the shade
        assertTrue(n.actions[1].opensApp)
        val loud = ImprovementNotifications.describe(notice(run("a", "ready", build = appBuild())), silentInstall = false, mainBehind = false, hideContent = false)
        assertTrue(loud.actions[0].opensApp) // Android will ask: open the review sheet instead
    }

    @Test fun aGatewayBuildHasNothingToInstall() {
        val n = ImprovementNotifications.describe(notice(run("a", "ready", build = gatewayBuild())), silentInstall = true, mainBehind = false, hideContent = false)
        assertEquals(listOf("Review"), n.actions.map { it.label })
    }

    @Test fun failedCarriesTheSummaryWithRetryAndDetails() {
        val n = ImprovementNotifications.describe(
            notice(run("a", "failed", title = "Model picker flickers", error = RunError("checking", "2 unit tests failed"), actions = listOf("retry"))),
            silentInstall = false, mainBehind = false, hideContent = false,
        )
        assertEquals("Improvement failed · Model picker flickers", n.title)
        assertEquals("2 unit tests failed", n.text)
        assertEquals(listOf("Retry", "Details"), n.actions.map { it.label })
        assertEquals(ImprovementNotifications.OP_RETRY, n.actions[0].op)
        assertTrue(n.urgent)
    }

    @Test fun aQuestionOffersUpToThreeAnswers() {
        val q = RunQuestion("App or gateway?", listOf(QuestionOption("app", "The app"), QuestionOption("gateway", "The gateway")))
        val n = ImprovementNotifications.describe(notice(run("a", "needs_input", question = q, actions = listOf("answer"))), false, false, false)
        assertEquals("Hermes has a question", n.title)
        assertEquals("App or gateway?", n.text)
        assertEquals(listOf("app", "gateway"), n.actions.map { it.optionId })
        assertTrue(n.actions.all { it.op == ImprovementNotifications.OP_ANSWER && !it.opensApp })
        val many = q.copy(options = (1..4).map { QuestionOption("o$it", "Option $it") })
        val open = ImprovementNotifications.describe(notice(run("a", "needs_input", question = many, actions = listOf("answer"))), false, false, false)
        assertEquals(listOf("Answer"), open.actions.map { it.label })
        assertTrue(open.actions.single().opensApp)
    }

    @Test fun promotedOffersRollBackInTheAppAndInstallOnlyWhenMainIsBehind() {
        val promoted = run("a", "promoted", title = "Model picker flickers", build = appBuild("app-main-0017", "3.0.0-compose.17", "com.ryderdavid.hermes_you.compose", channel = "stable"), actions = listOf("rollback"))
        val current = ImprovementNotifications.describe(notice(promoted), silentInstall = false, mainBehind = false, hideContent = false)
        assertEquals("Now on main: Model picker flickers", current.title)
        assertEquals(listOf("Roll back"), current.actions.map { it.label })
        assertTrue(current.actions.single().opensApp) // confirmed in the app, never from the shade
        val behind = ImprovementNotifications.describe(notice(promoted), silentInstall = false, mainBehind = true, hideContent = false)
        assertEquals(listOf("Install", "Roll back"), behind.actions.map { it.label })
    }

    @Test fun hiddenContentKeepsTheRunsWordsOut() {
        val q = RunQuestion("Secret question?", listOf(QuestionOption("y", "Yes")))
        val all = listOf(
            run("a", "ready", title = "Secret title", build = appBuild()),
            run("b", "failed", title = "Secret title", error = RunError(summary = "Secret summary")),
            run("c", "needs_input", title = "Secret title", question = q, actions = listOf("answer")),
            run("d", "promoted", title = "Secret title", build = appBuild()),
        ).map { ImprovementNotifications.describe(notice(it), silentInstall = true, mainBehind = true, hideContent = true) }
        all.forEach { n -> assertFalse(n.toString(), (n.title + n.text + n.bigText).contains("Secret")) }
        assertNull(all[2].actions.single().optionId)
    }

    @Test fun oneNotificationPerRun() {
        assertEquals(ImprovementNotifications.idFor("sb_1"), ImprovementNotifications.idFor("sb_1"))
        assertTrue(ImprovementNotifications.idFor("sb_1") != ImprovementNotifications.idFor("sb_2"))
    }

    // ---- The chat transcript: which message carries which run, and which rows are left out ----

    private fun user(key: String, text: String, at: Long? = null, failed: Boolean = false) = TranscriptItem.Message(key, Role.User, text, timestamp = at, failed = failed)
    private fun assistant(key: String, text: String) = TranscriptItem.Message(key, Role.Assistant, text)

    @Test fun aRunWhoseRequestTheGatewayRewroteStillBelongsToItsMessage() {
        // "@Hermes" alone was asked "what?", and the answer became the run's request (seen on the real gateway).
        val bare = listOf(user("local-1", "@Hermes", 100_000))
        val rewritten = run("a", "needs_input", created = 100.5, updated = 130.0, request = "@Hermes tidy the about page", title = "Tidy the about page")
        val d = SelfBuildTranscript.decorate(bare, listOf(rewritten), setOf("ws-1"), nowMs = 200_000)
        assertEquals("a", d.runs["local-1"]?.id)
        assertTrue(d.missed.isEmpty() && d.pending.isEmpty())
        // Not a run filed at another time, nor one from another chat.
        assertNull(SelfBuildTranscript.decorate(bare, listOf(run("b", "ready", created = 900.0, request = "@Hermes other")), setOf("ws-1"), 200_000).runs["local-1"])
        assertNull(SelfBuildTranscript.decorate(bare, listOf(rewritten.copy(origin = rewritten.origin?.copy(sessionId = "ws-9"))), setOf("ws-1"), 200_000).runs["local-1"])
        // Words win over time: the exact request keeps its own message.
        val two = listOf(user("local-1", "@Hermes", 100_000), user("local-2", "@Hermes fix it", 101_000))
        val both = SelfBuildTranscript.decorate(two, listOf(rewritten, run("c", "working", created = 101.2)), setOf("ws-1"), 200_000)
        assertEquals("a", both.runs["local-1"]?.id)
        assertEquals("c", both.runs["local-2"]?.id)
    }

    @Test fun aTaggedReplyToAQuestionIsAnAnswerNotARequestThatWentMissing() {
        val asked = run("a", "needs_input", created = 100.0, updated = 101.0)
        val items = listOf(user("local-1", "@Hermes fix it", 100_000), user("local-2", "@Hermes app", 160_000))
        val waiting = SelfBuildTranscript.decorate(items, listOf(asked), setOf("ws-1"), nowMs = 161_000)
        assertEquals("a", waiting.runs["local-1"]?.id)
        assertTrue(waiting.pending.isEmpty())
        // Answered: the run moved on right after the reply.
        val after = SelfBuildTranscript.decorate(items, listOf(run("a", "working", created = 100.0, updated = 161.0)), setOf("ws-1"), nowMs = 200_000)
        assertTrue(after.missed.isEmpty() && after.pending.isEmpty())
    }

    @Test fun aTaggedMessageCarriesItsRunAndTheAcknowledgementIsHidden() {
        val items = listOf(
            user("u1", "@Hermes fix it", 100_000),
            assistant("a1", "Filed hc-1 (app). I'll tell you when a dev build is ready.").copy(selfBuildKey = "r1-adm_1-1"),
            user("u2", "what is the weather"),
            assistant("a2", "Filed hc-2 (app). I'll tell you when a dev build is ready.").copy(selfBuildKey = "r2-adm_2-1"),
            assistant("a3", "Sunny."),
        )
        val d = SelfBuildTranscript.decorate(items, listOf(run("r1", "working", bead = "hc-1")), setOf("ws-1"), nowMs = 200_000)
        assertEquals(mapOf("u1" to "r1"), d.runs.mapValues { it.value.id })
        assertEquals(setOf("a1"), d.hidden) // r2 is not in the list, so its row stays
        assertTrue(d.pending.isEmpty())
    }

    @Test fun theSameRequestSentTwiceGetsTwoRuns() {
        val items = listOf(user("u1", "@Hermes fix it", 100_000), user("u2", "@Hermes fix it", 500_000))
        val runs = listOf(run("r2", "working", created = 501.0), run("r1", "ready", created = 101.0))
        val d = SelfBuildTranscript.decorate(items, runs, setOf("ws-1"), nowMs = 600_000)
        assertEquals(mapOf("u1" to "r1", "u2" to "r2"), d.runs.mapValues { it.value.id })
    }

    @Test fun aTagJustSentIsPendingUntilItsRunArrivesOrTheWindowCloses() {
        val sent = listOf(user("local-1", "@Hermes fix it", 100_000))
        assertEquals(setOf("local-1"), SelfBuildTranscript.decorate(sent, emptyList(), setOf("ws-1"), nowMs = 105_000).pending)
        // Sent after the clock was last read: still pending, from the first frame.
        assertEquals(setOf("local-1"), SelfBuildTranscript.decorate(sent, emptyList(), setOf("ws-1"), nowMs = 99_000).pending)
        // No run within the window: it was not picked up, and says so for a while.
        val late = SelfBuildTranscript.decorate(sent, emptyList(), setOf("ws-1"), nowMs = 100_000 + SelfBuildTranscript.PENDING_WINDOW_MS + 1)
        assertTrue(late.pending.isEmpty())
        assertEquals(setOf("local-1"), late.missed)
        assertTrue(SelfBuildTranscript.decorate(sent, emptyList(), setOf("ws-1"), nowMs = 100_000 + SelfBuildTranscript.MISSED_WINDOW_MS + 1).missed.isEmpty())
        // With the feature off a tag is an ordinary message: nothing is awaited.
        val off = SelfBuildTranscript.decorate(sent, emptyList(), setOf("ws-1"), nowMs = 105_000, awaiting = false)
        assertTrue(off.pending.isEmpty() && off.missed.isEmpty())
        // From stored history (not sent by this screen), or failed to send: never pending.
        assertTrue(SelfBuildTranscript.decorate(listOf(user("m-7", "@Hermes fix it", 100_000)), emptyList(), setOf("ws-1"), 110_000).pending.isEmpty())
        assertTrue(SelfBuildTranscript.decorate(listOf(user("local-2", "@Hermes fix it", 100_000, failed = true)), emptyList(), setOf("ws-1"), 110_000).pending.isEmpty())
    }

    @Test fun runsOfOtherChatsAndUntaggedMessagesGetNothing() {
        val items = listOf(user("u1", "@Hermes fix it"), user("u2", "tell @Hermes to fix it"))
        val d = SelfBuildTranscript.decorate(items, listOf(run("r1", "working", session = "ws-other")), setOf("ws-1"), 0)
        assertTrue(d.runs.isEmpty())
        assertTrue(d.hidden.isEmpty())
    }
}
