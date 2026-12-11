package com.ryderdavid.hermes.ui.projects

import com.ryderdavid.hermes.data.selfbuild.ReleaseBranch
import com.ryderdavid.hermes.data.selfbuild.ReleaseBranchRun
import com.ryderdavid.hermes.data.selfbuild.Run
import com.ryderdavid.hermes.data.selfbuild.RunAction
import com.ryderdavid.hermes.data.selfbuild.RunError
import com.ryderdavid.hermes.ui.improvements.PROMOTE_AGAIN_LABEL
import com.ryderdavid.hermes.ui.improvements.PROMOTE_LABEL
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

/** A "Not merged" row that is a ready improvement offers the run card's Promote button (hermes-agent-5vu). */
class ReleaseBranchPromoteTest {
    private fun run(id: String, state: String = "ready", actions: List<String> = listOf(RunAction.PROMOTE), error: RunError? = null) =
        Run(id = id, stateWire = state, targetWire = "gateway", title = "Fix it", actions = actions, error = error)

    private fun branch(runId: String?, state: String = "ready") = ReleaseBranch(
        branch = "selfbuild/hermes-agent-wjn",
        halves = listOf("gateway"),
        pushed = "no",
        run = runId?.let { ReleaseBranchRun(it, state) },
    )

    @Test fun readyImprovementRowPromotesItsRunWithTheCardsLabel() {
        val ready = run("sb_1")
        val found = promotableRun(branch("sb_1"), listOf(run("sb_other"), ready))
        assertSame(ready, found)
        assertEquals(PROMOTE_LABEL, promoteLabel(found!!))
        assertEquals("Promote to main…", promoteLabel(found))
    }

    @Test fun rowWithoutARunHasNoPromoteButton() {
        assertNull(promotableRun(branch(null), listOf(run("sb_1"))))
    }

    @Test fun runTheGatewayDoesNotOfferToPromoteHasNoButton() {
        assertNull(promotableRun(branch("sb_1", "working"), listOf(run("sb_1", state = "working", actions = emptyList()))))
    }

    @Test fun runNotLoadedYetHasNoButton() {
        assertNull(promotableRun(branch("sb_1"), emptyList()))
    }

    @Test fun failedPromotionSaysTryAgainLikeTheCard() {
        val failed = run("sb_1", state = "failed", error = RunError(phase = RunError.PHASE_PROMOTING))
        assertEquals(PROMOTE_AGAIN_LABEL, promoteLabel(promotableRun(branch("sb_1", "failed"), listOf(failed))!!))
    }
}
