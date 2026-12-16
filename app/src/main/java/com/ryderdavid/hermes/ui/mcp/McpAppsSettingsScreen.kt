package com.ryderdavid.hermes.ui.mcp

import com.ryderdavid.hermes.ui.components.belowHeader
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ryderdavid.hermes.data.surfaces.SurfaceDashboard
import com.ryderdavid.hermes.data.surfaces.SurfacePrefs
import com.ryderdavid.hermes.ui.components.HermesScaffold
import com.ryderdavid.hermes.ui.components.ListGroup
import com.ryderdavid.hermes.ui.components.SwitchRow
import com.ryderdavid.hermes.ui.components.TooltipIconButton
import com.ryderdavid.hermes.ui.util.LocalAppContainer
import com.ryderdavid.hermes.ui.util.LocalWorkspace
import kotlinx.coroutines.launch

const val MCP_APPS_RISK = "An MCP App runs a server's own code on this phone. This phone's WebView cannot block WebRTC from a blank frame or preconnect, so an app could send what it shows to any host, whatever network policy it declares."

/**
 * Which MCP servers may run their app views on this phone (Flutter
 * `mcp_apps_settings_screen.dart`). Off for every server by default; each
 * opt-in states the risk first and confirms with a text button, because it
 * lowers a safety default. Turning a server off hides its views at once.
 */
@Composable
fun McpAppsSettingsScreen(onBack: () -> Unit) {
    val settings = LocalAppContainer.current.surfaceSettings
    val workspace = LocalWorkspace.current
    val prefs by settings.prefs.collectAsStateWithLifecycle(SurfacePrefs())
    val scope = rememberCoroutineScope()
    var servers by remember { mutableStateOf<List<String>?>(null) }
    var loading by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    var reload by remember { mutableIntStateOf(0) }
    var confirming by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(reload) {
        loading = true
        failed = false
        try {
            servers = SurfaceDashboard(workspace).mcpServerNames()
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            failed = true
        }
        loading = false
    }

    HermesScaffold(
        title = "MCP Apps on this phone",
        onBack = onBack,
        actions = { TooltipIconButton(Icons.Rounded.Refresh, "Refresh", { reload++ }, enabled = !loading) },
    ) { padding ->
        // Servers turned on stay listed, so they can be turned off even when the gateway cannot be read.
        val names = (servers.orEmpty() + prefs.mcpAppServers).toSortedSet().toList()
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp).belowHeader(),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                Text(MCP_APPS_RISK, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 4.dp))
            }
            if (loading && names.isEmpty()) {
                item { Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { LoadingIndicator() } }
            } else {
                if (failed) item {
                    Text(
                        "Couldn't read the gateway's MCP servers. Servers you turned on are still listed.",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
                if (names.isEmpty() && !failed) item {
                    Text("This gateway has no MCP servers.", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(horizontal = 4.dp))
                } else if (names.isNotEmpty()) item {
                    ListGroup(title = "Servers") {
                        names.forEach { name ->
                            item {
                                SwitchRow(
                                    name,
                                    checked = name in prefs.mcpAppServers,
                                    onCheckedChange = { on -> if (on) confirming = name else scope.launch { settings.setMcpServer(name, false) } },
                                    icon = Icons.Rounded.Widgets,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    confirming?.let { server ->
        AlertDialog(
            onDismissRequest = { confirming = null },
            icon = { Icon(Icons.Rounded.Warning, null) },
            title = { Text("Turn on MCP Apps for $server?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(MCP_APPS_RISK)
                    Text("This applies to $server only, from the next connection. You can turn it off here at any time.")
                }
            },
            dismissButton = { TextButton(onClick = { confirming = null }) { Text("Cancel") } },
            // A text button, not a filled one: this lowers a safety default.
            confirmButton = {
                TextButton(onClick = {
                    confirming = null
                    scope.launch { settings.setMcpServer(server, true) }
                }) { Text("Turn on") }
            },
        )
    }
}
