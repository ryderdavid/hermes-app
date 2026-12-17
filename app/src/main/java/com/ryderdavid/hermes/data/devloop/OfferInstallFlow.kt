package com.ryderdavid.hermes.data.devloop

import com.ryderdavid.hermes.core.network.friendlyMessage
import kotlinx.coroutines.CancellationException
import java.io.File
import java.security.MessageDigest

/** Where the owner's answer to one offer is, on this phone. */
sealed interface OfferProgress {
    data object Idle : OfferProgress
    data object Approving : OfferProgress
    data object Refusing : OfferProgress
    /** Fetching the APK: from the GitHub release ([fromGitHub]) or from the plugin; [note] says why not GitHub. */
    data class Downloading(val fromGitHub: Boolean = false, val note: String? = null) : OfferProgress
    data object Verifying : OfferProgress
    /** Android's own installer has the file and asks the owner to confirm (not yet installed). */
    data object HandedToInstaller : OfferProgress
    data class Failed(val reason: String) : OfferProgress

    val busy: Boolean get() = this is Approving || this is Refusing || this is Downloading || this is Verifying
}

/** The one line the card shows when the GitHub copy could not be used. */
const val GITHUB_FALLBACK_NOTE = "GitHub copy unavailable, installing from Hermes."

/** The phone side of an install: where files go, what an APK holds, and Android's installer. */
interface OfferDevice {
    /** App-private folder for downloads (nothing else lives there). */
    val dir: File
    /** The package an APK file declares; null when Android cannot read it. */
    fun archivePackage(file: File): String?
    /** The versionCode of [packageName] installed on this phone; null when it is not installed. */
    fun installedVersionCode(packageName: String): Long? = null
    /** Hands [file] to the system package installer, which shows its own confirmation. */
    fun launchInstaller(file: File)
}

object Sha256 {
    fun of(file: File): String {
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
}

/**
 * Approve, download, verify, install: the owner's approval of one offer (spec app-on-stock-hermes:
 * "The owner approves builds for the owner's phone"). Each step stops the flow on failure, and
 * nothing reaches the installer unless the file's SHA-256 equals both the offer's record and the
 * server's `X-Content-SHA256`, and the APK is the offer's package. A failed or mismatched download
 * is deleted. Refused, superseded and withdrawn offers are never downloaded.
 */
class OfferInstallFlow(private val source: DevLoopSource, private val runningPackage: String, private val by: String) {

    suspend fun run(offer: DevOffer, device: OfferDevice, emit: (OfferProgress) -> Unit): OfferProgress {
        val result = try {
            steps(offer, device, emit)
        } catch (e: CancellationException) {
            emit(OfferProgress.Idle)
            throw e
        } catch (e: Exception) {
            OfferProgress.Failed(e.friendlyMessage())
        }
        emit(result)
        return result
    }

    private suspend fun steps(offer: DevOffer, device: OfferDevice, emit: (OfferProgress) -> Unit): OfferProgress {
        if (offer.state.neverInstall) return OfferProgress.Failed("This build was ${offer.state.label.lowercase()}; it is never installed.")
        if (installTarget(offer.packageName, runningPackage) == null) {
            return OfferProgress.Failed("This build is for ${offer.packageName}; this app cannot install it.")
        }
        var current = offer
        if (offer.state == OfferState.Offered) {
            emit(OfferProgress.Approving)
            current = try {
                source.approve(offer.id, by)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                return OfferProgress.Failed("Could not approve: ${e.friendlyMessage()}")
            }
        }
        if (current.state != OfferState.Approved) {
            return OfferProgress.Failed("The server has this build as ${current.state.label.lowercase()}; nothing was installed.")
        }
        val expected = offer.sha256.lowercase()
        if (current.sha256 != expected || current.packageName != offer.packageName) {
            return OfferProgress.Failed("The offer changed on the server; nothing was installed.")
        }

        val github = offer.apkUrl ?: current.apkUrl
        emit(OfferProgress.Downloading(fromGitHub = github != null, note = if (github == null) GITHUB_FALLBACK_NOTE else null))
        device.dir.mkdirs()
        val file = File(device.dir, safeName(offer.id) + ".apk")
        // One download at a time: older ones are of no use.
        device.dir.listFiles()?.forEach { if (it != file) it.delete() }

        // A file from an earlier tap that still passes the check (the owner backed out of the installer).
        val cached = file.isFile && verified(file, expected, offer.packageName, device) == null
        if (!cached) {
            file.delete()
            var fromGitHub = false
            if (github != null) {
                fromGitHub = try {
                    source.downloadReleaseApk(github, file)
                    emit(OfferProgress.Verifying)
                    verified(file, expected, offer.packageName, device) == null
                } catch (e: Exception) {
                    if (e is CancellationException) { file.delete(); throw e }
                    false
                }
                if (!fromGitHub) file.delete()
            }
            if (!fromGitHub) {
                if (github != null) emit(OfferProgress.Downloading(fromGitHub = false, note = GITHUB_FALLBACK_NOTE))
                val header = try {
                    source.downloadApk(offer.id, file)
                } catch (e: Exception) {
                    file.delete()
                    if (e is CancellationException) throw e
                    return OfferProgress.Failed("The download failed: ${e.friendlyMessage()}")
                }
                emit(OfferProgress.Verifying)
                problem(file, expected, header?.trim()?.lowercase(), offer.packageName, device)?.let { why ->
                    file.delete()
                    return OfferProgress.Failed("$why Nothing was installed.")
                }
            }
        } else {
            emit(OfferProgress.Verifying)
        }
        try {
            device.launchInstaller(file)
        } catch (e: Exception) {
            return OfferProgress.Failed("Android's installer did not open: ${e.friendlyMessage()}")
        }
        return OfferProgress.HandedToInstaller
    }

    /** Null when [file] is the offered build by its own bytes (GitHub sends no checksum header). */
    private fun verified(file: File, expected: String, pkg: String, device: OfferDevice): String? = when {
        !file.isFile || file.length() == 0L -> "The download was empty."
        Sha256.of(file) != expected -> "The download does not match the offer's checksum."
        device.archivePackage(file) != pkg -> "The download is not ${appName(pkg)} ($pkg)."
        else -> null
    }

    /** Null when [file] is exactly the offered build; otherwise why not. */
    private fun problem(file: File, expected: String, header: String?, pkg: String, device: OfferDevice): String? = when {
        !file.isFile || file.length() == 0L -> "The download was empty."
        header.isNullOrBlank() -> "The server sent no checksum."
        header != expected -> "The server's checksum does not match the offer."
        Sha256.of(file) != expected -> "The download does not match the offer's checksum."
        device.archivePackage(file) != pkg -> "The download is not ${appName(pkg)} ($pkg)."
        else -> null
    }

    private fun safeName(id: String): String = id.map { if (it.isLetterOrDigit() || it in "-_") it else '_' }.joinToString("")
}
