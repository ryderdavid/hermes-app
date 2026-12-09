package com.ryderdavid.hermes.ui.servers

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ryderdavid.hermes.ui.components.GroupRow
import com.ryderdavid.hermes.ui.components.HermesScaffold
import com.ryderdavid.hermes.ui.components.ListGroup
import com.ryderdavid.hermes.ui.components.TooltipIconButton
import com.ryderdavid.hermes.ui.navigation.ServerEditRoute
import com.ryderdavid.hermes.ui.util.LocalAppContainer
import androidx.navigation3.runtime.NavKey
import kotlinx.coroutines.launch

@Composable
fun ServersScreen(onNavigate: (NavKey) -> Unit, onBack: () -> Unit) {
    val container = LocalAppContainer.current
    val connections by container.connections.connections.collectAsStateWithLifecycle(initialValue = emptyList())
    val current by container.workspace.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    HermesScaffold(
        title = "Servers",
        onBack = onBack,
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { onNavigate(ServerEditRoute()) },
                icon = { Icon(Icons.Rounded.Add, null) },
                text = { Text("Add server") },
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 96.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                ListGroup {
                    connections.forEach { c ->
                        item {
                            val active = current?.connection?.id == c.id
                            GroupRow(
                                headline = c.label,
                                supporting = c.displayAddress + if (active) " · Connected" else "",
                                icon = if (active) Icons.Rounded.CheckCircle else Icons.Rounded.Dns,
                                onClick = { scope.launch { container.open(c.id); onBack() } },
                                trailing = { TooltipIconButton(Icons.Rounded.Edit, "Edit ${c.label}", { onNavigate(ServerEditRoute(c.id)) }) },
                            )
                        }
                    }
                }
            }
        }
    }
}
