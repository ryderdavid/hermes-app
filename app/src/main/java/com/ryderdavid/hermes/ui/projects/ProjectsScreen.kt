package com.ryderdavid.hermes.ui.projects

import com.ryderdavid.hermes.ui.components.HermesTextField
import com.ryderdavid.hermes.ui.components.belowHeader
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items as rowItems
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import com.ryderdavid.hermes.data.projects.MemoryProjectFavoriteStore
import com.ryderdavid.hermes.data.projects.ProjectFavorites
import com.ryderdavid.hermes.data.projects.ProjectSections
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import com.ryderdavid.hermes.ui.components.HeaderRefreshIndicator
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.window.core.layout.WindowSizeClass
import com.ryderdavid.hermes.data.kanban.KanbanColumn
import com.ryderdavid.hermes.data.kanban.KanbanLoad
import com.ryderdavid.hermes.data.kanban.ProjectBead
import com.ryderdavid.hermes.ui.boards.BeadDetailSheet
import com.ryderdavid.hermes.ui.boards.BoardSectionActions
import com.ryderdavid.hermes.ui.boards.InlineNote
import com.ryderdavid.hermes.ui.boards.WorkStage
import com.ryderdavid.hermes.ui.boards.ProjectBoardViewModel
import com.ryderdavid.hermes.ui.boards.SectionHeader
import com.ryderdavid.hermes.ui.boards.boardSection
import com.ryderdavid.hermes.ui.chats.SessionRow
import com.ryderdavid.hermes.ui.components.Load
import com.ryderdavid.hermes.ui.components.segmentShape
import com.ryderdavid.hermes.ui.navigation.ProjectBoardRoute
import com.ryderdavid.hermes.ui.navigation.KanbanCardRoute
import com.ryderdavid.hermes.ui.threads.rememberNow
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
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Unarchive
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.draw.clip
import com.ryderdavid.hermes.data.files.createProjectWithFolder
import com.ryderdavid.hermes.data.files.projectFolder
import kotlinx.coroutines.launch
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.rounded.Archive
import androidx.lifecycle.viewModelScope
import com.ryderdavid.hermes.core.network.friendlyMessage
import com.ryderdavid.hermes.data.projects.cleanupCandidates
import com.ryderdavid.hermes.data.projects.cleanupPrompt
import com.ryderdavid.hermes.data.projects.visibleProjectChats
import com.ryderdavid.hermes.ui.chats.showArchivedUndo
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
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
import com.ryderdavid.hermes.ui.components.FluentIcons
import com.ryderdavid.hermes.ui.components.HermesScaffold
import com.ryderdavid.hermes.ui.components.HermesExtendedFab
import com.ryderdavid.hermes.ui.components.LoadContent
import com.ryderdavid.hermes.ui.components.LoadViewModel
import com.ryderdavid.hermes.ui.components.MessageState
import com.ryderdavid.hermes.ui.navigation.ChatRoute
import com.ryderdavid.hermes.ui.navigation.ProjectRoute
import com.ryderdavid.hermes.ui.shell.ServerMenuButton
import com.ryderdavid.hermes.ui.util.LocalWorkspace
import com.ryderdavid.hermes.core.network.SocketState
import com.ryderdavid.hermes.ui.boards.BeadKindFilter
import com.ryderdavid.hermes.ui.boards.BoardReconnect
import com.ryderdavid.hermes.ui.components.ReconnectingNote
import com.ryderdavid.hermes.ui.components.ReconnectingState
import com.ryderdavid.hermes.ui.components.ReloadWhenReconnected
import com.ryderdavid.hermes.ui.components.reconnectingLabel

class ProjectsViewModel(val workspace: Workspace) : LoadViewModel<List<Project>?>({ workspace.projects() })

/** Server projects, as cards marked with a stable M3E shape per project. */
@Composable
fun ProjectsScreen(onNavigate: (NavKey) -> Unit) {
    val workspace = LocalWorkspace.current
    val vm = viewModel(key = "projects-${workspace.connection.id}") { ProjectsViewModel(workspace) }
    val state by vm.state.collectAsStateWithLifecycle()
    val socketState by workspace.socketState.collectAsStateWithLifecycle()
    ReloadWhenReconnected(socketState, loadFailed = state.error != null, reload = vm::refresh)
    var creating by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf<Project?>(null) }
    val supported = workspace.usesSocket && state.data != null
    // Archived projects stay folded until asked for (hermes-agent-bs1).
    var showArchived by rememberSaveable { mutableStateOf(false) }
    val favoriteStore = remember { ProjectFavorites.installed ?: MemoryProjectFavoriteStore() }
    val allFavorites by favoriteStore.favorites.collectAsStateWithLifecycle()
    val favoriteIds = allFavorites[workspace.connection.id].orEmpty()

    val hasFloatingBar = com.ryderdavid.hermes.ui.components.LocalHasFloatingBottomBar.current
    val registerNewProject = com.ryderdavid.hermes.ui.components.LocalNewProjectAction.current
    androidx.compose.runtime.LaunchedEffect(registerNewProject) {
        registerNewProject { creating = true }
    }
    HermesScaffold(
        title = "Projects",
        topLevel = true,
        leading = { com.ryderdavid.hermes.ui.components.TabHeaderIcon(FluentIcons.FolderFilled) },
        actions = { ServerMenuButton(onNavigate) },
        floatingActionButton = {
            if (supported && !hasFloatingBar) {
                HermesExtendedFab("New project", FluentIcons.FolderAddFilled, { creating = true })
            }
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
        if (state.data == null && (state.loading || state.error != null) && socketState != SocketState.Ready) {
            ReconnectingState(
                workspace.serverName,
                onTryNow = { workspace.reconnectNow("try now") },
                body = "Projects load as soon as the connection is back.",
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
                    contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp).belowHeader(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    val sections = ProjectSections.of(list, favoriteIds)
                    val actionsFor = { p: Project ->
                        ProjectActions(
                            favorite = p.id in favoriteIds,
                            onFavorite = { favoriteStore.toggle(workspace.connection.id, p.id) },
                            onArchive = { vm.mutate { workspace.archiveProject(p.id, restore = p.archived) } },
                            onRemove = { removing = p },
                        )
                    }
                    if (sections.favorites.isNotEmpty()) {
                        item(key = "favorites", span = { GridItemSpan(maxLineSpan) }) {
                            FavoritesRow(sections.favorites, actionsFor) { p -> onNavigate(ProjectRoute(p.id, p.name)) }
                        }
                    }
                    items(sections.active, key = { it.id }) { p -> ProjectCard(p, actionsFor(p)) { onNavigate(ProjectRoute(p.id, p.name)) } }
                    if (sections.archived.isNotEmpty()) {
                        item(key = "archived-head", span = { GridItemSpan(maxLineSpan) }) {
                            ArchivedHeader(sections.archived.size, showArchived) { showArchived = !showArchived }
                        }
                        if (showArchived) {
                            items(sections.archived, key = { it.id }) { p -> ProjectCard(p, actionsFor(p)) { onNavigate(ProjectRoute(p.id, p.name)) } }
                        }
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
    removing?.let { p ->
        AlertDialog(
            onDismissRequest = { removing = null },
            icon = { Icon(Icons.Rounded.FolderOff, null) },
            title = { Text("Remove ${p.name}?") },
            text = { Text("The project leaves this list. Its folder on the server and its chats are not deleted.") },
            confirmButton = {
                TextButton(onClick = {
                    removing = null
                    vm.mutate { workspace.deleteProject(p.id) }
                }) { Text("Remove") }
            },
            dismissButton = { TextButton(onClick = { removing = null }) { Text("Cancel") } },
        )
    }
}

private val projectShapes = listOf(
    MaterialShapes.Cookie9Sided, MaterialShapes.Clover4Leaf, MaterialShapes.Sunny, MaterialShapes.Flower,
    MaterialShapes.SoftBurst, MaterialShapes.Pill, MaterialShapes.Gem, MaterialShapes.Arch,
)

/** What a project's long-press and ⋮ menu can do. */
private class ProjectActions(val favorite: Boolean, val onFavorite: () -> Unit, val onArchive: () -> Unit, val onRemove: () -> Unit)

/** Label of the menu item that adds a project to Favorites or takes it out. */
internal fun favoriteActionLabel(favorite: Boolean) = if (favorite) "Remove from favorites" else "Add to favorites"

/** The Archived heading, which folds and unfolds the archived projects. */
internal fun archivedHeading(count: Int) = "Archived ($count)"

@Composable
private fun ProjectMenu(project: Project, actions: ProjectActions, expanded: Boolean, onDismiss: () -> Unit) {
    androidx.compose.material3.DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        if (!project.archived) {
            androidx.compose.material3.DropdownMenuItem(
                text = { Text(favoriteActionLabel(actions.favorite)) },
                leadingIcon = { Icon(if (actions.favorite) Icons.Rounded.StarOutline else Icons.Rounded.Star, null) },
                onClick = { onDismiss(); actions.onFavorite() },
            )
        }
        androidx.compose.material3.DropdownMenuItem(
            text = { Text(if (project.archived) "Restore" else "Archive") },
            leadingIcon = { Icon(if (project.archived) Icons.Rounded.Unarchive else Icons.Rounded.Archive, null) },
            onClick = { onDismiss(); actions.onArchive() },
        )
        androidx.compose.material3.DropdownMenuItem(
            text = { Text("Remove from list") },
            leadingIcon = { Icon(Icons.Rounded.Delete, null) },
            onClick = { onDismiss(); actions.onRemove() },
        )
    }
}

/** The project's initial in its stable M3E shape. */
@Composable
private fun ProjectAvatar(project: Project, size: androidx.compose.ui.unit.Dp) {
    val shape = projectShapes[(project.id.hashCode() and 0x7fffffff) % projectShapes.size]
    Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = shape.toShape(), modifier = Modifier.size(size)) {
        Box(contentAlignment = Alignment.Center) {
            Text(project.name.take(1).uppercase(), style = MaterialTheme.typography.titleLargeEmphasized, color = MaterialTheme.colorScheme.onSecondaryContainer)
        }
    }
}

/** Favorites: rounded square cards in a row, name below, like pinned chats in Google Messages. */
@Composable
private fun FavoritesRow(favorites: List<Project>, actionsFor: (Project) -> ProjectActions, onOpen: (Project) -> Unit) {
    Column {
        Text("Favorites", style = MaterialTheme.typography.labelLargeEmphasized, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 4.dp, bottom = 8.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            rowItems(favorites, key = { it.id }) { p -> FavoriteCard(p, actionsFor(p)) { onOpen(p) } }
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun FavoriteCard(project: Project, actions: ProjectActions, onClick: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(FAVORITE_CARD)) {
        Box {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                shape = MaterialTheme.shapes.extraLarge,
                modifier = Modifier
                    .size(FAVORITE_CARD)
                    .clip(MaterialTheme.shapes.extraLarge)
                    .combinedClickable(onClick = onClick, onLongClick = { menu = true }, onLongClickLabel = "Project actions"),
            ) {
                Box(contentAlignment = Alignment.Center) { ProjectAvatar(project, 56.dp) }
            }
            ProjectMenu(project, actions, menu) { menu = false }
        }
        Text(
            project.name,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}

private val FAVORITE_CARD = 104.dp

@Composable
private fun ArchivedHeader(count: Int, expanded: Boolean, onToggle: () -> Unit) {
    TextButton(onClick = onToggle, modifier = Modifier.padding(top = 4.dp)) {
        Text(archivedHeading(count), style = MaterialTheme.typography.labelLargeEmphasized)
        Spacer(Modifier.size(8.dp))
        Icon(if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, if (expanded) "Hide archived" else "Show archived", Modifier.size(18.dp))
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun ProjectCard(project: Project, actions: ProjectActions, onClick: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = MaterialTheme.shapes.extraLarge,
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.extraLarge)
            .combinedClickable(onClick = onClick, onLongClick = { menu = true }, onLongClickLabel = "Project actions"),
    ) {
        Column(Modifier.padding(start = 20.dp, top = 20.dp, end = 8.dp, bottom = 20.dp)) {
            androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.Top) {
                ProjectAvatar(project, 48.dp)
                Spacer(Modifier.weight(1f))
                Box {
                    TooltipIconButton(Icons.Rounded.MoreVert, "More for ${project.name}", { menu = true })
                    ProjectMenu(project, actions, menu) { menu = false }
                }
            }
            Spacer(Modifier.height(16.dp))
            Text(project.name, style = MaterialTheme.typography.titleMediumEmphasized, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(end = 12.dp))
            Text(
                project.description?.takeIf { it.isNotBlank() } ?: project.primaryPath ?: "No folder",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(end = 12.dp),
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
                HermesTextField(name, { name = it }, label = { Text("Name") }, singleLine = true)
                HermesTextField(description, { description = it }, label = { Text("Description (optional)") })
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

/** How many recently active sessions the project page reads (the gateway groups after the cut). */
private const val PROJECT_SESSION_WINDOW = 500

/**
 * A project's chats (spec: project-chat-cleanup): the project tree's list, plus on demand its
 * automated and archived chats from the dashboard, with archive, restore and Clean up.
 */
class ProjectViewModel(private val workspace: Workspace, private val id: String) : LoadViewModel<List<Session>>({
    workspace.projectSessions(id, PROJECT_SESSION_WINDOW)
}) {
    /** Chats archived here that the next reload has not dropped yet. */
    private val _gone = kotlinx.coroutines.flow.MutableStateFlow<Set<String>>(emptySet())
    val gone: kotlinx.coroutines.flow.StateFlow<Set<String>> = _gone
    private val _automated = kotlinx.coroutines.flow.MutableStateFlow<Load<List<Session>>?>(null)
    val automated: kotlinx.coroutines.flow.StateFlow<Load<List<Session>>?> = _automated
    private val _archived = kotlinx.coroutines.flow.MutableStateFlow<Load<List<Session>>?>(null)
    val archived: kotlinx.coroutines.flow.StateFlow<Load<List<Session>>?> = _archived
    private var path: String? = null
    private var pathKnown = false

    private suspend fun projectPath(): String? {
        if (!pathKnown) {
            path = runCatching { workspace.projects()?.firstOrNull { it.id == id }?.primaryPath }.getOrNull()
            pathKnown = true
        }
        return path
    }

    private fun loadInto(target: kotlinx.coroutines.flow.MutableStateFlow<Load<List<Session>>?>, archived: String, sources: Set<String>) {
        target.value = Load(target.value?.data, loading = target.value?.data == null, refreshing = target.value?.data != null)
        viewModelScope.launch {
            try {
                val p = projectPath()
                // No server-side cwd_prefix: chats the gateway assigned by project id often run in
                // another folder (the home folder), so membership is decided here.
                val rows = workspace.dashboard.sessionsWhere(archived, sources)
                target.value = Load(rows.filter { com.ryderdavid.hermes.data.projects.belongsToProject(it, id, p) }, loading = false)
            } catch (e: Throwable) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                target.value = Load(target.value?.data, loading = false, error = e.friendlyMessage())
            }
        }
    }

    fun loadAutomated() = loadInto(_automated, "exclude", com.ryderdavid.hermes.data.projects.AUTOMATED_SOURCES)
    fun loadArchived() = loadInto(_archived, "only", emptySet())

    /** Deletes [s] from the server (after the row's confirmation). */
    fun delete(s: Session) {
        _gone.value = _gone.value + s.id
        viewModelScope.launch {
            runCatching { workspace.api.delete(s.id) }.onFailure { _gone.value = _gone.value - s.id }
            _archived.value?.let { a -> _archived.value = a.copy(data = a.data?.filterNot { it.id == s.id }) }
        }
    }

    /** Archives [chats]; returns those the server took. */
    suspend fun archive(chats: List<Session>): List<Session> {
        _gone.value = _gone.value + chats.map { it.id }
        val done = chats.filter { s -> runCatching { workspace.api.setArchived(s.id, true) }.isSuccess }
        val failed = chats.map { it.id }.toSet() - done.map { it.id }.toSet()
        if (failed.isNotEmpty()) _gone.value = _gone.value - failed
        if (_archived.value != null) loadArchived()
        return done
    }

    /** Unarchives [chats] (Undo or Restore); returns how many the server took. */
    suspend fun restore(chats: List<Session>): Int {
        val ids = chats.map { it.id }.toSet()
        _archived.value?.let { a -> _archived.value = a.copy(data = a.data?.filterNot { it.id in ids }) }
        val ok = chats.count { s -> runCatching { workspace.api.setArchived(s.id, false) }.isSuccess }
        _gone.value = _gone.value - ids
        refresh()
        if (_automated.value != null) loadAutomated()
        if (_archived.value != null) loadArchived()
        return ok
    }
}

/** Chats the project page shows before "Show all". */
private const val CHATS_SHOWN = 4

/** What "Ask Hermes to set up a board" types into a new project chat. */
private const val SET_UP_BOARD_PROMPT = "Create a Kanban board for this project, scoped to it (its default folder is the project's folder), so its cards show on the project page."

/** A project: its chats, newest first, above its always-visible Kanban board (hc-81a). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProjectScreen(id: String, name: String, onNavigate: (NavKey) -> Unit, onBack: () -> Unit) {
    val workspace = LocalWorkspace.current
    val vm = viewModel(key = "project-$id") { ProjectViewModel(workspace, id) }
    val state by vm.state.collectAsStateWithLifecycle()
    val boardVm = viewModel(key = "board-$id") { ProjectBoardViewModel(workspace, id) }
    val controller = boardVm.controller
    val boardState by controller.state.collectAsStateWithLifecycle()
    val socketState by workspace.socketState.collectAsStateWithLifecycle()
    ReloadWhenReconnected(socketState, loadFailed = state.error != null, reload = vm::refresh)
    ReloadWhenReconnected(socketState, loadFailed = boardState.load == KanbanLoad.Failed || boardState.staleSince != null, reload = boardVm::refresh)
    val tryNow = remember(workspace) { { workspace.reconnectNow("try now") } }
    val chatsWaiting = socketState != SocketState.Ready && state.data == null
    val boardReconnect = if (socketState != SocketState.Ready) {
        // The chats note above carries "Try now" when both wait; only one action per page.
        BoardReconnect(workspace.serverName, if (chatsWaiting) null else tryNow)
    } else {
        null
    }
    var startedOnce by remember(id) { mutableStateOf(false) }
    LifecycleStartEffect(controller, vm) {
        controller.setVisible(true)
        if (startedOnce) vm.refresh() else startedOnce = true
        onStopOrDispose { controller.setVisible(false) }
    }
    val coroutines = rememberCoroutineScope()
    val now = rememberNow(true)
    val wide = currentWindowAdaptiveInfo().windowSizeClass.isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND)
    var showAllChats by rememberSaveable { mutableStateOf(false) }
    var beadKind by rememberSaveable { mutableStateOf(BeadKindFilter.Tickets) }
    var chosenStage by rememberSaveable { mutableStateOf<WorkStage?>(null) }
    var beadStack by remember { mutableStateOf<List<String>>(emptyList()) }
    var submittingBeadId by remember { mutableStateOf<String?>(null) }
    var openingChatBeadId by remember { mutableStateOf<String?>(null) }
    val snackbar = remember { androidx.compose.material3.SnackbarHostState() }
    // Chat list tidying (spec: project-chat-cleanup).
    var showAutomated by rememberSaveable { mutableStateOf(false) }
    var showArchived by rememberSaveable { mutableStateOf(false) }
    var overflow by remember { mutableStateOf(false) }
    var cleanupPreview by remember { mutableStateOf<List<Session>?>(null) }
    val gone by vm.gone.collectAsStateWithLifecycle()
    val automatedState by vm.automated.collectAsStateWithLifecycle()
    val archivedState by vm.archived.collectAsStateWithLifecycle()
    LaunchedEffect(showAutomated) { if (showAutomated) vm.loadAutomated() }
    LaunchedEffect(showArchived) { if (showArchived) vm.loadArchived() }
    val listed: List<Session>? = state.data?.let { base ->
        val extra = if (showAutomated) automatedState?.data.orEmpty() else emptyList()
        visibleProjectChats((base + extra).distinctBy { it.id }, showAutomated).filterNot { it.id in gone }
    }
    val archiveChats: (List<Session>, String) -> Unit = { chats, message ->
        coroutines.launch {
            val done = vm.archive(chats)
            when {
                done.isEmpty() -> snackbar.showSnackbar("Couldn't archive")
                snackbar.showArchivedUndo(message) -> vm.restore(done)
            }
        }
    }
    val restoreChat: (Session) -> Unit = { s ->
        coroutines.launch {
            val ok = vm.restore(listOf(s)) == 1
            snackbar.showSnackbar(if (ok) "Chat restored" else "Couldn't restore “${s.displayTitle}”")
        }
    }
    val openBoard = { onNavigate(ProjectBoardRoute(id, name)) }
    val beadChats = remember(workspace) { com.ryderdavid.hermes.data.chat.BeadChatResolver.forWorkspace(workspace) }
    // Reopen the chat already working on the bead; else a new chat with the prompt (work-in-chat-reopens-bead-chat).
    val workBeadInChat: (ProjectBead) -> Unit = { bead ->
        if (openingChatBeadId == null) {
            openingChatBeadId = bead.id
            coroutines.launch {
                val existing = try {
                    beadChats.resolve(bead.id)
                } finally {
                    openingChatBeadId = null
                }
                beadStack = emptyList()
                onNavigate(
                    if (existing != null) {
                        ChatRoute(sessionId = existing)
                    } else {
                        ChatRoute(projectId = id, prefill = "Work on bead ${bead.id}: ${bead.title}", beadId = bead.id)
                    },
                )
            }
        }
    }
    val runBeadInKanban: (ProjectBead) -> Unit = { bead ->
        if (submittingBeadId == null) {
            submittingBeadId = bead.id
            coroutines.launch {
                val res = boardVm.runBeadInKanban(bead.id)
                submittingBeadId = null
                res.onSuccess { sub ->
                    beadStack = emptyList()
                    // The bead is now queued: show it where it went. Wide windows already show Active as a lane.
                    if (!wide) chosenStage = WorkStage.Active
                    val msg = if (sub.count == 0 && sub.reused.isNotEmpty()) {
                        "${bead.id} already has a worker card"
                    } else if (sub.count == 1) {
                        "Queued ${bead.id} on ${sub.boardSlug}"
                    } else {
                        "Queued ${sub.count} linked tasks for ${bead.id} on ${sub.boardSlug}"
                    }
                    snackbar.showSnackbar(msg)
                }.onFailure { err ->
                    snackbar.showSnackbar(err.message ?: "Couldn't hand ${bead.id} to a worker")
                }
            }
        }
    }
    val actions = remember(controller, id, name) {
        BoardSectionActions(
            refresh = boardVm::refresh,
            selectBeadKind = { beadKind = it },
            selectStage = { chosenStage = it },
            openCard = { task -> controller.state.value.target?.let { onNavigate(KanbanCardRoute(task.board ?: it.slug, task.id, task.title)) } },
            watchLive = { task ->
                controller.state.value.target?.let { board ->
                    val sessionId = controller.state.value.worker(task.id)?.sessionId
                    onNavigate(com.ryderdavid.hermes.ui.navigation.KanbanWorkerThreadRoute(task.board ?: board.slug, task.id, task.title, sessionId))
                }
            },
            openBead = { bead -> beadStack = listOf(bead.id) },
            workBeadInChat = workBeadInChat,
            runBeadInKanban = runBeadInKanban,
            openFullBoard = openBoard,
            askToSetUpBoard = { onNavigate(ChatRoute(projectId = id, prefill = SET_UP_BOARD_PROMPT)) },
        )
    }

    HermesScaffold(
        title = name,
        subtitle = "Project",
        onBack = onBack,
        collapsible = false,
        snackbarHostState = snackbar,
        actions = {
            TooltipIconButton(FluentIcons.FolderRegular, "Project files", {
                coroutines.launch {
                    val folder = runCatching { workspace.projectFolder(id) }.getOrNull()
                    onNavigate(com.ryderdavid.hermes.ui.navigation.FilesRoute(path = folder))
                }
            })
            TooltipIconButton(Icons.Rounded.OpenInFull, "Full board", openBoard)
            Box {
                TooltipIconButton(Icons.Rounded.MoreVert, "More", { overflow = true })
                DropdownMenu(expanded = overflow, onDismissRequest = { overflow = false }) {
                    DropdownMenuItem(
                        text = { Text("Clean up") },
                        leadingIcon = { Icon(Icons.Rounded.CleaningServices, null) },
                        enabled = listed != null,
                        onClick = {
                            overflow = false
                            val activity = workspace.activity.value
                            cleanupPreview = cleanupCandidates(
                                listed.orEmpty(),
                                nowSeconds = System.currentTimeMillis() / 1000.0,
                                isRunning = { activity.isWorking(it.id) || activity.isWaiting(it.id) },
                            )
                        },
                    )
                }
            }
        },
        floatingActionButton = {
            if (!com.ryderdavid.hermes.ui.components.LocalHasFloatingBottomBar.current) {
                HermesExtendedFab("New chat", FluentIcons.ChatAddFilled, { onNavigate(ChatRoute(projectId = id)) })
            }
        },
    ) { padding ->
        val pull = rememberPullToRefreshState()
        val refreshing = state.refreshing || boardState.refreshing
        Box(Modifier.fillMaxSize().padding(padding)) {
            PullToRefreshBox(
                isRefreshing = refreshing,
                onRefresh = { vm.refresh(); boardVm.refresh() },
                state = pull,
                modifier = Modifier.fillMaxSize(),
                indicator = { HeaderRefreshIndicator(pull, refreshing) },
            ) {
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp).belowHeader()) {
                    chatsSection(
                        state,
                        listed,
                        showAllChats,
                        { showAllChats = !showAllChats },
                        vm::refresh,
                        reconnecting = if (chatsWaiting) workspace.serverName to tryNow else null,
                        filters = ChatListFilters(
                            showAutomated = showAutomated,
                            onToggleAutomated = { showAutomated = !showAutomated; if (showAutomated) showArchived = false },
                            automatedLoading = showAutomated && automatedState?.loading == true,
                            showArchived = showArchived,
                            onToggleArchived = { showArchived = !showArchived; if (showArchived) showAutomated = false },
                            archived = archivedState,
                            onRetryArchived = vm::loadArchived,
                        ),
                        onArchive = { archiveChats(listOf(it), "Chat archived") },
                        onRestore = restoreChat,
                        onDelete = vm::delete,
                    ) { onNavigate(ChatRoute(sessionId = it.id)) }
                    boardSection(
                        state = boardState,
                        beadKind = beadKind,
                        stage = chosenStage,
                        wide = wide,
                        now = now,
                        actions = actions,
                        submittingBeadId = submittingBeadId,
                        openingChatBeadId = openingChatBeadId,
                        reconnect = boardReconnect,
                    )
                }
            }
        }
    }

    cleanupPreview?.let { picked ->
        AlertDialog(
            onDismissRequest = { cleanupPreview = null },
            icon = { Icon(Icons.Rounded.CleaningServices, null) },
            title = { Text("Clean up chats") },
            text = {
                Text(
                    if (picked.isEmpty()) {
                        "No chats here have been idle more than ${com.ryderdavid.hermes.data.projects.CLEANUP_IDLE_DAYS} days."
                    } else {
                        cleanupPrompt(picked.size) + "\n\nPinned and running chats are skipped. Archived chats stay under Archived and can be restored."
                    },
                )
            },
            confirmButton = {
                if (picked.isEmpty()) {
                    TextButton(onClick = { cleanupPreview = null }) { Text("OK") }
                } else {
                    TextButton(onClick = {
                        cleanupPreview = null
                        archiveChats(picked, if (picked.size == 1) "Archived 1 chat" else "Archived ${picked.size} chats")
                    }) { Text("Archive ${picked.size}") }
                }
            },
            dismissButton = if (picked.isEmpty()) null else { { TextButton(onClick = { cleanupPreview = null }) { Text("Cancel") } } },
        )
    }

    if (beadStack.isNotEmpty()) {
        BeadDetailSheet(
            beadStack = beadStack,
            allBeads = boardState.projectBeads,
            loadDetail = boardVm::loadBeadDetail,
            submittingBeadId = submittingBeadId,
            openingChatBeadId = openingChatBeadId,
            onNavigateBead = { nextId -> if (beadStack.lastOrNull() != nextId) beadStack = beadStack + nextId },
            onBackBead = { if (beadStack.size > 1) beadStack = beadStack.dropLast(1) },
            onDismiss = { beadStack = emptyList() },
            onWorkInChat = workBeadInChat,
            onRunInKanban = runBeadInKanban,
        )
    }
}

/** The chip row above a project's chats: Show automated, Archived. */
private class ChatListFilters(
    val showAutomated: Boolean,
    val onToggleAutomated: () -> Unit,
    val automatedLoading: Boolean,
    val showArchived: Boolean,
    val onToggleArchived: () -> Unit,
    val archived: Load<List<Session>>?,
    val onRetryArchived: () -> Unit,
)

private fun LazyListScope.chatsSection(
    state: Load<List<Session>>,
    listed: List<Session>?,
    showAll: Boolean,
    onToggleAll: () -> Unit,
    onRetry: () -> Unit,
    reconnecting: Pair<String, () -> Unit>?,
    filters: ChatListFilters,
    onArchive: (Session) -> Unit,
    onRestore: (Session) -> Unit,
    onDelete: (Session) -> Unit,
    onOpen: (Session) -> Unit,
) {
    val sessions = if (filters.showArchived) filters.archived?.data else listed
    val subtitle = sessions?.let {
        val noun = if (filters.showArchived) "archived" else "in this project"
        if (it.size == 1) "1 $noun" else "${it.size} $noun"
    }
    item(key = "chats-head", contentType = "header") { SectionHeader("Chats", subtitle) }
    if (state.data != null) {
        item(key = "chats-filters", contentType = "filters") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 8.dp)) {
                FilterChip(
                    selected = filters.showAutomated,
                    onClick = filters.onToggleAutomated,
                    label = { Text("Show automated") },
                    trailingIcon = if (filters.automatedLoading) { { LoadingIndicator(Modifier.size(16.dp)) } } else null,
                )
                FilterChip(
                    selected = filters.showArchived,
                    onClick = filters.onToggleArchived,
                    label = { Text("Archived") },
                    leadingIcon = { Icon(Icons.Rounded.Archive, null, Modifier.size(18.dp)) },
                )
            }
        }
    }
    val archivedMode = filters.showArchived
    when {
        sessions == null && !archivedMode && reconnecting != null -> item(key = "chats-reconnecting") {
            ReconnectingNote(reconnectingLabel(reconnecting.first), onTryNow = reconnecting.second)
        }
        sessions == null && !archivedMode && state.error != null -> item(key = "chats-note") {
            InlineNote(Icons.Rounded.CloudOff, "Couldn't load this project's chats.", detail = state.error, isError = true, actionLabel = "Try again", onAction = onRetry)
        }
        sessions == null && archivedMode && filters.archived?.error != null -> item(key = "chats-note") {
            InlineNote(Icons.Rounded.CloudOff, "Couldn't load archived chats.", detail = filters.archived.error, isError = true, actionLabel = "Try again", onAction = filters.onRetryArchived)
        }
        sessions == null -> item(key = "chats-loading") {
            Box(Modifier.fillMaxWidth().padding(vertical = 24.dp), contentAlignment = Alignment.Center) { LoadingIndicator(Modifier.size(40.dp)) }
        }
        sessions.isEmpty() -> item(key = "chats-note") {
            if (archivedMode) {
                InlineNote(Icons.Rounded.Archive, "No archived chats in this project.")
            } else {
                InlineNote(FluentIcons.ChatRegular, "No chats in this project yet. Start one and it lands here, above the board.")
            }
        }
        else -> {
            val sorted = sessions.sortedWith(compareByDescending<Session> { it.pinned }.thenByDescending { it.sortTime })
            val shown = if (showAll) sorted else sorted.take(CHATS_SHOWN)
            itemsIndexed(shown, key = { _, s -> "chat-${s.id}" }, contentType = { _, _ -> "chat" }) { index, s ->
                SessionRow(
                    s, segmentShape(index, shown.size), onOpen, null, onDelete, Modifier.padding(bottom = 2.dp).animateItem(),
                    onArchive = if (archivedMode) null else onArchive,
                    onRestore = if (archivedMode) onRestore else null,
                )
            }
            if (sorted.size > CHATS_SHOWN) {
                item(key = "chats-more") {
                    TextButton(onClick = onToggleAll, modifier = Modifier.padding(top = 4.dp)) {
                        Text(if (showAll) "Show fewer" else "Show all ${sorted.size} chats")
                        Spacer(Modifier.size(8.dp))
                        Icon(if (showAll) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null, Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}
