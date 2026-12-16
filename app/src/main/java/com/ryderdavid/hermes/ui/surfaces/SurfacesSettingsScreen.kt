package com.ryderdavid.hermes.ui.surfaces

import com.ryderdavid.hermes.ui.components.belowHeader
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavKey
import com.ryderdavid.hermes.data.surfaces.SurfacePrefs
import com.ryderdavid.hermes.ui.components.GroupRow
import com.ryderdavid.hermes.ui.components.HermesScaffold
import com.ryderdavid.hermes.ui.components.ListGroup
import com.ryderdavid.hermes.ui.components.SwitchRow
import com.ryderdavid.hermes.ui.navigation.McpAppsRoute
import kotlinx.coroutines.launch

/**
 * Interactive cards (Flutter `surfaces_setting_tile.dart`,
 * `surface_inspector_setting_tile.dart` and the MCP Apps row): the switch
 * that lets Hermes draw cards, the developer inspector, and which MCP
 * servers may run their views on this phone.
 */
@Composable
fun SurfacesSettingsScreen(onNavigate: (NavKey) -> Unit, onBack: () -> Unit) {
    val settings = com.ryderdavid.hermes.ui.util.LocalAppContainer.current.surfaceSettings
    val prefs by settings.prefs.collectAsStateWithLifecycle(SurfacePrefs())
    val scope = rememberCoroutineScope()
    HermesScaffold(title = "Interactive cards", onBack = onBack) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp).belowHeader(),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            item {
                ListGroup {
                    item {
                        SwitchRow(
                            "Let Hermes show interactive cards", prefs.enabled, { v -> scope.launch { settings.setEnabled(v) } },
                            supporting = "Answers can arrive as cards with controls. Applies from the next connection.",
                            icon = Icons.Rounded.Widgets,
                        )
                    }
                    item {
                        val count = prefs.mcpAppServers.size
                        GroupRow(
                            "MCP Apps on this phone",
                            supporting = if (count == 0) "Off for every server" else "On for $count server" + if (count == 1) "" else "s",
                            icon = Icons.Rounded.Apps,
                            onClick = { onNavigate(McpAppsRoute) },
                        )
                    }
                }
            }
            item {
                ListGroup(title = "Developer") {
                    item {
                        SwitchRow(
                            "Surface inspector", prefs.inspector, { v -> scope.launch { settings.setInspector(v) } },
                            supporting = "Long-press an interactive card to see its ID, revision and payload. For debugging.",
                            icon = Icons.Rounded.BugReport,
                        )
                    }
                }
            }
        }
    }
}
