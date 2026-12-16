package com.ryderdavid.hermes.ui.boards

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import com.ryderdavid.hermes.ui.components.aboveBottomChrome
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SyncProblem
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavKey
import androidx.window.core.layout.WindowSizeClass
import com.ryderdavid.hermes.core.network.friendlyMessage
import com.ryderdavid.hermes.data.kanban.KanbanBoardController
import com.ryderdavid.hermes.data.kanban.KanbanBoardState
import com.ryderdavid.hermes.data.kanban.KanbanLoad
import com.ryderdavid.hermes.data.kanban.KanbanServices
import com.ryderdavid.hermes.data.kanban.KanbanTask
import com.ryderdavid.hermes.data.kanban.ProjectKanbanBoard
import com.ryderdavid.hermes.data.workspace.Workspace
import com.ryderdavid.hermes.ui.components.HermesScaffold
import com.ryderdavid.hermes.ui.components.HermesTextField
import com.ryderdavid.hermes.ui.components.LoadingState
import com.ryderdavid.hermes.ui.components.MessageState
import com.ryderdavid.hermes.ui.components.TooltipIconButton
import com.ryderdavid.hermes.ui.components.belowHeader
import com.ryderdavid.hermes.ui.navigation.KanbanCardRoute
import com.ryderdavid.hermes.ui.threads.rememberNow
import com.ryderdavid.hermes.ui.util.LocalWorkspace
import com.ryderdavid.hermes.ui.theme.LocalHermesColors
import kotlinx.coroutines.launch

/**
 * A project's Kanban board (stock Kanban plugin, dashboard REST and its events stream). Shared
 * by the project page's board section and the full board: both key it `board-<project id>`.
 */
class ProjectBoardViewModel(workspace: Workspace, projectId: String) : ViewModel() {
    private val services = KanbanServices.of(workspace)

    /** The project's folder, found with its board; worker cards run there. */
    @Volatile private var folder: String? = null

    val controller = KanbanBoardController(
        source = services.source,
        beads = services.beads,
        events = services.events,
        resolve = {
            val found = runCatching { workspace.projects()?.firstOrNull { it.id == projectId }?.primaryPath }.getOrNull()
            folder = found
            ProjectKanbanBoard.target(projectId, found, services.source.boards())
        },
        scope = viewModelScope,
    )

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch { controller.refresh() }
    }

    /** Puts a new card on this project's board; null on success, else what went wrong. */
    suspend fun createCard(title: String, body: String): String? {
        val board = controller.state.value.target?.slug ?: return "This project has no board yet."
        return try {
            services.source.createTask(
                board, title.trim(), body.trim().ifBlank { null },
                assignee = com.ryderdavid.hermes.data.kanban.WorkerCards.ASSIGNEE,
                skills = listOf(com.ryderdavid.hermes.data.kanban.WorkerCards.SKILL),
                workspaceKind = com.ryderdavid.hermes.data.kanban.WorkerCards.workspaceKind(folder),
                workspacePath = com.ryderdavid.hermes.data.kanban.WorkerCards.workspacePath(folder),
            )
            controller.refresh()
            null
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            e.friendlyMessage()
        }
    }

    /** Submits a bead and its dependencies/children in topological order as linked Kanban tasks. */
    suspend fun runBeadInKanban(beadId: String): Result<com.ryderdavid.hermes.data.kanban.BeadKanbanSubmission> {
        val board = controller.state.value.target?.slug
            ?: return Result.failure(IllegalStateException("This project has no Kanban board yet."))
        val allBeads = controller.state.value.projectBeads
        val plan = com.ryderdavid.hermes.data.kanban.BeadDagPlanner.plan(beadId, allBeads)
        if (plan.ordered.isEmpty()) {
            return Result.failure(IllegalStateException("Bead $beadId was not found."))
        }
        return try {
            val submission = com.ryderdavid.hermes.data.kanban.BeadDagPlanner.submit(
                source = services.source,
                boardSlug = board,
                plan = plan,
                folder = folder,
                existing = com.ryderdavid.hermes.data.kanban.WorkerCards.openCardsByBead(controller.state.value.tasks),
            )
            controller.refresh()
            Result.success(submission)
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            Result.failure(e)
        }
    }

    /** Loads live bead detail (description, dependencies, comments) from beads-bridge. */
    suspend fun loadBeadDetail(beadId: String): com.ryderdavid.hermes.data.kanban.ProjectBead? =
        runCatching { services.beads.beadDetail(beadId) }.getOrNull()

    override fun onCleared() {
        controller.close()
    }
}

@Composable
fun ProjectBoardScreen(projectId: String, projectName: String, onNavigate: (NavKey) -> Unit, onBack: () -> Unit) {
    val workspace = LocalWorkspace.current
    val vm = viewModel(key = "board-$projectId") { ProjectBoardViewModel(workspace, projectId) }
    val controller = vm.controller
    val state by controller.state.collectAsStateWithLifecycle()
    LifecycleStartEffect(controller) {
        controller.setVisible(true)
        onStopOrDispose { controller.setVisible(false) }
    }
    val now = rememberNow(state.runningCount > 0)
    val subtitle = listOfNotNull(projectName, boardSubtitle(state, now)).joinToString(" · ")
    val openCard: (KanbanTask) -> Unit = { task -> state.target?.let { onNavigate(KanbanCardRoute(task.board ?: it.slug, task.id, task.title)) } }
    val watchLive: (KanbanTask) -> Unit = { task ->
        state.target?.let { board ->
            onNavigate(
                com.ryderdavid.hermes.ui.navigation.KanbanWorkerThreadRoute(
                    board = task.board ?: board.slug,
                    taskId = task.id,
                    title = task.title,
                    sessionId = state.worker(task.id)?.sessionId,
                ),
            )
        }
    }
    var creating by remember { mutableStateOf(false) }

    HermesScaffold(
        title = "Board",
        subtitle = subtitle,
        onBack = onBack,
        collapsible = false,
        actions = {
            if (state.load == KanbanLoad.Ready) TooltipIconButton(Icons.Rounded.Add, "New card", { creating = true })
            TooltipIconButton(Icons.Rounded.Refresh, "Refresh board", vm::refresh)
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).belowHeader()) {
            when (state.load) {
                KanbanLoad.Loading -> LoadingState()
                KanbanLoad.Unavailable -> MessageState(
                    Icons.Rounded.CloudOff,
                    "No Kanban on this Hermes",
                    body = "Turn on the Kanban plugin in Hermes to see this project's cards here.",
                )
                KanbanLoad.NoBoard -> MessageState(
                    Icons.Rounded.Inventory2,
                    "No Kanban board for this project",
                    body = "Scope a Kanban board to this project, or give one this project's folder, and its cards show here.",
                )
                KanbanLoad.Failed -> MessageState(
                    Icons.Rounded.ErrorOutline,
                    "Couldn't read the board",
                    body = state.error,
                    actionLabel = "Retry",
                    onAction = vm::refresh,
                    isError = true,
                )
                KanbanLoad.Ready -> ReadyBoard(state, now, vm::refresh, openCard, watchLive)
            }
        }
    }
    if (creating) {
        NewCardDialog(onDismiss = { creating = false }, create = vm::createCard)
    }
}

@Composable
private fun NewCardDialog(onDismiss: () -> Unit, create: suspend (String, String) -> String?) {
    var title by rememberSaveable { mutableStateOf("") }
    var body by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("New card") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                HermesTextField(title, { title = it }, label = { Text("Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                HermesTextField(body, { body = it }, label = { Text("What to do (optional)") }, minLines = 3, modifier = Modifier.fillMaxWidth())
                Text("The board's dispatcher gives it to a worker when one is free.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(
                enabled = title.isNotBlank() && !busy,
                onClick = {
                    busy = true
                    scope.launch {
                        val failure = create(title, body)
                        busy = false
                        if (failure == null) onDismiss() else error = "Couldn't create the card: $failure"
                    }
                },
            ) { Text("Create") }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("Cancel") } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReadyBoard(state: KanbanBoardState, now: Long, onRefresh: () -> Unit, openCard: (KanbanTask) -> Unit, watchLive: (KanbanTask) -> Unit) {
    val wide = currentWindowAdaptiveInfo().windowSizeClass.isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND)
    val pull = rememberPullToRefreshState()
    PullToRefreshBox(
        isRefreshing = state.refreshing,
        onRefresh = onRefresh,
        state = pull,
        modifier = Modifier.fillMaxSize(),
        indicator = { PullToRefreshDefaults.LoadingIndicator(state = pull, isRefreshing = state.refreshing, modifier = Modifier.align(Alignment.TopCenter)) },
    ) {
        Column(Modifier.fillMaxSize()) {
            StaleBanner(state, now, Modifier.padding(horizontal = 16.dp))
            if (wide) BoardLanes(state, now, openCard, watchLive) else BoardTabs(state, now, openCard, watchLive)
        }
    }
}

@Composable
private fun StaleBanner(state: KanbanBoardState, now: Long, modifier: Modifier) {
    val readAt = state.readAt
    if (state.staleSince == null || readAt == null) return
    Surface(shape = MaterialTheme.shapes.large, color = LocalHermesColors.current.warningContainer, contentColor = LocalHermesColors.current.onWarningContainer, modifier = modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.SyncProblem, null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            Text("Board from ${((now - readAt) / 60_000).coerceAtLeast(0)} min ago · reconnecting", style = MaterialTheme.typography.labelLarge)
        }
    }
}

/** Wide windows: one lane per column, scrolling sideways; each lane scrolls on its own. */
@Composable
private fun BoardLanes(state: KanbanBoardState, now: Long, openCard: (KanbanTask) -> Unit, watchLive: (KanbanTask) -> Unit) {
    LazyRow(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(BoardColumnOrder, key = { it.name }) { column ->
            val cards = state.cards(column)
            Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.width(312.dp).fillMaxHeight()) {
                Column {
                    Row(Modifier.padding(start = 20.dp, end = 16.dp, top = 16.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(columnLabel(column), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        CountBadge(cards.size)
                    }
                    ColumnList(state, cards, now, openCard, watchLive, PaddingValues(start = 12.dp, end = 12.dp).aboveBottomChrome())
                }
            }
        }
    }
}

/** Phones: a tab per column with its count; swipe or tap to switch. */
@Composable
private fun BoardTabs(state: KanbanBoardState, now: Long, openCard: (KanbanTask) -> Unit, watchLive: (KanbanTask) -> Unit) {
    val initial = BoardColumnOrder.indexOfFirst { state.cards(it).isNotEmpty() }.coerceAtLeast(0)
    val pager = rememberPagerState(initialPage = initial) { BoardColumnOrder.size }
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxSize()) {
        PrimaryScrollableTabRow(selectedTabIndex = pager.currentPage, edgePadding = 16.dp, containerColor = MaterialTheme.colorScheme.surface) {
            BoardColumnOrder.forEachIndexed { i, column ->
                Tab(
                    selected = pager.currentPage == i,
                    onClick = { scope.launch { pager.animateScrollToPage(i) } },
                    text = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(columnLabel(column), maxLines = 1)
                            Spacer(Modifier.width(8.dp))
                            CountBadge(state.cards(column).size)
                        }
                    },
                )
            }
        }
        HorizontalPager(pager, Modifier.fillMaxSize(), key = { BoardColumnOrder[it].name }) { page ->
            ColumnList(state, state.cards(BoardColumnOrder[page]), now, openCard, watchLive, PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp).aboveBottomChrome())
        }
    }
}

@Composable
private fun ColumnList(state: KanbanBoardState, cards: List<KanbanTask>, now: Long, openCard: (KanbanTask) -> Unit, watchLive: (KanbanTask) -> Unit, padding: PaddingValues) {
    if (cards.isEmpty()) {
        Box(Modifier.fillMaxWidth().padding(padding).padding(vertical = 24.dp), contentAlignment = Alignment.Center) {
            Text("Nothing here", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = padding, verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        items(cards, key = { it.id }) { task ->
            KanbanCardTile(
                task,
                state.worker(task.id),
                state.bead(task.id),
                now,
                onClick = { openCard(task) },
                onWatchLive = if (task.running) ({ watchLive(task) }) else null,
                modifier = Modifier.widthIn(max = 640.dp).animateItem(),
            )
        }
    }
}
