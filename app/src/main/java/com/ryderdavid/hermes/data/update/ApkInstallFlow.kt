package com.ryderdavid.hermes.data.update

import com.ryderdavid.hermes.core.network.friendlyMessage
import com.ryderdavid.hermes.data.selfbuild.Build
import kotlinx.coroutines.CancellationException
import java.io.File
import java.security.MessageDigest

/** Where one build's install is. */
sealed interface InstallState {
    data object Idle : InstallState
    /** [fraction] is null while the size is unknown. */
    data class Downloading(val fraction: Float?) : InstallState
    data object Verifying : InstallState
    /** Android has not been told this app may install apps; the person allows it once in Settings. */
    data object NeedsPermission : InstallState
    /** Android is asking the person to confirm the install. */
    data object AwaitingConfirmation : InstallState
    data object Installed : InstallState
    data class Failed(val reason: String) : InstallState

    val busy: Boolean get() = this is Downloading || this is Verifying || this is AwaitingConfirmation
}

/** A build against what the phone has of its package. */
enum class InstallStatus { Installed, Update, NotInstalled }

/** The release app this device has. Either part can be unreadable; the app not being there at all is a null [InstalledRelease]. */
data class InstalledRelease(val versionCode: Long?, val versionName: String?)

fun installStatus(build: Build, installedVersion: String?): InstallStatus = when {
    installedVersion == null -> InstallStatus.NotInstalled
    installedVersion == build.version -> InstallStatus.Installed
    else -> InstallStatus.Update
}

/** What the package installer said about a committed session. */
sealed interface CommitResult {
    data object Success : CommitResult
    data class Failure(val message: String) : CommitResult
}

object ApkVerifier {
    fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    /**
     * Null when [file] is the build it claims to be: its SHA-256 equals the build's and the
     * package inside it is the one the build names. Otherwise why not, in plain words.
     */
    fun problem(file: File, expectedSha256: String, expectedPackage: String, archivePackage: (File) -> String?): String? {
        if (expectedSha256.isBlank() || expectedPackage.isBlank()) return "The gateway did not say how to check this build."
        if (!file.isFile || file.length() == 0L) return "The download was empty."
        if (!sha256(file).equals(expectedSha256.trim(), ignoreCase = true)) return "The download does not match the build's checksum."
        val pkg = archivePackage(file) ?: return "The download is not an app Android can read."
        if (pkg != expectedPackage) return "The download is a different app ($pkg)."
        return null
    }
}

/**
 * Download, verify, hand to the installer: the steps of installing one build, with the Android
 * parts passed in so the order and every failure can be tested. The file is checked against the
 * build's SHA-256 and package name before the installer ever sees it, and deleted on a mismatch.
 */
class ApkInstallFlow(
    private val dir: File,
    private val download: suspend (Build, File, (Long, Long?) -> Unit) -> Unit,
    private val archivePackage: (File) -> String?,
    private val canInstall: () -> Boolean,
    /** Commits the file; calls its last argument when Android asks the person to confirm. */
    private val commit: suspend (Build, File, () -> Unit) -> CommitResult,
) {
    fun fileFor(build: Build): File = File(dir, safeName(build.id) + ".apk")

    suspend fun run(build: Build, emit: (InstallState) -> Unit): InstallState {
        val result = try {
            steps(build, emit)
        } catch (e: CancellationException) {
            emit(InstallState.Idle)
            throw e
        } catch (e: Exception) {
            InstallState.Failed(e.friendlyMessage())
        }
        emit(result)
        return result
    }

    private suspend fun steps(build: Build, emit: (InstallState) -> Unit): InstallState {
        val apk = build.apk
        if (apk == null || !build.installable) return InstallState.Failed("This build has no app to install.")
        if (!canInstall()) return InstallState.NeedsPermission
        dir.mkdirs()
        val file = fileFor(build)
        // Older downloads are of no use once another build is being installed.
        dir.listFiles()?.filter { it != file }?.forEach { it.delete() }
        val cached = file.isFile && ApkVerifier.problem(file, apk.sha256, apk.packageName, archivePackage) == null
        if (!cached) {
            emit(InstallState.Downloading(0f))
            val part = File(dir, file.name + ".part")
            part.delete()
            try {
                download(build, part) { done, total ->
                    emit(InstallState.Downloading(total?.takeIf { it > 0 }?.let { (done.toFloat() / it).coerceIn(0f, 1f) }))
                }
            } catch (e: Throwable) {
                part.delete()
                throw e
            }
            file.delete()
            if (!part.renameTo(file)) {
                part.delete()
                return InstallState.Failed("Could not save the download.")
            }
        }
        emit(InstallState.Verifying)
        ApkVerifier.problem(file, apk.sha256, apk.packageName, archivePackage)?.let { why ->
            file.delete()
            return InstallState.Failed("$why Nothing was installed.")
        }
        return when (val result = commit(build, file) { emit(InstallState.AwaitingConfirmation) }) {
            CommitResult.Success -> InstallState.Installed
            is CommitResult.Failure -> InstallState.Failed(result.message)
        }
    }

    private fun safeName(id: String): String = id.map { if (it.isLetterOrDigit() || it in "-_.") it else '_' }.joinToString("").ifEmpty { "build" }
}
