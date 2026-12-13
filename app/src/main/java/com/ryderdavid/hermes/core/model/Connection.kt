package com.ryderdavid.hermes.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.net.URI

/**
 * A saved Hermes gateway. Secrets ([ConnectionSecrets]: API key, dashboard password and session token) are kept
 * apart from this metadata, sealed by the Keystore; see ConnectionRepository.
 */
@Serializable
data class Connection(
    val id: String,
    val label: String,
    val host: String,
    val port: Int = DEFAULT_GATEWAY_PORT,
    @SerialName("use_https") val useHttps: Boolean = false,
    @SerialName("dashboard_port") val dashboardPort: Int? = null,
    @SerialName("gateway_prefix") val gatewayPrefix: String? = null,
    @SerialName("dashboard_prefix") val dashboardPrefix: String? = null,
    @SerialName("dashboard_proxied") val dashboardProxied: Boolean = false,
    @SerialName("desktop_gateway_url") val desktopGatewayUrl: String? = null,
    @SerialName("dashboard_username") val dashboardUsername: String? = null,
    @SerialName("gateway_profile") val gatewayProfile: String? = null,
    /**
     * Set on a saved dev gateway: the id of the saved server that is its main gateway, so
     * "Open main gateway" is one tap back. Null on every other server.
     */
    @SerialName("main_connection_id") val mainConnectionId: String? = null,
    /**
     * The Hermes push relay as this phone reaches it (FCM registration goes there). Null means
     * the dashboard's host on port 9140; see RelayUrls.
     */
    @SerialName("push_relay_url") val pushRelayUrl: String? = null,
) {
    private val scheme get() = if (useHttps) "https" else "http"

    val gatewayBaseUrl: String
        get() = joinBaseUrl("$scheme://$host:$port", gatewayPrefix)

    val effectiveDashboardPort: Int get() = dashboardPort ?: if (useHttps) port else DEFAULT_DASHBOARD_PORT

    val dashboardBaseUrl: String
        get() = joinBaseUrl("$scheme://$host:$effectiveDashboardPort", dashboardPrefix)

    /** The WebSocket gateway's HTTP origin: the desktop URL if it names another host, else the dashboard. */
    val desktopGatewayBaseUrl: String
        get() {
            val desktop = desktopGatewayUrl?.trim().orEmpty()
            if (desktop.isNotEmpty()) {
                val withScheme = if ("://" in desktop) desktop else "https://$desktop"
                val uri = runCatching { URI(withScheme) }.getOrNull()
                if (uri?.host != null && !uri.host.equals(host, ignoreCase = true)) {
                    val port = if (uri.port > 0) uri.port else if (uri.scheme == "https") 443 else 80
                    return joinBaseUrl("${uri.scheme}://${uri.host}:$port", uri.rawPath)
                }
            }
            return dashboardBaseUrl
        }

    fun hasDashboardAuth(password: String?, sessionToken: String? = null): Boolean =
        dashboardProxied || !sessionToken.isNullOrBlank() || (!dashboardUsername.isNullOrBlank() && !password.isNullOrBlank())

    /** Chat uses the WebSocket gateway when one is configured or the dashboard is authenticated. */
    fun usesWebSocket(password: String?, sessionToken: String? = null): Boolean =
        !desktopGatewayUrl.isNullOrBlank() || hasDashboardAuth(password, sessionToken)

    val displayAddress: String get() = "$host:$port"

    companion object {
        const val DEFAULT_GATEWAY_PORT = 8642
        const val DEFAULT_DASHBOARD_PORT = 9119
    }
}

/**
 * [dashboardSessionToken]: stock Hermes's dashboard session token. When set, the dashboard is
 * called with `Authorization: Bearer <token>` and no password sign-in is made.
 */
data class ConnectionSecrets(
    val apiKey: String = "",
    val dashboardPassword: String? = null,
    val dashboardSessionToken: String? = null,
)

/** A connection with its secrets, ready to make requests. */
data class ResolvedConnection(val connection: Connection, val secrets: ConnectionSecrets) {
    val id get() = connection.id
    val usesWebSocket get() = connection.usesWebSocket(secrets.dashboardPassword, secrets.dashboardSessionToken)
}

fun joinBaseUrl(origin: String, prefix: String?): String {
    val base = origin.trimEnd('/')
    val p = prefix?.trim()?.trim('/').orEmpty()
    return if (p.isEmpty()) base else "$base/$p"
}

/**
 * Parses what a person types as a host: a bare host, `host:port`, or a URL.
 * A port in the text wins over [portField]; blank means 443 for https, else 8642.
 */
data class HostInput(val host: String, val port: Int, val useHttps: Boolean, val path: String?)

fun parseHostInput(text: String, portField: String): HostInput? {
    val raw = text.trim()
    if (raw.isEmpty()) return null
    val https = raw.startsWith("https://", ignoreCase = true)
    val withScheme = if ("://" in raw) raw else "http://$raw"
    val uri = runCatching { URI(withScheme) }.getOrNull() ?: return null
    val host = uri.host ?: return null
    val port = when {
        uri.port > 0 -> uri.port
        portField.trim().toIntOrNull() != null -> portField.trim().toInt()
        https -> 443
        else -> Connection.DEFAULT_GATEWAY_PORT
    }
    if (port !in 1..65535) return null
    val path = uri.rawPath?.trim('/')?.takeIf { it.isNotEmpty() }
    return HostInput(host, port, https, path)
}
