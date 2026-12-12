package com.ryderdavid.hermes.ui.improvements

import com.ryderdavid.hermes.data.selfbuild.ApkInfo
import com.ryderdavid.hermes.data.selfbuild.Build
import com.ryderdavid.hermes.data.selfbuild.DeviceCheck
import com.ryderdavid.hermes.data.selfbuild.Channel
import com.ryderdavid.hermes.data.selfbuild.ChannelPair
import com.ryderdavid.hermes.data.selfbuild.Channels
import com.ryderdavid.hermes.data.selfbuild.GatewayInfo
import com.ryderdavid.hermes.data.selfbuild.QuestionOption
import com.ryderdavid.hermes.data.selfbuild.Run
import com.ryderdavid.hermes.data.selfbuild.RunError
import com.ryderdavid.hermes.data.selfbuild.RunQuestion
import com.ryderdavid.hermes.data.selfbuild.RunState
import com.ryderdavid.hermes.data.update.InstallState
import com.ryderdavid.hermes.data.update.InstallStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ImprovementModelTest {
    private val dev = "com.ryderdavid.hermes_you.compose.dev"
    private val main = "com.ryderdavid.hermes_you.compose"

    private fun run(state: String, build: Build? = null, actions: List<String> = emptyList(), attempt: Int = 1, phase: String? = null, error: RunError? = null, question: RunQuestion? = null, target: String? = "app", updated: Double = 0.0) =
        Run(id = "sb_1", stateWire = state, targetWire = target, title = "Model picker flickers", request = "@Hermes the model picker flickers", beadId = "hc-a1b",
            phaseText = phase, attempt = attempt, build = build, error = error, question = question, actions = actions, updatedAt = updated)

    private fun app(version: String = "3.0.0-compose.16-dev.7", pkg: String = dev) =
        Build(id = "app-dev-0007", targetWire = "app", channel = "dev", version = version, notes = "- The list keeps its rows while it reloads.\n- Tested.", apk = ApkInfo("ab", 12_345_678, pkg))

    private fun chip(run: Run, status: InstallStatus? = null, install: InstallState = InstallState.Idle, self: String = main) = chipModel(run, status, install, self)

    @Test fun workInProgressShowsTheLivePhaseAndNoButtons() {
        for (state in listOf("working", "checking", "building")) {
            val m = chip(run(state, phase = "Running unit tests"))
            assertEquals(ChipGlyph.Loading, m.glyph)
            assertEquals(ChipTone.Progress, m.tone)
            assertEquals("Running unit tests", m.detail)
            assertNull(m.primary)
            assertNull(m.secondary)
        }
        assertEquals("Working on it", chip(run("working")).headline)
        assertEquals("Running checks", chip(run("checking")).headline)
        assertEquals("Writing up the issue", chip(run("filing")).detail)
    }

    @Test fun aReadyCardSaysWhatTheTestDeviceSaw() {
        val opened = DeviceCheck(state = "passed", seen = "connected", device = "KFONWI", android = "9", screenshot = "device.png")
        val ready = chip(run("ready", build = app().copy(deviceCheck = opened), actions = listOf("promote")))
        assertEquals("Opened on KFONWI (Android 9): connected.", ready.deviceLine)
        val locked = DeviceCheck(state = "not_tried", reason = "the device is locked")
        assertEquals("Not tried on a device: the device is locked.", chip(run("ready", build = app().copy(deviceCheck = locked))).deviceLine)
        // A gateway from before the device check sends none: the card stays as it was.
        assertNull(chip(run("ready", build = app())).deviceLine)
        // The line belongs to a build that is offered, not to work in progress.
        assertNull(chip(run("working", build = app().copy(deviceCheck = opened))).deviceLine)
    }

    @Test fun aPromotedCardSaysWhatTheTestDeviceSawOfTheReleasedBuild() {
        val opened = DeviceCheck(state = "passed", seen = "connected", device = "KFONWI", android = "9", screenshot = "device.png")
        val released = app("3.0.0-compose.17", main).copy(deviceCheck = opened)
        val promoted = chip(run("promoted", released), InstallStatus.Installed, self = main)
        assertEquals("Opened on KFONWI (Android 9): connected.", promoted.deviceLine)
        assertEquals(ChipTone.Success, promoted.tone)
        // A gateway build carries the line the same way.
        val gateway = Build(id = "gw-1", targetWire = "gateway", channel = "stable", version = "3.0.0-compose.17", deviceCheck = opened)
        assertEquals("Opened on KFONWI (Android 9): connected.", chip(run("promoted", gateway, target = "gateway")).deviceLine)
    }

    @Test fun aPromotedCardWithoutACheckOrMidRollbackKeepsItsLine() {
        val opened = DeviceCheck(state = "passed", seen = "connected", device = "KFONWI", android = "9", screenshot = "device.png")
        val released = app("3.0.0-compose.17", main).copy(deviceCheck = opened)
        // No device check: the card stays as it was.
        assertNull(chip(run("promoted", app("3.0.0-compose.17", main)), InstallStatus.Installed, self = main).deviceLine)
        // A rollback that failed: the reason is the news, not the device.
        val failed = chip(run("promoted", released, listOf("rollback"), error = RunError("rollback", "The release could not be published.")), InstallStatus.Update)
        assertNull(failed.deviceLine)
        assertEquals("Rolling back failed: The release could not be published.", failed.detail)
        // A rollback under way: the phase text says so, and the device line waits.
        val rolling = chip(run("promoted", released, phase = "Rolling back to 3.0.0-compose.16"), InstallStatus.Update)
        assertNull(rolling.deviceLine)
        assertEquals("Rolling back to 3.0.0-compose.16", rolling.detail)
    }

    @Test fun metaNamesTheBeadTheTargetAndLaterAttempts() {
        assertEquals("hc-a1b · App", chip(run("working")).meta)
        assertEquals("hc-a1b · Gateway · Attempt 2", chip(run("working", target = "gateway", attempt = 2)).meta)
        assertEquals("hc-a1b", chip(run("filing", target = null)).meta)
    }

    @Test fun aQuestionAsksInlineAndStandsApart() {
        val q = RunQuestion("Is this about the app or the gateway?", listOf(QuestionOption("app", "The app")))
        val m = chip(run("needs_input", question = q, actions = listOf("answer", "abandon")))
        assertEquals(ChipTone.Attention, m.tone)
        assertEquals(ChipGlyph.Question, m.glyph)
        assertEquals("Is this about the app or the gateway?", m.detail)
        assertTrue(m.asks)
        assertNull(m.primary)
        // The gateway is not taking answers (read-only fallback): the question shows, the buttons do not.
        assertFalse(chip(run("needs_input", question = q)).asks)
    }

    @Test fun aReadyAppBuildOffersInstallThenShowsItsProgressInPlace() {
        val ready = run("ready", app(), listOf("promote", "rollback"))
        val idle = chip(ready, InstallStatus.Update)
        assertEquals("Dev build ready", idle.headline)
        assertEquals(ChipButton(ChipAction.Install, "Install"), idle.primary)
        assertEquals(ChipAction.Review, idle.secondary?.action)
        assertEquals("The list keeps its rows while it reloads.\nTested.", idle.detail)
        assertNull(idle.installNote)
        assertEquals(ChipAction.Install, chip(ready, InstallStatus.NotInstalled).primary?.action)

        val half = chip(ready, InstallStatus.Update, InstallState.Downloading(0.5f))
        assertEquals(0.5f, half.progress)
        assertEquals("Downloading 50%", half.detail)
        assertEquals("Downloading 50%", half.installNote)
        assertNull(half.primary)
        assertTrue(chip(ready, InstallStatus.Update, InstallState.Downloading(null)).installBusy)
        assertTrue(chip(ready, InstallStatus.Update, InstallState.Verifying).installBusy)
        assertEquals("Confirm the install in Android's dialog", chip(ready, InstallStatus.Update, InstallState.AwaitingConfirmation).detail)
    }

    @Test fun onceInstalledItOffersToOpenTheOtherAppButNotItself() {
        val ready = run("ready", app())
        val fromMain = chip(ready, InstallStatus.Installed, InstallState.Installed, self = main)
        assertEquals(ChipButton(ChipAction.Open, "Open Hermes Dev"), fromMain.primary)
        assertEquals(ChipAction.Review, fromMain.secondary?.action)
        val fromDev = chip(ready, InstallStatus.Installed, self = dev)
        assertEquals(ChipAction.Review, fromDev.primary?.action)
        assertNull(fromDev.secondary)
        assertEquals("You are on this build.", fromDev.detail)
    }

    @Test fun installTroubleIsSaidOnTheChipWithAWayForward() {
        val ready = run("ready", app())
        val permission = chip(ready, InstallStatus.Update, InstallState.NeedsPermission)
        assertEquals(ChipButton(ChipAction.AllowInstalls, "Allow"), permission.primary)
        val failed = chip(ready, InstallStatus.Update, InstallState.Failed("The download does not match the build's checksum. Nothing was installed."))
        assertEquals(ChipTone.Error, failed.tone)
        assertEquals(ChipButton(ChipAction.Install, "Try again"), failed.primary)
        assertTrue(failed.detail!!.contains("checksum"))
    }

    @Test fun aGatewayBuildHasNothingToInstall() {
        val build = Build(id = "gateway-dev-3", targetWire = "gateway", channel = "dev", version = "0.14.3-dev.3", gateway = GatewayInfo("https://host:9121", 8652, true))
        val m = chip(run("ready", build, target = "gateway"), status = null)
        // Nothing to install: the dev gateway is opened as a server.
        assertEquals(ChipButton(ChipAction.OpenGateway, "Open dev gateway"), m.primary)
        assertNull(m.tonal)
        assertEquals(ChipAction.Review, m.secondary?.action)
        assertEquals("Running at https://host:9121", m.detail)
        val promotable = chip(run("ready", build, listOf("promote"), target = "gateway"), status = null)
        assertEquals(ChipAction.OpenGateway, promotable.primary?.action)
        assertEquals(ChipButton(ChipAction.Promote, PROMOTE_LABEL), promotable.tonal)
        // The live gateway is the one in use: there is nothing to open.
        val live = chip(run("promoted", build.copy(channel = "stable"), target = "gateway"), status = null)
        assertEquals(ChipAction.Review, live.primary?.action)
    }

    @Test fun theFilledButtonIsTheNextStepAndPromoteLeadsOnlyOnceThisPhoneRunsTheBuild() {
        val ready = run("ready", app(), listOf("promote", "rollback", "abandon"))
        // Not on this phone yet: install first, promote offered but tonal.
        val fresh = chip(ready, InstallStatus.NotInstalled, self = dev)
        assertEquals(ChipAction.Install, fresh.primary?.action)
        assertEquals(ChipButton(ChipAction.Promote, PROMOTE_LABEL), fresh.tonal)
        // Downloading: progress, and a way to stop it; nothing filled.
        val loading = chip(ready, InstallStatus.Update, InstallState.Downloading(0.3f), self = dev)
        assertNull(loading.primary)
        assertNull(loading.tonal)
        assertEquals(ChipButton(ChipAction.StopInstall, "Stop"), loading.secondary)
        // Installed, seen from the main app: open it; promote stays tonal.
        val other = chip(ready, InstallStatus.Installed, self = main)
        assertEquals(ChipButton(ChipAction.Open, "Open Hermes Dev"), other.primary)
        assertEquals(ChipAction.Promote, other.tonal?.action)
        // Running that very build: it has been tried, so promoting is the filled step.
        val tried = chip(ready, InstallStatus.Installed, self = dev)
        assertEquals(ChipButton(ChipAction.Promote, PROMOTE_LABEL), tried.primary)
        assertNull(tried.tonal)
        assertEquals(ChipAction.Review, tried.secondary?.action)
    }

    @Test fun aFailedPromoteKeepsTheBuildAndOffersToPromoteAgainNotToStartOver() {
        val failed = run("failed", app(), listOf("promote", "retry"), error = RunError("promoting", "The release build could not be signed."))
        val m = chip(failed, InstallStatus.Update, self = dev)
        assertEquals("Promotion failed", m.headline)
        assertEquals(ChipTone.Error, m.tone)
        assertEquals("The release build could not be signed.", m.detail)
        // The build is still installable; trying the promote again is offered beside it.
        assertEquals(ChipAction.Install, m.primary?.action)
        assertEquals(ChipButton(ChipAction.Promote, PROMOTE_AGAIN_LABEL), m.tonal)
        assertFalse(listOfNotNull(m.primary, m.tonal, m.secondary).any { it.action == ChipAction.Retry })
        // On the build itself the reason stays in view and promoting again leads.
        val onIt = chip(failed, InstallStatus.Installed, self = dev)
        assertEquals("The release build could not be signed.", onIt.detail)
        assertEquals(ChipButton(ChipAction.Promote, PROMOTE_AGAIN_LABEL), onIt.primary)
        // It waits on the person, so it is not filed under history.
        assertTrue(needsYou(failed))
        assertEquals(listOf(failed), groupRuns(listOf(failed), null).needsYou)
        assertTrue(groupRuns(listOf(failed), null).let { it.done + it.closed + it.inProgress }.isEmpty())
        assertEquals("Promotion failed", timeline(failed).last().label)
    }

    @Test fun anInterruptedRunSaysSoAndOffersRetry() {
        val m = chip(run("failed", error = RunError("interrupted", ""), actions = listOf("retry")))
        assertEquals("Interrupted by a restart", m.headline)
        assertEquals("The gateway restarted before this finished. Nothing was published.", m.detail)
        assertEquals(ChipButton(ChipAction.Retry, "Retry"), m.primary)
        assertFalse(needsYou(run("failed", error = RunError("interrupted", ""), actions = listOf("retry"))))
    }

    @Test fun aRollbackThatFailedLeavesTheRunOnMainWithTheReason() {
        val m = chip(run("promoted", app("3.0.0-compose.17", main), listOf("rollback"), error = RunError("rollback", "The release could not be published.")), InstallStatus.Update)
        assertEquals("On main", m.headline)
        assertEquals(ChipTone.Error, m.tone)
        assertEquals("Rolling back failed: The release could not be published.", m.detail)
    }

    @Test fun earlierAttemptsAreNotHidden() {
        assertNull(earlierAttempts(run("ready", app())))
        assertEquals("This is attempt 2. The first did not finish; the log has what went wrong.", earlierAttempts(run("ready", app()).copy(attempt = 2)))
        assertEquals("This is attempt 3. The 2 before it did not finish; the log has what went wrong.", earlierAttempts(run("ready", app()).copy(attempt = 3)))
    }

    @Test fun aGatewayBuildWearsAServerMarkNotAPhone() {
        val build = Build(id = "gateway-dev-3", targetWire = "gateway", channel = "dev", version = "0.14.3-dev.3", gateway = GatewayInfo("https://host:9121", 8652, true))
        assertEquals(ChipGlyph.ReadyGateway, chip(run("ready", build, target = "gateway"), status = null).glyph)
        assertEquals(ChipGlyph.Ready, chip(run("ready", app()), InstallStatus.Update).glyph)
    }

    @Test fun rollBackIsNotOfferedToABuildThatWasItselfRolledBack() {
        val v17 = app("3.0.0-compose.17", main).copy(id = "app-main-17", channel = "stable")
        val v18 = app("3.0.0-compose.18", main).copy(id = "app-main-18", channel = "stable")
        val channel = Channel(current = v18, previous = v17)
        assertEquals(v17, rollbackTarget(channel, emptyList()))
        assertEquals(v17, rollbackTarget(channel, listOf(run("promoted", v17))))
        // After a main rollback the gateway lists the build just taken off as "previous".
        assertNull(rollbackTarget(channel, listOf(run("rolled_back", v17))))
        assertNull(rollbackTarget(channel, listOf(run("rolled_back", v17.copy(id = "other")))))
        assertNull(rollbackTarget(Channel(current = v18), emptyList()))
    }

    @Test fun notesThatOnlyRepeatTheTitleAreLeftOut() {
        assertNull(chipNotes(null, "Model picker flickers"))
        assertNull(chipNotes("  \n", "Model picker flickers"))
        assertNull(chipNotes("- Model picker flickers.", "Model picker flickers"))
        assertNull(chipNotes("model picker flickers", "Model picker flickers"))
        assertEquals("Covered by a new test.", chipNotes("- Model picker flickers.\n- Covered by a new test.", "Model picker flickers"))
        assertEquals("The list keeps its rows.\nTested.", chipNotes("- The list keeps its rows.\n- Tested.", "Model picker flickers"))
        assertNull(chip(run("ready", app().copy(notes = "- Model picker flickers.")), InstallStatus.Update).detail)
    }

    @Test fun aFailureSaysWhyAndOffersRetryAndDetails() {
        val m = chip(run("failed", error = RunError("checking", "2 unit tests failed"), actions = listOf("retry")))
        assertEquals(ChipTone.Error, m.tone)
        assertEquals(ChipGlyph.Failed, m.glyph)
        assertEquals("2 unit tests failed", m.detail)
        assertEquals(ChipButton(ChipAction.Retry, "Retry"), m.primary)
        assertEquals(ChipButton(ChipAction.Details, "Details"), m.secondary)
        // Read-only: no Retry to offer, Details still is.
        assertEquals(ChipAction.Details, chip(run("failed", error = RunError(summary = "x"))).primary?.action)
    }

    @Test fun promotedStoppedAndRolledBackAreSettled() {
        val promoted = chip(run("promoted", app("3.0.0-compose.17", main)), InstallStatus.Installed, self = main)
        assertEquals("On main", promoted.headline)
        assertEquals(ChipTone.Success, promoted.tone)
        assertEquals(ChipGlyph.OnMain, promoted.glyph)
        assertEquals(ChipTone.Quiet, chip(run("abandoned")).tone)
        assertEquals("Stopped", chip(run("abandoned")).headline)
        assertEquals("3.0.0-compose.16-dev.7 was rolled back.", chip(run("rolled_back", app())).detail)
        assertEquals("Promoting to main", chip(run("promoting", app())).headline)
    }

    @Test fun aStateThisAppDoesNotKnowStillShowsAsWork() {
        val m = chip(run("teleporting", phase = "Doing something new"))
        assertEquals(ChipGlyph.Loading, m.glyph)
        assertEquals("In progress", m.headline)
        assertEquals("Doing something new", m.detail)
    }

    @Test fun theTimelineMarksHowFarARunGot() {
        fun marks(run: Run) = timeline(run).map { it.mark }
        assertEquals(listOf(StepMark.Done, StepMark.Done, StepMark.Current, StepMark.Todo, StepMark.Todo, StepMark.Todo), marks(run("checking", phase = "Running lint")))
        assertEquals("Running lint", timeline(run("checking", phase = "Running lint"))[2].note)
        assertEquals(listOf(StepMark.Done, StepMark.Done, StepMark.Done, StepMark.Done, StepMark.Done, StepMark.Todo), marks(run("ready", app())))
        assertTrue(marks(run("promoted", app())).all { it == StepMark.Done })
        val failed = timeline(run("failed", error = RunError("checking", "2 unit tests failed")))
        assertEquals(StepMark.Failed, failed[2].mark)
        assertEquals("Checks failed", failed[2].label)
        assertEquals("2 unit tests failed", failed[2].note)
        assertEquals(StepMark.Todo, failed[3].mark)
        assertEquals("Waiting for your answer", timeline(run("needs_input")).first().note)
        assertEquals("Rolled back", timeline(run("rolled_back", app())).last().label)
        assertEquals("Stopped by you", timeline(run("abandoned")).last().label)
    }

    @Test fun runsAreGroupedForThePageAndCountedForTheBadge() {
        val runs = RunState.entries.filter { it != RunState.Unknown }.map { run(it.wire).copy(id = it.wire) }
        // The promoted run here is a gateway fix: promoting it is the deploy, so it is done.
        val gateway = runs.map { if (it.id == "promoted") it.copy(targetWire = "gateway") else it }
        val groups = groupRuns(gateway, null)
        assertEquals(listOf("needs_input"), groups.needsYou.map { it.id })
        // A ready fix is under way, not a question: it is listed with what is in progress.
        assertEquals(listOf("filing", "working", "checking", "building", "ready", "promoting"), groups.inProgress.map { it.id })
        assertEquals(listOf("promoted"), groups.done.map { it.id })
        assertEquals(listOf("failed", "abandoned", "rolled_back"), groups.closed.map { it.id })
        assertEquals(runs.size, groups.needsYou.size + groups.inProgress.size + groups.done.size + groups.closed.size)
        // The badge still counts what waits on the person: the question and the ready fix.
        assertEquals(2, needsYouCount(runs))
    }

    @Test fun homeShowsWhatWaitsAndOnlyRecentFailures() {
        val now = 1_000_000.0
        val runs = listOf(
            run("ready").copy(id = "r"), run("needs_input").copy(id = "q"), run("working").copy(id = "w"),
            run("failed", updated = now - 3600).copy(id = "recent"), run("failed", updated = now - 25 * 3600).copy(id = "old"), run("promoted", updated = now).copy(id = "p"),
        )
        assertEquals(listOf("q", "r", "recent"), homeRuns(runs, now).map { it.id })
        // A ready build this phone already runs needs no tap, so Home leaves it out.
        assertEquals(listOf("q", "recent"), homeRuns(runs, now) { it.id == "r" }.map { it.id })
    }

    @Test fun smallHelpersReadWell() {
        assertEquals("Main", channelLabel("main", 0, ""))
        assertEquals("Dev", channelLabel("dev", 0, ""))
        assertEquals("Dev build 7", channelLabel("dev", 7, ""))
        assertEquals("Dev build 7 · hc-a1b", channelLabel("dev", 7, "hc-a1b"))
        assertEquals("11.8 MB", sizeLabel(12_345_678))
        assertEquals("512 KB", sizeLabel(512 * 1024))
        assertEquals("", sizeLabel(0))
        assertEquals("The list keeps its rows.", firstNote("\n- The list keeps its rows.\n- More"))
        assertNull(firstNote("  \n"))
    }

    @Test fun anUpdateIsOfferedOnlyForThisAppsOwnPackage() {
        val channels = Channels(app = ChannelPair(dev = Channel(current = app("3.0.0-compose.16-dev.7")), stable = Channel(current = app("3.0.0-compose.17", main).copy(id = "app-main-17"))))
        assertEquals("app-dev-0007", ownUpdate(channels, dev, "3.0.0-compose.16-dev.2")?.id)
        assertNull(ownUpdate(channels, dev, "3.0.0-compose.16-dev.7"))
        assertEquals("app-main-17", ownUpdate(channels, main, "3.0.0-compose.16")?.id)
        assertNull(ownUpdate(channels, "com.ryderdavid.hermes_you.compose.lab", "3.0.0-compose.16-lab"))
        assertNull(ownUpdate(Channels(), dev, "x"))
    }

    @Test fun aRunThatWaitsForAnAnswerIsAbandonedNotStopped() {
        // hermes-agent-s19v: a stuck fix asks "Keep trying / Stop"; the sheet's own action must not say "Stop" too.
        assertEquals("Abandon", abandonLabel(RunState.NeedsInput))
        assertEquals("Abandon", abandonLabel(RunState.Ready))
        assertEquals("Stop", abandonLabel(RunState.Working))
        assertEquals("Stop", abandonLabel(RunState.Checking))
    }
}
