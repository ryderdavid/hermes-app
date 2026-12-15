package com.ryderdavid.hermes.data.devloop

import com.ryderdavid.hermes.core.json.HermesJson
import com.ryderdavid.hermes.core.network.GatewayFeature
import com.ryderdavid.hermes.core.network.GatewayFeatures
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.jsonObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DevLoopTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)

    @After fun tearDown() = scope.cancel()

    private fun loop(server: FakeDevLoop, running: String = RELEASE) =
        DevLoop(server, scope, running, "Pixel 9", currentBoard = { "default" })

    @Test fun parsesOffersAsThePluginSendsThem() {
        val o = HermesJson.parseToJsonElement("""{"ok": true, "offers": [${offerJson()}, ${offerJson(id = "off_1_aaaaaa", state = "withdrawn")}, {"id": "broken"}]}""").jsonObject
        val offers = DevOffer.parseList(o)
        assertEquals(2, offers.size)
        val first = offers[0]
        assertEquals(OfferState.Offered, first.state)
        assertEquals("3.0.0-compose.47", first.version)
        assertEquals(47L, first.versionCode)
        assertEquals(RELEASE, first.packageName)
        assertEquals("43c1ada673", first.shortCommit)
        assertEquals(listOf("Clock on Home", "Fix: settings crash"), first.changes)
        assertTrue(first.dryRun)
        assertEquals(OfferState.Withdrawn, offers[1].state)
        assertTrue(offers[1].state.neverInstall)
        assertTrue(OfferState.of("refused").neverInstall)
        assertTrue(OfferState.of("superseded").neverInstall)
        assertTrue(OfferState.of("something new").neverInstall)
        assertFalse(OfferState.of("approved").neverInstall)
    }

    @Test fun parsesRequestsWithTheirCards() {
        val o = HermesJson.parseToJsonElement(
            """{"ok": true, "requests": [{"id": "req_d433eb028a", "reason": "Instructions are enough", "created_at": 1797197669.4,
                "cards": [{"card": "t_6618ffac", "target": "skill", "title": "Create standup skill", "bead": "hermes-skills-rdx",
                           "status": "done", "result": null, "last_failure_error": null},
                          {"card": "t_7718ffac", "target": "app", "title": "Clock screen", "status": "running"}]}]}""",
        ).jsonObject
        val r = DevRequest.parseList(o).single()
        assertEquals("Instructions are enough", r.reason)
        assertEquals(listOf("skill", "app"), r.targets)
        assertEquals("done", r.cards[0].status)
        assertEquals("hermes-skills-rdx", r.cards[0].bead)
        assertNull(r.cards[1].bead)
    }

    @Test fun entryPointMessageText() {
        assertEquals(
            "Use the dev-loop:request skill for this change I want: a widget showing my next calendar event",
            requestMessage("  a widget showing my next calendar event \n"),
        )
    }

    @Test fun chatMessageUsesThePluginsWordingElseTheSameBuiltHere() = runBlocking {
        val custom = object : DevLoopSource by FakeDevLoop() {
            override suspend fun requestMessage(text: String) = "Server wording: $text"
        }
        assertEquals("Server wording: fix it", DevLoop(custom, scope, RELEASE, "x", currentBoard = { null }).chatMessage("fix it"))
        val failing = object : DevLoopSource by FakeDevLoop() {
            override suspend fun requestMessage(text: String): String = throw java.io.IOException("down")
        }
        assertEquals(requestMessage("fix it"), DevLoop(failing, scope, RELEASE, "x", currentBoard = { null }).chatMessage("fix it"))
    }

    @Test fun hiddenWhenThePluginIsAbsent() = runBlocking {
        val server = FakeDevLoop(mutableListOf(offer()), present = false)
        val dl = loop(server)
        val gate = GatewayFeatures()
        dl.probe()?.let { gate.set(GatewayFeature.DevLoop, it) }
        assertFalse(gate.has(GatewayFeature.DevLoop))
        assertTrue(gate.isAbsent(GatewayFeature.DevLoop))
        dl.refreshOffers()
        dl.refreshAll()
        assertEquals(listOf("health"), server.calls) // nothing else is asked of a server without it
        assertTrue(dl.cards.value.isEmpty())
        assertNull(dl.requests.value)
    }

    @Test fun unknownStaysHidden() = runBlocking {
        val server = FakeDevLoop(mutableListOf(offer()), present = null)
        val dl = loop(server)
        assertNull(dl.probe())
        assertNull(dl.present.value)
        assertTrue(dl.cards.value.isEmpty())
    }

    @Test fun anOfferedBuildShowsACardAndRefusingRemovesIt() = runBlocking {
        val waiting = offer()
        val old = offer(OfferState.Refused, id = "off_20261213143525_0e834b")
        val server = FakeDevLoop(mutableListOf(waiting, old))
        val dl = loop(server)
        assertEquals(true, dl.probe())
        assertEquals(listOf(waiting.id), dl.cards.value.map { it.offer.id })
        assertEquals(InstallTarget.ThisApp, dl.cards.value.single().target)

        dl.refuse(waiting)
        withTimeout(5_000) { dl.cards.first { it.isEmpty() } }
        assertTrue("refuse:${waiting.id}" in server.calls)
        assertTrue(server.calls.none { it.startsWith("download") || it.startsWith("approve") })
        assertEquals(OfferState.Refused, dl.offers.value.first { it.id == waiting.id }.state)
    }

    @Test fun aDevBuildSaysItInstallsTheReleaseAppBesideItself() = runBlocking {
        val dl = loop(FakeDevLoop(mutableListOf(offer())), running = DEV)
        dl.probe()
        val card = dl.cards.value.single()
        assertEquals(InstallTarget.ReleaseBesideDev, card.target)
        assertTrue(card.installable)
        assertTrue(installLine(card.offer, DEV).contains("beside this dev app"))
        assertTrue(installLine(card.offer, RELEASE).startsWith("Updates this app"))
        assertTrue(installLine(offer(pkg = DEV), RELEASE).contains("cannot install"))
    }

    @Test fun approvalSaysWhichDevice() = runBlocking {
        val o = offer()
        val server = FakeDevLoop(mutableListOf(o))
        val dir = java.nio.file.Files.createTempDirectory("devloop").toFile()
        try {
            val dl = loop(server)
            dl.probe()
            val device = FakeDevice(dir)
            dl.approve(o, device)
            withTimeout(5_000) { dl.progress.first { it[o.id] == OfferProgress.HandedToInstaller } }
            assertEquals(listOf("owner on Pixel 9"), server.approvedBy)
            assertEquals(1, device.launched.size)
        } finally {
            dir.deleteRecursively()
        }
    }
}
