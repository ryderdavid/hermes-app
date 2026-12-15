package com.ryderdavid.hermes.ui.boards

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.StopCircle
import com.ryderdavid.hermes.ui.components.HermesIcons
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ryderdavid.hermes.data.kanban.BlockedAction
import com.ryderdavid.hermes.data.kanban.CardBead
import com.ryderdavid.hermes.data.kanban.CardBeadLookup
import com.ryderdavid.hermes.data.kanban.KanbanCardController
import com.ryderdavid.hermes.data.kanban.KanbanCardState
import com.ryderdavid.hermes.data.kanban.KanbanComment
import com.ryderdavid.hermes.data.kanban.KanbanLinkedTask
import com.ryderdavid.hermes.data.kanban.blockedPanelOf
import com.ryderdavid.hermes.data.kanban.KanbanLiveMode
import com.ryderdavid.hermes.data.kanban.KanbanLog
import com.ryderdavid.hermes.data.kanban.KanbanRun
import com.ryderdavid.hermes.data.kanban.KanbanServices
import com.ryderdavid.hermes.data.kanban.KanbanTaskDetail
import com.ryderdavid.hermes.data.workspace.Workspace
import com.ryderdavid.hermes.ui.chat.MarkdownText
import com.ryderdavid.hermes.ui.components.GroupRow
import com.ryderdavid.hermes.ui.components.HermesScaffold
import com.ryderdavid.hermes.ui.components.HermesTextField
import com.ryderdavid.hermes.ui.components.ListGroup
import com.ryderdavid.hermes.ui.components.LoadingState
import com.ryderdavid.hermes.ui.components.MessageState
import com.ryderdavid.hermes.ui.components.ReadableWidth
import com.ryderdavid.hermes.ui.components.TooltipIconButton
import com.ryderdavid.hermes.ui.components.belowHeader
import androidx.navigation3.runtime.NavKey
import com.ryderdavid.hermes.ui.navigation.KanbanCardRoute
import com.ryderdavid.hermes.ui.navigation.KanbanWorkerThreadRoute
import com.ryderdavid.hermes.ui.threads.rememberNow
import com.ryderdavid.hermes.ui.util.LocalWorkspace
import com.ryderdavid.hermes.ui.util.relativeTime
import kotlinx.coroutines.launch

class KanbanCardViewModel(workspace: Workspace, route: KanbanCardRoute) : ViewModel() {
    private val services = KanbanServices.of(workspace)
    val controller = KanbanCardController(services.source, services.beads, services.events, route.board, route.taskId, viewModelScope)

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch { controller.refresh() }
    }

    override fun onCleared() = controller.close()
}

/** Characters of the worker log shown; the rest is a tap away on the dashboard. */
private const val LOG_SHOWN = 12_000

/**
 * One Kanban card: what it asks, its bead, the worker's live log, its runs and comments. A comment
 * reaches the worker (that is how a run is steered); Stop ends the running worker.
 */
@Composable
fun KanbanCardScreen(route: KanbanCardRoute, onNavigate: (NavKey) -> Unit = {}, onBack: () -> Unit) {
    val workspace = LocalWorkspace.current
    val vm = viewModel(key = "kanban-card-${route.board}-${route.taskId}") { KanbanCardViewModel(workspace, route) }
    val controller = vm.controller
    val state by controller.state.collectAsStateWithLifecycle()
    LifecycleStartEffect(controller) {
        controller.setVisible(true)
        onStopOrDispose { controller.setVisible(false) }
    }
    val snackbar = remember { SnackbarHostState() }
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    var confirm by remember { mutableStateOf<CardConfirm?>(null) }
    var menu by remember { mutableStateOf(false) }
    LaunchedEffect(state.actionError) {
        state.actionError?.let {
            snackbar.showSnackbar(it)
            controller.clearActionError()
        }
    }
    val status = state.detail?.task?.status
    HermesScaffold(
        title = state.detail?.task?.title ?: route.title ?: route.taskId,
        subtitle = "${route.taskId} · ${route.board}",
        onBack = onBack,
        collapsible = false,
        snackbarHostState = snackbar,
        actions = {
            TooltipIconButton(Icons.Rounded.ContentCopy, "Copy card ID", {
                scope.launch {
                    clipboard.setClipEntry(ClipEntry(android.content.ClipData.newPlainText("Card ID", route.taskId)))
                    snackbar.showSnackbar("Card ID copied")
                }
            })
            if (status != null && status != "done" && status != "archived") {
                Box {
                    TooltipIconButton(Icons.Rounded.MoreVert, "More for this card", { menu = true })
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(
                            text = { Text("Mark done") },
                            leadingIcon = { Icon(Icons.Rounded.CheckCircle, null) },
                            onClick = { menu = false; confirm = CardConfirm.Done },
                        )
                        DropdownMenuItem(
                            text = { Text("Close card") },
                            leadingIcon = { Icon(Icons.Rounded.Archive, null) },
                            onClick = { menu = false; confirm = CardConfirm.Close },
                        )
                    }
                }
            }
        },
    ) { padding ->
        val detail = state.detail
        when {
            detail == null && state.loading -> LoadingState(Modifier.padding(padding).belowHeader())
            detail == null -> MessageState(
                Icons.Rounded.ErrorOutline,
                "Couldn't read this card",
                body = state.error,
                actionLabel = "Try again",
                onAction = vm::refresh,
                isError = true,
                modifier = Modifier.padding(padding).belowHeader(),
            )
            else -> CardBody(
                detail = detail,
                state = state,
                controller = controller,
                onOpenLiveThread = {
                    onNavigate(
                        KanbanWorkerThreadRoute(
                            board = route.board,
                            taskId = route.taskId,
                            title = detail.task.title,
                            sessionId = detail.activeSessionId,
                        ),
                    )
                },
                onOpenCard = { parent -> onNavigate(KanbanCardRoute(route.board, parent.id, parent.title)) },
                onConfirm = { confirm = it },
                bottomPadded = padding.calculateBottomPadding(),
                modifier = Modifier.padding(padding),
            )
        }
    }
    confirm?.let { which ->
        val closing = which == CardConfirm.Close
        AlertDialog(
            onDismissRequest = { confirm = null },
            icon = { Icon(if (closing) Icons.Rounded.Archive else Icons.Rounded.CheckCircle, null) },
            title = { Text(if (closing) "Close this card?" else "Mark this card done?") },
            text = {
                Text(
                    if (closing) "The card is archived and leaves the board. Any running worker is stopped."
                    else "The card is completed as it is. Cards waiting on it can start.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirm = null
                    scope.launch { if (closing) controller.closeCard() else controller.markDone() }
                }) { Text(if (closing) "Close card" else "Mark done") }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Cancel") } },
        )
    }
}

/** A card action that asks first. */
enum class CardConfirm { Done, Close }

@Composable
private fun CardBody(
    detail: KanbanTaskDetail,
    state: KanbanCardState,
    controller: KanbanCardController,
    onOpenLiveThread: () -> Unit,
    onOpenCard: (KanbanLinkedTask) -> Unit,
    onConfirm: (CardConfirm) -> Unit,
    bottomPadded: Dp,
    modifier: Modifier,
) {
    val scope = rememberCoroutineScope()
    val now = rememberNow(state.running)
    var confirmStop by remember { mutableStateOf(false) }
    // The window does not resize for the keyboard (edge-to-edge): end the list at its top (hermes-app-ua0).
    val ime = WindowInsets.ime.asPaddingValues().calculateBottomPadding()
    val keyboard = keyboardOverlap(ime, alreadyPadded = bottomPadded)
    CardList(keyboard, modifier) {
        val m = Modifier.widthIn(max = ReadableWidth.dp).fillMaxWidth()
        val blocked = blockedPanelOf(detail)
        item(key = "now") { NowPanel(detail, state, now, showActivity = blocked == null, onOpenLiveThread = onOpenLiveThread, onStop = { confirmStop = true }, modifier = m) }
        blocked?.let { panel ->
            item(key = "blocked") {
                BlockedCardPanel(
                    panel = panel,
                    acting = state.acting,
                    onResume = { note -> scope.launch { controller.resume(note) } },
                    onRetry = { scope.launch { controller.retry() } },
                    onRetryOnOpus = { scope.launch { controller.retry(BlockedAction.RetryOnOpus.model, BlockedAction.RetryOnOpus.provider) } },
                    onClose = { onConfirm(CardConfirm.Close) },
                    onOpenCard = onOpenCard,
                    modifier = m,
                )
            }
        }
        (state.bead as? CardBeadLookup.Linked)?.let { linked -> item(key = "bead") { BeadPanel(linked.bead, m) } }
        detail.task.body?.let { body -> item(key = "body") { Folded("Description", body, m) } }
        item(key = "log") { LogPanel(state.log, state.running, state.live, m) }
        if (detail.runs.isNotEmpty()) item(key = "runs") { Runs(detail.runs, now, m) }
        item(key = "comments") { Comments(detail.comments, m) }
        item(key = "composer") {
            Composer(state.sending, running = state.running, keyboard = keyboard, modifier = m, send = controller::comment)
        }
    }
    if (confirmStop) {
        AlertDialog(
            onDismissRequest = { confirmStop = false },
            icon = { Icon(Icons.Rounded.StopCircle, null) },
            title = { Text("Stop this run?") },
            text = { Text("The worker is ended now. The card goes back on the board and the dispatcher may give it to a worker again; block or archive it on the dashboard to keep it stopped.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmStop = false
                    scope.launch { controller.stop() }
                }) { Text("Stop") }
            },
            dismissButton = { TextButton(onClick = { confirmStop = false }) { Text("Cancel") } },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NowPanel(
    detail: KanbanTaskDetail,
    state: KanbanCardState,
    now: Long,
    showActivity: Boolean,
    onOpenLiveThread: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier,
) {
    val task = detail.task
    val running = task.running
    val elapsed = if (running) {
        (detail.activeRun?.startedAt ?: task.currentRunStartedAt)?.let { durationLabel((now / 1000) - it) }
    } else null
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (running) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
        contentColor = if (running) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
        modifier = modifier,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (running) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ) {
                        Row(
                            Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            PulsingLiveDot(color = MaterialTheme.colorScheme.onPrimary)
                            Text(
                                text = elapsed?.let { "Live · $it" } ?: "Live",
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                            )
                        }
                    }
                } else {
                    StatusChip(task)
                }
                (state.bead as? CardBeadLookup.Linked)?.bead?.let { b -> BeadChip(b.link.beadId, b.state, b.status ?: b.link.linkState) }
            }
            val activityLine = if (running) detail.latestActivity ?: runLine(task, null, now) else runLine(task, null, now)
            activityLine?.takeIf { showActivity }?.let { Text(it, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Person, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(task.assignee?.let { "Assigned to $it" } ?: "Unassigned", style = MaterialTheme.typography.labelLarge)
            }
            if (running) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onOpenLiveThread,
                        shape = CircleShape,
                    ) {
                        Icon(Icons.Rounded.PlayArrow, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Open Live Thread")
                    }
                    FilledTonalButton(
                        onClick = onStop,
                        enabled = !state.stopping,
                        shape = CircleShape,
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer,
                        ),
                    ) {
                        if (state.stopping) LoadingIndicator(Modifier.size(18.dp)) else Icon(Icons.Rounded.StopCircle, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Stop")
                    }
                }
            }
        }
    }
}

@Composable
private fun BeadPanel(bead: CardBead, modifier: Modifier) {
    ListGroup(modifier, title = "Bead") {
        item {
            GroupRow(
                bead.title ?: bead.link.beadId,
                supporting = listOfNotNull(bead.link.beadId, beadStateLabel(bead.state, bead.status ?: bead.link.linkState), bead.assignee).joinToString(" · "),
                icon = HermesIcons.Bead,
            )
        }
        bead.closeReason?.let { reason -> item { GroupRow("Closed", supporting = reason, icon = Icons.Rounded.CheckCircle) } }
        (bead.link.lastError ?: bead.beadError)?.let { err -> item { GroupRow("The bridge reported a problem", supporting = err, icon = Icons.Rounded.ErrorOutline) } }
        bead.comments.takeLast(3).forEach { c ->
            item { GroupRow(c.author ?: "Comment", supporting = c.text, icon = Icons.Rounded.History) }
        }
    }
}

@Composable
private fun LogPanel(log: KanbanLog, running: Boolean, live: KanbanLiveMode, modifier: Modifier) {
    Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = modifier) {
        Column(Modifier.padding(16.dp).animateContentSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Worker log", style = MaterialTheme.typography.labelLargeEmphasized, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
                if (running) {
                    LoadingIndicator(Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (live == KanbanLiveMode.Off) "Paused" else "Live", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            when {
                !log.exists || log.content.isBlank() -> Text(
                    if (running) "The worker has written nothing yet." else "No worker log for this card.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                else -> {
                    val shown = log.content.takeLast(LOG_SHOWN)
                    if (log.truncated || shown.length < log.content.length) {
                        Text("Earlier lines are not shown.", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.outline)
                    }
                    Text(
                        shown.trimEnd(),
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        softWrap = false,
                    )
                }
            }
        }
    }
}

@Composable
private fun Runs(runs: List<KanbanRun>, now: Long, modifier: Modifier) {
    ListGroup(modifier, title = "Runs") {
        runs.forEach { run ->
            item {
                val took = run.startedAt?.let { s -> durationLabel((run.endedAt ?: (now / 1000)) - s) }
                val state = if (run.active) "running" else run.outcome ?: run.status ?: "ended"
                GroupRow(
                    "Run ${run.id} · ${state.replace('_', ' ')}",
                    supporting = listOfNotNull(
                        listOfNotNull(run.profile, took, run.startedAt?.let { relativeTime(it.toDouble()) }).joinToString(" · ").ifBlank { null },
                        run.error ?: run.summary,
                        run.commit?.let { c -> "commit $c" + if (run.changedFiles.isNotEmpty()) " · ${run.changedFiles.size} files" else "" },
                    ).joinToString("\n"),
                    icon = if (run.active) Icons.Rounded.History else if (run.error != null) Icons.Rounded.ErrorOutline else Icons.Rounded.CheckCircle,
                )
            }
        }
    }
}

@Composable
private fun Comments(comments: List<KanbanComment>, modifier: Modifier) {
    if (comments.isEmpty()) {
        Text("No comments yet. A comment reaches the card's worker.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier.padding(horizontal = 16.dp))
        return
    }
    ListGroup(modifier, title = "Comments") {
        comments.forEach { c ->
            item {
                GroupRow(
                    listOfNotNull(c.author, c.createdAt?.let { relativeTime(it.toDouble()) }).joinToString(" · ").ifBlank { "Comment" },
                    supporting = c.body,
                )
            }
        }
    }
}

/** How much of the keyboard ([ime]) is not covered by bottom padding the screen already has (the navigation bar). */
internal fun keyboardOverlap(ime: Dp, alreadyPadded: Dp): Dp = (ime - alreadyPadded).coerceAtLeast(0.dp)

/** The card's scrolling content; its viewport ends at the top of a [keyboard] that tall. */
@Composable
internal fun CardList(keyboard: Dp, modifier: Modifier, content: LazyListScope.() -> Unit) {
    LazyColumn(
        modifier.fillMaxSize().padding(bottom = keyboard),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp).belowHeader(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        content = content,
    )
}

@Composable
internal fun Composer(sending: Boolean, running: Boolean, keyboard: Dp, modifier: Modifier, send: suspend (String) -> Boolean) {
    var text by rememberSaveable { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    // Keep the whole composer (field and send button) above the keyboard while typing (hermes-app-ua0).
    val inView = remember { BringIntoViewRequester() }
    var focused by remember { mutableStateOf(false) }
    LaunchedEffect(focused, keyboard) {
        if (focused) {
            withFrameNanos { } // after the list has been laid out with the new keyboard padding
            inView.bringIntoView()
        }
    }
    Row(
        modifier.bringIntoViewRequester(inView).onFocusChanged { focused = it.hasFocus },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HermesTextField(
            text,
            { text = it },
            label = { Text(if (running) "Steer the worker" else "Comment") },
            placeholder = { Text("The worker reads the card's comments") },
            modifier = Modifier.weight(1f),
            maxLines = 6,
            enabled = !sending,
            // Stadium pill beside the round send button (hermes-app-nx5).
            shape = MaterialTheme.shapes.extraLarge,
        )
        Spacer(Modifier.width(8.dp))
        if (sending) {
            LoadingIndicator(Modifier.size(40.dp))
        } else {
            TooltipIconButton(Icons.AutoMirrored.Rounded.Send, "Post comment", {
                val posted = text
                scope.launch { if (send(posted) && text == posted) text = "" }
            }, enabled = text.isNotBlank(), tonal = true)
        }
    }
}

@Composable
private fun Folded(title: String, text: String, modifier: Modifier) {
    var expanded by rememberSaveable(title) { mutableStateOf(false) }
    val long = text.length > 400 || text.lines().size > 8
    Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = modifier) {
        Column(Modifier.padding(16.dp).animateContentSize()) {
            Text(title, style = MaterialTheme.typography.labelLargeEmphasized, color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.size(8.dp))
            if (!long || expanded) {
                MarkdownText(text)
            } else {
                Text(text, style = MaterialTheme.typography.bodyMedium, maxLines = 6, overflow = TextOverflow.Ellipsis)
            }
            if (long) {
                TextButton(onClick = { expanded = !expanded }, modifier = Modifier.align(Alignment.End)) { Text(if (expanded) "Show less" else "Show more") }
            }
        }
    }
}
