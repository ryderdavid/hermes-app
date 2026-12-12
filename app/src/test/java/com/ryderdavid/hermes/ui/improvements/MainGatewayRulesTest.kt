package com.ryderdavid.hermes.ui.improvements

import com.ryderdavid.hermes.data.selfbuild.BuildTarget
import com.ryderdavid.hermes.data.selfbuild.BuiltOn
import com.ryderdavid.hermes.data.selfbuild.ClientBuild
import com.ryderdavid.hermes.data.selfbuild.QuestionOption
import com.ryderdavid.hermes.data.selfbuild.Run
import com.ryderdavid.hermes.data.selfbuild.RunQuestion
import com.ryderdavid.hermes.data.selfbuild.RunSource
import com.ryderdavid.hermes.data.selfbuild.appBuild
import com.ryderdavid.hermes.data.selfbuild.run
import com.ryderdavid.hermes.data.update.InstallState
import com.ryderdavid.hermes.data.update.InstallStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A fix that came from dev, is built on others, or is shown by a dev gateway (protocol §10 to §13). */
class MainGatewayRulesTest {
    private val picker = BuiltOn("sb_1", "hc-1", "The picker keeps its rows")
    private val badge = BuiltOn("sb_2", "hc-2", "")
    private fun ready(id: String = "sb_9", actions: List<String> = listOf("abandon", "promote")): Run = run(id, "ready", build = appBuild(), actions = actions)

    @Test fun namesReadAsASentence() {
        assertEquals("", nameList(emptyList()))
        assertEquals("A", nameList(listOf("A")))
        assertEquals("A and B", nameList(listOf("A", "B")))
        assertEquals("A, B and C", nameList(listOf("A", "B", "C")))
    }

    @Test fun theSheetSaysWhereTheRequestCameFrom() {
        val fromDev = ready().copy(source = RunSource("dev", ClientBuild("dev", "3.0.0-compose.42-dev.14", 14, "hc-1", "abc")))
        assertEquals("Sent from dev build 14 on the dev gateway", sentFromLine(fromDev))
        assertEquals("Sent from the main app on the main gateway", sentFromLine(ready().copy(source = RunSource("main", ClientBuild("main", "3.0.0-compose.42")))))
        assertEquals("Sent on the dev gateway", sentFromLine(ready().copy(source = RunSource("dev"))))
        assertNull("an older gateway says nothing, and neither does the sheet", sentFromLine(ready()))
    }

    @Test fun theSheetSaysWhatTheFixIsBuiltOn() {
        assertEquals("Built on The picker keeps its rows", builtOnLine(ready().copy(builtOn = listOf(picker))))
        // A fix without a title yet goes by its bead.
        assertEquals("Built on The picker keeps its rows and hc-2", builtOnLine(ready().copy(builtOn = listOf(picker, badge))))
        assertNull(builtOnLine(ready()))
    }

    @Test fun whereThePromoteButtonWouldBeAWaitingFixSaysWhatItGoesWith() {
        val waiting = ready(actions = listOf("abandon")).copy(builtOn = listOf(picker), waitsFor = listOf(picker))
        assertEquals("Goes to main with The picker keeps its rows, or after it.", waitsLine(waiting))
        assertEquals("Goes to main with The picker keeps its rows and hc-2, or after them.", waitsLine(waiting.copy(waitsFor = listOf(picker, badge))))
        // Once what it was built on is on main it waits for nothing, and has its own Promote.
        assertNull(waitsLine(ready().copy(builtOn = listOf(picker))))
        // The line stands where Promote would be: a fix that is not ready has no Promote to stand in for.
        assertNull(waitsLine(run("sb_3", "building").copy(waitsFor = listOf(picker))))
        // No Promote button is drawn for it, on the chip or in the sheet.
        val chip = chipModel(waiting, InstallStatus.Installed, InstallState.Idle, "com.ryderdavid.hermes_you.compose.dev")
        assertFalse(listOfNotNull(chip.primary, chip.tonal, chip.secondary).any { it.action == ChipAction.Promote })
    }

    @Test fun onADevGatewayPromoteAndRollBackAreDoneOnTheMainGateway() {
        val onDev = ready(actions = listOf("abandon")).copy(mainActions = listOf("promote"))
        assertEquals("Promoting is done on the main gateway.", mainOnlyLine(onDev))
        assertEquals("Rolling back is done on the main gateway.", mainOnlyLine(run("sb_4", "promoted").copy(mainActions = listOf("rollback"))))
        assertEquals("Promoting and rolling back are done on the main gateway.", mainOnlyLine(onDev.copy(mainActions = listOf("promote", "rollback"))))
        assertNull("the main gateway does what it offers", mainOnlyLine(ready()))
        assertNull("an older gateway sends no main actions", mainOnlyLine(ready(actions = emptyList())))
        // The chip offers no Promote there either.
        val chip = chipModel(onDev, InstallStatus.Installed, InstallState.Idle, "com.ryderdavid.hermes_you.compose.dev")
        assertFalse(listOfNotNull(chip.primary, chip.tonal, chip.secondary).any { it.action == ChipAction.Promote })
    }

    @Test fun aDevGatewaysPageCountsWhatTheMainGatewayCouldRelease() {
        val runs = listOf(
            ready("a", listOf("abandon")).copy(mainActions = listOf("promote")),
            ready("b", listOf("abandon")).copy(mainActions = listOf("promote")),
            ready("c", listOf("abandon")), // waits for another: nobody can promote it alone
            run("d", "building").copy(mainActions = listOf("promote")),
        )
        assertEquals(2, readyForMain(runs))
        assertEquals("2 fixes are ready on dev. Released on the main gateway.", readyOnMainText(2))
        assertEquals("1 fix is ready on dev. Released on the main gateway.", readyOnMainText(1))
        // On a dev gateway "Release together" is not offered: nothing there is promotable.
        assertEquals(emptyList<Run>(), readyTogether(runs))
        assertTrue(DEV_GATEWAY_NOTE.contains("Promote, Release together and Roll back are done on the main gateway"))
    }

    @Test fun theRebuildQuestionIsAnOrdinaryQuestionWithItsTwoOptions() {
        val asks = run(
            "sb_5", "needs_input", build = appBuild(), actions = listOf("answer", "abandon"),
            question = RunQuestion(
                "“The picker keeps its rows” was stopped. This fix was built on it. Rebuild it without that fix, or stop it too?",
                listOf(QuestionOption("rebuild", "Rebuild without it"), QuestionOption("abandon", "Stop it too")),
            ),
        )
        val chip = chipModel(asks, null, InstallState.Idle, "x")
        assertTrue(chip.asks)
        assertEquals(ChipTone.Attention, chip.tone)
        assertEquals(asks.question!!.text, chip.detail)
        assertEquals(listOf("Rebuild without it", "Stop it too"), asks.question!!.options.map { it.label })
        assertTrue(needsYou(asks))
    }

    @Test fun openDevGatewayIsOfferedOnlyWhereTheMainGatewaySaysItCanGiveTheAddress() {
        val can = listOf("promote_all", "dev_gateway")
        assertTrue(offersOpenDevGateway(BuildTarget.Gateway, "dev", can, onDevGateway = false))
        assertFalse("an older gateway, or one whose dev gateway is not on the tailnet", offersOpenDevGateway(BuildTarget.Gateway, "dev", listOf("promote_all"), false))
        assertFalse(offersOpenDevGateway(BuildTarget.Gateway, "dev", emptyList(), false))
        assertFalse("you are on it", offersOpenDevGateway(BuildTarget.Gateway, "dev", can, onDevGateway = true))
        assertFalse(offersOpenDevGateway(BuildTarget.Gateway, "stable", can, false))
        assertFalse(offersOpenDevGateway(BuildTarget.App, "dev", can, false))
    }

    @Test fun aDevGatewayThatWasSavedButDoesNotAnswerIsSaid() {
        assertEquals("The dev gateway is not answering (connection refused). It is saved as “Studio dev”.", devGatewayDown("connection refused", "Studio dev"))
        assertEquals("The dev gateway is not answering. It is saved as “Studio dev”.", devGatewayDown(null, "Studio dev"))
    }
}
