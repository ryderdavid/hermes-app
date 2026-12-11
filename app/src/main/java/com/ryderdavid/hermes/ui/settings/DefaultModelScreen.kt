package com.ryderdavid.hermes.ui.settings

import com.ryderdavid.hermes.ui.components.belowHeader
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ryderdavid.hermes.core.model.CurrentModel
import com.ryderdavid.hermes.core.model.ModelOption
import com.ryderdavid.hermes.core.model.ModelProvider
import com.ryderdavid.hermes.data.workspace.Workspace
import com.ryderdavid.hermes.ui.components.HermesExtendedFab
import com.ryderdavid.hermes.ui.components.HermesScaffold
import com.ryderdavid.hermes.ui.components.LoadContent
import com.ryderdavid.hermes.ui.components.LoadViewModel
import com.ryderdavid.hermes.ui.util.LocalWorkspace
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

data class DefaultModelData(val current: CurrentModel, val providers: List<ModelProvider>)

class DefaultModelViewModel(private val workspace: Workspace) : LoadViewModel<DefaultModelData>({
    coroutineScope {
        val info = async { workspace.dashboard.modelInfo() }
        val options = async { workspace.dashboard.modelOptions() }
        DefaultModelData(info.await(), options.await())
    }
}) {
    var savedMessage by mutableStateOf<String?>(null)
        private set

    fun setDefault(option: ModelOption) = mutate {
        workspace.dashboard.setDefaultModel(option.provider, option.id)
        workspace.loadDefaultModel(force = true)
        savedMessage = "Profile default set to ${option.label}. Chats with their own model keep that override."
    }

    fun messageShown() { savedMessage = null }
}

/**
 * Settings → Profile default model (Flutter settings "Model" section): the
 * model new chats on this server use, set through the dashboard's
 * `POST /api/model/set` with scope `main`.
 */
@Composable
fun DefaultModelScreen(onBack: () -> Unit) {
    val workspace = LocalWorkspace.current
    val vm = viewModel(key = "default-model-${workspace.connection.id}") { DefaultModelViewModel(workspace) }
    val state by vm.state.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    var choice by remember { mutableStateOf<ModelOption?>(null) }
    val snackbar = remember { androidx.compose.material3.SnackbarHostState() }

    LaunchedEffect(vm.savedMessage) {
        vm.savedMessage?.let { snackbar.showSnackbar(it); vm.messageShown() }
    }
    LaunchedEffect(state.error, state.data) {
        if (state.data != null) state.error?.let { snackbar.showSnackbar(it); vm.clearError() }
    }

    HermesScaffold(
        title = "Profile default model",
        subtitle = workspace.connection.label,
        onBack = onBack,
        snackbarHostState = snackbar,
        floatingActionButton = {
            val c = choice
            val current = state.data?.current
            if (c != null && !(c.id == current?.model && c.provider == current.provider)) {
                HermesExtendedFab("Set profile default", Icons.Rounded.Check, { vm.setDefault(c); choice = null })
            }
        },
    ) { padding ->
        LoadContent(state, vm::refresh, Modifier.padding(padding)) { data ->
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 96.dp).belowHeader()) {
                item(key = "current") {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            "Changes the default for ${workspace.connection.label}. Use the selector in a chat to override only that conversation.",
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = MaterialTheme.shapes.extraLarge, modifier = Modifier.fillMaxWidth()) {
                            Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.SmartToy, null, tint = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.width(16.dp))
                                Column {
                                    Text("Current profile default", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(data.current.model ?: "Not set", style = MaterialTheme.typography.titleMediumEmphasized)
                                    data.current.provider?.let {
                                        Text("via $it", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                        OutlinedTextField(
                            value = query,
                            onValueChange = { query = it },
                            leadingIcon = { Icon(Icons.Rounded.Search, null) },
                            placeholder = { Text("Search models") },
                            singleLine = true,
                            shape = MaterialTheme.shapes.extraLarge,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                data.providers.forEach { provider ->
                    val models = provider.models.filter {
                        query.isBlank() || it.label.contains(query, true) || it.id.contains(query, true) || provider.name.contains(query, true)
                    }
                    if (models.isEmpty()) return@forEach
                    stickyHeader(key = "h-${provider.slug}") {
                        Box(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(horizontal = 16.dp, vertical = 8.dp)) {
                            Column {
                                Text(provider.name, style = MaterialTheme.typography.labelLargeEmphasized, color = MaterialTheme.colorScheme.primary)
                                if (!provider.available && provider.unavailableReason != null) {
                                    Text(provider.unavailableReason, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                    items(models, key = { "${provider.slug}/${it.id}" }) { m ->
                        val isCurrent = m.id == data.current.model && m.provider == data.current.provider
                        val isChosen = choice?.let { it.id == m.id && it.provider == m.provider } ?: isCurrent
                        ListItem(
                            headlineContent = { Text(m.label) },
                            supportingContent = when {
                                isCurrent -> ({ Text("Current default") })
                                m.label != m.id -> ({ Text(m.id) })
                                else -> null
                            },
                            trailingContent = if (isChosen) ({ Icon(Icons.Rounded.Check, null, tint = MaterialTheme.colorScheme.primary) }) else null,
                            colors = ListItemDefaults.colors(
                                containerColor = if (isChosen) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface,
                            ),
                            modifier = Modifier
                                .semantics { role = Role.RadioButton; selected = isChosen }
                                .clickable(enabled = provider.available) { choice = m }
                                .alpha(if (provider.available) 1f else 0.38f),
                        )
                    }
                }
            }
        }
    }
}
