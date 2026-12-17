package com.ryderdavid.hermes.data.needsyou

import com.ryderdavid.hermes.data.devloop.BuildRun
import com.ryderdavid.hermes.data.devloop.BuildRunState
import com.ryderdavid.hermes.data.devloop.OfferCard
import com.ryderdavid.hermes.data.devloop.OfferProgress
import com.ryderdavid.hermes.data.devloop.PendingBuild
import com.ryderdavid.hermes.data.devloop.PendingCardState
import com.ryderdavid.hermes.data.devloop.offer

/** Pending build cards in every state, and a build offer, for the Needs you count tests. */
object NeedsYouFixtures {
    val pending = PendingBuild(base = null, main = "9f2a", changes = emptyList(), build = null)
    private fun run(state: BuildRunState) = BuildRun(state, null, emptyList(), "9f2a", emptyList(), null, null, null, null, null)

    val waiting = PendingCardState.Waiting(pending)
    val building = PendingCardState.Building(pending, run(BuildRunState.Building), emptyList())
    val ready = PendingCardState.Ready(pending, run(BuildRunState.Done), offer(), OfferProgress.Downloading())
    val installed = PendingCardState.Installed(pending, run(BuildRunState.Done), offer())
    val failed = PendingCardState.Failed(pending, run(BuildRunState.Failed))

    fun offerCard(id: String = "off_1") = OfferCard(offer(id = id), OfferProgress.Idle, null)

    /** One chat that ended with a question ([sessionId]). */
    fun questionChat(sessionId: String) =
        mergeNeedsYou(listOf(QuestionEntry(sessionId, "Ship it?", 1.0)), emptyList(), emptySet(), emptySet(), emptyMap())
}
