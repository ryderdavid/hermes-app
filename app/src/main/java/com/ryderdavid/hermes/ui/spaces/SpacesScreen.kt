package com.ryderdavid.hermes.ui.spaces

import com.ryderdavid.hermes.ui.components.belowHeader
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ryderdavid.hermes.core.model.Project
import com.ryderdavid.hermes.core.network.friendlyMessage
import com.ryderdavid.hermes.data.files.createProjectWithFolder
import com.ryderdavid.hermes.data.spaces.ChatSpace
import com.ryderdavid.hermes.data.spaces.ChatSpaceCodec
import com.ryderdavid.hermes.data.spaces.ChatSpaceScope
import com.ryderdavid.hermes.data.spaces.ChatSpaceState
import com.ryderdavid.hermes.data.spaces.ChatSpaceStore
import com.ryderdavid.hermes.data.spaces.KnownSessionSources
import com.ryderdavid.hermes.data.spaces.SessionSourcesPreference
import com.ryderdavid.hermes.data.spaces.SpaceMigration
import com.ryderdavid.hermes.data.spaces.SpaceMigrationEntry
import com.ryderdavid.hermes.data.spaces.SpaceMigrationResult
import com.ryderdavid.hermes.data.spaces.SpaceMigrationTarget
import com.ryderdavid.hermes.data.workspace.Workspace
import com.ryderdavid.hermes.ui.components.HermesExtendedFab
import com.ryderdavid.hermes.ui.components.HermesScaffold
import com.ryderdavid.hermes.ui.components.ListGroup
import com.ryderdavid.hermes.ui.components.ReadableWidth
import com.ryderdavid.hermes.ui.components.SwitchRow
import com.ryderdavid.hermes.ui.components.TooltipIconButton
import com.ryderdavid.hermes.ui.util.LocalWorkspace
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** The chat spaces store for the current server. */
@Composable
fun rememberSpaceStore(): ChatSpaceStore {
    val workspace = LocalWorkspace.current
    val context = LocalContext.current
    return remember(workspace.connection.id) { ChatSpaceStore.get(context, workspace.connection.id) }
}

/**
 * Chat spaces (Flutter ChatSpacesStore + scope picker): local groups of chats
 * on this phone. Picking one filters Chats to it; projects on the server are
 * the shared alternative, and spaces can be moved into them.
 */
@Composable
fun SpacesScreen(onBack: () -> Unit) {
    val workspace = LocalWorkspace.current
    val store = rememberSpaceStore()
    val state by store.state.collectAsStateWithLifecycle(ChatSpaceState())
    val scope by store.scope.collectAsStateWithLifecycle()
    val coroutines = rememberCoroutineScope()
    var editing by remember { mutableStateOf<ChatSpace?>(null) }
    var creating by remember { mutableStateOf(false) }
    var migrating by remember { mutableStateOf(false) }

    HermesScaffold(
        title = "Spaces",
        subtitle = "Groups of chats on this phone",
        onBack = onBack,
        floatingActionButton = { HermesExtendedFab("New space", Icons.Rounded.Add, { creating = true }) },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 104.dp).belowHeader(),
            verticalArrangement = Arrangement.spacedBy(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            item(key = "scopes") {
                ListGroup(Modifier.widthIn(max = ReadableWidth.dp), title = "Show in Chats") {
                    item { ScopeRow("All chats", null, scope == ChatSpaceScope.All, { store.selectScope(ChatSpaceScope.All); onBack() }) }
                    item { ScopeRow("Unassigned", "Chats in no space", scope == ChatSpaceScope.Unassigned, { store.selectScope(ChatSpaceScope.Unassigned); onBack() }) }
                    state.spaces.forEach { space ->
                        item {
                            val count = state.assignments.values.count { it == space.id }
                            ScopeRow(
                                space.name,
                                if (count == 1) "1 chat" else "$count chats",
                                scope == ChatSpaceScope.Space(space.id),
                                { store.selectScope(ChatSpaceScope.Space(space.id)); onBack() },
                                trailing = { TooltipIconButton(Icons.Rounded.DriveFileRenameOutline, "Rename ${space.name}", { editing = space }) },
                            )
                        }
                    }
                }
            }
            if (state.spaces.isEmpty()) {
                item(key = "hint") {
                    Text(
                        "Make a space, then long-press a chat in Chats and choose Move to space.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.widthIn(max = ReadableWidth.dp).padding(horizontal = 16.dp),
                    )
                }
            } else if (workspace.usesSocket) {
                item(key = "migrate") {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        shape = MaterialTheme.shapes.extraLarge,
                        modifier = Modifier.widthIn(max = ReadableWidth.dp).fillMaxWidth(),
                    ) {
                        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("Move spaces into projects", style = MaterialTheme.typography.titleMediumEmphasized)
                            Text(
                                "Projects live on the server, so they show on every device. Each space becomes a project with a folder, and its chats move there. Your spaces stay on this phone.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            FilledTonalButton(onClick = { migrating = true }, shapes = ButtonDefaults.shapes(), modifier = Modifier.align(Alignment.End)) {
                                Icon(Icons.Rounded.Inventory2, null, Modifier.size(ButtonDefaults.IconSize))
                                Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                                Text("Review")
                            }
                        }
                    }
                }
            }
        }
    }

    if (creating) {
        SpaceNameDialog("New space", "", state, null, onDismiss = { creating = false }) { name ->
            coroutines.launch { store.createSpace(name) }
            creating = false
        }
    }
    editing?.let { space ->
        SpaceNameDialog("Rename space", space.name, state, space.id, onDismiss = { editing = null }) { name ->
            coroutines.launch { store.renameSpace(space.id, name) }
            editing = null
        }
    }
    if (migrating) SpaceMigrationDialog(workspace, state, onDismiss = { migrating = false })
}

@Composable
private fun ScopeRow(title: String, supporting: String?, selected: Boolean, onSelect: () -> Unit, trailing: (@Composable () -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onSelect)
            .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Spacer(Modifier.size(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (supporting != null) Text(supporting, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        trailing?.invoke()
    }
}

/** Name entry with the store's own checks (unique ignoring case, one line, 1 to 60 characters). */
@Composable
fun SpaceNameDialog(title: String, initial: String, state: ChatSpaceState, editingId: String?, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var name by remember { mutableStateOf(initial) }
    val error = runCatching { ChatSpaceCodec.normalizeName(name) }.exceptionOrNull()?.message
        ?: if (state.spaces.any { it.id != editingId && it.name.equals(name.trim(), ignoreCase = true) }) "A space with this name already exists" else null
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                name, { name = it },
                label = { Text("Name") },
                singleLine = true,
                isError = error != null && name.isNotEmpty(),
                supportingText = { if (error != null && name.isNotEmpty()) Text(error) },
                shape = MaterialTheme.shapes.large,
            )
        },
        confirmButton = { TextButton(onClick = { onSave(name.trim()) }, enabled = error == null) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Long-press → Move to space: pick a space, Unassigned, or make a new one. */
@Composable
fun MoveToSpaceDialog(sessionId: String, onDismiss: () -> Unit) {
    val store = rememberSpaceStore()
    val state by store.state.collectAsStateWithLifecycle(ChatSpaceState())
    val coroutines = rememberCoroutineScope()
    var creating by remember { mutableStateOf(false) }
    val current = state.spaceIdForSession(sessionId)
    fun assign(spaceId: String?) {
        coroutines.launch { store.assignSession(sessionId, spaceId) }
        onDismiss()
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Move to space") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                PickRow("Unassigned", current == null) { assign(null) }
                state.spaces.forEach { space -> PickRow(space.name, current == space.id) { assign(space.id) } }
            }
        },
        confirmButton = { TextButton(onClick = { creating = true }) { Text("New space") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
    if (creating) {
        SpaceNameDialog("New space", "", state, null, onDismiss = { creating = false }) { name ->
            creating = false
            coroutines.launch {
                val space = store.createSpace(name)
                store.assignSession(sessionId, space.id)
            }
            onDismiss()
        }
    }
}

@Composable
private fun PickRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(selected = selected, role = Role.RadioButton, onClick = onClick).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Spacer(Modifier.size(12.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge)
    }
}

/** The gateway side of the migration: create a project with a folder, then re-home each chat there. */
class WorkspaceMigrationTarget(private val workspace: Workspace) : SpaceMigrationTarget {
    override suspend fun createProject(name: String): Project {
        val created = workspace.createProjectWithFolder(name, null, null) ?: error("This gateway has no projects")
        return Project(created.id, created.name, null, created.folders.firstOrNull(), archived = false, color = null)
    }

    override suspend fun moveSession(sessionId: String, cwd: String) {
        val socket = workspace.socket ?: error("Projects need the desktop gateway")
        socket.awaitReady()
        socket.call("session.workspace.move", buildJsonObject { put("session_key", sessionId); put("cwd", cwd) })
    }
}

/** Shows the plan first (what is created, what is reused), runs it on confirm, then reports what happened. */
@Composable
fun SpaceMigrationDialog(workspace: Workspace, state: ChatSpaceState, onDismiss: () -> Unit) {
    var projects by remember { mutableStateOf<List<Project>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var running by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<SpaceMigrationResult?>(null) }
    val coroutines = rememberCoroutineScope()
    LaunchedEffect(Unit) {
        try {
            projects = workspace.projects() ?: run { error = "This gateway has no projects."; null }
        } catch (e: Throwable) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            error = e.friendlyMessage()
        }
    }
    val plan: List<SpaceMigrationEntry>? = projects?.let { SpaceMigration.plan(state, it) }
    AlertDialog(
        onDismissRequest = { if (!running) onDismiss() },
        icon = { Icon(Icons.Rounded.Folder, null) },
        title = { Text(if (result == null) "Move spaces into projects" else "Spaces moved") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val r = result
                when {
                    r != null -> {
                        Text(
                            "${r.createdProjects} new projects, ${r.alreadyLinked} existing. " +
                                "${r.linkedSessions} chats moved" + if (r.unlinkedSessions > 0) ", ${r.unlinkedSessions} not moved." else ".",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        r.failures.entries.take(5).forEach { (what, why) ->
                            Text("$what: $why", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                        }
                        if (!r.isComplete) Text("Run it again to retry; nothing is created twice.", style = MaterialTheme.typography.bodySmall)
                    }
                    error != null -> Text(error.orEmpty(), color = MaterialTheme.colorScheme.error)
                    plan == null || running -> Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.Center) { LoadingIndicator(Modifier.size(40.dp)) }
                    else -> plan.forEach { entry ->
                        Column {
                            Text(entry.space.name, style = MaterialTheme.typography.titleSmall)
                            val chats = if (entry.sessionCount == 1) "1 chat" else "${entry.sessionCount} chats"
                            Text(
                                entry.matchedProject?.let { "$chats into the existing project “${it.name}”" } ?: "New project with a folder, $chats",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (result != null || error != null) {
                TextButton(onClick = onDismiss) { Text("Done") }
            } else {
                TextButton(
                    enabled = plan != null && !running,
                    onClick = {
                        val list = projects ?: return@TextButton
                        running = true
                        coroutines.launch {
                            result = try {
                                SpaceMigration.migrate(state, list, WorkspaceMigrationTarget(workspace))
                            } catch (e: Throwable) {
                                if (e is kotlinx.coroutines.CancellationException) throw e
                                error = e.friendlyMessage()
                                null
                            }
                            running = false
                        }
                    },
                ) { Text("Move") }
            }
        },
        dismissButton = { if (result == null && error == null) TextButton(onClick = onDismiss, enabled = !running) { Text("Cancel") } },
    )
}

/** Settings → Session sources (Flutter `_SessionSourcesFilter`): which kinds of chat appear in Chats. */
@Composable
fun SessionSourcesScreen(onBack: () -> Unit) {
    val workspace = LocalWorkspace.current
    val context = LocalContext.current
    val prefs = remember { SessionSourcesPreference.get(context) }
    val excluded by remember(workspace.connection.id) { prefs.excluded(workspace.connection.id) }.collectAsStateWithLifecycle(emptySet())
    val coroutines = rememberCoroutineScope()
    HermesScaffold(title = "Session sources", subtitle = "Which chats appear in Chats", onBack = onBack) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 32.dp).belowHeader(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            item {
                Text(
                    "Hidden chats stay on the server and still show in search. Chats from a source not listed here always show.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.widthIn(max = ReadableWidth.dp).padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
            item {
                ListGroup(Modifier.widthIn(max = ReadableWidth.dp)) {
                    KnownSessionSources.forEach { (source, label) ->
                        item {
                            SwitchRow(label, source !in excluded, { visible ->
                                coroutines.launch { prefs.setVisible(workspace.connection.id, source, visible) }
                            }, supporting = source)
                        }
                    }
                }
            }
        }
    }
}
