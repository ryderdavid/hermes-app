package com.ryderdavid.hermes.data.devloop

import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

/** Approve -> download -> verify -> install intent, and every way it must stop before the installer. */
class OfferInstallFlowTest {
    private lateinit var dir: File
    private lateinit var device: FakeDevice

    @Before fun setUp() {
        dir = Files.createTempDirectory("devloop-flow").toFile()
        device = FakeDevice(File(dir, "dev-loop"))
    }

    @After fun tearDown() {
        dir.deleteRecursively()
    }

    private fun run(server: FakeDevLoop, o: DevOffer, running: String = RELEASE): Pair<OfferProgress, List<OfferProgress>> = runBlocking {
        val seen = mutableListOf<OfferProgress>()
        val final = OfferInstallFlow(server, running, "owner on Pixel").run(o, device) { seen += it }
        final to seen
    }

    private fun noFilesLeft() = assertTrue(device.dir.listFiles().orEmpty().isEmpty())

    @Test fun approveDownloadVerifyThenInstaller() {
        val o = offer()
        val server = FakeDevLoop(mutableListOf(o))
        val (final, seen) = run(server, o)
        assertEquals(OfferProgress.HandedToInstaller, final)
        assertEquals(listOf("approve:${o.id}", "download:${o.id}"), server.calls)
        assertEquals(listOf("owner on Pixel"), server.approvedBy)
        assertEquals(1, device.launched.size)
        assertEquals(sha256Of(APK_BYTES), Sha256.of(device.launched.single()))
        assertEquals(
            listOf(OfferProgress.Approving, OfferProgress.Downloading(note = GITHUB_FALLBACK_NOTE), OfferProgress.Verifying, OfferProgress.HandedToInstaller),
            seen,
        )
    }

    @Test fun downloadNotMatchingTheOfferIsDeletedAndNeverInstalled() {
        val o = offer()
        val tampered = "PK something else".toByteArray()
        // The server's header agrees with the bytes, but the offer's record does not.
        val server = FakeDevLoop(mutableListOf(o), apkBytes = tampered, header = sha256Of(tampered))
        val (final, _) = run(server, o)
        assertTrue(final is OfferProgress.Failed)
        assertTrue(device.launched.isEmpty())
        noFilesLeft()
    }

    @Test fun headerNotMatchingTheOfferBlocks() {
        val o = offer()
        val server = FakeDevLoop(mutableListOf(o), header = "0".repeat(64))
        val (final, _) = run(server, o)
        assertTrue((final as OfferProgress.Failed).reason.contains("checksum"))
        assertTrue(device.launched.isEmpty())
        noFilesLeft()
    }

    @Test fun missingHeaderBlocks() {
        val o = offer()
        val (final, _) = run(FakeDevLoop(mutableListOf(o), header = null), o)
        assertTrue(final is OfferProgress.Failed)
        assertTrue(device.launched.isEmpty())
        noFilesLeft()
    }

    @Test fun anApkOfAnotherPackageBlocks() {
        val o = offer()
        device.archivePackage = "com.example.other"
        val (final, _) = run(FakeDevLoop(mutableListOf(o)), o)
        assertTrue(final is OfferProgress.Failed)
        assertTrue(device.launched.isEmpty())
        noFilesLeft()
    }

    @Test fun refusedSupersededAndWithdrawnAreNeverApprovedOrDownloaded() {
        for (state in listOf(OfferState.Refused, OfferState.Superseded, OfferState.Withdrawn, OfferState.Unknown)) {
            val o = offer(state)
            val server = FakeDevLoop(mutableListOf(o))
            val (final, _) = run(server, o)
            assertTrue("$state", final is OfferProgress.Failed)
            assertTrue("$state", server.calls.isEmpty())
            assertTrue(device.launched.isEmpty())
        }
    }

    @Test fun approveFailureBlocksBeforeAnyDownload() {
        val o = offer()
        val server = FakeDevLoop(mutableListOf(o), approveFails = true)
        val (final, _) = run(server, o)
        assertTrue((final as OfferProgress.Failed).reason.startsWith("Could not approve"))
        assertEquals(listOf("approve:${o.id}"), server.calls)
        assertTrue(device.launched.isEmpty())
    }

    @Test fun aFailedDownloadLeavesNoFile() {
        val o = offer()
        val (final, _) = run(FakeDevLoop(mutableListOf(o), downloadFails = true), o)
        assertTrue(final is OfferProgress.Failed)
        assertTrue(device.launched.isEmpty())
        noFilesLeft()
    }

    @Test fun anAlreadyApprovedOfferIsDownloadedWithoutAskingAgain() {
        val o = offer(OfferState.Approved)
        val server = FakeDevLoop(mutableListOf(o))
        assertEquals(OfferProgress.HandedToInstaller, run(server, o).first)
        assertEquals(listOf("download:${o.id}"), server.calls)
    }

    @Test fun onlyTheMatchingPackageIsInstallable() {
        // The release app cannot install a dev build.
        val dev = offer(pkg = DEV)
        val server = FakeDevLoop(mutableListOf(dev))
        assertTrue(run(server, dev, running = RELEASE).first is OfferProgress.Failed)
        assertTrue(server.calls.isEmpty())
        // The dev app may install the release app beside itself.
        val release = offer()
        val server2 = FakeDevLoop(mutableListOf(release))
        assertEquals(OfferProgress.HandedToInstaller, run(server2, release, running = DEV).first)
    }

    private fun released(sha: String = sha256Of(APK_BYTES)) = offer(OfferState.Approved, sha = sha).copy(apkUrl = GITHUB_APK)

    @Test fun theGitHubAssetIsUsedFirstAndCheckedAgainstTheOffer() {
        val o = released()
        val server = FakeDevLoop(mutableListOf(o))
        val (final, seen) = run(server, o)
        assertEquals(OfferProgress.HandedToInstaller, final)
        assertEquals(listOf("github:$GITHUB_APK"), server.calls)
        assertEquals(listOf(OfferProgress.Downloading(fromGitHub = true), OfferProgress.Verifying, OfferProgress.HandedToInstaller), seen)
        assertEquals(sha256Of(APK_BYTES), Sha256.of(device.launched.single()))
    }

    @Test fun aGitHubCopyThatFailsItsCheckFallsBackToHermes() {
        val o = released()
        val server = FakeDevLoop(mutableListOf(o), githubBytes = "PK not the build".toByteArray())
        val (final, seen) = run(server, o)
        assertEquals(OfferProgress.HandedToInstaller, final)
        assertEquals(listOf("github:$GITHUB_APK", "download:${o.id}"), server.calls)
        assertTrue(seen.contains(OfferProgress.Downloading(fromGitHub = false, note = GITHUB_FALLBACK_NOTE)))
        assertEquals(sha256Of(APK_BYTES), Sha256.of(device.launched.single()))
    }

    @Test fun anUnreachableGitHubCopyFallsBackToHermes() {
        val o = released()
        val server = FakeDevLoop(mutableListOf(o), githubBytes = null)
        assertEquals(OfferProgress.HandedToInstaller, run(server, o).first)
        assertEquals(listOf("github:$GITHUB_APK", "download:${o.id}"), server.calls)
    }

    @Test fun anotherPackageOnGitHubFallsBackToHermesWhichIsCheckedToo() {
        val o = released()
        device.archivePackage = "com.example.other"
        val (final, _) = run(FakeDevLoop(mutableListOf(o)), o)
        assertTrue(final is OfferProgress.Failed)
        assertTrue(device.launched.isEmpty())
        noFilesLeft()
    }

    @Test fun withoutAnApkUrlOnlyHermesIsAsked() {
        val o = offer(OfferState.Approved)
        val server = FakeDevLoop(mutableListOf(o))
        val (_, seen) = run(server, o)
        assertEquals(listOf("download:${o.id}"), server.calls)
        assertEquals(OfferProgress.Downloading(fromGitHub = false, note = GITHUB_FALLBACK_NOTE), seen.first())
    }

    @Test fun aVerifiedFileFromAnEarlierTapIsReused() {
        val o = released()
        val server = FakeDevLoop(mutableListOf(o))
        run(server, o)
        run(server, o)
        assertEquals(listOf("github:$GITHUB_APK"), server.calls)
        assertEquals(2, device.launched.size)
    }
}
