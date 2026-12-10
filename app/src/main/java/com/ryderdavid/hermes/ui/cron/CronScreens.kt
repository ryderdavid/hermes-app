package com.ryderdavid.hermes.ui.cron

import com.ryderdavid.hermes.ui.components.belowHeader
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.SuggestionChip
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavKey
import com.ryderdavid.hermes.core.model.CronJob
import com.ryderdavid.hermes.core.model.Session
import com.ryderdavid.hermes.data.workspace.Workspace
import com.ryderdavid.hermes.ui.chats.sessionGroups
import com.ryderdavid.hermes.ui.components.HermesScaffold
import com.ryderdavid.hermes.ui.components.HermesExtendedFab
import com.ryderdavid.hermes.ui.components.TooltipIconButton
import com.ryderdavid.hermes.ui.components.LoadContent
import com.ryderdavid.hermes.ui.components.LoadViewModel
import com.ryderdavid.hermes.ui.components.LoadingState
import com.ryderdavid.hermes.ui.components.MessageState
import com.ryderdavid.hermes.ui.components.ReadableWidth
import com.ryderdavid.hermes.ui.navigation.ChatRoute
import com.ryderdavid.hermes.ui.navigation.CronEditRoute
import com.ryderdavid.hermes.ui.navigation.CronRunsRoute
import com.ryderdavid.hermes.ui.util.LocalWorkspace
import com.ryderdavid.hermes.ui.util.relativeFuture
import com.ryderdavid.hermes.ui.util.relativeTime
import androidx.compose.material3.SnackbarHostState
import com.ryderdavid.hermes.core.network.friendlyMessage
import kotlinx.coroutines.launch

class CronViewModel(val workspace: Workspace) : LoadViewModel<List<CronJob>>({ workspace.dashboard.cronJobs() })

@Composable
fun CronScreen(onNavigate: (NavKey) -> Unit, onBack: () -> Unit) {
    val workspace = LocalWorkspace.current
    val vm = viewModel(key = "cron-${workspace.connection.id}") { CronViewModel(workspace) }
    val state by vm.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var deleting by remember { mutableStateOf<CronJob?>(null) }
    LaunchedEffect(state.error, state.data) {
        if (state.data != null) state.error?.let { snackbar.showSnackbar(it); vm.clearError() }
    }
    HermesScaffold(
        title = "Scheduled jobs",
        onBack = onBack,
        snackbarHostState = snackbar,
        floatingActionButton = {
            HermesExtendedFab("New job", Icons.Rounded.Add, { onNavigate(CronEditRoute()) })
        },
    ) { padding ->
        LoadContent(state, vm::refresh, Modifier.padding(padding)) { jobs ->
            if (jobs.isEmpty()) {
                MessageState(Icons.Rounded.Schedule, "No scheduled jobs", body = "Run a prompt on a schedule, like a morning briefing or a nightly check.")
            } else {
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 104.dp).belowHeader(),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    items(jobs, key = { it.id }) { job ->
                        CronCard(
                            job,
                            onToggle = { vm.mutate { if (job.paused) workspace.dashboard.resumeCron(job.id) else workspace.dashboard.pauseCron(job.id) } },
                            onRun = { vm.mutate { workspace.dashboard.triggerCron(job.id) } },
                            onEdit = { onNavigate(CronEditRoute(job.id)) },
                            onHistory = { onNavigate(CronRunsRoute(job.id, job.name)) },
                            onDelete = { deleting = job },
                            modifier = Modifier.widthIn(max = ReadableWidth.dp).animateItem(),
                        )
                    }
                }
            }
        }
    }
    deleting?.let { job ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete “${job.name}”?") },
            text = { Text("The job stops running and is removed from the server.") },
            confirmButton = { TextButton(onClick = { deleting = null; vm.mutate { workspace.dashboard.deleteCron(job.id) } }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun CronCard(
    job: CronJob,
    onToggle: () -> Unit,
    onRun: () -> Unit,
    onEdit: () -> Unit,
    onHistory: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(job.name, style = MaterialTheme.typography.titleMediumEmphasized, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(job.scheduleDisplay, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                }
                Switch(checked = !job.paused, onCheckedChange = { onToggle() })
            }
            if (job.prompt.isNotBlank()) {
                Text(job.prompt, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (job.paused) SuggestionChip(onClick = onToggle, label = { Text("Paused") })
                else job.nextRunAt?.let { SuggestionChip(onClick = {}, label = { Text("Next ${relativeFuture(it).replaceFirstChar(Char::lowercaseChar)}") }) }
                job.lastRunAt?.let { SuggestionChip(onClick = onHistory, label = { Text("Last ${relativeTime(it)}") }) }
            }
            // Two labelled actions and two icon actions fit one row on a phone.
            // (Material's ButtonGroup crashes when it fills the width with
            // overflow handling, so it is not used here.)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                CardAction("Run now", Icons.Rounded.Bolt, onRun, primary = true)
                CardAction("Edit", Icons.Rounded.Edit, onEdit)
                Spacer(Modifier.weight(1f))
                TooltipIconButton(Icons.Rounded.History, "Run history", onHistory)
                TooltipIconButton(Icons.Rounded.DeleteOutline, "Delete job", onDelete)
            }
        }
    }
}

@Composable
private fun CardAction(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit, primary: Boolean = false) {
    val content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {
        Icon(icon, null, Modifier.size(ButtonDefaults.IconSize))
        Spacer(Modifier.size(ButtonDefaults.IconSpacing))
        Text(label)
    }
    if (primary) {
        androidx.compose.material3.FilledTonalButton(onClick = onClick, shapes = ButtonDefaults.shapes(), content = content)
    } else {
        androidx.compose.material3.OutlinedButton(onClick = onClick, shapes = ButtonDefaults.shapes(), content = content)
    }
}

@Composable
fun CronEditScreen(id: String?, onBack: () -> Unit) {
    val workspace = LocalWorkspace.current
    val vm = viewModel(key = "cron-${workspace.connection.id}") { CronViewModel(workspace) }
    val state by vm.state.collectAsStateWithLifecycle()
    val job = id?.let { j -> state.data?.firstOrNull { it.id == j } }
    if (id != null && job == null) {
        HermesScaffold(title = "Edit job", onBack = onBack) { LoadingState(Modifier.padding(it)) }
        return
    }
    var name by rememberSaveable { mutableStateOf(job?.name.orEmpty()) }
    var prompt by rememberSaveable { mutableStateOf(job?.prompt.orEmpty()) }
    var schedule by rememberSaveable { mutableStateOf(job?.schedule.orEmpty()) }
    var noAgent by rememberSaveable { mutableStateOf(job?.noAgent ?: false) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()

    HermesScaffold(title = if (id == null) "New job" else "Edit job", onBack = onBack, collapsible = false) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).imePadding().verticalScroll(rememberScrollState()).belowHeader().padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(Modifier.widthIn(max = ReadableWidth.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true, shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(
                    prompt, { prompt = it }, label = { Text("Prompt") }, minLines = 4, shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth(),
                    supportingText = { Text("What Hermes should do each time.") },
                )
                OutlinedTextField(
                    schedule, { schedule = it }, label = { Text("Schedule") }, singleLine = true, shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth(),
                    supportingText = { Text("Cron (0 8 * * *), an interval (every 2h) or a time (tomorrow 9am).") },
                )
                Text("Quick picks", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("every 1h" to "Hourly", "0 8 * * *" to "8am daily", "0 9 * * 1-5" to "Weekdays 9am", "0 18 * * 0" to "Sunday 6pm").forEach { (value, label) ->
                        SuggestionChip(onClick = { schedule = value }, label = { Text(label) })
                    }
                }
                if (id != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Script only", style = MaterialTheme.typography.titleMedium)
                            Text("Run without the agent.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(noAgent, { noAgent = it })
                    }
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = {
                        saving = true
                        error = null
                        scope.launch {
                            try {
                                if (id == null) workspace.dashboard.createCron(name.trim(), prompt.trim(), schedule.trim())
                                else workspace.dashboard.updateCron(id, name.trim(), prompt.trim(), schedule.trim(), noAgent)
                                vm.refresh()
                                onBack()
                            } catch (e: Throwable) {
                                if (e is kotlinx.coroutines.CancellationException) throw e
                                error = e.friendlyMessage()
                            } finally {
                                saving = false
                            }
                        }
                    },
                    enabled = !saving && prompt.isNotBlank() && schedule.isNotBlank(),
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.fillMaxWidth().height(56.dp),
                ) {
                    if (saving) LoadingIndicator(Modifier.size(24.dp), color = MaterialTheme.colorScheme.onPrimary) else Text("Save")
                }
            }
        }
    }
}

class CronRunsViewModel(workspace: Workspace, id: String) : LoadViewModel<List<Session>>({ workspace.dashboard.cronRuns(id) })

@Composable
fun CronRunsScreen(id: String, name: String, onNavigate: (NavKey) -> Unit, onBack: () -> Unit) {
    val workspace = LocalWorkspace.current
    val vm = viewModel(key = "runs-$id") { CronRunsViewModel(workspace, id) }
    val state by vm.state.collectAsStateWithLifecycle()
    HermesScaffold(title = "Runs", subtitle = name, onBack = onBack) { padding ->
        LoadContent(state, vm::refresh, Modifier.padding(padding)) { runs ->
            if (runs.isEmpty()) MessageState(Icons.Rounded.History, "No runs yet")
            else LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 32.dp).belowHeader()) {
                sessionGroups(runs, onOpen = { onNavigate(ChatRoute(sessionId = it.id)) })
            }
        }
    }
}
