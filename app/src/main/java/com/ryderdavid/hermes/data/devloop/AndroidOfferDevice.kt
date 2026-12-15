package com.ryderdavid.hermes.data.devloop

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File

/**
 * This phone's side of installing an offer: downloads go to app-private storage
 * (`files/dev-loop/`, shared with the installer only through this app's FileProvider for the one
 * file), and the verified APK is handed to Android's own package installer, which asks the owner
 * to confirm (and, the first time, to allow installs from this app).
 */
class AndroidOfferDevice(context: Context) : OfferDevice {
    private val app = context.applicationContext

    override val dir: File = File(app.filesDir, DIR)

    override fun archivePackage(file: File): String? =
        runCatching { app.packageManager.getPackageArchiveInfo(file.path, 0)?.packageName }.getOrNull()

    override fun installedVersionCode(packageName: String): Long? =
        runCatching { androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(app.packageManager.getPackageInfo(packageName, 0)) }.getOrNull()

    override fun launchInstaller(file: File) {
        val uri = FileProvider.getUriForFile(app, "${app.packageName}.files", file)
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, APK_MIME)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        app.startActivity(intent)
    }

    companion object {
        const val DIR = "dev-loop"
        const val APK_MIME = "application/vnd.android.package-archive"
    }
}
