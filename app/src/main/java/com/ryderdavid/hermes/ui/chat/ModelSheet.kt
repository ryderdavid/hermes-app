package com.ryderdavid.hermes.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.draw.alpha
import com.ryderdavid.hermes.core.model.ModelOption
import com.ryderdavid.hermes.ui.components.LoadingState
import com.ryderdavid.hermes.ui.components.MessageState
import androidx.compose.material.icons.rounded.CloudOff

/** Per-chat model picker: search, providers as sticky headers, unavailable providers explained. */
@Composable
fun ModelSheet(state: ModelsState, selected: ModelOption?, onSelect: (ModelOption) -> Unit, onDismiss: () -> Unit, title: String = "Model for this chat", header: (@Composable () -> Unit)? = null) {
    var query by remember { mutableStateOf("") }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxHeight(0.85f)) {
            Text(title, style = MaterialTheme.typography.titleLargeEmphasized, modifier = Modifier.padding(horizontal = 24.dp))
            if (header != null) Box(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp)) { header() }
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                placeholder = { Text("Search models") },
                singleLine = true,
                shape = MaterialTheme.shapes.extraLarge,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            )
            when {
                state.loading -> LoadingState()
                state.error != null -> MessageState(Icons.Rounded.CloudOff, "Couldn't load models", body = state.error, isError = true)
                else -> LazyColumn(contentPadding = PaddingValues(bottom = 32.dp)) {
                    state.providers.forEach { provider ->
                        val models = provider.models.filter {
                            query.isBlank() || it.label.contains(query, true) || it.id.contains(query, true) || provider.name.contains(query, true)
                        }
                        if (models.isEmpty()) return@forEach
                        stickyHeader(key = "h-${provider.slug}") {
                            Box(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerLow).padding(horizontal = 16.dp, vertical = 8.dp)) {
                                Column {
                                    Text(provider.name, style = MaterialTheme.typography.labelLargeEmphasized, color = MaterialTheme.colorScheme.primary)
                                    if (!provider.available && provider.unavailableReason != null) {
                                        Text(provider.unavailableReason, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                        items(models, key = { "${provider.slug}/${it.id}" }) { m ->
                            val isSelected = selected?.id == m.id && selected.provider == m.provider
                            ListItem(
                                headlineContent = { Text(m.label) },
                                supportingContent = if (m.label != m.id) { { Text(m.id) } } else null,
                                trailingContent = if (isSelected) { { Icon(Icons.Rounded.Check, "Selected", tint = MaterialTheme.colorScheme.primary) } } else null,
                                colors = ListItemDefaults.colors(containerColor = if (isSelected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerLow),
                                // Models of an unavailable provider stay listed but read as disabled.
                                modifier = Modifier
                                    .clickable(enabled = provider.available) { onSelect(m) }
                                    .alpha(if (provider.available) 1f else 0.38f),
                            )
                        }
                    }
                }
            }
        }
    }
}
