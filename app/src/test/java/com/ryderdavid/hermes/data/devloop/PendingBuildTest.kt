package com.ryderdavid.hermes.data.devloop

import com.ryderdavid.hermes.core.json.HermesJson
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** `GET /pending` as docs/CLIENT.md (hermes-dev-loop) shows it, and the card it makes. */
class PendingBuildTest {
    private fun parse(json: String) = PendingBuild.parse(HermesJson.parseToJsonElement(json).jsonObject)!!

    @Test fun parsesTheWaitingViewFromClientMd() {
        val p = parse(pendingJson())
        assertEquals("3.0.0-compose.83", p.base?.version)
        assertEquals("off_20261214120000_ab12cd", p.base?.offer)
        assertEquals(MAIN, p.main)
        assertEquals(2, p.changes.size)
        val card = p.changes[0]
        assertEquals("Adds the model usage hairline", card.title)
        assertEquals("t_1cfbfdf5", card.card)
        assertEquals("hermes-app-8ue", card.bead)
        assertEquals(listOf("hairline under the model pill", "quota cards"), card.changes)
        assertEquals("t_1cfbfdf5 · hermes-app-8ue", card.ref)
        val hand = p.changes[1]
        assertNull(hand.card)
        assertEquals("3b9e0000aa", hand.ref)
        assertNull(p.build)
    }

    @Test fun parsesABuildAndItsOffer() {
        val p = parse(pendingJson(build = buildJson("done", offer = pendingOfferJson())))
        val run = p.build!!
        assertEquals(BuildRunState.Done, run.state)
        assertEquals("bump back to main", run.step)
        assertEquals(2, run.changes.size)
        val o = run.offer!!
        assertEquals(OfferState.Approved, o.state)
        assertEquals(listOf("hermes-app-1111", "hermes-app-2222"), o.cards.mapNotNull { it.bead })
        assertEquals(MAIN, o.main)
        assertEquals(BuildRunState.Unknown, BuildRunState.of("queued"))
        assertNull(PendingBuild.parse(HermesJson.parseToJsonElement("""{"ok":true,"changes":[]}""").jsonObject))
    }

    @Test fun noChangesNoBuildShowsNothing() {
        assertNull(pendingCardState(parse(pendingJson(changes = "[]")), PendingLocal()))
        assertNull(pendingCardState(null, PendingLocal()))
    }

    @Test fun waitingListsEveryChange() {
        val s = pendingCardState(parse(pendingJson()), PendingLocal())
        assertTrue(s is PendingCardState.Waiting)
        assertEquals(2, s!!.pending.changes.size)
    }

    @Test fun notYetHidesUntilMainMoves() {
        val p = parse(pendingJson())
        assertNull(pendingCardState(p, PendingLocal(dismissedMain = MAIN)))
        val moved = parse(pendingJson(main = "aaaa000000000000000000000000000000000000"))
        assertTrue(pendingCardState(moved, PendingLocal(dismissedMain = MAIN)) is PendingCardState.Waiting)
    }

    @Test fun buildingNamesChangesMergedSinceTheTap() {
        val p = parse(pendingJson(
            changes = "[${changeJson("c3", "Late")}, ${changeJson("c2", "B")}, ${changeJson("c1", "A")}]",
            build = buildJson("building", changes = "[${changeJson("c2", "B")}, ${changeJson("c1", "A")}]"),
        ))
        val s = pendingCardState(p, PendingLocal(dismissedMain = MAIN)) // a build shows even after Not yet
        assertTrue(s is PendingCardState.Building)
        assertEquals(listOf("c3"), (s as PendingCardState.Building).late.map { it.commit })
    }

    @Test fun buildPhasesFollowTheSteps() {
        val run = parse(pendingJson(build = buildJson("building", step = "release build"))).build!!
        assertEquals(
            listOf(PhaseStatus.Done, PhaseStatus.Done, PhaseStatus.Running, PhaseStatus.Todo),
            run.phases().map { it.second },
        )
        val failed = parse(pendingJson(build = buildJson("failed", step = "checks", error = "checks failed: lint"))).build!!
        assertEquals(PhaseStatus.Failed, failed.phases().first().second)
        val done = parse(pendingJson(build = buildJson("done", offer = pendingOfferJson()))).build!!
        assertTrue(done.phases().all { it.second == PhaseStatus.Done })
    }

    @Test fun readyWhenTheBuildIsDoneAndNotInstalledHere() {
        val p = parse(pendingJson(changes = "[]", build = buildJson("done", offer = pendingOfferJson())))
        val s = pendingCardState(p, PendingLocal(), installedVersion = { 85L })
        assertTrue(s is PendingCardState.Ready)
        assertEquals(OfferProgress.Idle, (s as PendingCardState.Ready).progress)
        val downloading = pendingCardState(p, PendingLocal(), progress = mapOf(PENDING_OFFER to OfferProgress.Downloading))
        assertEquals(OfferProgress.Downloading, (downloading as PendingCardState.Ready).progress)
    }

    @Test fun installedOnceTheInstallerHasItOrThePhoneRunsIt() {
        val p = parse(pendingJson(changes = "[]", build = buildJson("done", offer = pendingOfferJson())))
        assertTrue(pendingCardState(p, PendingLocal(), installedVersion = { 86L }) is PendingCardState.Installed)
        assertTrue(
            pendingCardState(p, PendingLocal(), progress = mapOf(PENDING_OFFER to OfferProgress.HandedToInstaller)) is PendingCardState.Installed,
        )
        // Keep working / Wrap up: the card goes; changes merged during the build wait as usual.
        assertNull(pendingCardState(p, PendingLocal(finishedOffer = PENDING_OFFER), installedVersion = { 86L }))
        val more = parse(pendingJson(build = buildJson("done", offer = pendingOfferJson())))
        assertTrue(pendingCardState(more, PendingLocal(finishedOffer = PENDING_OFFER)) is PendingCardState.Waiting)
    }

    @Test fun failedShowsTheStepAndErrorUntilNotYet() {
        val p = parse(pendingJson(build = buildJson("failed", step = "checks", error = "checks failed: lint")))
        val s = pendingCardState(p, PendingLocal())
        assertTrue(s is PendingCardState.Failed)
        assertEquals("checks failed: lint", (s as PendingCardState.Failed).run.error)
        assertNull(pendingCardState(p, PendingLocal(dismissedMain = MAIN)))
    }

    @Test fun startingAndAStartErrorShowOnTheWaitingCard() {
        val s = pendingCardState(parse(pendingJson()), PendingLocal(), starting = true, startError = "offline")
        assertEquals(true, (s as PendingCardState.Waiting).starting)
        assertEquals("offline", s.error)
    }

    @Test fun wrapUpNamesEveryBead() {
        val o = parse(pendingJson(build = buildJson("done", offer = pendingOfferJson()))).build!!.offer!!
        val prompt = pendingWrapUpPrompt(o)
        assertTrue(prompt, prompt.contains("3.0.0-compose.86"))
        assertTrue(prompt, prompt.contains("hermes-app-1111") && prompt.contains("hermes-app-2222"))
        assertTrue(prompt, prompt.contains("t_aaaa1111") && prompt.contains("t_bbbb2222"))
        assertTrue(prompt, prompt.contains("OpenSpec"))
    }
}
