package com.ryderdavid.hermes.ui.boards

import com.ryderdavid.hermes.ui.theme.LocalHermesColors
import com.ryderdavid.hermes.ui.components.belowHeader
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SyncProblem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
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
import com.ryderdavid.hermes.data.boards.BeadRow
import com.ryderdavid.hermes.data.boards.BoardColumn
import com.ryderdavid.hermes.data.boards.BoardLoad
import com.ryderdavid.hermes.data.boards.BoardState
import com.ryderdavid.hermes.data.boards.ProjectBoardClient
import com.ryderdavid.hermes.data.boards.ProjectBoardController
import com.ryderdavid.hermes.data.workspace.Workspace
import com.ryderdavid.hermes.ui.components.HermesScaffold
import com.ryderdavid.hermes.ui.components.LoadingState
import com.ryderdavid.hermes.ui.components.MessageState
import com.ryderdavid.hermes.ui.components.ReconnectingState
import com.ryderdavid.hermes.ui.components.ReloadWhenReconnected
import com.ryderdavid.hermes.core.network.SocketState
import com.ryderdavid.hermes.ui.components.TooltipIconButton
import com.ryderdavid.hermes.ui.navigation.ProjectIssueRoute
import com.ryderdavid.hermes.ui.threads.rememberNow
import com.ryderdavid.hermes.ui.util.LocalWorkspace
import kotlinx.coroutines.launch

class ProjectBoardViewModel(workspace: Workspace, projectId: String) : ViewModel() {
    /** Null without the desktop gateway socket: boards live only there. */
    val controller: ProjectBoardController? = workspace.socket?.let { ProjectBoardController(ProjectBoardClient(it), projectId, viewModelScope) }

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch { controller?.refresh() }
    }

    override fun onCleared() {
        controller?.close()
    }
}

@Composable
fun ProjectBoardScreen(projectId: String, projectName: String, onNavigate: (NavKey) -> Unit, onBack: () -> Unit) {
    val workspace = LocalWorkspace.current
    val vm = viewModel(key = "board-$projectId") { ProjectBoardViewModel(workspace, projectId) }
    val controller = vm.controller
    if (controller == null) {
        HermesScaffold(title = "Board", subtitle = projectName, onBack = onBack) { padding ->
            MessageState(Icons.Rounded.CloudOff, "Not available on this connection", body = "Project boards need the Hermes desktop gateway.", modifier = Modifier.padding(padding))
        }
        return
    }
    val state by controller.state.collectAsStateWithLifecycle()
    val socketState by workspace.socketState.collectAsStateWithLifecycle()
    ReloadWhenReconnected(socketState, loadFailed = state.load == BoardLoad.Failed || state.staleSince != null, reload = vm::refresh)
    LifecycleStartEffect(controller) {
        controller.setVisible(true)
        onStopOrDispose { controller.setVisible(false) }
    }
    val now = rememberNow(true)
    val open = state.board?.issues?.count { it.column != BoardColumn.Done }
    val subtitle = listOfNotNull(projectName, open?.let { "$it open" }, updatedLabel(state.readAt, now)).joinToString(" · ")
    val openIssue: (BeadRow) -> Unit = { row -> onNavigate(ProjectIssueRoute(projectId, row.id, row.title)) }

    HermesScaffold(
        title = "Board",
        subtitle = subtitle,
        onBack = onBack,
        collapsible = false,
        actions = { TooltipIconButton(Icons.Rounded.Refresh, "Refresh board", vm::refresh) },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).belowHeader()) {
            val waiting = socketState != SocketState.Ready && (state.load == BoardLoad.Loading || state.load == BoardLoad.Failed)
            if (waiting) {
                ReconnectingState(workspace.serverName, onTryNow = { workspace.reconnectNow("try now") }, body = "The board loads as soon as the connection is back.")
                return@Box
            }
            when (state.load) {
                BoardLoad.Loading -> LoadingState()
                BoardLoad.Unsupported -> MessageState(
                    Icons.Rounded.CloudOff,
                    "Not available on this Hermes yet",
                    body = "This Hermes can't read project boards. Update Hermes to see this project's issues here.",
                )
                BoardLoad.NoBeads -> MessageState(
                    Icons.Rounded.Inventory2,
                    "No Beads in this project",
                    body = "This project's folder has no .beads folder. Ask Hermes to set one up, or open another project.",
                )
                BoardLoad.Failed -> MessageState(
                    Icons.Rounded.ErrorOutline,
                    "Couldn't read the board",
                    body = state.error,
                    actionLabel = "Retry",
                    onAction = vm::refresh,
                    isError = true,
                )
                BoardLoad.Ready -> ReadyBoard(state, now, controller, vm::refresh, openIssue)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReadyBoard(state: BoardState, now: Long, controller: ProjectBoardController, onRefresh: () -> Unit, openIssue: (BeadRow) -> Unit) {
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
            BoardBanners(state, now, Modifier.padding(horizontal = 16.dp))
            if (state.live.runs.isNotEmpty()) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(state.live.runs, key = { it.runId }) { run ->
                        val epic = state.board?.issues?.firstOrNull { it.id == run.epicId }?.title
                        RunStrip(
                            run,
                            epic,
                            filtered = state.runFilter == run.runId,
                            onToggle = { controller.setRunFilter(if (state.runFilter == run.runId) null else run.runId) },
                            modifier = Modifier.widthIn(min = 280.dp, max = 420.dp),
                        )
                    }
                }
            }
            if (wide) BoardLanes(state, openIssue) else BoardTabs(state, openIssue)
        }
    }
}

@Composable
private fun BoardBanners(state: BoardState, now: Long, modifier: Modifier) {
    val stale = state.staleSince
    val readAt = state.readAt
    if (stale != null && readAt != null) {
        Surface(shape = MaterialTheme.shapes.large, color = LocalHermesColors.current.warningContainer, contentColor = LocalHermesColors.current.onWarningContainer, modifier = modifier.fillMaxWidth().padding(vertical = 4.dp)) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.SyncProblem, null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Text("Board from ${((now - readAt) / 60_000).coerceAtLeast(0)} min ago · reconnecting", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
    if (state.board?.truncated == true) {
        Text("Showing the first 500 open issues", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier.padding(vertical = 4.dp))
    }
}

private fun doneFooter(state: BoardState, column: BoardColumn, shown: Int): String? {
    val total = state.board?.doneTotal ?: return null
    return if (column == BoardColumn.Done && total > shown) "Showing the newest $shown of $total" else null
}

/** Wide windows: one lane per column, scrolling sideways; each lane scrolls on its own. */
@Composable
private fun BoardLanes(state: BoardState, openIssue: (BeadRow) -> Unit) {
    LazyRow(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(BoardColumnOrder, key = { it.name }) { column ->
            val rows = state.issues(column)
            Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.width(312.dp).fillMaxHeight()) {
                Column {
                    Row(Modifier.padding(start = 20.dp, end = 16.dp, top = 16.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(columnLabel(column), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        CountBadge(rows.size)
                    }
                    ColumnList(state, column, rows, openIssue, PaddingValues(start = 12.dp, end = 12.dp, bottom = 12.dp))
                }
            }
        }
    }
}

/** Phones: a tab per column with its count; swipe or tap to switch. */
@Composable
private fun BoardTabs(state: BoardState, openIssue: (BeadRow) -> Unit) {
    val initial = BoardColumnOrder.indexOfFirst { state.issues(it).isNotEmpty() }.coerceAtLeast(0)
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
                            CountBadge(state.issues(column).size)
                        }
                    },
                )
            }
        }
        HorizontalPager(pager, Modifier.fillMaxSize(), key = { BoardColumnOrder[it].name }) { page ->
            val column = BoardColumnOrder[page]
            ColumnList(state, column, state.issues(column), openIssue, PaddingValues(16.dp))
        }
    }
}

@Composable
private fun ColumnList(state: BoardState, column: BoardColumn, rows: List<BeadRow>, openIssue: (BeadRow) -> Unit, padding: PaddingValues) {
    if (rows.isEmpty()) {
        Box(Modifier.fillMaxWidth().padding(padding).padding(vertical = 24.dp), contentAlignment = Alignment.Center) {
            Text("Nothing here", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = padding, verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        items(rows, key = { it.id }) { row ->
            IssueCard(row, state.cardFor(row.id), onClick = { openIssue(row) }, modifier = Modifier.widthIn(max = 640.dp).animateItem())
        }
        doneFooter(state, column, rows.size)?.let { footer ->
            item(key = "footer") {
                Text(footer, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(8.dp))
            }
        }
    }
}
