package com.ryderdavid.hermes.ui.boards

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.AltRoute
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ryderdavid.hermes.core.model.Role
import com.ryderdavid.hermes.core.model.TranscriptItem
import com.ryderdavid.hermes.data.chat.ApiHistorySource
import com.ryderdavid.hermes.data.chat.SocketChatTransport
import com.ryderdavid.hermes.data.kanban.KanbanServices
import com.ryderdavid.hermes.data.kanban.KanbanWorkerThreadController
import com.ryderdavid.hermes.data.kanban.KanbanWorkerThreadState
import com.ryderdavid.hermes.data.prefs.ChatDensity
import com.ryderdavid.hermes.data.prefs.ClientPreferences
import com.ryderdavid.hermes.data.prefs.ClientSettings
import com.ryderdavid.hermes.data.prefs.Settings
import com.ryderdavid.hermes.data.workspace.Workspace
import com.ryderdavid.hermes.ui.chat.AssistantMessage
import com.ryderdavid.hermes.ui.chat.Composer
import com.ryderdavid.hermes.ui.chat.NoticeRow
import com.ryderdavid.hermes.ui.chat.ToolGroup
import com.ryderdavid.hermes.ui.chat.UserMessage
import com.ryderdavid.hermes.ui.chat.WorkingLine
import com.ryderdavid.hermes.ui.chat.chatListBottomPaddingDp
import com.ryderdavid.hermes.ui.components.HeaderToast
import com.ryderdavid.hermes.ui.components.HeaderToastOverlay
import com.ryderdavid.hermes.ui.components.HeaderEdge
import com.ryderdavid.hermes.ui.components.LocalHeaderToastHost
import com.ryderdavid.hermes.ui.components.LoadingState
import com.ryderdavid.hermes.ui.components.MessageState
import com.ryderdavid.hermes.ui.components.headerToastSide
import com.ryderdavid.hermes.ui.components.headerToastTitle
import com.ryderdavid.hermes.ui.components.rememberHeaderToast
import com.ryderdavid.hermes.ui.navigation.KanbanWorkerThreadRoute
import com.ryderdavid.hermes.ui.theme.LocalHermesColors
import com.ryderdavid.hermes.ui.util.LocalAppContainer
import com.ryderdavid.hermes.ui.util.LocalWorkspace
import kotlinx.coroutines.launch

class KanbanWorkerThreadViewModel(
    workspace: Workspace,
    route: KanbanWorkerThreadRoute,
) : ViewModel() {
    private val services = KanbanServices.of(workspace)
    val controller = KanbanWorkerThreadController(
        source = services.source,
        events = services.events,
        transportFactory = { workspace.socket?.let { SocketChatTransport(it) } },
        board = route.board,
        taskId = route.taskId,
        initialSessionId = route.sessionId,
        scope = viewModelScope,
        // The worker runs in its own process: its transcript is the session's stored history.
        historySource = ApiHistorySource(workspace.api),
    )

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch { controller.refresh() }
    }

    override fun onCleared() = controller.close()
}

/**
 * Live Worker Thread screen: the running Kanban worker's gateway session drawn exactly as a chat
 * transcript (the chat's own message, tool and notice views, working line and composer), with the
 * Steer composer sending mid-turn guidance.
 */
@Composable
fun KanbanWorkerThreadScreen(
    route: KanbanWorkerThreadRoute,
    onBack: () -> Unit,
) {
    val workspace = LocalWorkspace.current
    val vm = viewModel(key = "kanban-worker-thread-${route.board}-${route.taskId}") {
        KanbanWorkerThreadViewModel(workspace, route)
    }
    val controller = vm.controller
    val state by controller.state.collectAsStateWithLifecycle()
    LifecycleStartEffect(controller) {
        controller.setVisible(true)
        onStopOrDispose { controller.setVisible(false) }
    }
    val container = LocalAppContainer.current
    val settings by container.preferences.settings.collectAsStateWithLifecycle(initialValue = Settings())
    val context = LocalContext.current
    val client by remember { ClientPreferences(context) }.settings.collectAsStateWithLifecycle(initialValue = ClientSettings())

    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var confirmStop by remember { mutableStateOf(false) }

    LaunchedEffect(state.snackbarMessage) {
        state.snackbarMessage?.let { msg ->
            snackbar.showSnackbar(msg)
            controller.clearSnackbar()
        }
    }

    // The composer folds to its one-line pill like the chat's: a tap opens it, scrolling folds it.
    var composerFolded by rememberSaveable { mutableStateOf(true) }
    var text by remember { mutableStateOf(TextFieldValue("")) }
    val focusManager = LocalFocusManager.current
    val foldOnScroll = remember(focusManager) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && kotlin.math.abs(available.y) > 4f && !composerFolded) {
                    composerFolded = true
                    focusManager.clearFocus()
                }
                return Offset.Zero
            }
        }
    }
    val density = LocalDensity.current
    var composerAreaPx by remember { mutableIntStateOf(0) }
    var composerBoxPx by remember { mutableIntStateOf(0) }
    val composerArea = with(density) { composerAreaPx.toDp() }
    val surface = MaterialTheme.colorScheme.surface

    // Notifications take over the header's title pill (toast-in-title-pill).
    val toast = rememberHeaderToast(snackbar)
    androidx.compose.runtime.CompositionLocalProvider(LocalHeaderToastHost provides snackbar) {
    // The header floats over the transcript like Chat's: the transcript scrolls under it and a
    // HeaderScrim fades it out below the status bar (unify-frame-and-dock).
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val headerInset = com.ryderdavid.hermes.ui.components.floatingHeaderInset(statusTop)
    Scaffold(
        // The chat's own background.
        containerColor = MaterialTheme.colorScheme.surface,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).imePadding()) {
            when {
                state.loading && state.detail == null -> Box(Modifier.padding(top = headerInset, bottom = composerArea)) { LoadingState() }
                state.error != null && state.detail == null -> Box(Modifier.padding(top = headerInset, bottom = composerArea)) {
                    MessageState(
                        Icons.Rounded.ErrorOutline,
                        "Couldn't load live worker",
                        body = state.error,
                        actionLabel = "Retry",
                        onAction = vm::refresh,
                        isError = true,
                    )
                }
                else -> WorkerThreadTranscript(
                    state = state,
                    showReasoning = settings.showReasoning,
                    showToolActivity = settings.showToolActivity,
                    density = client.chatDensity,
                    showMetadata = client.showMessageMetadata,
                    bottomPadding = chatListBottomPaddingDp(composerArea.value).dp,
                    topPadding = headerInset + 8.dp,
                    modifier = Modifier.nestedScroll(foldOnScroll),
                )
            }
            com.ryderdavid.hermes.ui.components.HeaderScrim(statusTop) { 1f }
            WorkerThreadTopBar(
                title = state.detail?.task?.title ?: route.title ?: route.taskId,
                assignee = state.detail?.task?.assignee,
                taskId = route.taskId,
                running = state.running,
                stopping = state.stopping,
                onBack = onBack,
                onStop = { confirmStop = true },
                toast = toast,
            )
            // The shared bottom fade. The steer hint above the chat box counts as solid, so the
            // transcript never shows through its text; it dissolves behind the box's upper half.
            val composerBox = with(LocalDensity.current) { composerBoxPx.toDp() }
            com.ryderdavid.hermes.ui.components.BottomFade(
                solid = composerArea - composerBox,
                floating = composerBox,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
            Column(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .onSizeChanged { composerAreaPx = it.height },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(Modifier.widthIn(max = 840.dp).fillMaxWidth()) {
                        SteerHint(state.running, state.terminalStatus, Modifier.padding(start = 16.dp, bottom = 6.dp))
                        val canSteer = state.running && !state.steering
                        Composer(
                            text = text,
                            modifier = Modifier.onSizeChanged { composerBoxPx = it.height },
                            onTextChange = { if (canSteer) text = it },
                            attachments = emptyList(),
                            attaching = false,
                            // Never the Stop button: the header's Stop ends the worker, with a confirmation.
                            running = false,
                            canSend = canSteer && text.text.isNotBlank(),
                            sendOnEnter = settings.sendOnEnter,
                            modelLabel = null,
                            onSend = {
                                val toSend = text.text
                                scope.launch {
                                    if (controller.steer(toSend) && text.text == toSend) text = TextFieldValue("")
                                }
                            },
                            onStop = {},
                            onPickImages = {},
                            onPickFiles = {},
                            onRemoveAttachment = {},
                            onOpenModels = {},
                            folded = composerFolded || !state.running,
                            onUnfold = { if (state.running) composerFolded = false },
                            // No attachments or slash commands: a steer is plain text.
                            launcher = true,
                            showModelPill = false,
                            placeholder = if (state.running) "Steer the worker…" else "Run finished — steering disabled",
                        )
                    }
                }
            }
        }
    }
    }

    if (confirmStop) {
        AlertDialog(
            onDismissRequest = { confirmStop = false },
            icon = { Icon(Icons.Rounded.StopCircle, null) },
            title = { Text("Stop this worker?") },
            text = { Text("The worker is ended now and the card returns to the board.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmStop = false
                    scope.launch { controller.stop() }
                }) { Text("Stop") }
            },
            dismissButton = {
                TextButton(onClick = { confirmStop = false }) { Text("Cancel") }
            },
        )
    }
}

/**
 * Material 3 Expressive symmetrical circular top bar:
 * Back circular button on the left, centered live Title Pill, Stop circular button on the right.
 */
@Composable
internal fun WorkerThreadTopBar(
    title: String,
    assignee: String?,
    taskId: String,
    running: Boolean,
    stopping: Boolean,
    onBack: () -> Unit,
    onStop: () -> Unit,
    toast: HeaderToast? = null,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(start = 12.dp, end = 12.dp, top = com.ryderdavid.hermes.ui.components.HeaderPillTopGap),
    ) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val pill = com.ryderdavid.hermes.ui.components.HeaderPillHeight
        Surface(
            shape = CircleShape,
            color = com.ryderdavid.hermes.ui.components.floatingChromeColor(),
            contentColor = MaterialTheme.colorScheme.onSurface,
            shadowElevation = com.ryderdavid.hermes.ui.components.floatingChromeShadow(),
            border = com.ryderdavid.hermes.ui.components.floatingChromeBorder(),
            modifier = Modifier.size(pill).headerToastSide(toast, HeaderEdge.Start),
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
            }
        }

        Surface(
            shape = CircleShape,
            color = com.ryderdavid.hermes.ui.components.floatingChromeColor(),
            contentColor = MaterialTheme.colorScheme.onSurface,
            shadowElevation = com.ryderdavid.hermes.ui.components.floatingChromeShadow(),
            border = com.ryderdavid.hermes.ui.components.floatingChromeBorder(),
            modifier = Modifier.weight(1f).height(pill),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp).headerToastTitle(toast),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                if (running) {
                    PulsingLiveDot(color = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(8.dp))
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = listOfNotNull(assignee?.let { "@$it" }, taskId).joinToString(" · "),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        IconButton(
            onClick = onStop,
            enabled = running && !stopping,
            colors = IconButtonDefaults.filledTonalIconButtonColors(
                containerColor = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                disabledContainerColor = com.ryderdavid.hermes.ui.components.floatingChromeColor(),
                disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
            ),
            modifier = Modifier.size(pill).headerToastSide(toast, HeaderEdge.End),
        ) {
            if (stopping) {
                LoadingIndicator(Modifier.size(18.dp))
            } else {
                Icon(Icons.Rounded.StopCircle, contentDescription = "Stop worker")
            }
        }
    }
    if (toast != null) {
        // The title pill's slot: between the 44dp Back and Stop buttons and their 8dp gaps.
        HeaderToastOverlay(toast, plainStart = 52.dp, plainEnd = 52.dp, modifier = Modifier.matchParentSize())
    }
    }
}

/** The worker's transcript, laid out and drawn exactly as a chat's (ChatScreen's list). */
@Composable
private fun WorkerThreadTranscript(
    state: KanbanWorkerThreadState,
    showReasoning: Boolean,
    showToolActivity: Boolean,
    density: ChatDensity,
    showMetadata: Boolean,
    bottomPadding: androidx.compose.ui.unit.Dp,
    topPadding: androidx.compose.ui.unit.Dp = 8.dp,
    modifier: Modifier = Modifier,
) {
    // A reply with no text (and no reasoning) is never drawn: the working line covers it.
    val visible = state.items.filterNot {
        it is TranscriptItem.Message && it.text.isBlank() && it.reasoning.isNullOrBlank() && it.imageUris.isEmpty()
    }
    val reversed = visible.asReversed()
    val listState = rememberLazyListState()
    // Newest at the bottom; follow it as it grows, unless the reader scrolled up.
    LaunchedEffect(visible.lastOrNull()?.key, visible.size, state.showWorking) {
        if (listState.firstVisibleItemIndex <= 2) listState.scrollToItem(0)
    }
    if (visible.isEmpty() && !state.running) {
        Box(modifier.fillMaxSize().padding(bottom = bottomPadding), contentAlignment = Alignment.Center) {
            when {
                state.sessionId != null && !state.historyLoaded -> LoadingState()
                else -> Text(
                    text = when {
                        !state.running -> "Worker run ended (${statusLabel(state.terminalStatus ?: "done")})."
                        else -> "Waiting for worker session to attach…"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        return
    }
    LazyColumn(
        state = listState,
        reverseLayout = true,
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = topPadding, bottom = bottomPadding),
        verticalArrangement = Arrangement.spacedBy(if (density == ChatDensity.Compact) 6.dp else 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier.fillMaxSize(),
    ) {
        // One stable slot at the bottom while the worker runs, so the list's scroll anchor never
        // jumps; it holds the chat's working line unless reply text is streaming.
        if (state.running) {
            item(key = "status") {
                if (state.showWorking) {
                    WorkingLine(
                        status = state.statusLine ?: if (state.sessionId != null && !state.historyLoaded) "Loading worker activity…" else null,
                        startedAt = state.detail?.activeRun?.startedAt?.let { it * 1000 },
                        modifier = Modifier.widthIn(max = 840.dp),
                    )
                } else {
                    Spacer(Modifier.height(0.dp))
                }
            }
        }
        items(reversed, key = { it.key }, contentType = { it::class }) { item ->
            val m = Modifier.widthIn(max = 840.dp)
            when (item) {
                is TranscriptItem.Message -> if (item.role == Role.User) {
                    Box(m) { UserMessage(item, Modifier, density, showMetadata) }
                } else {
                    Column(m, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        AssistantMessage(item, showReasoning, Modifier, showMetadata)
                    }
                }
                is TranscriptItem.Tools -> if (showToolActivity) Column(m) { ToolGroup(item) }
                is TranscriptItem.Notice -> NoticeRow(item, m)
                else -> Unit
            }
        }
    }
}

/** The Steer composer's hint: what sending does while the worker runs, or how the run ended. */
@Composable
private fun SteerHint(running: Boolean, terminalStatus: String?, modifier: Modifier = Modifier) {
    val hermes = LocalHermesColors.current
    val color = if (running) hermes.warning else MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(Icons.AutoMirrored.Rounded.AltRoute, contentDescription = null, tint = color, modifier = Modifier.size(16.dp))
        Text(
            text = if (running) "Mid-turn steer · injects after next tool call" else "Worker ended · ${statusLabel(terminalStatus ?: "done")}",
            style = MaterialTheme.typography.labelSmall,
            color = color,
        )
    }
}
