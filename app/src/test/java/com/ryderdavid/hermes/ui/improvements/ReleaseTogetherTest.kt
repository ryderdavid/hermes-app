package com.ryderdavid.hermes.ui.improvements

import com.ryderdavid.hermes.data.selfbuild.Progress
import com.ryderdavid.hermes.data.selfbuild.ProgressDevice
import com.ryderdavid.hermes.data.selfbuild.ProgressMain
import com.ryderdavid.hermes.data.selfbuild.Run
import com.ryderdavid.hermes.data.selfbuild.RunError
import com.ryderdavid.hermes.data.selfbuild.appBuild
import com.ryderdavid.hermes.data.selfbuild.gatewayBuild
import com.ryderdavid.hermes.data.selfbuild.run
import com.ryderdavid.hermes.data.update.InstallState
import com.ryderdavid.hermes.data.update.InstallStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** "Release together" (design "Release together"): when it is offered, and what it says. */
class ReleaseTogetherTest {
    private val all = listOf("promote_all")
    private val opened = ProgressDevice("passed", "connected", "KFONWI", "9", "", "dev")
    private val away = ProgressDevice("not_tried", "", "", "", "tablet away", "dev")

    private fun ready(id: String, created: Double = 100.0, title: String = "Fix $id", target: String = "app", device: ProgressDevice = opened, actions: List<String> = listOf("promote")): Run =
        run(id, "ready", created = created, title = title, target = target, build = if (target == "app") appBuild() else gatewayBuild(), actions = actions)
            .copy(progress = Progress(device, ProgressMain()))

    private fun onMain(id: String, n: Int, with: Int, target: String = "app"): Run =
        run(id, "promoted", target = target, build = if (target == "app") appBuild() else gatewayBuild())
            .copy(progress = Progress(opened, ProgressMain("done", if (target == "app") "3.0.0-compose.$n" else "live/20261212-0900", n.toLong(), "v3.0.0-compose.$n", 1.0, with)))

    @Test fun itIsOfferedFromTwoReadyFixesAndOnlyWhenTheGatewaySaysItCan() {
        assertTrue(offersReleaseTogether(2, all))
        assertTrue(offersReleaseTogether(5, all))
        assertFalse("one ready fix has its own Promote button", offersReleaseTogether(1, all))
        assertFalse(offersReleaseTogether(0, all))
    }

    @Test fun aListWithoutActionsShowsNoReleaseTogether() {
        // An older gateway sends no list actions, and a page without the socket is given none.
        assertFalse(offersReleaseTogether(3, emptyList()))
        assertFalse(offersReleaseTogether(3, listOf("something_newer")))
    }

    @Test fun onlyFixesThatAreReadyAndPromotableCountOldestFirst() {
        val runs = listOf(
            ready("newest", created = 300.0), ready("oldest", created = 100.0), ready("middle", created = 200.0),
            ready("rest-only", actions = emptyList()),
            run("failed", "failed", actions = listOf("promote"), error = RunError(phase = "promoting", summary = "The release failed")),
            run("working", "working"), onMain("done", 38, 1),
        )
        assertEquals(listOf("oldest", "middle", "newest"), readyTogether(runs).map { it.id })
        assertEquals("3 fixes are ready on dev", releaseBarText(readyTogether(runs).size))
        assertEquals("2 fixes are ready on dev", releaseBarText(2))
    }

    @Test fun theDialogListsEachFixWithWhatTheTestDeviceSaw() {
        val rows = tickRows(listOf(ready("a", title = "Model picker no longer flickers"), ready("b", title = "Shorter titles", device = away)))
        assertEquals(TickRow("a", "Model picker no longer flickers", "Opened, connected", passed = true), rows[0])
        assertEquals(TickRow("b", "Shorter titles", "Not tried: tablet away", passed = false), rows[1])
    }

    @Test fun theDialogSaysInOneLineWhatWillBeMade() {
        val app = listOf(ready("a"), ready("b"), ready("c"))
        assertEquals("One app release, 3.0.0-compose.39, with 3 fixes.", releaseLine(app, nextAppVersion("3.0.0-compose.38")))
        assertEquals("One app release, 3.0.0-compose.39, with 1 fix.", releaseLine(app.take(1), "3.0.0-compose.39"))
        assertEquals("One app release, with 2 fixes.", releaseLine(app.take(2), nextAppVersion(null)))
        assertEquals("One gateway deploy, with 2 fixes.", releaseLine(listOf(ready("g", target = "gateway"), ready("h", target = "gateway")), "3.0.0-compose.39"))
        assertEquals(
            "One gateway deploy, then one app release, 3.0.0-compose.39, with 2 fixes.",
            releaseLine(listOf(ready("g", target = "gateway"), ready("a")), "3.0.0-compose.39"),
        )
        assertEquals("No fix is ticked.", releaseLine(emptyList(), "3.0.0-compose.39"))
    }

    @Test fun theNextVersionIsTheMainChannelsPlusOne() {
        assertEquals("3.0.0-compose.39", nextAppVersion("3.0.0-compose.38"))
        assertEquals("3.0.0-compose.100", nextAppVersion(" 3.0.0-compose.99 "))
        assertNull(nextAppVersion("0.14.3"))
        assertNull(nextAppVersion(null))
    }

    @Test fun theResultWaitsUntilEveryFixRestsThenSaysWhatWasMadeAndWhatWasLeftOut() {
        val ids = listOf("a", "b", "c")
        val promoting = run("a", "promoting", build = appBuild())
        assertNull(releaseResult(listOf(promoting, onMain("b", 39, 2), ready("c")), ids))
        assertNull(releaseResult(emptyList(), ids))

        assertEquals(
            "Released 3.0.0-compose.39: one version, one tag, 2 merge commits. 1 left out, still ready.",
            releaseResult(listOf(onMain("a", 39, 2), onMain("b", 39, 2), ready("c"), ready("other")), ids),
        )
        assertEquals(
            "Released 3.0.0-compose.39: one version, one tag, 3 merge commits.",
            releaseResult(listOf(onMain("a", 39, 3), onMain("b", 39, 3), onMain("c", 39, 3)), ids),
        )
        assertEquals(
            "Not released. Nothing was changed, and the 3 fixes are still ready.",
            releaseResult(listOf(ready("a"), ready("b"), ready("c")), ids),
        )
        assertEquals(
            "Deployed to the live gateway: one deploy, one tag, 2 merge commits.",
            releaseResult(listOf(onMain("a", 0, 2, target = "gateway"), onMain("b", 0, 2, target = "gateway")), listOf("a", "b")),
        )
        assertEquals(
            "Deployed, then released 3.0.0-compose.39: one deploy, one version, one tag each, 2 merge commits.",
            releaseResult(listOf(onMain("a", 0, 1, target = "gateway"), onMain("b", 39, 1)), listOf("a", "b")),
        )
    }

    @Test fun aFixReleasedWithOthersDoesNotShowTheirNotesAsItsOwn() {
        val together = onMain("a", 39, 2).let { it.copy(build = it.build!!.copy(channel = "stable", notes = "- Fix a.\n- Shorter titles in the chat list.")) }
        assertNull(chipModel(together, InstallStatus.Update, InstallState.Idle, "com.ryderdavid.hermes_you.compose").detail)
        val alone = onMain("a", 39, 1).let { it.copy(build = it.build!!.copy(channel = "stable", notes = "- Fix it.\n- The list keeps its rows.")) }
        assertEquals("The list keeps its rows.", chipModel(alone, InstallStatus.Update, InstallState.Idle, "com.ryderdavid.hermes_you.compose").detail)
    }

    @Test fun aFixThatWasLeftOutSaysWhyOnItsCard() {
        val left = ready("c").copy(error = RunError(phase = "promoting", summary = "Does not merge with the other fixes in this release", next = "Promote it on its own to see why.", held = true))
        val card = chipModel(left, InstallStatus.Installed, InstallState.Idle, "com.ryderdavid.hermes_you.compose")
        assertEquals("Does not merge with the other fixes in this release", card.detail)
        assertEquals(ChipTone.Ready, card.tone)
        // A ready fix with nothing to say keeps its notes.
        assertEquals("The list keeps its rows.\nTested.", chipModel(ready("a"), InstallStatus.NotInstalled, InstallState.Idle, "com.ryderdavid.hermes_you.compose").detail)
    }
}
