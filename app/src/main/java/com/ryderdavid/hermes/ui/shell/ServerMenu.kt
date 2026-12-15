package com.ryderdavid.hermes.ui.shell

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.SelectableDropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavKey
import com.ryderdavid.hermes.core.network.SocketState
import com.ryderdavid.hermes.ui.navigation.ServersRoute
import com.ryderdavid.hermes.ui.navigation.SettingsRoute
import com.ryderdavid.hermes.ui.util.LocalAppContainer
import com.ryderdavid.hermes.ui.util.LocalWorkspace
import kotlinx.coroutines.launch

/**
 * The server mark in every tab header: the server's initial in an M3E
 * shape, tinted by connection health, opening a grouped menu of servers and
 * settings (servers and actions as separate rounded groups).
 */
@Composable
fun ServerMenuButton(onNavigate: (NavKey) -> Unit) {
    val container = LocalAppContainer.current
    val workspace = LocalWorkspace.current
    val connections by container.connections.connections.collectAsStateWithLifecycle(initialValue = emptyList())
    val socketState by workspace.socketState.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    var open by remember { mutableStateOf(false) }
    val healthy = socketState == SocketState.Ready
    Box {
        IconButton(onClick = { open = true }) {
            Surface(
                shape = MaterialShapes.Cookie7Sided.toShape(),
                color = if (healthy) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.errorContainer,
                modifier = Modifier.size(36.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        workspace.connection.label.take(1).uppercase(),
                        style = MaterialTheme.typography.titleMediumEmphasized,
                        color = if (healthy) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onErrorContainer,
                    )
                }
            }
        }
        // One menu container, servers then actions, split by the menu divider (Expressive "menu with
        // divider"). Two DropdownMenuGroups each drew their own surface and shadow with no spacing,
        // so they read as two cards stacked on each other.
        DropdownMenuPopup(expanded = open, onDismissRequest = { open = false }) {
            val total = connections.size + 3
            DropdownMenuGroup(shapes = MenuDefaults.groupShape(0, 1)) {
                connections.forEachIndexed { i, c ->
                    val selected = c.id == workspace.connection.id
                    SelectableDropdownMenuItem(
                        selected = selected,
                        onClick = {
                            open = false
                            scope.launch { container.open(c.id) }
                        },
                        text = { Text(c.label) },
                        supportingText = {
                            Text(if (selected && !healthy) "Reconnecting…" else c.displayAddress)
                        },
                        leadingIcon = { Icon(Icons.Rounded.Dns, null) },
                        shapes = MenuDefaults.itemShape(i, total),
                    )
                }
                HorizontalDivider(Modifier.padding(MenuDefaults.HorizontalDividerPadding))
                DropdownMenuItem(
                    text = { Text("Restart gateway") },
                    leadingIcon = { Icon(Icons.Rounded.Refresh, null) },
                    onClick = {
                        open = false
                        val conn = workspace.connection
                        scope.launch {
                            val ok = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                runCatching {
                                    val scheme = if (conn.useHttps) "https" else "http"
                                    val url = "$scheme://${conn.host}:9141/ops/restart-gateway"
                                    val req = okhttp3.Request.Builder()
                                        .url(url)
                                        .post(okhttp3.RequestBody.create(null, ByteArray(0)))
                                        .build()
                                    com.ryderdavid.hermes.core.network.Http.client.newCall(req).execute().use { it.isSuccessful }
                                }.getOrDefault(false)
                            }
                            android.widget.Toast.makeText(
                                context,
                                if (ok) "Restarting Hermes gateway…" else "Host ops helper not reachable on :9141",
                                android.widget.Toast.LENGTH_SHORT,
                            ).show()
                        }
                    },
                    shape = MenuDefaults.middleItemShape,
                )
                DropdownMenuItem(
                    text = { Text("Manage servers") },
                    leadingIcon = { Icon(Icons.Rounded.Tune, null) },
                    onClick = { open = false; onNavigate(ServersRoute) },
                    shape = MenuDefaults.middleItemShape,
                )
                DropdownMenuItem(
                    text = { Text("Settings") },
                    leadingIcon = { Icon(Icons.Rounded.Settings, null) },
                    onClick = { open = false; onNavigate(SettingsRoute) },
                    shape = MenuDefaults.trailingItemShape,
                )
            }
        }
    }
}
