package com.ryderdavid.hermes.ui.workspace

import com.ryderdavid.hermes.ui.components.belowHeader
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Login
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ryderdavid.hermes.core.model.KeySlot
import com.ryderdavid.hermes.core.model.MemoryEntry
import com.ryderdavid.hermes.core.model.Skill
import com.ryderdavid.hermes.data.workspace.Workspace
import com.ryderdavid.hermes.ui.components.GroupRow
import com.ryderdavid.hermes.ui.components.HermesScaffold
import com.ryderdavid.hermes.ui.components.LoadContent
import com.ryderdavid.hermes.ui.components.LoadViewModel
import com.ryderdavid.hermes.ui.components.MessageState
import com.ryderdavid.hermes.ui.components.segmentShape
import com.ryderdavid.hermes.ui.theme.LocalHermesColors
import com.ryderdavid.hermes.ui.util.LocalWorkspace

class SkillsViewModel(workspace: Workspace) : LoadViewModel<List<Skill>>({ workspace.dashboard.skills() })
class MemoryViewModel(workspace: Workspace) : LoadViewModel<List<MemoryEntry>>({ workspace.dashboard.memory() })
class KeysViewModel(val workspace: Workspace) : LoadViewModel<List<KeySlot>?>({ workspace.keys() })

@Composable
private fun Segment(index: Int, count: Int, content: @Composable () -> Unit) {
    val shape = segmentShape(index, count)
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = shape, modifier = Modifier.fillMaxWidth().padding(bottom = 2.dp).clip(shape)) { content() }
}

@Composable
fun SkillsScreen(onBack: () -> Unit) {
    val workspace = LocalWorkspace.current
    val vm = viewModel { SkillsViewModel(workspace) }
    val state by vm.state.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    HermesScaffold(title = "Skills", onBack = onBack) { padding ->
        LoadContent(state, vm::refresh, Modifier.padding(padding)) { skills ->
            val filtered = skills.filter { query.isBlank() || it.name.contains(query, true) || it.description.orEmpty().contains(query, true) }
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 32.dp).belowHeader()) {
                item {
                    OutlinedTextField(
                        query, { query = it }, placeholder = { Text("Search ${skills.size} skills") },
                        leadingIcon = { Icon(Icons.Rounded.Search, null) }, singleLine = true,
                        shape = MaterialTheme.shapes.extraLarge, modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                    )
                }
                if (filtered.isEmpty()) item { MessageState(Icons.Rounded.AutoStories, "No skills found") }
                itemsIndexed(filtered, key = { _, s -> s.name }) { i, s ->
                    Segment(i, filtered.size) {
                        GroupRow(
                            headline = s.name,
                            supporting = s.description ?: if (s.enabled) "Enabled" else "Disabled",
                            trailing = if (!s.enabled) { { Text("Off", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.outline) } } else null,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun MemoryScreen(onBack: () -> Unit) {
    val workspace = LocalWorkspace.current
    val vm = viewModel { MemoryViewModel(workspace) }
    val state by vm.state.collectAsStateWithLifecycle()
    HermesScaffold(title = "Memory", subtitle = "Read only", onBack = onBack) { padding ->
        LoadContent(state, vm::refresh, Modifier.padding(padding)) { entries ->
            if (entries.isEmpty()) {
                MessageState(Icons.Rounded.Memory, "Nothing remembered yet", body = "Ask Hermes to remember something and it shows up here.")
            } else {
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 32.dp).belowHeader()) {
                    itemsIndexed(entries) { i, e ->
                        Segment(i, entries.size) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                e.target?.let { Text(it, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary) }
                                Text(e.content, style = MaterialTheme.typography.bodyLarge)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun KeysScreen(onBack: () -> Unit) {
    val workspace = LocalWorkspace.current
    val vm = viewModel { KeysViewModel(workspace) }
    val state by vm.state.collectAsStateWithLifecycle()
    val colors = LocalHermesColors.current
    HermesScaffold(title = "Keys", subtitle = "On ${workspace.connection.label}", onBack = onBack) { padding ->
        LoadContent(state, vm::refresh, Modifier.padding(padding)) { slots ->
            val list = slots.orEmpty()
            if (list.isEmpty()) {
                MessageState(Icons.Rounded.Key, "No keys reported", body = "This gateway doesn't list keys, or none are set up.")
            } else {
                val ordered = list.sortedBy { if (it.status == "working") 1 else 0 }
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 32.dp).belowHeader()) {
                    itemsIndexed(ordered, key = { _, k -> k.id }) { i, k ->
                        val (icon, label) = when (k.status) {
                            "working" -> Icons.Rounded.CheckCircle to "Working"
                            "failing" -> Icons.Rounded.Error to "Rejected"
                            "needs_sign_in" -> Icons.Rounded.Login to "Needs sign-in"
                            "missing" -> Icons.Rounded.Error to "Missing"
                            else -> Icons.Rounded.HelpOutline to "Not tested"
                        }
                        Segment(i, ordered.size) {
                            GroupRow(
                                headline = k.name,
                                supporting = listOfNotNull(label, k.last4?.let { "••••$it" }, k.source).joinToString(" · "),
                                icon = Icons.Rounded.Key,
                                trailing = {
                                    Icon(
                                        icon, label,
                                        tint = when (k.status) {
                                            "working" -> colors.success
                                            "failing", "missing" -> MaterialTheme.colorScheme.error
                                            else -> colors.warning
                                        },
                                    )
                                },
                                onClick = { vm.mutate { workspace.testKey(k.id) } },
                            )
                        }
                    }
                    item {
                        TextButton(onClick = vm::refresh, modifier = Modifier.padding(top = 8.dp)) { Text("Tap a key to test it") }
                    }
                }
            }
        }
    }
}
