package com.ryderdavid.hermes.data.selfbuild

import com.ryderdavid.hermes.core.model.Connection
import java.net.URI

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
