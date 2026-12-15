package com.ryderdavid.hermes.ui.chats

import com.ryderdavid.hermes.ui.components.belowHeader
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.text.font.FontWeight
import com.ryderdavid.hermes.ui.theme.LocalHermesColors
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Unarchive
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Workspaces
import com.ryderdavid.hermes.data.spaces.withoutExcludedSources
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavKey
import com.ryderdavid.hermes.core.model.Session
import com.ryderdavid.hermes.core.network.friendlyMessage
import com.ryderdavid.hermes.data.workspace.Workspace
import com.ryderdavid.hermes.ui.chat.RenameDialog
import com.ryderdavid.hermes.ui.components.FluentIcons
import com.ryderdavid.hermes.ui.components.HermesScaffold
import com.ryderdavid.hermes.ui.components.Load
import com.ryderdavid.hermes.ui.components.LoadContent
import com.ryderdavid.hermes.ui.components.MessageState
import com.ryderdavid.hermes.ui.components.TooltipIconButton
import com.ryderdavid.hermes.ui.components.segmentShape
import com.ryderdavid.hermes.ui.navigation.ChatRoute
import com.ryderdavid.hermes.ui.navigation.SearchRoute
import com.ryderdavid.hermes.ui.shell.ServerMenuButton
import com.ryderdavid.hermes.ui.util.LocalWorkspace
import com.ryderdavid.hermes.ui.util.dayBucket
import com.ryderdavid.hermes.ui.util.relativeTime
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class ChatsViewModel(private val workspace: Workspace) : ViewModel() {
    private val _state = MutableStateFlow(Load<List<Session>>())
    val state: StateFlow<Load<List<Session>>> = _state.asStateFlow()
    private var hasMore = true
    private var loadingMore = false
    val canLoadMore get() = hasMore

    init { refresh() }

    fun refresh() {
        _state.update { it.copy(loading = it.data == null, refreshing = it.data != null, error = null) }
        viewModelScope.launch {
            try {
                val page = workspace.api.sessions(offset = 0, limit = 50)
                hasMore = page.hasMore
                _state.value = Load(page.sessions, loading = false)
            } catch (e: Throwable) {
                _state.update { it.copy(loading = false, refreshing = false, error = e.friendlyMessage()) }
            }
        }
    }

    fun loadMore() {
        if (!hasMore || loadingMore) return
        val current = _state.value.data ?: return
        loadingMore = true
        viewModelScope.launch {
            try {
                val page = workspace.api.sessions(offset = current.size, limit = 50)
                hasMore = page.hasMore && page.sessions.isNotEmpty()
                _state.update { s -> s.copy(data = (s.data.orEmpty() + page.sessions).distinctBy { it.id }) }
            } catch (_: Throwable) {
                hasMore = false
            } finally {
                loadingMore = false
            }
        }
    }

    fun rename(s: Session, title: String) {
        _state.update { st -> st.copy(data = st.data?.map { if (it.id == s.id) it.copy(title = title) else it }) }
        viewModelScope.launch {
            runCatching { workspace.api.rename(s.id, title) }.onFailure { e -> _state.update { it.copy(error = e.friendlyMessage()) } }
        }
    }

    fun delete(s: Session) {
        _state.update { st -> st.copy(data = st.data?.filterNot { it.id == s.id }) }
        viewModelScope.launch {
            runCatching { workspace.api.delete(s.id) }.onFailure { e -> _state.update { it.copy(error = e.friendlyMessage()) }; refresh() }
        }
    }

    /** Archives [s] at once (it leaves the list); false when the server refused. */
    suspend fun archive(s: Session): Boolean {
        _state.update { st -> st.copy(data = st.data?.filterNot { it.id == s.id }) }
        return runCatching { workspace.api.setArchived(s.id, true) }.onFailure { refresh() }.isSuccess
    }

    /** Undo of [archive]: unarchives [s] and puts it back. */
    fun unarchive(s: Session) {
        _state.update { st -> st.copy(data = st.data?.let { (it + s.copy(archived = false)).distinctBy { x -> x.id } }) }
        viewModelScope.launch {
            runCatching { workspace.api.setArchived(s.id, false) }.onFailure { e -> _state.update { it.copy(error = e.friendlyMessage()) }; refresh() }
        }
    }
}

private enum class ChatFilter(val label: String) { All("All"), Active("Active"), Pinned("Pinned") }

@Composable
fun ChatsScreen(onNavigate: (NavKey) -> Unit) {
    val workspace = LocalWorkspace.current
    val vm = viewModel(key = "chats-${workspace.connection.id}") { ChatsViewModel(workspace) }
    val state by vm.state.collectAsStateWithLifecycle()
    var filter by rememberSaveable { mutableStateOf(ChatFilter.All) }
    val spaceStore = com.ryderdavid.hermes.ui.spaces.rememberSpaceStore()
    val spaces by spaceStore.state.collectAsStateWithLifecycle(com.ryderdavid.hermes.data.spaces.ChatSpaceState())
    val spaceScope by spaceStore.scope.collectAsStateWithLifecycle()
    val sourcesPref = com.ryderdavid.hermes.data.spaces.SessionSourcesPreference.get(androidx.compose.ui.platform.LocalContext.current)
    val excludedSources by remember(workspace.connection.id) { sourcesPref.excluded(workspace.connection.id) }.collectAsStateWithLifecycle(emptySet())
    var moving by remember { mutableStateOf<Session?>(null) }
    val snackbar = remember { androidx.compose.material3.SnackbarHostState() }
    val coroutines = androidx.compose.runtime.rememberCoroutineScope()
    val archive: (Session) -> Unit = { s ->
        coroutines.launch {
            if (vm.archive(s)) {
                if (snackbar.showArchivedUndo("Chat archived")) vm.unarchive(s)
            } else {
                snackbar.showSnackbar("Couldn't archive “${s.displayTitle}”")
            }
        }
    }

    val hasFloatingBar = com.ryderdavid.hermes.ui.components.LocalHasFloatingBottomBar.current
    HermesScaffold(
        title = "Chats",
        topLevel = true,
        snackbarHostState = snackbar,
        leading = { com.ryderdavid.hermes.ui.components.TabHeaderIcon(FluentIcons.ChatFilled) },
        actions = {
            TooltipIconButton(FluentIcons.Search, "Search", { onNavigate(SearchRoute) })
            ServerMenuButton(onNavigate)
        },
        floatingActionButton = {
            if (!hasFloatingBar) {
                FloatingActionButton(
                    onClick = { onNavigate(ChatRoute()) },
                    shape = androidx.compose.foundation.shape.CircleShape,
                    modifier = Modifier.size(58.dp),
                ) { Icon(FluentIcons.ChatAddFilled, "New chat") }
            }
        },
    ) { padding ->
        val activity by workspace.activity.collectAsStateWithLifecycle()
        LoadContent(state, vm::refresh, Modifier.padding(padding)) { sessions ->
            val visible = spaces.sessionsFor(sessions.withoutExcludedSources(excludedSources), spaceScope)
            val filtered = when (filter) {
                ChatFilter.All -> visible
                ChatFilter.Active -> visible.filter { activity.isLive(it.id, recentlyActive = it.isActive()) }
                ChatFilter.Pinned -> visible.filter { it.pinned }
            }
            val listState = rememberLazyListState()
            val nearEnd by remember { derivedStateOf { (listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) > listState.layoutInfo.totalItemsCount - 6 } }
            LaunchedEffect(nearEnd) { if (nearEnd && filter == ChatFilter.All) vm.loadMore() }
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 96.dp).belowHeader(),
            ) {
                item(key = "filters") {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 8.dp)) {
                        ChatFilter.entries.forEach { f ->
                            FilterChip(selected = filter == f, onClick = { filter = f }, label = { Text(f.label) })
                        }
                        if (spaces.spaces.isNotEmpty()) {
                            FilterChip(
                                selected = spaceScope != com.ryderdavid.hermes.data.spaces.ChatSpaceScope.All,
                                onClick = { onNavigate(com.ryderdavid.hermes.ui.navigation.SpacesRoute) },
                                label = { Text(if (spaceScope == com.ryderdavid.hermes.data.spaces.ChatSpaceScope.All) "Space" else spaces.label(spaceScope)) },
                                trailingIcon = { Icon(Icons.Rounded.KeyboardArrowDown, null) },
                            )
                        }
                    }
                }
                if (filtered.isEmpty()) {
                    item(key = "empty") {
                        Box(Modifier.fillMaxWidth().heightIn(min = 360.dp)) {
                            MessageState(FluentIcons.ChatRegular, "No chats here", body = "Start one with the + button.")
                        }
                    }
                }
                sessionGroups(filtered, onOpen = { onNavigate(ChatRoute(sessionId = it.id)) }, onRename = vm::rename, onDelete = vm::delete, onMoveToSpace = { moving = it }, onArchive = archive)
                if (vm.canLoadMore && filter == ChatFilter.All && filtered.isNotEmpty()) {
                    item(key = "more") { Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { LoadingIndicator(Modifier.size(36.dp)) } }
                }
            }
        }
    }
    moving?.let { s -> com.ryderdavid.hermes.ui.spaces.MoveToSpaceDialog(s.id, onDismiss = { moving = null }) }
}

/** Sessions grouped by day, each group a segmented M3E list. */
fun LazyListScope.sessionGroups(
    sessions: List<Session>,
    onOpen: (Session) -> Unit,
    onRename: ((Session, String) -> Unit)? = null,
    onDelete: ((Session) -> Unit)? = null,
    onMoveToSpace: ((Session) -> Unit)? = null,
    onArchive: ((Session) -> Unit)? = null,
    onRestore: ((Session) -> Unit)? = null,
) {
    val groups = sessions.sortedWith(compareByDescending<Session> { it.pinned }.thenByDescending { it.sortTime })
        .groupBy { if (it.pinned) "Pinned" else dayBucket(it.sortTime) }
    groups.forEach { (bucket, list) ->
        item(key = "h-$bucket") {
            Text(
                bucket,
                style = MaterialTheme.typography.labelLargeEmphasized,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 8.dp),
            )
        }
        itemsIndexed(list, key = { _, s -> s.id }) { index, s ->
            SessionRow(s, segmentShape(index, list.size), onOpen, onRename, onDelete, Modifier.padding(bottom = 2.dp).animateItem(), onMoveToSpace, onArchive, onRestore)
        }
    }
}

/** Shows "[message]" with Undo; true when the person tapped Undo. */
suspend fun androidx.compose.material3.SnackbarHostState.showArchivedUndo(message: String): Boolean =
    showSnackbar(message, actionLabel = "Undo", withDismissAction = true, duration = androidx.compose.material3.SnackbarDuration.Long) ==
        androidx.compose.material3.SnackbarResult.ActionPerformed

@Composable
fun SessionRow(
    s: Session,
    shape: androidx.compose.ui.graphics.Shape,
    onOpen: (Session) -> Unit,
    onRename: ((Session, String) -> Unit)?,
    onDelete: ((Session) -> Unit)?,
    modifier: Modifier = Modifier,
    onMoveToSpace: ((Session) -> Unit)? = null,
    onArchive: ((Session) -> Unit)? = null,
    onRestore: ((Session) -> Unit)? = null,
) {
    var menu by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    val hasMenu = onRename != null || onDelete != null || onArchive != null || onRestore != null || onMoveToSpace != null
    // The chat open beside the list wears the selection tone.
    val open = com.ryderdavid.hermes.ui.util.LocalPanes.current.openChat == s.id
    Box(modifier) {
        Surface(
            color = if (open) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainer,
            contentColor = if (open) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
            shape = shape,
            modifier = Modifier.fillMaxWidth().clip(shape).combinedClickable(
                onClick = { onOpen(s) },
                onLongClick = if (hasMenu) { { menu = true } } else null,
            ),
        ) {
            Row(Modifier.heightIn(min = 72.dp).padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                val workspace = com.ryderdavid.hermes.ui.util.LocalWorkspace.current
                val activity by workspace.activity.collectAsStateWithLifecycle()
                val attention by workspace.attention.collectAsStateWithLifecycle()
                val needsYou = activity.isWaiting(s.id) || attention.any { it.chatKey == s.id || it.sessionId == s.id }
                val running = !needsYou && activity.isWorking(s.id)
                com.ryderdavid.hermes.ui.components.ChatMark(
                    id = s.id,
                    title = s.displayTitle,
                    busy = running && !needsYou,
                    needsAttention = needsYou,
                    size = 40.dp,
                )
                Spacer(Modifier.size(12.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (s.pinned) {
                            Icon(Icons.Rounded.PushPin, "Pinned", Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.size(4.dp))
                        }
                        Text(s.displayTitle, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    val rawSub = s.preview?.takeIf { it.isNotBlank() && it != s.title } ?: s.model
                    val sub = rawSub?.replace(Regex("""^\s*#{1,6}\s+"""), "")?.replace(Regex("""[*`]+"""), "")?.trim()
                    if (!sub.isNullOrBlank()) {
                        Text(sub, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
                Spacer(Modifier.size(12.dp))
                Column(horizontalAlignment = Alignment.End) {
                    when {
                        needsYou -> {
                            val hermesColors = LocalHermesColors.current
                            Text(relativeTime(s.sortTime), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.size(5.dp))
                            Surface(color = hermesColors.warningContainer, shape = CircleShape) {
                                Text(
                                    "Needs you",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = hermesColors.onWarningContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                )
                            }
                        }
                        running -> {
                            Surface(color = MaterialTheme.colorScheme.primary, shape = CircleShape) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    Box(Modifier.size(6.dp).clip(CircleShape).background(MaterialTheme.colorScheme.onPrimary))
                                    Text(
                                        "Live",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.onPrimary,
                                    )
                                }
                            }
                        }
                        else -> {
                            Text(relativeTime(s.sortTime), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (activity.isLive(s.id, recentlyActive = s.isActive())) {
                                Spacer(Modifier.size(6.dp))
                                Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = MaterialTheme.shapes.small) {
                                    Text("Live", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                                }
                            }
                        }
                    }
                }
                if (onRestore != null) {
                    Spacer(Modifier.size(4.dp))
                    TooltipIconButton(Icons.Rounded.Unarchive, "Restore “${s.displayTitle}”", { onRestore(s) })
                }
            }
        }
        DropdownMenuPopup(expanded = menu, onDismissRequest = { menu = false }) {
            // Archive (or Restore) sits right above Delete: the gentle way out comes first.
            val items = buildList<Triple<String, androidx.compose.ui.graphics.vector.ImageVector, () -> Unit>> {
                if (onRename != null) add(Triple("Rename", Icons.Rounded.DriveFileRenameOutline) { renaming = true })
                if (onMoveToSpace != null) add(Triple("Move to space", Icons.Rounded.Workspaces) { onMoveToSpace(s) })
                if (onRestore != null) add(Triple("Restore", Icons.Rounded.Unarchive) { onRestore(s) })
                if (onArchive != null) add(Triple("Archive", Icons.Rounded.Archive) { onArchive(s) })
                if (onDelete != null) add(Triple("Delete", Icons.Rounded.DeleteOutline) { deleting = true })
            }
            DropdownMenuGroup(shapes = MenuDefaults.groupShape(0, 1)) {
                items.forEachIndexed { i, (label, icon, action) ->
                    DropdownMenuItem(
                        text = { Text(label) }, leadingIcon = { Icon(icon, null) },
                        onClick = { menu = false; action() }, shape = MenuDefaults.itemShape(i, items.size).shape,
                    )
                }
            }
        }
    }
    if (renaming && onRename != null) RenameDialog(s.title.orEmpty(), { renaming = false }) { onRename(s, it); renaming = false }
    if (deleting && onDelete != null) {
        AlertDialog(
            onDismissRequest = { deleting = false },
            title = { Text("Delete this chat?") },
            text = { Text("“${s.displayTitle}” is deleted from the server. This can't be undone.") },
            confirmButton = { TextButton(onClick = { deleting = false; onDelete(s) }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { deleting = false }) { Text("Cancel") } },
        )
    }
}
