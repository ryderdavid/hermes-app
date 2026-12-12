package com.ryderdavid.hermes.debug

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Handler
import android.os.Looper
import com.ryderdavid.hermes.AppContainer
import com.ryderdavid.hermes.HermesApplication
import com.ryderdavid.hermes.core.json.HermesJson
import com.ryderdavid.hermes.core.model.Connection
import com.ryderdavid.hermes.core.model.ConnectionSecrets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.io.File

/*
 * Debug builds only: how self-build's test device gets a server with nothing typed on it.
 *
 * The gateway's pipeline (gateway/selfbuild/device.py) writes `files/provision.json` into this
 * app's private storage with `adb shell run-as`, which Android allows for a debuggable package
 * only. At start this file is read once and deleted: its server is saved, selected and opened.
 * The app then keeps `files/device-status.json` current with the state of its socket to that
 * server, which is how the pipeline learns that the build connects.
 *
 * None of this is in the release build: these classes live in the debug source set and the
 * provider that starts them is declared in the debug manifest. Every app release is searched for
 * them before it is published (gateway/selfbuild/device.py, has_provisioning_reader).
 */

internal const val TEST_DEVICE_SERVER_ID = "selfbuild-test-device"
internal const val PROVISION_FILE = "provision.json"
internal const val STATUS_FILE = "device-status.json"

/** The server the pipeline gives this app. `token` names this hand-over; it is echoed in the status. */
@Serializable
internal data class Provision(
    val token: String = "",
    val label: String = "Dev gateway (test device)",
    val host: String = "",
    val port: Int = Connection.DEFAULT_GATEWAY_PORT,
    @SerialName("dashboard_port") val dashboardPort: Int? = null,
    @SerialName("dashboard_username") val dashboardUsername: String? = null,
    @SerialName("api_key") val apiKey: String = "",
    @SerialName("dashboard_password") val dashboardPassword: String? = null,
    /** A dashboard that asks for no sign-in (the mock in tools/mock): the socket opens without one. */
    @SerialName("dashboard_proxied") val dashboardProxied: Boolean = false,
) {
    fun connection() = Connection(
        id = TEST_DEVICE_SERVER_ID, label = label.ifBlank { host }, host = host, port = port, useHttps = false,
        dashboardPort = dashboardPort, dashboardUsername = dashboardUsername?.takeIf { it.isNotBlank() },
        dashboardProxied = dashboardProxied,
    )

    fun secrets() = ConnectionSecrets(apiKey, dashboardPassword?.takeIf { it.isNotEmpty() })

    companion object {
        /** Null for anything that is not a usable hand-over: the file is then ignored. */
        fun parse(text: String): Provision? =
            runCatching { HermesJson.decodeFromString(serializer(), text) }.getOrNull()
                ?.takeIf { it.token.isNotBlank() && it.host.isNotBlank() && it.port in 1..65535 }
    }
}

/** What the app says back. No credential is ever part of it. */
@Serializable
internal data class DeviceStatus(val token: String, val socket: String, val server: String, val at: Long) {
    fun json(): String = HermesJson.encodeToString(serializer(), this)

    companion object {
        /** The socket is not this server's, or the server has no socket to be ready. */
        const val NOT_SELECTED = "NotSelected"
        const val NO_SOCKET = "NoSocket"
    }
}

internal class TestDeviceLink(private val filesDir: File, private val container: AppContainer) {
    @OptIn(ExperimentalCoroutinesApi::class)
    fun start() {
        container.appScope.launch {
            val given = withContext(Dispatchers.IO) { take() } ?: return@launch
            val connection = given.connection()
            // "Last" first: the app's own start-up opens the last server once the list has one.
            container.connections.setLast(connection.id)
            container.connections.save(connection, given.secrets())
            container.reopen(connection.id)
            container.workspace
                .flatMapLatest { workspace ->
                    when {
                        workspace?.connection?.id != connection.id -> flowOf(DeviceStatus.NOT_SELECTED)
                        !workspace.usesSocket -> flowOf(DeviceStatus.NO_SOCKET)
                        else -> workspace.socketState.map { it.name }
                    }
                }
                .distinctUntilChanged()
                .collect { socket ->
                    val status = DeviceStatus(given.token, socket, "${connection.host}:${connection.effectiveDashboardPort}", System.currentTimeMillis())
                    withContext(Dispatchers.IO) { write(status) }
                }
        }
    }

    /** Reads the hand-over and removes it, so the credentials do not stay in a plain file. */
    private fun take(): Provision? {
        val file = File(filesDir, PROVISION_FILE)
        if (!file.isFile) return null
        val text = runCatching { file.readText() }.getOrNull()
        file.delete()
        return text?.let(Provision::parse)
    }

    private fun write(status: DeviceStatus) {
        runCatching {
            val next = File(filesDir, "$STATUS_FILE.tmp")
            next.writeText(status.json())
            next.renameTo(File(filesDir, STATUS_FILE))
        }
    }
}

/** Starts [TestDeviceLink] with the app. A provider, so that no code in the main source set names it. */
class TestDeviceProvider : ContentProvider() {
    override fun onCreate(): Boolean {
        val app = context?.applicationContext as? HermesApplication ?: return true
        // Providers are created before Application.onCreate; the container exists once that has run.
        Handler(Looper.getMainLooper()).post { runCatching { TestDeviceLink(app.filesDir, app.container).start() } }
        return true
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
}
