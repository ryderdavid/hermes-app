package com.ryderdavid.hermes.ui.servers

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ryderdavid.hermes.AppContainer
import com.ryderdavid.hermes.core.model.Connection
import com.ryderdavid.hermes.core.model.ConnectionSecrets
import com.ryderdavid.hermes.core.model.ResolvedConnection
import com.ryderdavid.hermes.core.model.parseHostInput
import com.ryderdavid.hermes.core.network.DashboardApi
import com.ryderdavid.hermes.core.network.GatewayApi
import com.ryderdavid.hermes.core.network.friendlyMessage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

data class ServerForm(
    val label: String = "",
    val host: String = "",
    val port: String = "",
    val apiKey: String = "",
    val showAdvanced: Boolean = false,
    val gatewayPrefix: String = "",
    val dashboardPrefix: String = "",
    val dashboardPort: String = "",
    val dashboardProxied: Boolean = false,
    val dashboardUsername: String = "",
    val dashboardPassword: String = "",
    /** Stock Hermes's dashboard session token; blank = sign in with the username and password. */
    val dashboardSessionToken: String = "",
    val desktopGatewayUrl: String = "",
    val profile: String = "",
    /** The push relay as this phone reaches it; blank = the dashboard host on port 9140. */
    val pushRelayUrl: String = "",
)

data class ServerEditState(
    val form: ServerForm = ServerForm(),
    /** The form as loaded, to tell whether leaving would lose edits. */
    val initial: ServerForm = ServerForm(),
    val isNew: Boolean = true,
    val loaded: Boolean = false,
    val verifying: Boolean = false,
    val error: String? = null,
    val hostError: String? = null,
    val saved: Boolean = false,
) {
    val dirty: Boolean get() = form.copy(showAdvanced = false) != initial.copy(showAdvanced = false)
}

class ServerEditViewModel(private val container: AppContainer, private val id: String?) : ViewModel() {
    private val _state = MutableStateFlow(ServerEditState(isNew = id == null, loaded = id == null))
    val state: StateFlow<ServerEditState> = _state.asStateFlow()

    init {
        if (id != null) viewModelScope.launch {
            val c = container.connections.get(id) ?: return@launch
            val s = container.connections.secrets(id)
            val defaultPort = if (c.useHttps) 443 else Connection.DEFAULT_GATEWAY_PORT
            val form = ServerForm(
                label = c.label,
                host = (if (c.useHttps) "https://" else "") + c.host,
                port = if (c.port == defaultPort) "" else c.port.toString(),
                apiKey = s.apiKey,
                gatewayPrefix = c.gatewayPrefix.orEmpty(),
                dashboardPrefix = c.dashboardPrefix.orEmpty(),
                dashboardPort = c.dashboardPort?.toString().orEmpty(),
                dashboardProxied = c.dashboardProxied,
                dashboardUsername = c.dashboardUsername.orEmpty(),
                dashboardPassword = s.dashboardPassword.orEmpty(),
                dashboardSessionToken = s.dashboardSessionToken.orEmpty(),
                desktopGatewayUrl = c.desktopGatewayUrl.orEmpty(),
                profile = c.gatewayProfile.orEmpty(),
                pushRelayUrl = c.pushRelayUrl.orEmpty(),
                showAdvanced = c.dashboardProxied || !c.desktopGatewayUrl.isNullOrBlank() || !c.pushRelayUrl.isNullOrBlank() ||
                    !c.dashboardUsername.isNullOrBlank() || !c.gatewayPrefix.isNullOrBlank() || !s.dashboardSessionToken.isNullOrBlank(),
            )
            _state.value = ServerEditState(isNew = false, loaded = true, form = form, initial = form)
        }
    }

    fun update(block: (ServerForm) -> ServerForm) = _state.update { it.copy(form = block(it.form), error = null, hostError = null) }

    fun save() {
        val f = _state.value.form
        val parsed = parseHostInput(f.host, f.port)
        if (parsed == null) {
            _state.update { it.copy(hostError = "Enter a host such as 192.168.1.20 or hermes.example.com") }
            return
        }
        if (f.profile.any { it == '/' || it.isWhitespace() }) {
            _state.update { it.copy(error = "The profile name can't contain spaces or slashes.") }
            return
        }
        if (f.pushRelayUrl.isNotBlank() && com.ryderdavid.hermes.data.push.RelayUrls.normalize(f.pushRelayUrl) == null) {
            _state.update { it.copy(error = "The push relay URL must be an http or https address, such as http://127.0.0.1:9140.") }
            return
        }
        val connection = Connection(
            id = id ?: UUID.randomUUID().toString(),
            label = f.label.trim().ifEmpty { parsed.host },
            host = parsed.host,
            port = parsed.port,
            useHttps = parsed.useHttps,
            gatewayPrefix = f.gatewayPrefix.trim().ifEmpty { parsed.path },
            dashboardPrefix = f.dashboardPrefix.trim().ifEmpty { null },
            dashboardPort = f.dashboardPort.trim().toIntOrNull(),
            dashboardProxied = f.dashboardProxied,
            desktopGatewayUrl = f.desktopGatewayUrl.trim().ifEmpty { null },
            dashboardUsername = f.dashboardUsername.trim().ifEmpty { null },
            gatewayProfile = f.profile.trim().ifEmpty { null },
            pushRelayUrl = com.ryderdavid.hermes.data.push.RelayUrls.normalize(f.pushRelayUrl),
        )
        val secrets = ConnectionSecrets(f.apiKey.trim(), f.dashboardPassword.ifEmpty { null }, f.dashboardSessionToken.trim().ifEmpty { null })
        _state.update { it.copy(verifying = true, error = null) }
        viewModelScope.launch {
            try {
                val resolved = ResolvedConnection(connection, secrets)
                GatewayApi(resolved).verify()
                val dashboardConfigured = connection.dashboardProxied || connection.dashboardUsername != null || secrets.dashboardSessionToken != null ||
                    connection.desktopGatewayUrl != null || connection.dashboardPort != null
                if (dashboardConfigured) {
                    runCatching { DashboardApi(resolved).modelInfo() }.onFailure { e ->
                        throw IllegalStateException("The gateway works, but the dashboard didn't answer: ${e.friendlyMessage()}")
                    }
                }
                container.connections.save(connection, secrets)
                if (container.workspace.value?.connection?.id == connection.id) container.reopen(connection.id)
                else container.open(connection.id)
                _state.update { it.copy(verifying = false, saved = true) }
            } catch (e: Throwable) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                _state.update { it.copy(verifying = false, error = e.friendlyMessage()) }
            }
        }
    }

    fun delete() {
        val id = id ?: return
        viewModelScope.launch {
            if (container.workspace.value?.connection?.id == id) container.closeWorkspace()
            container.connections.delete(id)
            _state.update { it.copy(saved = true) }
        }
    }
}
