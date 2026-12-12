package com.ryderdavid.hermes.ui.improvements

import com.ryderdavid.hermes.data.selfbuild.ApkInfo
import com.ryderdavid.hermes.data.selfbuild.Build
import com.ryderdavid.hermes.data.selfbuild.DeviceCheck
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
import com.ryderdavid.hermes.data.update.InstalledRelease
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The three marks of a fix (design "The three marks"), and what they do to the page. */
class ProgressMarksTest {
    private val main = "com.ryderdavid.hermes_you.compose"
    private val opened = ProgressDevice("passed", "connected", "KFONWI", "9", "", "dev")
    private fun phone(n: Long) = InstalledRelease(n, "3.0.0-compose.$n")

    private fun onMain(n: Long, with: Int = 1, code: Long? = n, device: ProgressDevice? = opened) =
        Progress(device, ProgressMain("done", "3.0.0-compose.$n", code, "v3.0.0-compose.$n", 1.0, with))

    private fun released(n: Long) = Build(
        id = "app-stable-3.0.0-compose.$n", targetWire = "app", channel = "stable", version = "3.0.0-compose.$n",
        apk = ApkInfo("ab", 10, main, n),
    )

    private fun appRun(state: String, progress: Progress?, build: Build? = appBuild(), id: String = state, actions: List<String> = emptyList(), error: RunError? = null): Run =
        run(id, state, build = build, actions = actions, error = error).copy(progress = progress)

    private fun states(marks: ProgressMarks) = marks.all.map { it.state }

    @Test fun aReadyFixHasOnlyItsFirstMark() {
        val marks = progressMarks(appRun("ready", Progress(opened, ProgressMain())), phone(37))!!
        assertEquals(listOf(MarkState.Done, MarkState.Todo, MarkState.Todo), states(marks))
        assertEquals(listOf("Test device", "On main", "This phone"), marks.all.map { it.label })
        assertEquals(listOf("Opened, connected", "Not yet", "Not yet"), marks.all.map { it.text })
        assertEquals("Test device: Opened on KFONWI (Android 9): connected.", marks.device.sentence)
        assertFalse(marks.done)
        assertFalse(marks.waitsForUpdate)
    }

    @Test fun aPromotedFixThisPhoneDoesNotHaveIsNotDoneAndSaysWhatThePhoneHas() {
        val marks = progressMarks(appRun("promoted", onMain(36), released(36)), phone(33))!!
        assertEquals(listOf(MarkState.Done, MarkState.Done, MarkState.Todo), states(marks))
        assertEquals("compose.36", marks.main.text)
        assertEquals("On main: 3.0.0-compose.36.", marks.main.sentence)
        assertEquals("Tap Update", marks.third.text)
        assertEquals("This phone: Not yet. This phone has 3.0.0-compose.33. Tap Update.", marks.third.sentence)
        assertFalse(marks.done)
        assertTrue(marks.waitsForUpdate)
    }

    @Test fun aReleaseOnThisPhoneOrANewerOneIsDone() {
        for (has in listOf(36L, 37L)) {
            val marks = progressMarks(appRun("promoted", onMain(36), released(36)), phone(has))!!
            assertEquals(MarkState.Done, marks.third.state)
            assertEquals("This phone has 3.0.0-compose.$has", marks.third.detail)
            assertTrue(marks.done)
            assertFalse(marks.waitsForUpdate)
        }
    }

    @Test fun aReleaseThatCarriedSeveralFixesSaysHowManyOthers() {
        assertEquals("compose.38, with 1 other", progressMarks(appRun("promoted", onMain(38, with = 2), released(38)), phone(37))!!.main.text)
        val three = progressMarks(appRun("promoted", onMain(38, with = 3), released(38)), phone(37))!!.main
        assertEquals("compose.38, with 2 others", three.text)
        assertEquals("On main: 3.0.0-compose.38, with 2 other fixes.", three.sentence)
    }

    @Test fun withoutAVersionCodeTheReleaseNumbersInTheNamesAreCompared() {
        val old = appRun("promoted", onMain(30, code = null), released(30).copy(apk = ApkInfo("ab", 10, main)))
        assertTrue(progressMarks(old, phone(33))!!.done)
        assertFalse(progressMarks(old, phone(29))!!.done)
        // The phone's own code is unreadable: the names still decide.
        assertTrue(progressMarks(old, InstalledRelease(null, "3.0.0-compose.33"))!!.done)
    }

    @Test fun whenNeitherCanBeReadTheMarkSaysSoAndTheFixCountsAsDone() {
        val odd = appRun("promoted", Progress(null, ProgressMain("done", "an-old-name", null, null, null, null)), released(30))
        val marks = progressMarks(odd, phone(37))!!
        assertEquals(MarkState.Unknown, marks.third.state)
        assertEquals("Can't tell", marks.third.text)
        assertTrue(marks.done)
        assertFalse(marks.waitsForUpdate)
        assertEquals("On main · an-old-name", doneLine(odd, marks))
    }

    @Test fun aPhoneWithoutTheReleaseAppSaysSo() {
        val marks = progressMarks(appRun("promoted", onMain(36), released(36)), null)!!
        assertEquals(MarkState.Todo, marks.third.state)
        assertEquals("Not installed", marks.third.text)
        assertFalse(marks.done)
        assertTrue(marks.waitsForUpdate)
    }

    @Test fun notTriedIsAmberSaysWhyAndNeverKeepsAFixOutOfDone() {
        val away = ProgressDevice("not_tried", reason = "the test device is away")
        val marks = progressMarks(appRun("promoted", onMain(36, device = away), released(36)), phone(36))!!
        assertEquals(MarkState.NotTried, marks.device.state)
        assertEquals("Not tried: the test device is away", marks.device.text)
        // The row under "Test device" does not say "device" again.
        assertEquals("Not tried: the test device is away.", marks.device.detail)
        assertEquals("Test device: Not tried: the test device is away.", marks.device.sentence)
        val unset = progressMarks(appRun("ready", Progress(ProgressDevice("not_tried"), ProgressMain())), null)!!.device
        assertEquals("Not tried: no test device is set.", unset.detail)
        assertTrue(marks.done)
        // A state this app does not know is not a pass either.
        assertEquals(MarkState.NotTried, progressMarks(appRun("ready", Progress(ProgressDevice("teleported"), ProgressMain())), null)!!.device.state)
    }

    @Test fun aFailedCheckAPromotionUnderWayAndOneThatFailedEachHaveTheirOwnMark() {
        val failed = ProgressDevice("failed", device = "KFONWI", android = "9", reason = "it crashed at launch")
        assertEquals(MarkState.Failed, progressMarks(appRun("failed", Progress(failed, ProgressMain())), null)!!.device.state)
        val promoting = progressMarks(appRun("promoting", Progress(opened, ProgressMain("doing"))), phone(37))!!
        assertEquals(listOf(MarkState.Done, MarkState.Doing, MarkState.Todo), states(promoting))
        assertEquals("Promoting now", promoting.main.text)
        val broke = progressMarks(appRun("failed", Progress(opened, ProgressMain("failed")), error = RunError("promoting", "x")), phone(37))!!
        assertEquals(MarkState.Failed, broke.main.state)
        assertEquals("On main: Not on main: the promotion failed.", broke.main.sentence)
        // Before the first build there is nothing to try.
        assertEquals("Not yet", progressMarks(appRun("working", Progress(null, ProgressMain()), build = null), null)!!.device.text)
    }

    @Test fun aGatewayFixIsLiveOnceItIsPromoted() {
        val gateway = run("g", "promoted", target = "gateway", build = gatewayBuild().copy(channel = "stable", version = "20261211-1"))
            .copy(progress = Progress(opened, ProgressMain("done", "20261211-1", null, "live/20261211-1", 1.0, 1)))
        val marks = progressMarks(gateway, null)!!
        assertEquals("Live", marks.third.label)
        assertEquals(listOf(MarkState.Done, MarkState.Done, MarkState.Done), states(marks))
        assertEquals("20261211-1", marks.main.text)
        assertTrue(marks.done)
        assertEquals("On main, live · 20261211-1", doneLine(gateway, marks))
        val ready = run("g", "ready", target = "gateway", build = gatewayBuild()).copy(progress = Progress(opened, ProgressMain()))
        assertEquals(MarkState.Todo, progressMarks(ready, null)!!.third.state)
    }

    @Test fun aFixToBothHalvesIsDoneOnlyWhenThisPhoneHasItsAppRelease() {
        val both = run("b", "promoted", target = "gateway", build = gatewayBuild().copy(channel = "stable", also = listOf(released(40))))
            .copy(progress = onMain(40))
        assertEquals("This phone", progressMarks(both, phone(39))!!.third.label)
        assertFalse(progressMarks(both, phone(39))!!.done)
        assertTrue(progressMarks(both, phone(40))!!.done)
    }

    @Test fun aRunThatWasStoppedOrTakenBackHasNoMarks() {
        assertNull(progressMarks(appRun("abandoned", null), phone(37)))
        assertNull(progressMarks(appRun("rolled_back", null, released(36)), phone(37)))
    }

    @Test fun anOlderGatewaySendsNoProgressAndTheMarksAreBuiltFromTheStateAndTheBuild() {
        val check = DeviceCheck(state = "passed", seen = "main", device = "KFONWI", android = "9")
        val ready = progressMarks(appRun("ready", null, appBuild().copy(deviceCheck = check)), phone(37))!!
        assertEquals(listOf(MarkState.Done, MarkState.Todo, MarkState.Todo), states(ready))
        assertEquals("Opened", ready.device.text)
        // No version code from that gateway: the release numbers in the names decide.
        val promoted = appRun("promoted", null, released(36).copy(apk = ApkInfo("ab", 10, main)))
        assertFalse(progressMarks(promoted, phone(33))!!.done)
        assertTrue(progressMarks(promoted, phone(36))!!.done)
        assertEquals(MarkState.NotTried, progressMarks(promoted, phone(36))!!.device.state)
    }

    @Test fun thePageListsAFixAsDoneOnlyWhenThisPhoneHasIt() {
        val runs = listOf(
            appRun("promoted", onMain(37), released(37), id = "new"),
            appRun("promoted", onMain(36), released(36), id = "old"),
            appRun("ready", Progress(opened, ProgressMain()), id = "ready", actions = listOf("promote")),
        )
        val behind = groupRuns(runs, phone(36))
        // The fix that only waits for Update leads, whatever the order the gateway listed them in.
        assertEquals(listOf("new", "ready"), behind.inProgress.map { it.id })
        assertEquals(listOf("new", "ready"), groupRuns(runs.reversed(), phone(36)).inProgress.map { it.id })
        assertEquals(listOf("old"), behind.done.map { it.id })
        assertTrue(behind.needsYou.isEmpty())
        assertEquals(1, waitingForUpdate(runs, phone(36)))
        assertEquals("1 fix is on main but not on this phone", updateBarText(1))
        // Two releases behind: both wait, and one Update finishes both.
        assertEquals(2, waitingForUpdate(runs, phone(33)))
        assertEquals("2 fixes are on main but not on this phone", updateBarText(2))
        // After Update nothing waits, and both are done.
        assertEquals(0, waitingForUpdate(runs, phone(37)))
        assertEquals(listOf("new", "old"), groupRuns(runs, phone(37)).done.map { it.id })
        // The badge counts the ready fix, never a fix that only waits for Update.
        assertEquals(1, needsYouCount(runs))
        assertEquals("On main, on this phone · 3.0.0-compose.37", doneLine(runs[0], progressMarks(runs[0], phone(37))!!))
    }

    @Test fun aPromotedFixThisPhoneLacksIsNotDrawnWithTheGreenCheck() {
        val run = appRun("promoted", onMain(36), released(36))
        val waits = chipModel(run, InstallStatus.Update, InstallState.Idle, main, progressMarks(run, phone(33)))
        assertEquals("On main, not on this phone", waits.headline)
        assertEquals(ChipGlyph.Ready, waits.glyph)
        assertEquals(ChipTone.Ready, waits.tone)
        assertEquals(ChipButton(ChipAction.Install, "Update"), waits.primary)
        val here = chipModel(run, InstallStatus.Installed, InstallState.Idle, main, progressMarks(run, phone(36)))
        assertEquals("On main", here.headline)
        assertEquals(ChipGlyph.OnMain, here.glyph)
        assertEquals(ChipTone.Success, here.tone)
    }
}
