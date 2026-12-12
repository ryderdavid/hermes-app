package com.ryderdavid.hermes.data.selfbuild

import com.ryderdavid.hermes.core.json.HermesJson
import com.ryderdavid.hermes.core.model.Connection
import com.ryderdavid.hermes.core.model.ConnectionSecrets
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import java.net.URI

/**
 * Where the dev gateway is and what opens it, as the main gateway tells the owner's app
 * (`selfbuild.dev_gateway`, §15). The key and the password open the dev gateway and nothing
 * else. They go to the saved server's sealed secrets and nowhere else: [toString] leaves them out.
 */
@Serializable
data class DevGatewayAccess(
    val url: String = "",
    val host: String = "",
    val https: Boolean = false,
    @SerialName("api_port") val apiPort: Int = 0,
    @SerialName("dashboard_port") val dashboardPort: Int = 0,
    @SerialName("api_key") val apiKey: String = "",
    @SerialName("dashboard_username") val dashboardUsername: String = "",
    @SerialName("dashboard_password") val dashboardPassword: String = "",
    val healthy: Boolean = false,
    val problem: String? = null,
) {
    val secrets: ConnectionSecrets get() = ConnectionSecrets(apiKey, dashboardPassword.ifBlank { null })

    /** True for a saved server that is this dev gateway. */
    fun isAt(connection: Connection): Boolean =
        connection.host.equals(host, ignoreCase = true) && connection.effectiveDashboardPort == dashboardPort

    /**
     * The server to save for it. Nothing of the server in use is carried over: it is another
     * gateway. [mainId] is the saved server it leads back to.
     */
    fun connection(id: String, label: String, mainId: String? = null): Connection = Connection(
        id = id, label = label, host = host, port = apiPort, useHttps = https, dashboardPort = dashboardPort,
        dashboardUsername = dashboardUsername.ifBlank { null }, mainConnectionId = mainId,
    )

    override fun toString(): String = "DevGatewayAccess(url=$url, healthy=$healthy)"

    companion object {
        /** Null when the answer does not say where the dev gateway is, or holds no key. */
        fun from(element: JsonElement?): DevGatewayAccess? {
            val o = element as? JsonObject ?: return null
            return runCatching { HermesJson.decodeFromJsonElement(serializer(), o) }.getOrNull()
                ?.takeIf { it.host.isNotBlank() && it.apiPort > 0 && it.dashboardPort > 0 && it.apiKey.isNotBlank() }
        }
    }
}

/** Where "Open dev gateway" leads: a saved server that already points there, or a new one to save. */
sealed interface DevGatewayServer {
    data class Saved(val connection: Connection) : DevGatewayServer
    data class New(val connection: Connection) : DevGatewayServer
}

object DevGateway {
    /**
     * The server for a dev gateway build (§3: `gateway.url` is its dashboard origin, `api_port`
     * its API port). A saved server on that host and dashboard port is reused. Otherwise the
     * new one is the server in use with the host and the two ports changed, so a proxy, a
     * prefix and the sign-in carry over. Null when the URL cannot be read.
     */
    fun server(info: GatewayInfo?, current: Connection, saved: List<Connection>, newId: String): DevGatewayServer? {
        val uri = info?.url?.trim()?.takeIf { it.isNotEmpty() }?.let { raw ->
            runCatching { URI(if ("://" in raw) raw else "http://$raw") }.getOrNull()
        } ?: return null
        val host = uri.host?.takeIf { it.isNotBlank() } ?: return null
        val https = uri.scheme.equals("https", ignoreCase = true)
        val dashboardPort = if (uri.port > 0) uri.port else if (https) 443 else 80
        saved.firstOrNull { it.host.equals(host, ignoreCase = true) && it.effectiveDashboardPort == dashboardPort }
            ?.let { return DevGatewayServer.Saved(it) }
        return DevGatewayServer.New(
            current.copy(
                id = newId,
                label = "${current.label} dev",
                host = host,
                useHttps = https,
                port = info.apiPort ?: current.port,
                dashboardPort = dashboardPort,
                desktopGatewayUrl = null,
            ),
        )
    }
}

/**
 * The dev gateway and the main gateway as two saved servers that lead to each other (§15). No
 * Android in here: which server to save and which to open is decided as plain values.
 */
object DevGatewayLink {
    /**
     * The server to save for the dev gateway [access] names, asked from [main]. A saved server
     * at that address is kept under its id and its name; its address, its user and its way
     * back are brought up to date. The secrets to save with it are always [DevGatewayAccess.secrets].
     */
    fun devServer(access: DevGatewayAccess, main: Connection, saved: List<Connection>, newId: String): Connection {
        val known = saved.firstOrNull { it.id != main.id && access.isAt(it) }
        return access.connection(known?.id ?: newId, known?.label ?: "${main.label} dev", mainId = main.id)
    }

    /** The saved main gateway [current] leads back to; null when it is not a dev gateway or that server is gone. */
    fun mainOf(current: Connection, saved: List<Connection>): Connection? =
        current.mainConnectionId?.let { id -> saved.firstOrNull { it.id == id && it.id != current.id } }
}
