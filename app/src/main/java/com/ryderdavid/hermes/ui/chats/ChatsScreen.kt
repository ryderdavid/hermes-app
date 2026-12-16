package com.ryderdavid.hermes.ui.chats

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.ryderdavid.hermes.data.needsyou.NeedsYouReason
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

    /** Chats under Needs you that are not in the loaded pages, fetched one by one. */
    private val _extras = MutableStateFlow<Map<String, Session>>(emptyMap())
    val extras: StateFlow<Map<String, Session>> = _extras.asStateFlow()

    fun ensureSessions(ids: Set<String>) {
        val missing = ids - _extras.value.keys
        if (missing.isEmpty()) return
        viewModelScope.launch {
            for (id in missing) {
                val s = try {
                    workspace.api.session(id)
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                } ?: continue
                _extras.update { it + (id to s) }
            }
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

enum class ChatFilter(val label: String) { All("All"), NeedsYou("Needs you"), Active("Active"), Pinned("Pinned") }

/**
 * The Chats filter chips (M3 filter chips; a selected chip leads with a check). Needs you carries
 * an amber count capsule (warning tones) while anything waits on the owner.
 */
@Composable
fun ChatFilterRow(
    selected: ChatFilter,
    needsYouCount: Int,
    onSelect: (ChatFilter) -> Unit,
    modifier: Modifier = Modifier,
    trailing: @Composable () -> Unit = {},
) {
    val hermesColors = LocalHermesColors.current
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = modifier) {
        ChatFilter.entries.forEach { f ->
            val isSelected = selected == f
            FilterChip(
                selected = isSelected,
                onClick = { onSelect(f) },
                label = { Text(f.label) },
                leadingIcon = if (isSelected) { { Icon(Icons.Rounded.Check, null, Modifier.size(18.dp)) } } else null,
                trailingIcon = if (f == ChatFilter.NeedsYou && needsYouCount > 0) {
                    {
                        Surface(
                            color = if (isSelected) hermesColors.warning else hermesColors.warningContainer,
                            contentColor = if (isSelected) {
                                if (MaterialTheme.colorScheme.surface.luminance() >= 0.5f) androidx.compose.ui.graphics.Color.White else androidx.compose.ui.graphics.Color(0xFF2A1800)
                            } else hermesColors.onWarningContainer,
                            shape = CircleShape,
                            modifier = Modifier.semantics { contentDescription = "Needs you, $needsYouCount" },
                        ) {
                            Text(
                                needsYouCount.toString(),
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                modifier = Modifier.widthIn(min = 18.dp).padding(horizontal = 5.dp, vertical = 1.dp),
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            )
                        }
                    }
                } else null,
            )
        }
        trailing()
    }
}

/** The Needs you filter with nothing waiting. */
@Composable
fun NeedsYouEmpty() {
    Box(Modifier.fillMaxWidth().heightIn(min = 360.dp)) {
        MessageState(Icons.Rounded.DoneAll, "Nothing needs you", body = "Chats that ask you something show up here.")
    }
}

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
    val needsYou by workspace.needsYou.collectAsStateWithLifecycle()
    val extras by vm.extras.collectAsStateWithLifecycle()
    val snackbar = remember { androidx.compose.material3.SnackbarHostState() }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val archive: (Session) -> Unit = { s ->
        scope.launch {
            if (vm.archive(s)) {
                if (snackbar.showArchivedUndo("Chat archived")) vm.unarchive(s)
            } else {
                snackbar.showSnackbar("Couldn't archive “${s.displayTitle}”")
            }
        }
    }

    // Waiting chats older than the loaded pages still belong under Needs you.
    LaunchedEffect(filter, needsYou.sessionIds, state.data) {
        if (filter == ChatFilter.NeedsYou) {
            val loaded = state.data.orEmpty().mapTo(HashSet()) { it.id }
            vm.ensureSessions(needsYou.sessionIds - loaded)
        }
    }

    val hasFloatingBar = com.ryderdavid.hermes.ui.components.LocalHasFloatingBottomBar.current
    HermesScaffold(
        title = "Chats",
        topLevel = true,
        leading = { com.ryderdavid.hermes.ui.components.TabHeaderIcon(FluentIcons.ChatFilled) },
        actions = {
            TooltipIconButton(FluentIcons.Search, "Search", { onNavigate(SearchRoute) })
            ServerMenuButton(onNavigate)
        },
        snackbarHostState = snackbar,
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
            val all = if (filter == ChatFilter.NeedsYou) (sessions + extras.values).distinctBy { it.id } else sessions
            val visible = spaces.sessionsFor(all.withoutExcludedSources(excludedSources), spaceScope)
            val filtered = when (filter) {
                ChatFilter.All -> visible
                ChatFilter.NeedsYou -> visible.filter { needsYou.has(it.id) }
                ChatFilter.Active -> visible.filter { activity.isLive(it.id, recentlyActive = it.isActive()) }
                ChatFilter.Pinned -> visible.filter { it.pinned }
            }
            val listState = rememberLazyListState()
            val nearEnd by remember { derivedStateOf { (listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) > listState.layoutInfo.totalItemsCount - 6 } }
            LaunchedEffect(nearEnd) { if (nearEnd && filter == ChatFilter.All) vm.loadMore() }
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, top = 0.dp, end = 16.dp).belowHeader(),
            ) {
                item(key = "filters") {
                    // The list pads its sides 16dp; the chip row runs edge to edge and scrolls,
                    // with its own 16dp content inset (scroll-under rule in android-compose-m3e).
                    val bleed = 16.dp
                    ChatFilterRow(
                        selected = filter,
                        needsYouCount = needsYou.count,
                        onSelect = { filter = it },
                        modifier = Modifier
                            .padding(bottom = 8.dp)
                            .layout { measurable, constraints ->
                                val extra = bleed.roundToPx()
                                val placeable = measurable.measure(constraints.copy(minWidth = 0, maxWidth = constraints.maxWidth + 2 * extra))
                                layout(constraints.maxWidth, placeable.height) { placeable.place(-extra, 0) }
                            }
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = bleed),
                    ) {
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
                        if (filter == ChatFilter.NeedsYou) NeedsYouEmpty()
                        else Box(Modifier.fillMaxWidth().heightIn(min = 360.dp)) {
                            MessageState(FluentIcons.ChatRegular, "No chats here", body = "Start one with the + button.")
                        }
                    }
                }
                sessionGroups(
                    filtered,
                    onOpen = { onNavigate(ChatRoute(sessionId = it.id)) },
                    onRename = vm::rename,
                    onDelete = vm::delete,
                    onMoveToSpace = { moving = it },
                    onArchive = archive,
                    showQuestion = filter == ChatFilter.NeedsYou,
                    onMarkHandled = { s ->
                        scope.launch {
                            try {
                                workspace.markHandled(s.id)
                            } catch (e: kotlinx.coroutines.CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                snackbar.showSnackbar("Couldn't mark it handled. ${e.friendlyMessage()}")
                            }
                        }
                    },
                )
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
    showQuestion: Boolean = false,
    onMarkHandled: ((Session) -> Unit)? = null,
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
            SessionRow(
                s, segmentShape(index, list.size), onOpen, onRename, onDelete, Modifier.padding(bottom = 2.dp).animateItem(), onMoveToSpace,
                onArchive = onArchive, onRestore = onRestore,
                showQuestion = showQuestion, onMarkHandled = onMarkHandled,
            )
        }
    }
}

/** Shows "[message]" with Undo; true when the person tapped Undo. */
suspend fun androidx.compose.material3.SnackbarHostState.showArchivedUndo(message: String): Boolean =
    showSnackbar(message, actionLabel = "Undo", withDismissAction = true, duration = androidx.compose.material3.SnackbarDuration.Long) ==
        androidx.compose.material3.SnackbarResult.ActionPerformed

/** What a chat row shows on its right and in its mark. */
@Immutable
data class SessionRowStatus(
    val needsYou: NeedsYouReason? = null,
    val running: Boolean = false,
    /** Live without the solid Live pill: the fallback recent-activity rule. */
    val live: Boolean = false,
    /** An Autopilot card's line for this chat (what it needs, or that it finished). */
    val autopilotLine: String? = null,
)

/** A chat row, its status read from the workspace. */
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
    showQuestion: Boolean = false,
    onMarkHandled: ((Session) -> Unit)? = null,
) {
    val workspace = LocalWorkspace.current
    val activity by workspace.activity.collectAsStateWithLifecycle()
    val needsYou by workspace.needsYou.collectAsStateWithLifecycle()
    val attention by workspace.attention.collectAsStateWithLifecycle()
    val reason = needsYou.reason(s.id)
    val status = SessionRowStatus(
        needsYou = reason,
        running = reason == null && activity.isWorking(s.id),
        live = activity.isLive(s.id, recentlyActive = s.isActive()),
        autopilotLine = attention.firstOrNull { it.autopilot != null && it.sessionId == s.id }?.autopilot
            ?.let { com.ryderdavid.hermes.ui.chat.autopilotNeedLine(it) },
    )
    SessionRowContent(
        s, shape, status, showQuestion, onOpen, onRename, onDelete, modifier, onMoveToSpace,
        onMarkHandled = if (reason is NeedsYouReason.Question && onMarkHandled != null) { { onMarkHandled(s) } } else null,
        onArchive = onArchive, onRestore = onRestore,
    )
}

@Composable
fun SessionRowContent(
    s: Session,
    shape: androidx.compose.ui.graphics.Shape,
    status: SessionRowStatus,
    showQuestion: Boolean,
    onOpen: (Session) -> Unit,
    onRename: ((Session, String) -> Unit)?,
    onDelete: ((Session) -> Unit)?,
    modifier: Modifier = Modifier,
    onMoveToSpace: ((Session) -> Unit)? = null,
    /** Shown in the long-press menu only for a question reply (prompts are answered in the chat). */
    onMarkHandled: (() -> Unit)? = null,
    /** Archive sits above Delete; Restore (archived lists) also shows as a row button. */
    onArchive: ((Session) -> Unit)? = null,
    onRestore: ((Session) -> Unit)? = null,
) {
    var menu by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    // The chat open beside the list wears the selection tone.
    val open = com.ryderdavid.hermes.ui.util.LocalPanes.current.openChat == s.id
    val needsYou = status.needsYou != null
    val running = !needsYou && status.running
    val hasMenu = onRename != null || onDelete != null || onMoveToSpace != null || onMarkHandled != null || onArchive != null || onRestore != null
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
                com.ryderdavid.hermes.ui.components.ChatMark(
                    id = s.id,
                    title = s.displayTitle,
                    busy = running,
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
                    val asked = when (val r = status.needsYou) {
                        is NeedsYouReason.Question -> r.text
                        is NeedsYouReason.Prompt -> r.text
                        else -> null
                    }?.takeIf { showQuestion && it.isNotBlank() }
                    if (asked != null) {
                        Row(verticalAlignment = Alignment.Top) {
                            Icon(
                                Icons.AutoMirrored.Rounded.HelpOutline, null,
                                Modifier.padding(top = 3.dp).size(14.dp), tint = LocalHermesColors.current.warning,
                            )
                            Spacer(Modifier.size(4.dp))
                            Text(asked, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    } else {
                        val rawSub = status.autopilotLine
                            ?: s.preview?.takeIf { it.isNotBlank() && it != s.title } ?: s.model
                        val sub = rawSub?.replace(Regex("""^\s*#{1,6}\s+"""), "")?.replace(Regex("""[*`]+"""), "")?.trim()
                        if (!sub.isNullOrBlank()) {
                            Text(sub, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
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
                            if (status.live) {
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
                if (onMarkHandled != null) add(Triple("Mark as handled", Icons.Rounded.DoneAll) { menu = false; onMarkHandled() })
                if (onRename != null) add(Triple("Rename", Icons.Rounded.DriveFileRenameOutline) { menu = false; renaming = true })
                if (onMoveToSpace != null) add(Triple("Move to space", Icons.Rounded.Workspaces) { menu = false; onMoveToSpace(s) })
                if (onRestore != null) add(Triple("Restore", Icons.Rounded.Unarchive) { menu = false; onRestore(s) })
                if (onArchive != null) add(Triple("Archive", Icons.Rounded.Archive) { menu = false; onArchive(s) })
                if (onDelete != null) add(Triple("Delete", Icons.Rounded.DeleteOutline) { menu = false; deleting = true })
            }
            DropdownMenuGroup(shapes = MenuDefaults.groupShape(0, 1)) {
                items.forEachIndexed { i, (label, icon, action) ->
                    DropdownMenuItem(
                        text = { Text(label) }, leadingIcon = { Icon(icon, null) },
                        onClick = action, shape = MenuDefaults.itemShape(i, items.size).shape,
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
