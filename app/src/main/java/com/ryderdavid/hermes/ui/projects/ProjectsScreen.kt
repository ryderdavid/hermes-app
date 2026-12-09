package com.ryderdavid.hermes.ui.projects

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.Folder
import com.ryderdavid.hermes.data.files.createProjectWithFolder
import com.ryderdavid.hermes.data.files.projectFolder
import kotlinx.coroutines.launch
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ViewKanban
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavKey
import com.ryderdavid.hermes.core.model.Project
import com.ryderdavid.hermes.ui.components.TooltipIconButton
import com.ryderdavid.hermes.core.model.Session
import com.ryderdavid.hermes.data.workspace.Workspace
import com.ryderdavid.hermes.ui.chats.sessionGroups
import com.ryderdavid.hermes.ui.components.HermesScaffold
import com.ryderdavid.hermes.ui.components.HermesExtendedFab
import com.ryderdavid.hermes.ui.components.LoadContent
import com.ryderdavid.hermes.ui.components.LoadViewModel
import com.ryderdavid.hermes.ui.components.MessageState
import com.ryderdavid.hermes.ui.navigation.ChatRoute
import com.ryderdavid.hermes.ui.navigation.ProjectRoute
import com.ryderdavid.hermes.ui.shell.ServerMenuButton
import com.ryderdavid.hermes.ui.util.LocalWorkspace

class ProjectsViewModel(val workspace: Workspace) : LoadViewModel<List<Project>?>({ workspace.projects() })

/** Server projects, as cards marked with a stable M3E shape per project. */
@Composable
fun ProjectsScreen(onNavigate: (NavKey) -> Unit) {
    val workspace = LocalWorkspace.current
    val vm = viewModel(key = "projects-${workspace.connection.id}") { ProjectsViewModel(workspace) }
    val state by vm.state.collectAsStateWithLifecycle()
    var creating by remember { mutableStateOf(false) }
    val supported = workspace.usesSocket && state.data != null

    HermesScaffold(
        title = "Projects",
        actions = { ServerMenuButton(onNavigate) },
        floatingActionButton = {
            if (supported) HermesExtendedFab("New project", Icons.Rounded.CreateNewFolder, { creating = true })
        },
    ) { padding ->
        if (!workspace.usesSocket) {
            MessageState(
                Icons.Rounded.FolderOff, "Projects need the desktop gateway",
                body = "Add the desktop gateway URL in this server's settings to see and create projects.",
                modifier = Modifier.padding(padding),
            )
            return@HermesScaffold
        }
        LoadContent(state, vm::refresh, Modifier.padding(padding)) { projects ->
            val list = projects.orEmpty()
            when {
                projects == null -> MessageState(Icons.Rounded.FolderOff, "This gateway has no projects", body = "Update Hermes on your computer to use projects.")
                list.isEmpty() -> MessageState(Icons.Rounded.CreateNewFolder, "No projects yet", body = "Projects keep related chats and a folder together.")
                else -> LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 220.dp),
                    contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 104.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    val active = list.filterNot { it.archived }
                    val archived = list.filter { it.archived }
                    items(active, key = { it.id }) { p -> ProjectCard(p) { onNavigate(ProjectRoute(p.id, p.name)) } }
                    if (archived.isNotEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Text("Archived", style = MaterialTheme.typography.labelLargeEmphasized, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 12.dp, start = 4.dp))
                        }
                        items(archived, key = { it.id }) { p -> ProjectCard(p) { onNavigate(ProjectRoute(p.id, p.name)) } }
                    }
                }
            }
        }
    }
    if (creating) {
        NewProjectDialog(onDismiss = { creating = false }) { name, description, folder ->
            creating = false
            vm.mutate { workspace.createProjectWithFolder(name, description, folder) }
        }
    }
}

private val projectShapes = listOf(
    MaterialShapes.Cookie9Sided, MaterialShapes.Clover4Leaf, MaterialShapes.Sunny, MaterialShapes.Flower,
    MaterialShapes.SoftBurst, MaterialShapes.Pill, MaterialShapes.Gem, MaterialShapes.Arch,
)

@Composable
private fun ProjectCard(project: Project, onClick: () -> Unit) {
    val shape = projectShapes[(project.id.hashCode() and 0x7fffffff) % projectShapes.size]
    Surface(onClick = onClick, color = MaterialTheme.colorScheme.surfaceContainer, shape = MaterialTheme.shapes.extraLarge, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp)) {
            Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = shape.toShape(), modifier = Modifier.size(48.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    Text(project.name.take(1).uppercase(), style = MaterialTheme.typography.titleLargeEmphasized, color = MaterialTheme.colorScheme.onSecondaryContainer)
                }
            }
            Spacer(Modifier.height(16.dp))
            Text(project.name, style = MaterialTheme.typography.titleMediumEmphasized, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                project.description?.takeIf { it.isNotBlank() } ?: project.primaryPath ?: "No folder",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun NewProjectDialog(onDismiss: () -> Unit, onCreate: (String, String?, String?) -> Unit) {
    var name by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var folder by remember { mutableStateOf<String?>(null) }
    var picking by remember { mutableStateOf(false) }
    val workspace = LocalWorkspace.current
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.CreateNewFolder, null) },
        title = { Text("New project") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true, shape = MaterialTheme.shapes.large)
                OutlinedTextField(description, { description = it }, label = { Text("Description (optional)") }, shape = MaterialTheme.shapes.large)
                Text(folder ?: "The gateway creates a folder for it.", style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                TextButton(onClick = { picking = true }) { Text(if (folder == null) "Use a folder on the server" else "Choose another folder") }
            }
        },
        confirmButton = { TextButton(onClick = { onCreate(name.trim(), description.trim().ifEmpty { null }, folder) }, enabled = name.isNotBlank()) { Text("Create") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
    if (picking) {
        val source = remember { com.ryderdavid.hermes.data.files.DashboardFolderSource(workspace.dashboard) }
        com.ryderdavid.hermes.ui.files.ServerFolderPickerDialog(source, onDismiss = { picking = false }) { path ->
            folder = path
            if (name.isBlank()) name = com.ryderdavid.hermes.data.files.serverFolderName(path)
            picking = false
        }
    }
}

class ProjectViewModel(workspace: Workspace, id: String) : LoadViewModel<List<Session>>({
    val ids = workspace.projectSessionIds(id)
    ids.mapNotNull { sid -> runCatching { workspace.api.session(sid) }.getOrNull() }
})

@Composable
fun ProjectScreen(id: String, name: String, onNavigate: (NavKey) -> Unit, onBack: () -> Unit) {
    val workspace = LocalWorkspace.current
    val vm = viewModel(key = "project-$id") { ProjectViewModel(workspace, id) }
    val state by vm.state.collectAsStateWithLifecycle()
    val coroutines = androidx.compose.runtime.rememberCoroutineScope()
    HermesScaffold(
        title = name,
        subtitle = "Project",
        onBack = onBack,
        actions = {
            com.ryderdavid.hermes.ui.components.TooltipIconButton(Icons.Rounded.Folder, "Project files", {
                coroutines.launch {
                    val folder = runCatching { workspace.projectFolder(id) }.getOrNull()
                    onNavigate(com.ryderdavid.hermes.ui.navigation.FilesRoute(path = folder))
                }
            })
            TooltipIconButton(Icons.Rounded.ViewKanban, "Board", { onNavigate(com.ryderdavid.hermes.ui.navigation.ProjectBoardRoute(id, name)) })
        },
        floatingActionButton = {
            HermesExtendedFab("New chat", Icons.Rounded.Add, { onNavigate(ChatRoute(projectId = id)) })
        },
    ) { padding ->
        LoadContent(state, vm::refresh, Modifier.padding(padding)) { sessions ->
            if (sessions.isEmpty()) {
                MessageState(
                    Icons.Rounded.ChatBubbleOutline,
                    "No chats in this project yet",
                    actionLabel = "Open board",
                    onAction = { onNavigate(com.ryderdavid.hermes.ui.navigation.ProjectBoardRoute(id, name)) },
                )
            } else {
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 104.dp)) {
                    item(key = "board") {
                        com.ryderdavid.hermes.ui.components.ListGroup(Modifier.padding(bottom = 8.dp)) {
                            item {
                                com.ryderdavid.hermes.ui.components.GroupRow(
                                    "Board",
                                    supporting = "Beads issues and epic runs",
                                    icon = Icons.Rounded.ViewKanban,
                                    trailing = { Icon(Icons.Rounded.ChevronRight, null) },
                                    onClick = { onNavigate(com.ryderdavid.hermes.ui.navigation.ProjectBoardRoute(id, name)) },
                                )
                            }
                        }
                    }
                    sessionGroups(sessions, onOpen = { onNavigate(ChatRoute(sessionId = it.id)) })
                }
            }
        }
    }
}
