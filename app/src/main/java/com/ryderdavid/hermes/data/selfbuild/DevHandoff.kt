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

    private const val EXTRA_OTHER_CONNECTION = "hermes.dev.other_connection"
    private const val EXTRA_OTHER_API_KEY = "hermes.dev.other_api_key"
    private const val EXTRA_OTHER_DASHBOARD_PASSWORD = "hermes.dev.other_dashboard_password"
    private const val EXTRA_NOTE = "hermes.dev.note"
    const val DEV_NOT_ANSWERING = "The dev gateway is not answering. This is the main gateway."

    /** The server as the dev build keeps it: the same one, named so it is told apart. */
    fun forDev(connection: Connection): Connection = connection.copy(id = "dev-handoff-${connection.id}")

    /**
     * What a dev build is opened with: the server it starts on, the other one saved beside it,
     * and a line to say when it does not start where it usually would.
     */
    data class Servers(val selected: ResolvedConnection, val other: ResolvedConnection? = null, val note: String? = null)

    /**
     * A dev build starts on the dev gateway, with the main gateway saved one tap away. When the
     * dev gateway is not healthy it starts on the main gateway and says so. When the main
     * gateway gave no dev gateway ([access] null: an older gateway, or none on the tailnet) it
     * gets the server in use, as before.
     */
    fun servers(main: ResolvedConnection, access: DevGatewayAccess?): Servers {
        if (access == null) return Servers(main)
        // The dev build keeps each server under forDev's id, so the way back names that id.
        val dev = ResolvedConnection(
            access.connection("dev-${main.connection.id}", "${main.connection.label} dev", mainId = forDev(main.connection).id),
            access.secrets,
        )
        return if (access.healthy) Servers(dev, main) else Servers(main, dev, DEV_NOT_ANSWERING)
    }

    /** Opens the dev build with [servers]; false when the handoff is not allowed or failed. */
    fun open(context: Context, target: String, servers: Servers): Boolean {
        val server = servers.selected
        if (AndroidBuild.VERSION.SDK_INT < AndroidBuild.VERSION_CODES.UPSIDE_DOWN_CAKE) return false
        val installedBy = runCatching { context.packageManager.getInstallSourceInfo(target).installingPackageName }.getOrNull()
        if (!mayHandTo(target, installedBy, context.packageName)) return false
        val launch = context.packageManager.getLaunchIntentForPackage(target)?.component ?: return false
        val intent = Intent(ACTION).setComponent(launch).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra(EXTRA_CONNECTION, HermesJson.encodeToString(Connection.serializer(), server.connection))
            .putExtra(EXTRA_API_KEY, server.secrets.apiKey)
            .putExtra(EXTRA_DASHBOARD_PASSWORD, server.secrets.dashboardPassword)
        // An older dev build reads the three above and nothing else: it starts on the selected server.
        servers.other?.let { other ->
            intent.putExtra(EXTRA_OTHER_CONNECTION, HermesJson.encodeToString(Connection.serializer(), other.connection))
                .putExtra(EXTRA_OTHER_API_KEY, other.secrets.apiKey)
                .putExtra(EXTRA_OTHER_DASHBOARD_PASSWORD, other.secrets.dashboardPassword)
        }
        servers.note?.let { intent.putExtra(EXTRA_NOTE, it) }
        val options = ActivityOptions.makeBasic().setShareIdentityEnabled(true)
        return runCatching { context.startActivity(intent, options.toBundle()) }.isSuccess
    }

    /** What the dev build takes from a handoff it accepts; null for anything else. */
    fun received(activity: Activity, intent: Intent?): Servers? {
        if (AndroidBuild.VERSION.SDK_INT < AndroidBuild.VERSION_CODES.UPSIDE_DOWN_CAKE) return null
        if (!accepts(intent?.action, activity.launchedFromPackage, activity.packageName)) return null
        fun server(connection: String, key: String, password: String): ResolvedConnection? {
            val parsed = intent?.getStringExtra(connection)?.let {
                runCatching { HermesJson.decodeFromString(Connection.serializer(), it) }.getOrNull()
            } ?: return null
            return ResolvedConnection(forDev(parsed), ConnectionSecrets(intent.getStringExtra(key).orEmpty(), intent.getStringExtra(password)))
        }
        val selected = server(EXTRA_CONNECTION, EXTRA_API_KEY, EXTRA_DASHBOARD_PASSWORD) ?: return null
        return Servers(selected, server(EXTRA_OTHER_CONNECTION, EXTRA_OTHER_API_KEY, EXTRA_OTHER_DASHBOARD_PASSWORD), intent?.getStringExtra(EXTRA_NOTE))
    }
}
