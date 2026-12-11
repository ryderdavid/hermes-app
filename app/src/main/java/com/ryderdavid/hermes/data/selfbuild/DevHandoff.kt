package com.ryderdavid.hermes.data.selfbuild

import android.app.Activity
import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.os.Build as AndroidBuild
import com.ryderdavid.hermes.core.json.HermesJson
import com.ryderdavid.hermes.core.model.Connection
import com.ryderdavid.hermes.core.model.ConnectionSecrets
import com.ryderdavid.hermes.core.model.ResolvedConnection
import com.ryderdavid.hermes.data.update.ApkInstaller

/**
 * How a dev build opens already connected: the main app hands it the server it is using when it
 * opens the dev build, so nobody types or sees a key. Two checks keep the sign-in among Hermes'
 * own apps. The main app hands over only to a dev package that it installed itself (from the
 * gateway's dev channel). The dev build accepts only what Android says came from the main app:
 * the sender shares its identity (Android 14), and nothing else is believed.
 */
object DevHandoff {
    const val ACTION = "com.ryderdavid.hermes.action.DEV_CONNECT"
    private const val EXTRA_CONNECTION = "hermes.dev.connection"
    private const val EXTRA_API_KEY = "hermes.dev.api_key"
    private const val EXTRA_DASHBOARD_PASSWORD = "hermes.dev.dashboard_password"

    /** The main app's side: may [target] be given the sign-in? Only a dev build this app installed. */
    fun mayHandTo(target: String, installedBy: String?, self: String): Boolean =
        target == ApkInstaller.DEV_PACKAGE && self == ApkInstaller.MAIN_PACKAGE && installedBy == self

    /** The dev build's side: is this a handoff from the main app? */
    fun accepts(action: String?, fromPackage: String?, self: String): Boolean =
        action == ACTION && self == ApkInstaller.DEV_PACKAGE && fromPackage == ApkInstaller.MAIN_PACKAGE

    /** The server as the dev build keeps it: the same one, named so it is told apart. */
    fun forDev(connection: Connection): Connection = connection.copy(id = "dev-handoff-${connection.id}")

    /** Opens the dev build with the server in use; false when the handoff is not allowed or failed. */
    fun open(context: Context, target: String, server: ResolvedConnection): Boolean {
        if (AndroidBuild.VERSION.SDK_INT < AndroidBuild.VERSION_CODES.UPSIDE_DOWN_CAKE) return false
        val installedBy = runCatching { context.packageManager.getInstallSourceInfo(target).installingPackageName }.getOrNull()
        if (!mayHandTo(target, installedBy, context.packageName)) return false
        val launch = context.packageManager.getLaunchIntentForPackage(target)?.component ?: return false
        val intent = Intent(ACTION).setComponent(launch).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra(EXTRA_CONNECTION, HermesJson.encodeToString(Connection.serializer(), server.connection))
            .putExtra(EXTRA_API_KEY, server.secrets.apiKey)
            .putExtra(EXTRA_DASHBOARD_PASSWORD, server.secrets.dashboardPassword)
        val options = ActivityOptions.makeBasic().setShareIdentityEnabled(true)
        return runCatching { context.startActivity(intent, options.toBundle()) }.isSuccess
    }

    /** What the dev build takes from a handoff it accepts; null for anything else. */
    fun received(activity: Activity, intent: Intent?): ResolvedConnection? {
        if (AndroidBuild.VERSION.SDK_INT < AndroidBuild.VERSION_CODES.UPSIDE_DOWN_CAKE) return null
        if (!accepts(intent?.action, activity.launchedFromPackage, activity.packageName)) return null
        val connection = intent?.getStringExtra(EXTRA_CONNECTION)?.let {
            runCatching { HermesJson.decodeFromString(Connection.serializer(), it) }.getOrNull()
        } ?: return null
        return ResolvedConnection(
            forDev(connection),
            ConnectionSecrets(intent.getStringExtra(EXTRA_API_KEY).orEmpty(), intent.getStringExtra(EXTRA_DASHBOARD_PASSWORD)),
        )
    }
}
