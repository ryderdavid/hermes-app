package com.ryderdavid.hermes.ui.servers

import com.ryderdavid.hermes.ui.components.HermesTextField
import com.ryderdavid.hermes.ui.components.belowHeader
import com.ryderdavid.hermes.ui.components.aboveBottomChrome
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ryderdavid.hermes.ui.components.HermesScaffold
import com.ryderdavid.hermes.ui.components.LoadingState
import com.ryderdavid.hermes.ui.components.ReadableWidth
import com.ryderdavid.hermes.ui.components.TooltipIconButton
import com.ryderdavid.hermes.ui.util.LocalAppContainer

@Composable
fun ServerEditScreen(id: String?, onDone: () -> Unit, onBack: (() -> Unit)? = onDone) {
    val container = LocalAppContainer.current
    val vm = viewModel(key = "server-$id") { ServerEditViewModel(container, id) }
    val state by vm.state.collectAsStateWithLifecycle()
    var confirmDelete by remember { mutableStateOf(false) }
    var confirmDiscard by remember { mutableStateOf(false) }
    LaunchedEffect(state.saved) { if (state.saved) onDone() }
    // Leaving with unsaved edits asks first, so a changed key or password isn't lost silently.
    val guardedBack: (() -> Unit)? = onBack?.let { back -> { if (state.dirty && !state.saved) confirmDiscard = true else back() } }
    BackHandler(enabled = state.dirty && !state.saved && onBack != null) { confirmDiscard = true }
    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text("Discard changes?") },
            text = { Text("Your changes to this server haven't been saved.") },
            confirmButton = { TextButton(onClick = { confirmDiscard = false; onBack?.invoke() }) { Text("Discard") } },
            dismissButton = { TextButton(onClick = { confirmDiscard = false }) { Text("Keep editing") } },
        )
    }

    HermesScaffold(
        title = if (state.isNew) "Add server" else "Edit server",
        subtitle = if (state.isNew) "Connect to a Hermes gateway" else state.form.label,
        onBack = guardedBack,
        collapsible = false,
        actions = {
            if (!state.isNew) TooltipIconButton(Icons.Rounded.DeleteOutline, "Delete server", { confirmDelete = true })
        },
    ) { padding ->
        if (!state.loaded) {
            LoadingState(Modifier.padding(padding))
            return@HermesScaffold
        }
        val f = state.form
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .belowHeader()
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .aboveBottomChrome(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(Modifier.widthIn(max = ReadableWidth.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Field("Name", f.label, { v -> vm.update { it.copy(label = v) } }, placeholder = "Home server")
                Field(
                    "Address", f.host, { v -> vm.update { it.copy(host = v) } },
                    placeholder = "192.168.1.20 or https://hermes.example.com",
                    keyboardType = KeyboardType.Uri, error = state.hostError,
                    supporting = "Hermes gateway host. Add https:// for a TLS proxy.",
                )
                Field(
                    "Port", f.port, { v -> vm.update { it.copy(port = v.filter(Char::isDigit).take(5)) } },
                    placeholder = "8642", keyboardType = KeyboardType.Number,
                    supporting = "Leave empty for 8642 (or 443 with https).",
                )
                SecretField("API key", f.apiKey) { v -> vm.update { it.copy(apiKey = v) } }

                TextButton(onClick = { vm.update { it.copy(showAdvanced = !it.showAdvanced) } }) {
                    Icon(if (f.showAdvanced) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null)
                    Spacer(Modifier.size(8.dp))
                    Text("Dashboard, proxy and desktop gateway")
                }
                AnimatedVisibility(f.showAdvanced) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                        shape = MaterialTheme.shapes.extraLarge,
                    ) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(
                                "Projects, keys, approvals and live recovery need the desktop gateway. Cron, models and search use the dashboard.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Field("Desktop gateway URL", f.desktopGatewayUrl, { v -> vm.update { it.copy(desktopGatewayUrl = v) } }, placeholder = "https://desktop.example.ts.net", keyboardType = KeyboardType.Uri)
                            Field("Dashboard port", f.dashboardPort, { v -> vm.update { it.copy(dashboardPort = v.filter(Char::isDigit).take(5)) } }, placeholder = "9119", keyboardType = KeyboardType.Number)
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .clip(MaterialTheme.shapes.medium)
                                    .toggleable(
                                        value = f.dashboardProxied,
                                        role = Role.Switch,
                                        onValueChange = { v -> vm.update { it.copy(dashboardProxied = v) } },
                                    )
                                    .padding(vertical = 8.dp),
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text("Dashboard behind a proxy", style = MaterialTheme.typography.titleMedium)
                                    Text("The proxy adds sign-in; the app sends none.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Switch(f.dashboardProxied, onCheckedChange = null)
                            }
                            Field("Dashboard username", f.dashboardUsername, { v -> vm.update { it.copy(dashboardUsername = v) } })
                            SecretField("Dashboard password", f.dashboardPassword) { v -> vm.update { it.copy(dashboardPassword = v) } }
                            SecretField(
                                "Dashboard session token", f.dashboardSessionToken,
                                supporting = "Optional. Stock Hermes's session token; when set, the app uses it instead of the password.",
                            ) { v -> vm.update { it.copy(dashboardSessionToken = v) } }
                            Field("Gateway path prefix", f.gatewayPrefix, { v -> vm.update { it.copy(gatewayPrefix = v) } }, placeholder = "/hermes")
                            Field("Dashboard path prefix", f.dashboardPrefix, { v -> vm.update { it.copy(dashboardPrefix = v) } })
                            Field("Hermes profile", f.profile, { v -> vm.update { it.copy(profile = v) } }, supporting = "Optional. A plain name, no spaces.")
                            Field(
                                "Push relay URL", f.pushRelayUrl, { v -> vm.update { it.copy(pushRelayUrl = v) } },
                                placeholder = "http://127.0.0.1:9140", keyboardType = KeyboardType.Uri,
                                supporting = "Where Firebase notifications are registered. Blank: this server's host on port 9140.",
                            )
                        }
                    }
                }

                AnimatedVisibility(state.error != null) {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                        Text(state.error.orEmpty(), Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onErrorContainer)
                    }
                }
                Spacer(Modifier.height(4.dp))
                Button(
                    onClick = vm::save,
                    enabled = !state.verifying && f.host.isNotBlank(),
                    modifier = Modifier.fillMaxWidth().height(56.dp),
                    shapes = ButtonDefaults.shapes(),
                ) {
                    if (state.verifying) {
                        LoadingIndicator(Modifier.size(24.dp), color = MaterialTheme.colorScheme.onPrimary)
                        Spacer(Modifier.size(12.dp))
                        Text("Checking the server…")
                    } else {
                        Text(if (state.isNew) "Connect" else "Save")
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete ${state.form.label.ifBlank { "this server" }}?") },
            text = { Text("The app forgets this server and its keys. Chats stay on the server.") },
            confirmButton = { TextButton(onClick = { confirmDelete = false; vm.delete() }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun Field(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    placeholder: String? = null,
    supporting: String? = null,
    error: String? = null,
    keyboardType: KeyboardType = KeyboardType.Text,
) {
    HermesTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        placeholder = placeholder?.let { { Text(it) } },
        supportingText = (error ?: supporting)?.let { { Text(it) } },
        isError = error != null,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = ImeAction.Next, autoCorrectEnabled = false),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun SecretField(label: String, value: String, supporting: String? = null, onChange: (String) -> Unit) {
    var visible by rememberSaveable { mutableStateOf(false) }
    HermesTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
        supportingText = supporting?.let { { Text(it) } },
        trailingIcon = {
            IconButton(onClick = { visible = !visible }) {
                Icon(if (visible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, if (visible) "Hide" else "Show")
            }
        },
        modifier = Modifier.fillMaxWidth(),
    )
}
