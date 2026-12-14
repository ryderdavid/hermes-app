package com.ryderdavid.hermes.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ryderdavid.hermes.core.model.ModelOption
import com.ryderdavid.hermes.data.models.ModelPicker
import com.ryderdavid.hermes.data.models.ModelPins
import com.ryderdavid.hermes.data.usage.ProviderUsage
import com.ryderdavid.hermes.data.usage.UsageThreshold
import com.ryderdavid.hermes.data.usage.UsageWindow
import com.ryderdavid.hermes.data.usage.formatCachedAge
import com.ryderdavid.hermes.data.usage.formatResetCountdown
import com.ryderdavid.hermes.ui.components.LoadingState
import com.ryderdavid.hermes.ui.components.MessageState
import com.ryderdavid.hermes.ui.theme.LocalHermesColors
import com.ryderdavid.hermes.ui.util.LocalWorkspace
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Per-chat model picker: search, a Pinned section, providers as sticky headers,
 * unavailable providers explained. The profile default is marked, and checked
 * while the chat has no pick of its own ([selected] null).
 */
@Composable
fun ModelSheet(state: ModelsState, selected: ModelOption?, onSelect: (ModelOption) -> Unit, onDismiss: () -> Unit, title: String = "Model for this chat", header: (@Composable () -> Unit)? = null) {
    var query by remember { mutableStateOf("") }
    val workspace = LocalWorkspace.current
    LaunchedEffect(workspace) {
        workspace.loadDefaultModel()
        workspace.loadSubscriptionUsage()
    }
    val defaultModel by workspace.defaultModel.collectAsState()
    val subscriptionUsage by workspace.subscriptionUsage.collectAsState()
    val pinStore = ModelPins.installed
    val allPins by (pinStore?.pins ?: remember { MutableStateFlow<Map<String, Set<String>>>(emptyMap()) }).collectAsState()
    val pins = allPins[workspace.connection.id].orEmpty()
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
                    ModelPicker.sections(state.providers, query, pins).forEach { section ->
                        val sectionProviderSlug = section.key.removePrefix("p-").takeIf { section.key.startsWith("p-") }
                        val sectionUsage = sectionProviderSlug?.let { subscriptionUsage?.forProvider(it) }
                        stickyHeader(key = "h-${section.key}") {
                            Box(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerLow).padding(horizontal = 16.dp, vertical = 8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(section.title, style = MaterialTheme.typography.labelLargeEmphasized, color = MaterialTheme.colorScheme.primary)
                                        if (section.note != null) {
                                            Text(section.note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                    if (sectionUsage != null && sectionUsage.stale) {
                                        val cachedLabel = formatCachedAge(sectionUsage.cachedAtIso) ?: "Cached"
                                        Surface(
                                            shape = MaterialTheme.shapes.small,
                                            color = MaterialTheme.colorScheme.surfaceContainerHighest,
                                        ) {
                                            Text(
                                                cachedLabel,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        if (sectionUsage != null && (sectionUsage.fiveHour != null || sectionUsage.weekly != null)) {
                            item(key = "quota-${section.key}") {
                                ProviderQuotaCardsRow(
                                    usage = sectionUsage,
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                                )
                            }
                        }
                        items(section.rows, key = { "${section.key}/${it.model.provider}/${it.model.id}" }) { row ->
                            val m = row.model
                            val isDefault = ModelPicker.isDefault(m, defaultModel)
                            val isSelected = if (selected != null) selected.id == m.id && selected.provider == m.provider else isDefault
                            val supporting = listOfNotNull(
                                m.id.takeIf { m.label != m.id },
                                if (section.key == "pinned") state.providers.firstOrNull { it.slug == m.provider }?.name else null,
                                "Default".takeIf { isDefault },
                            ).joinToString(" · ")
                            ListItem(
                                headlineContent = { Text(m.label) },
                                supportingContent = if (supporting.isNotEmpty()) { { Text(supporting) } } else null,
                                trailingContent = {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        if (isSelected) Icon(Icons.Rounded.Check, "Selected", tint = MaterialTheme.colorScheme.primary)
                                        if (pinStore != null) {
                                            IconButton(onClick = { pinStore.toggle(workspace.connection.id, m) }) {
                                                Icon(
                                                    if (row.pinned) Icons.Rounded.PushPin else Icons.Outlined.PushPin,
                                                    if (row.pinned) "Unpin ${m.label}" else "Pin ${m.label}",
                                                    tint = if (row.pinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                        }
                                    }
                                },
                                colors = ListItemDefaults.colors(containerColor = if (isSelected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerLow),
                                // Models of an unavailable provider stay listed but read as disabled.
                                modifier = Modifier
                                    .clickable(enabled = row.available) { onSelect(m) }
                                    .alpha(if (row.available) 1f else 0.38f),
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Compact 2-column row of tonal quota cards (5-hour & weekly) at the top of a subscription provider section. */
@Composable
private fun ProviderQuotaCardsRow(usage: ProviderUsage, modifier: Modifier = Modifier) {
    val windows = listOfNotNull(usage.fiveHour, usage.weekly)
    if (windows.isEmpty()) return
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        windows.forEach { window ->
            QuotaWindowCard(
                window = window,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun QuotaWindowCard(window: UsageWindow, modifier: Modifier = Modifier) {
    val barColor = when (window.status) {
        UsageThreshold.Healthy -> MaterialTheme.colorScheme.primary
        UsageThreshold.Watch -> LocalHermesColors.current.warning
        UsageThreshold.NearCap,
        UsageThreshold.Exhausted,
        -> MaterialTheme.colorScheme.error
    }
    val pctColor = when (window.status) {
        UsageThreshold.Healthy -> MaterialTheme.colorScheme.onSurface
        UsageThreshold.Watch -> LocalHermesColors.current.warning
        UsageThreshold.NearCap,
        UsageThreshold.Exhausted,
        -> MaterialTheme.colorScheme.error
    }
    val countdown = formatResetCountdown(window.resetAtIso)
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier,
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    window.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
                Text(
                    "${window.remainingInt}% left",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = pctColor,
                    maxLines = 1,
                )
            }
            Spacer(Modifier.height(6.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)),
            ) {
                Box(
                    Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(window.progressFraction)
                        .clip(CircleShape)
                        .background(barColor),
                )
            }
            if (countdown != null) {
                Spacer(Modifier.height(5.dp))
                Text(
                    "Resets in $countdown",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
}
