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

    /**
     * Opens Android's own package installer for [file], never an app chooser: another app that
     * opens APKs (Termux, a file manager) once made Android show a chooser that closed itself when
     * Hermes came back to the front. Only system apps are asked, and the intent names the one found.
     */
    override fun launchInstaller(file: File) {
        val uri = FileProvider.getUriForFile(app, "${app.packageName}.files", file)
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, APK_MIME)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        val target = systemInstaller(intent) ?: error("Android's package installer was not found on this phone")
        intent.setClassName(target.packageName, target.name)
        android.util.Log.i("DevLoop", "installer: ${target.packageName}/${target.name}")
        app.startActivity(intent)
    }

    private fun systemInstaller(intent: Intent): android.content.pm.ActivityInfo? {
        val pm = app.packageManager
        val found = if (android.os.Build.VERSION.SDK_INT >= 33) {
            pm.queryIntentActivities(intent, android.content.pm.PackageManager.ResolveInfoFlags.of(android.content.pm.PackageManager.MATCH_SYSTEM_ONLY.toLong()))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(intent, android.content.pm.PackageManager.MATCH_SYSTEM_ONLY)
        }
        val activities = found.mapNotNull { it.activityInfo }
        return activities.firstOrNull { it.packageName.contains("packageinstaller") } ?: activities.firstOrNull()
    }

    companion object {
        const val DIR = "dev-loop"
        const val APK_MIME = "application/vnd.android.package-archive"
    }
}
