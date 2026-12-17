package com.ryderdavid.hermes.data.devloop

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The pending build card's state machine through [DevLoop]: waiting, building, ready, installed, failed, Not yet. */
class DevLoopPendingTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private val dir: File = java.nio.file.Files.createTempDirectory("devloop-pending").toFile()

    @After fun tearDown() {
        scope.cancel()
        dir.deleteRecursively()
    }

    private fun loop(server: FakeDevLoop, memory: PendingBuildMemory = MemoryPendingBuildMemory(), installedVersion: ((String) -> Long?)? = null) =
        DevLoop(server, scope, RELEASE, "Pixel 9", currentBoard = { "default" }, memory = memory, installedVersion = installedVersion)

    @Test fun waitingThenBuildAndInstallStartsOneBuild() = runBlocking {
        val server = FakeDevLoop().apply { pending = pendingOf() }
        val dl = loop(server)
        dl.probe()
        assertTrue(dl.pendingCard.value is PendingCardState.Waiting)
        dl.startBuild()
        withTimeout(5_000) { dl.pendingCard.first { it is PendingCardState.Building } }
        assertEquals(listOf("owner on Pixel 9"), server.startedBy)
    }

    @Test fun aBuildAlreadyRunningIsShownNotAnError() = runBlocking {
        val server = FakeDevLoop().apply { pending = pendingOf(); startCode = 409 }
        val dl = loop(server)
        dl.probe()
        server.pending = pendingOf(pendingJson(build = buildJson("building")))
        dl.startBuild()
        withTimeout(5_000) { dl.pendingCard.first { it is PendingCardState.Building } }
        assertNull(dl.error.value)
    }

    @Test fun notYetOnlyLeavesNeedsYouUntilMainMoves() = runBlocking {
        val memory = MemoryPendingBuildMemory()
        val server = FakeDevLoop().apply { pending = pendingOf() }
        val dl = loop(server, memory)
        dl.probe()
        dl.notYet()
        assertTrue(dl.pendingCard.value is PendingCardState.Waiting) // Development keeps it
        assertNull(dl.pendingNeedsYou.value)
        assertEquals(MAIN, memory.load().dismissedMain)
        // A new DevLoop (the app restarted) still keeps it out of Needs you…
        val again = loop(server, memory)
        again.probe()
        assertNull(again.pendingNeedsYou.value)
        assertTrue(again.pendingCard.value is PendingCardState.Waiting)
        // …until another change lands on main; nothing was dropped.
        server.pending = pendingOf(pendingJson(main = "aaaa000000000000000000000000000000000000"))
        again.refreshPending()
        assertEquals(2, (again.pendingNeedsYou.value as PendingCardState.Waiting).pending.changes.size)
    }

    @Test fun aFinishedBuildWaitsForTheButtonAndNothingDownloadsOnItsOwn() = runBlocking {
        var installed: Long? = 85
        val server = FakeDevLoop().apply { pending = pendingOf(pendingJson(build = buildJson("building"))) }
        val dl = loop(server, installedVersion = { installed })
        dl.probe()
        val device = FakeDevice(dir)
        val detach = dl.attachPendingCard(device)
        server.pending = pendingOf(pendingJson(changes = "[]", build = buildJson("done", offer = pendingOfferJson())))
        dl.refreshPending()
        dl.refreshPending()
        val ready = dl.pendingCard.value as PendingCardState.Ready
        assertEquals(OfferProgress.Idle, ready.progress)
        assertTrue(server.calls.none { it.startsWith("download") || it.startsWith("github") })
        assertTrue(device.launched.isEmpty())
        assertTrue(dl.pendingNeedsYou.value is PendingCardState.Ready)

        // The tap: download, check, installer. Still Ready: Android's installer is not the phone running it.
        dl.installPending(ready.offer, device)
        withTimeout(5_000) { dl.pendingCard.first { (it as? PendingCardState.Ready)?.progress == OfferProgress.HandedToInstaller } }
        assertEquals(1, device.launched.size)
        assertTrue(server.calls.none { it.startsWith("approve") }) // already approved by Build and install
        assertTrue(dl.cards.value.isEmpty()) // never doubled as an old-style offer card

        // The owner backed out: the button is still there; a second tap installs again.
        dl.recheckInstalled()
        assertTrue(dl.pendingCard.value is PendingCardState.Ready)
        dl.installPending(ready.offer, device)
        withTimeout(5_000) { dl.pendingCard.first { (it as? PendingCardState.Ready)?.progress == OfferProgress.HandedToInstaller && device.launched.size == 2 } }

        // Installed: the app comes back to the front and the card flips without a refresh.
        installed = 86
        dl.recheckInstalled()
        assertTrue(dl.pendingCard.value is PendingCardState.Installed)
        withTimeout(5_000) { while ("installed:$PENDING_OFFER:86" !in server.calls) kotlinx.coroutines.delay(10) }
        detach()
    }

    @Test fun aCachedVerifiedDownloadIsReused() = runBlocking {
        val server = FakeDevLoop().apply { pending = pendingOf(pendingJson(changes = "[]", build = buildJson("done", offer = pendingOfferJson()))) }
        val dl = loop(server, installedVersion = { 85 })
        dl.probe()
        val device = FakeDevice(dir)
        val offer = (dl.pendingCard.value as PendingCardState.Ready).offer
        dl.installPending(offer, device)
        withTimeout(5_000) { dl.pendingCard.first { (it as? PendingCardState.Ready)?.progress == OfferProgress.HandedToInstaller } }
        dl.installPending(offer, device)
        withTimeout(5_000) { while (device.launched.size < 2) kotlinx.coroutines.delay(10) }
        assertEquals(1, server.calls.count { it.startsWith("download") })
    }

    @Test fun keepWorkingLeavesNeedsYouAndDevelopmentKeepsWrapUp() = runBlocking {
        val memory = MemoryPendingBuildMemory()
        val server = FakeDevLoop().apply { pending = pendingOf(pendingJson(changes = "[]", build = buildJson("done", offer = pendingOfferJson()))) }
        val dl = loop(server, memory, installedVersion = { 86 })
        dl.probe()
        assertTrue(dl.pendingNeedsYou.value is PendingCardState.Installed)
        dl.keepWorking(PENDING_OFFER)
        assertNull(dl.pendingNeedsYou.value)
        val s = dl.pendingCard.value as PendingCardState.Installed
        assertTrue(!s.wrapped)
        // Wrap up from Development: the server records it, so it survives clearing the app's data.
        dl.wrapUp(s.offer)
        withTimeout(5_000) { dl.pendingCard.first { (it as? PendingCardState.Installed)?.wrapped == true } }
        assertTrue("wrapped:$PENDING_OFFER" in server.calls)
        val fresh = loop(server, MemoryPendingBuildMemory(), installedVersion = { 86 })
        fresh.probe()
        assertTrue((fresh.pendingCard.value as PendingCardState.Installed).wrapped)
        assertNull(fresh.pendingNeedsYou.value)
    }

    @Test fun wrapUpOnAnOlderPluginIsStillRememberedHere() = runBlocking {
        val memory = MemoryPendingBuildMemory()
        val server = FakeDevLoop().apply { oldPlugin = true; pending = pendingOf(pendingJson(changes = "[]", build = buildJson("done", offer = pendingOfferJson()))) }
        val dl = loop(server, memory, installedVersion = { 86 })
        dl.probe()
        dl.wrapUp((dl.pendingCard.value as PendingCardState.Installed).offer)
        assertTrue((dl.pendingCard.value as PendingCardState.Installed).wrapped)
        assertEquals(PENDING_OFFER, memory.load().wrappedOffer)
    }

    @Test fun aHiddenReadyBuildComesBackNextSession() = runBlocking {
        val memory = MemoryPendingBuildMemory()
        val server = FakeDevLoop().apply { pending = pendingOf(pendingJson(changes = "[]", build = buildJson("done", offer = pendingOfferJson()))) }
        val dl = loop(server, memory, installedVersion = { 85 })
        dl.probe()
        dl.hideReady(PENDING_OFFER)
        assertNull(dl.pendingNeedsYou.value)
        assertTrue(dl.pendingCard.value is PendingCardState.Ready)
        val next = loop(server, memory, installedVersion = { 85 })
        next.probe()
        assertTrue(next.pendingNeedsYou.value is PendingCardState.Ready)
    }

    @Test fun aFailedPendingReadIsShown() = runBlocking {
        val server = FakeDevLoop().apply { pending = pendingOf(); pendingError = java.net.SocketTimeoutException("timeout") }
        val dl = loop(server)
        dl.probe()
        assertTrue(dl.loopError.value!!, dl.loopError.value!!.contains("pending build"))
        server.pendingError = null
        dl.refreshPending()
        assertNull(dl.loopError.value)
    }

    @Test fun anUnknownHealthIsShownAndRetried() = runBlocking {
        val server = FakeDevLoop(present = null).apply { pending = pendingOf() }
        val dl = loop(server)
        assertNull(dl.probe())
        assertTrue(dl.loopError.value != null)
        server.present = true
        dl.onFront()
        assertNull(dl.loopError.value)
        assertTrue(dl.pendingCard.value is PendingCardState.Waiting)
    }

    @Test fun aBadChecksumNeverReachesTheInstaller() = runBlocking {
        val server = FakeDevLoop(header = "0".repeat(64)).apply {
            pending = pendingOf(pendingJson(changes = "[]", build = buildJson("done", offer = pendingOfferJson())))
        }
        val dl = loop(server)
        val device = FakeDevice(dir)
        dl.attachPendingCard(device)
        dl.probe()
        dl.installPending((dl.pendingCard.value as PendingCardState.Ready).offer, device)
        val s = withTimeout(5_000) { dl.pendingCard.first { (it as? PendingCardState.Ready)?.progress is OfferProgress.Failed } }
        assertTrue(device.launched.isEmpty())
        assertTrue(((s as PendingCardState.Ready).progress as OfferProgress.Failed).reason.contains("checksum"))
    }

    @Test fun notifiesWhenTheBuildEndsWhileNobodyLooks() = runBlocking {
        val server = FakeDevLoop().apply { pending = pendingOf(pendingJson(build = buildJson("building"))) }
        val dl = loop(server)
        val notices = mutableListOf<BuildNotice>()
        val collector = scope.launch { dl.buildNotices.collect { notices += it } }
        dl.probe()
        server.pending = pendingOf(pendingJson(build = buildJson("failed", step = "checks", error = "checks failed: lint")))
        dl.refreshPending()
        assertEquals(1, notices.size)
        assertTrue(notices[0].failed)
        assertTrue(notices[0].body.contains("checks failed: lint"))
        assertTrue(dl.pendingCard.value is PendingCardState.Failed)

        // Try again, and this time it finishes.
        server.startedBuild = buildJson("building")
        dl.startBuild()
        server.pending = pendingOf(pendingJson(changes = "[]", build = buildJson("done", offer = pendingOfferJson())))
        dl.refreshPending()
        assertEquals(2, notices.size)
        assertTrue(!notices[1].failed && notices[1].title.contains("3.0.0-compose.86"))
        collector.cancel()
    }

    @Test fun noNoticeWhileTheCardIsOnScreen() = runBlocking {
        val server = FakeDevLoop().apply { pending = pendingOf(pendingJson(build = buildJson("building"))) }
        val dl = loop(server)
        val notices = mutableListOf<BuildNotice>()
        val collector = scope.launch { dl.buildNotices.collect { notices += it } }
        dl.probe()
        dl.attachPendingCard(FakeDevice(dir))
        server.pending = pendingOf(pendingJson(build = buildJson("failed", error = "interrupted")))
        dl.refreshPending()
        assertTrue(notices.isEmpty())
        collector.cancel()
    }

    @Test fun anOlderPluginWithoutPendingShowsNoCardAndNoError() = runBlocking {
        val dl = loop(FakeDevLoop())
        dl.probe()
        assertNull(dl.pendingCard.value)
        assertNull(dl.error.value)
    }
}
