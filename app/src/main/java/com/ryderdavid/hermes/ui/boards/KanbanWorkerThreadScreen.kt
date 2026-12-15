package com.ryderdavid.hermes.ui.boards

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.AltRoute
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import com.ryderdavid.hermes.core.model.TranscriptItem
import com.ryderdavid.hermes.data.chat.SocketChatTransport
import com.ryderdavid.hermes.data.kanban.KanbanServices
import com.ryderdavid.hermes.data.kanban.KanbanWorkerThreadController
import com.ryderdavid.hermes.data.kanban.KanbanWorkerThreadState
import com.ryderdavid.hermes.data.kanban.WorkerThreadItem
import com.ryderdavid.hermes.data.workspace.Workspace
import com.ryderdavid.hermes.ui.chat.MarkdownText
import com.ryderdavid.hermes.ui.chat.ToolGroup
import com.ryderdavid.hermes.ui.components.HeaderToast
import com.ryderdavid.hermes.ui.components.HeaderToastOverlay
import com.ryderdavid.hermes.ui.components.LocalHeaderToastHost
import com.ryderdavid.hermes.ui.components.headerToastSide
import com.ryderdavid.hermes.ui.components.headerToastTitle
import com.ryderdavid.hermes.ui.components.rememberHeaderToast
import com.ryderdavid.hermes.ui.components.HermesTextField
import com.ryderdavid.hermes.ui.components.LoadingState
import com.ryderdavid.hermes.ui.components.MessageState
import com.ryderdavid.hermes.ui.components.ReadableWidth
import com.ryderdavid.hermes.ui.navigation.KanbanWorkerThreadRoute
import com.ryderdavid.hermes.ui.theme.LocalHermesColors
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
 * Live Worker Thread screen: attaches to a running Kanban worker's gateway `session_id`,
 * streams assistant messages and tool-call cards in real time, and provides an amber-accented
 * mid-turn Steer composer.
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

    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var confirmStop by remember { mutableStateOf(false) }

    LaunchedEffect(state.snackbarMessage) {
        state.snackbarMessage?.let { msg ->
            snackbar.showSnackbar(msg)
            controller.clearSnackbar()
        }
    }

    // Notifications take over the header's title pill (toast-in-title-pill).
    val toast = rememberHeaderToast(snackbar)
    androidx.compose.runtime.CompositionLocalProvider(LocalHeaderToastHost provides snackbar) {
    Scaffold(
        topBar = {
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
        },
        bottomBar = {
            SteerComposerBar(
                running = state.running,
                terminalStatus = state.terminalStatus,
                steering = state.steering,
                onSteer = { text -> controller.steer(text) },
            )
        },
    ) { padding ->
        when {
            state.loading && state.detail == null -> LoadingState(Modifier.padding(padding))
            state.error != null && state.detail == null -> MessageState(
                Icons.Rounded.ErrorOutline,
                "Couldn't load live worker",
                body = state.error,
                actionLabel = "Retry",
                onAction = vm::refresh,
                isError = true,
                modifier = Modifier.padding(padding),
            )
            else -> WorkerThreadTranscript(
                state = state,
                modifier = Modifier.padding(padding),
            )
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
private fun WorkerThreadTopBar(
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
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        IconButton(
            onClick = onBack,
            colors = IconButtonDefaults.filledTonalIconButtonColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurface,
            ),
            modifier = Modifier.size(44.dp).headerToastSide(toast),
        ) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
        }

        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp).headerToastTitle(toast),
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
                disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
            ),
            modifier = Modifier.size(44.dp).headerToastSide(toast),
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

@Composable
private fun WorkerThreadTranscript(
    state: KanbanWorkerThreadState,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    LaunchedEffect(state.items.size) {
        if (state.items.isNotEmpty()) {
            listState.animateScrollToItem(state.items.lastIndex)
        }
    }

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (state.items.isEmpty()) {
            item(key = "empty") {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.widthIn(max = ReadableWidth.dp).fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (state.running) {
                            LoadingIndicator(Modifier.size(20.dp))
                        }
                        Text(
                            text = when {
                                !state.running -> "Worker run ended (${statusLabel(state.terminalStatus ?: "done")})."
                                state.sessionId == null -> "Waiting for worker session to attach…"
                                else -> state.statusLine ?: "Listening to live worker output…"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        items(state.items, key = { it.key }) { item ->
            val m = Modifier.widthIn(max = ReadableWidth.dp).fillMaxWidth()
            when (item) {
                is WorkerThreadItem.Assistant -> {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = m,
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (item.text.isNotBlank()) {
                                MarkdownText(item.text)
                            } else if (item.streaming) {
                                LoadingIndicator(Modifier.size(18.dp))
                            }
                        }
                    }
                }
                is WorkerThreadItem.Tools -> {
                    ToolGroup(
                        item = TranscriptItem.Tools(item.key, item.tools),
                        modifier = m,
                    )
                }
                is WorkerThreadItem.Steer -> {
                    SteerBubble(item.text, modifier = m)
                }
                is WorkerThreadItem.Notice -> {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (item.isError) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = if (item.isError) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = m,
                    ) {
                        Text(
                            text = item.text,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        )
                    }
                }
            }
        }
    }
}

/** Right-aligned amber-accented bubble for a queued mid-turn steer. */
@Composable
private fun SteerBubble(text: String, modifier: Modifier = Modifier) {
    val hermes = LocalHermesColors.current
    Box(modifier = modifier, contentAlignment = Alignment.CenterEnd) {
        Surface(
            shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = 18.dp, bottomEnd = 6.dp),
            color = hermes.warningContainer,
            contentColor = hermes.onWarningContainer,
            modifier = Modifier.widthIn(max = 320.dp),
        ) {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Icon(Icons.AutoMirrored.Rounded.AltRoute, null, modifier = Modifier.size(14.dp))
                    Text("Steer queued", style = MaterialTheme.typography.labelSmall)
                }
                Text(text, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

/**
 * Distinct amber-accented Steer composer replacing the normal chat compose box.
 * Disabled when the worker run has ended.
 */
@Composable
private fun SteerComposerBar(
    running: Boolean,
    terminalStatus: String?,
    steering: Boolean,
    onSteer: suspend (String) -> Boolean,
) {
    val hermes = LocalHermesColors.current
    var text by rememberSaveable { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 2.dp,
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .imePadding(),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    Icons.AutoMirrored.Rounded.AltRoute,
                    contentDescription = null,
                    tint = if (running) hermes.warning else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = if (running) {
                        "Mid-turn steer · injects after next tool call"
                    } else {
                        "Worker ended · ${statusLabel(terminalStatus ?: "done")}"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (running) hermes.warning else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                HermesTextField(
                    value = text,
                    onValueChange = { text = it },
                    enabled = running && !steering,
                    placeholder = {
                        Text(
                            if (running) "Steer the worker mid-turn…" else "Run finished — steering disabled",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    shape = MaterialTheme.shapes.extraLarge,
                    maxLines = 4,
                    accent = hermes.warning,
                    modifier = Modifier.weight(1f),
                )

                Button(
                    onClick = {
                        val toSend = text
                        scope.launch {
                            if (onSteer(toSend) && text == toSend) {
                                text = ""
                            }
                        }
                    },
                    enabled = running && !steering && text.isNotBlank(),
                    shape = CircleShape,
                    border = if (running) BorderStroke(1.dp, hermes.warning.copy(alpha = 0.35f)) else null,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = hermes.warningContainer,
                        contentColor = hermes.onWarningContainer,
                    ),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                ) {
                    if (steering) {
                        LoadingIndicator(Modifier.size(18.dp))
                    } else {
                        Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Steer", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
    }
}
