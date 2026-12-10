package com.ryderdavid.hermes.data.update

import com.ryderdavid.hermes.data.selfbuild.ApkInfo
import com.ryderdavid.hermes.data.selfbuild.Build
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

class ApkInstallFlowTest {
    @get:Rule val tmp = TemporaryFolder()

    private val pkg = "com.ryderdavid.hermes_you.compose.dev"
    private val bytes = "a dev build".toByteArray()
    private fun sha(data: ByteArray) = File(tmp.root, "sha-${data.contentHashCode()}").apply { writeBytes(data) }.let(ApkVerifier::sha256)
    private fun build(id: String = "app-dev-0007", sha256: String = sha(bytes), packageName: String = pkg) =
        Build(id = id, targetWire = "app", channel = "dev", version = "3.0.0-compose.16-dev.7", apk = ApkInfo(sha256, bytes.size.toLong(), packageName))

    private class Rig(val dir: File, var served: ByteArray, var archive: String? = "com.ryderdavid.hermes_you.compose.dev") {
        var downloads = 0
        var commits = 0
        var allowed = true
        var askPerson = false
        var result: CommitResult = CommitResult.Success
        var downloadError: Exception? = null
        var committedBytes: ByteArray? = null
        val states = mutableListOf<InstallState>()
        val flow = ApkInstallFlow(
            dir = dir,
            download = { _, file, progress ->
                downloads++
                downloadError?.let { throw it }
                progress(0, served.size.toLong())
                file.writeBytes(served)
                progress(served.size.toLong(), served.size.toLong())
            },
            archivePackage = { archive },
            canInstall = { allowed },
            commit = { _, file, needsConfirmation ->
                commits++
                committedBytes = file.readBytes()
                if (askPerson) needsConfirmation()
                result
            },
        )
        suspend fun run(build: Build) = flow.run(build) { states += it }
    }

    private fun rig() = Rig(File(tmp.root, "updates"), bytes)

    @Test fun downloadsVerifiesThenInstalls() = runTest {
        val r = rig()
        assertEquals(InstallState.Installed, r.run(build()))
        assertEquals(
            listOf(InstallState.Downloading(0f), InstallState.Downloading(0f), InstallState.Downloading(1f), InstallState.Verifying, InstallState.Installed),
            r.states,
        )
        assertTrue(bytes.contentEquals(r.committedBytes))
        assertEquals("app-dev-0007.apk", r.flow.fileFor(build()).name)
    }

    @Test fun aWrongChecksumIsDeletedAndNeverReachesTheInstaller() = runTest {
        val r = rig().apply { served = "something else".toByteArray() }
        val state = r.run(build())
        assertTrue(state is InstallState.Failed)
        assertTrue((state as InstallState.Failed).reason.contains("checksum"))
        assertEquals(0, r.commits)
        assertFalse(r.flow.fileFor(build()).exists())
    }

    @Test fun aDifferentPackageIsRefused() = runTest {
        val r = rig().apply { archive = "com.example.other" }
        val state = r.run(build()) as InstallState.Failed
        assertTrue(state.reason.contains("different app"))
        assertEquals(0, r.commits)
        assertFalse(r.flow.fileFor(build()).exists())
    }

    @Test fun aFileAndroidCannotReadIsRefused() = runTest {
        val r = rig().apply { archive = null }
        assertTrue(r.run(build()) is InstallState.Failed)
        assertEquals(0, r.commits)
    }

    @Test fun aBuildWithoutChecksumOrPackageIsNotInstalled() = runTest {
        val r = rig()
        assertTrue(r.run(build(sha256 = "")) is InstallState.Failed)
        assertTrue(r.run(Build(id = "gateway-dev-1", version = "0.14.3")) is InstallState.Failed)
        assertEquals(0, r.commits)
    }

    @Test fun withoutPermissionNothingIsDownloadedAndItGoesOnOnceAllowed() = runTest {
        val r = rig().apply { allowed = false }
        assertEquals(InstallState.NeedsPermission, r.run(build()))
        assertEquals(0, r.downloads)
        r.allowed = true
        assertEquals(InstallState.Installed, r.run(build()))
    }

    @Test fun androidAskingThePersonShowsAsAwaitingConfirmation() = runTest {
        val r = rig().apply { askPerson = true }
        r.run(build())
        assertEquals(listOf(InstallState.Verifying, InstallState.AwaitingConfirmation, InstallState.Installed), r.states.takeLast(3))
    }

    @Test fun theInstallersRefusalIsReported() = runTest {
        val r = rig().apply { result = CommitResult.Failure("Android would not install it: the signatures differ.") }
        assertEquals(InstallState.Failed("Android would not install it: the signatures differ."), r.run(build()))
    }

    @Test fun aFailedDownloadLeavesNoFileBehind() = runTest {
        val r = rig().apply { downloadError = IOException("connection reset") }
        assertTrue(r.run(build()) is InstallState.Failed)
        assertTrue(r.dir.listFiles().orEmpty().isEmpty())
        assertEquals(0, r.commits)
    }

    @Test fun aVerifiedDownloadIsReusedAndOlderOnesAreCleared() = runTest {
        val r = rig().apply { result = CommitResult.Failure("cancelled") }
        r.run(build())
        r.result = CommitResult.Success
        r.states.clear()
        assertEquals(InstallState.Installed, r.run(build()))
        assertEquals(1, r.downloads)
        assertEquals(listOf(InstallState.Verifying, InstallState.Installed), r.states)
        // Another build: the first one's file goes.
        val other = build(id = "app-dev-0008")
        r.run(other)
        assertEquals(listOf("app-dev-0008.apk"), r.dir.listFiles().orEmpty().map { it.name })
    }

    @Test fun cancellingReturnsToIdle() = runTest {
        val r = rig().apply { downloadError = CancellationException("stop") }
        var thrown = false
        try { r.run(build()) } catch (e: CancellationException) { thrown = true }
        assertTrue(thrown)
        assertEquals(InstallState.Idle, r.states.last())
    }

    @Test fun buildIdsBecomeSafeFileNames() {
        val r = rig()
        val file = r.flow.fileFor(build(id = "../etc/passwd"))
        assertEquals(r.dir, file.parentFile)
        assertFalse(file.name.contains('/'))
        assertEquals(r.dir, r.flow.fileFor(build(id = "a/b\\c")).parentFile)
    }

    @Test fun statusComparesTheInstalledVersionName() {
        assertEquals(InstallStatus.NotInstalled, installStatus(build(), null))
        assertEquals(InstallStatus.Installed, installStatus(build(), "3.0.0-compose.16-dev.7"))
        // Dev builds share a versionCode, so an older and a newer one are both just "Update".
        assertEquals(InstallStatus.Update, installStatus(build(), "3.0.0-compose.16-dev.6"))
        assertEquals(InstallStatus.Update, installStatus(build(), "3.0.0-compose.16-dev.9"))
    }

    @Test fun verifierExplainsEachProblem() {
        val file = tmp.newFile("x.apk").apply { writeBytes(bytes) }
        assertNull(ApkVerifier.problem(file, sha(bytes).uppercase(), pkg) { pkg })
        assertTrue(ApkVerifier.problem(tmp.newFile("empty.apk"), sha(bytes), pkg) { pkg }!!.contains("empty"))
        assertTrue(ApkVerifier.problem(file, "00", pkg) { pkg }!!.contains("checksum"))
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", ApkVerifier.sha256(tmp.newFile("abc").apply { writeText("abc") }))
    }

    @Test fun busyStatesAreTheOnesThatShowProgress() {
        assertTrue(InstallState.Downloading(null).busy)
        assertTrue(InstallState.Verifying.busy)
        assertTrue(InstallState.AwaitingConfirmation.busy)
        assertFalse(InstallState.NeedsPermission.busy)
        assertFalse(InstallState.Failed("x").busy)
        assertFalse(InstallState.Installed.busy)
    }
}
