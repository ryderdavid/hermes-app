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

    private fun loop(server: FakeDevLoop, memory: PendingBuildMemory = MemoryPendingBuildMemory()) =
        DevLoop(server, scope, RELEASE, "Pixel 9", currentBoard = { "default" }, memory = memory)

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

    @Test fun notYetIsRememberedUntilMainMoves() = runBlocking {
        val memory = MemoryPendingBuildMemory()
        val server = FakeDevLoop().apply { pending = pendingOf() }
        val dl = loop(server, memory)
        dl.probe()
        dl.notYet()
        assertNull(dl.pendingCard.value)
        assertEquals(MAIN, memory.load().dismissedMain)
        // A new DevLoop (the app restarted) still hides it…
        val again = loop(server, memory)
        again.probe()
        assertNull(again.pendingCard.value)
        // …until another change lands on main; nothing was dropped.
        server.pending = pendingOf(pendingJson(main = "aaaa000000000000000000000000000000000000"))
        again.refreshPending()
        assertEquals(2, (again.pendingCard.value as PendingCardState.Waiting).pending.changes.size)
    }

    @Test fun aFinishedBuildDownloadsChecksAndInstallsWithoutASecondTap() = runBlocking {
        val server = FakeDevLoop().apply { pending = pendingOf(pendingJson(build = buildJson("building"))) }
        val dl = loop(server)
        dl.probe()
        val device = FakeDevice(dir, installed = 85)
        val detach = dl.attachPendingCard(device)
        server.pending = pendingOf(pendingJson(changes = "[]", build = buildJson("done", offer = pendingOfferJson())))
        dl.refreshPending()
        withTimeout(5_000) { dl.pendingCard.first { it is PendingCardState.Installed } }
        assertEquals(1, device.launched.size)
        assertTrue("download:$PENDING_OFFER" in server.calls)
        assertTrue(server.calls.none { it.startsWith("approve") }) // already approved by Build and install
        dl.refreshPending()
        assertEquals(1, device.launched.size) // once per build
        assertTrue(dl.cards.value.isEmpty()) // never doubled as an old-style offer card
        dl.finishPending(PENDING_OFFER)
        assertNull(dl.pendingCard.value)
        detach()
    }

    @Test fun aBadChecksumNeverReachesTheInstaller() = runBlocking {
        val server = FakeDevLoop(header = "0".repeat(64)).apply {
            pending = pendingOf(pendingJson(changes = "[]", build = buildJson("done", offer = pendingOfferJson())))
        }
        val dl = loop(server)
        val device = FakeDevice(dir)
        dl.attachPendingCard(device)
        dl.probe()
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
