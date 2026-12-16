package com.ryderdavid.hermes.ui.threads

import com.ryderdavid.hermes.ui.theme.LocalHermesColors
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import com.ryderdavid.hermes.ui.chat.toolShimmer
import androidx.compose.material.icons.rounded.ViewKanban
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CallSplit
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.PauseCircle
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavKey
import com.ryderdavid.hermes.core.network.friendlyMessage
import com.ryderdavid.hermes.data.chat.ChatController
import com.ryderdavid.hermes.data.threads.AgentThread
import com.ryderdavid.hermes.data.threads.ThreadsState
import com.ryderdavid.hermes.ui.components.ListGroup
import com.ryderdavid.hermes.ui.components.SwitchRow
import com.ryderdavid.hermes.ui.components.TooltipIconButton
import com.ryderdavid.hermes.ui.components.segmentShape
import com.ryderdavid.hermes.ui.navigation.KanbanCardRoute
import com.ryderdavid.hermes.ui.navigation.ThreadRoute
import com.ryderdavid.hermes.ui.util.LocalWorkspace
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** A chat's threads as the chat screen shows them. Null when the chat has no gateway socket. */
@Stable
class ChatThreadsUi(val state: ThreadsState, val actions: ThreadCardActions, val openKanban: (String) -> Unit, private val scope: CoroutineScope) {
    /** The same chat's threads shown with [state] (its Kanban jobs added, kanban-jobs-in-chat). */
    fun withState(state: ThreadsState): ChatThreadsUi = if (state == this.state) this else ChatThreadsUi(state, actions, openKanban, scope)
    fun launch(block: suspend () -> Unit) {
        scope.launch {
            try {
                block()
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                actions.notify(e.friendlyMessage())
            }
        }
    }
}

/**
 * Binds [chat] to its workspace threads controller and collects its state.
 * [sendPrompt] sends a prompt as the person (Let coordinator decide).
 */
@Composable
fun rememberChatThreads(
    chat: ChatController,
    chatTitle: String?,
    onNavigate: (NavKey) -> Unit,
    snackbar: SnackbarHostState,
    sendPrompt: (String) -> Unit,
): ChatThreadsUi? {
    val workspace = LocalWorkspace.current
    val controller = remember(chat) { workspace.threads.forChat(chat) } ?: return null
    val state by controller.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val actions = remember(controller, chatTitle) {
        ThreadCardActions(
            controller = controller,
            openThread = { id -> onNavigate(ThreadRoute(chat.key, id, chatTitle)) },
            sendPrompt = sendPrompt,
            notify = { text -> scope.launch { snackbar.showSnackbar(text) } },
        )
    }
    return remember(state, actions) { ChatThreadsUi(state, actions, { key -> kanbanCardRoute(key)?.let(onNavigate) }, scope) }
}

/** The pill joined to the top of the composer; opens the Threads sheet. Shows nothing without threads. */
@Composable
fun ThreadsComposerPill(ui: ChatThreadsUi, modifier: Modifier = Modifier) {
    val summary = threadsSummary(ui.state) ?: return
    var open by remember { mutableStateOf(false) }
    val live = ui.state.runningCount > 0
    val needsYou = ui.state.needsYouCount > 0
    Surface(
        shape = CircleShape,
        color = if (needsYou) LocalHermesColors.current.warningContainer else MaterialTheme.colorScheme.secondaryContainer,
        contentColor = if (needsYou) LocalHermesColors.current.onWarningContainer else MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = modifier
            .widthIn(max = 840.dp)
            .heightIn(min = 48.dp)
            .semantics { contentDescription = "Threads: $summary" },
        onClick = { open = true },
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (live) {
                ThreadStateMark(com.ryderdavid.hermes.data.threads.AgentThreadState.Running, size = 24.dp)
            } else {
                Icon(Icons.Rounded.AccountTree, null, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(10.dp))
            Text(summary, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            Spacer(Modifier.width(6.dp))
            Icon(Icons.Rounded.ExpandLess, null, modifier = Modifier.size(20.dp))
        }
    }
    if (open) ThreadsSheet(ui, onDismiss = { open = false })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThreadsSheet(
    ui: ChatThreadsUi,
    onDismiss: () -> Unit,
    branchCount: Int = 0,
    onOpenBranchMap: (() -> Unit)? = null,
    onBranchFromLastReply: (() -> Unit)? = null,
) {
    val state = ui.state
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = false)
    val now = rememberNow(state.runningCount > 0)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).navigationBarsPadding().padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column(Modifier.padding(horizontal = 8.dp)) {
                Text("Threads", style = MaterialTheme.typography.headlineSmall)
                val slots = state.slotLimit?.let { limit -> "${state.slotsInUse ?: 0} of $limit slots in use" }
                val note = listOfNotNull(slots, if (state.rosterStale) "May be out of date" else null).joinToString(" · ")
                if (note.isNotEmpty()) Text(note, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (onBranchFromLastReply != null) {
                Surface(
                    onClick = { onDismiss(); onBranchFromLastReply() },
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.CallSplit, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Branch from last reply", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Explore a tangent in a linked chat",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                            )
                        }
                    }
                }
            }
            if (branchCount > 0 && onOpenBranchMap != null) {
                Surface(
                    onClick = { onDismiss(); onOpenBranchMap() },
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.AccountTree, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Chat branches ($branchCount)", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "View the branch map for this conversation",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            val active = state.active
            if (active.isNotEmpty()) ThreadGroup("Coordinator workers", active, state, now, ui, onDismiss)
            val finished = state.finished
            if (finished.isNotEmpty()) ThreadGroup("Finished workers", finished, state, now, ui, onDismiss)
            if (state.kanban.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        "Kanban jobs",
                        style = MaterialTheme.typography.labelLargeEmphasized,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(start = 16.dp, bottom = 6.dp),
                    )
                    state.kanban.forEachIndexed { i, card ->
                        val running = card.status == com.ryderdavid.hermes.data.threads.KanbanThreadStatus.Running
                        ThreadRow(
                            title = card.title,
                            supporting = kanbanJobSupporting(card),
                            // Running: the board icon, and the row shimmers like a running tool.
                            mark = {
                                if (running) {
                                    Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
                                        Icon(Icons.Rounded.ViewKanban, contentDescription = "Running", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                                    }
                                } else {
                                    KanbanStateMark(card.status)
                                }
                            },
                            shape = segmentShape(i, state.kanban.size, outer = 20),
                            onClick = if (card.board.isNotEmpty()) ({ onDismiss(); ui.openKanban(card.key) }) else null,
                            modifier = Modifier.toolShimmer(running),
                        )
                    }
                }
            }
            if (!state.hasThreads && state.kanban.isEmpty() && branchCount == 0) {
                Text(
                    "No background worker threads or branches in this chat yet.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
            }
            if (state.support.roster) {
                ListGroup(title = "Settings") {
                    item {
                        SwitchRow(
                            "Pause new threads",
                            checked = state.paused,
                            onCheckedChange = { on -> ui.launch { ui.actions.controller.setPaused(on) } },
                            supporting = "For every chat on this Hermes. Running threads carry on.",
                            icon = Icons.Rounded.PauseCircle,
                        )
                    }
                    if (state.support.coordinatorMode) {
                        item {
                            SwitchRow(
                                "Coordinator mode",
                                checked = state.coordinatorMode == true,
                                onCheckedChange = { on -> ui.launch { ui.actions.controller.setCoordinatorMode(on) } },
                                supporting = "This chat hands work to threads and checks their results.",
                                icon = Icons.Rounded.Hub,
                            )
                        }
                    }
                }
            }
            if (state.active.any { it.state.isLive }) {
                OutlinedButton(
                    onClick = {
                        ui.launch {
                            val n = ui.actions.controller.stopAll()
                            ui.actions.notify(if (n == 1) "Stopped 1 thread" else "Stopped $n threads")
                        }
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    Icon(Icons.Rounded.Stop, null)
                    Spacer(Modifier.width(8.dp))
                    Text("Stop all threads")
                }
            }
        }
    }
}

@Composable
private fun ThreadGroup(title: String, threads: List<AgentThread>, state: ThreadsState, now: Long, ui: ChatThreadsUi, onDismiss: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            title,
            style = MaterialTheme.typography.labelLargeEmphasized,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 16.dp, bottom = 6.dp),
        )
        threads.forEachIndexed { i, t ->
            val openable = !t.id.startsWith("failed:")
            ThreadRow(
                title = t.displayTitle,
                supporting = listOfNotNull(threadStatusLine(t, now, state.queuePositions[t.id]), if (t.state.isLive) t.currentAction(now) else t.resultLine)
                    .joinToString("\n"),
                mark = { ThreadStateMark(t.state) },
                shape = segmentShape(i, threads.size, outer = 20),
                onClick = if (openable) ({ onDismiss(); ui.actions.openThread(t.id) }) else null,
                trailing = if (t.state.isLive) ({
                    TooltipIconButton(Icons.Rounded.Stop, "Stop ${t.displayTitle}", { ui.launch { ui.actions.controller.stop(t.id) } })
                }) else null,
            )
        }
    }
}

/** A Kanban job row's line: "Merged · hermes-android · hermes-app-1vt" (status · board · bead). */
internal fun kanbanJobSupporting(card: com.ryderdavid.hermes.data.threads.KanbanThread): String {
    val merged = card.status == com.ryderdavid.hermes.data.threads.KanbanThreadStatus.Done &&
        card.update?.trimStart()?.startsWith("merged", ignoreCase = true) == true
    val status = when {
        merged -> "Merged"
        card.status == com.ryderdavid.hermes.data.threads.KanbanThreadStatus.Unknown -> null
        else -> kanbanStatusLabel(card.status)
    }
    return listOfNotNull(status, card.board.takeIf { it.isNotBlank() }, card.bead).joinToString(" · ")
}

/** A chat-launched card's key (`board/task_id`) as the stock Kanban card screen's route. */
internal fun kanbanCardRoute(cardKey: String): KanbanCardRoute? {
    val board = cardKey.substringBefore('/', "").takeIf { it.isNotEmpty() } ?: return null
    val task = cardKey.substringAfter('/', "").takeIf { it.isNotEmpty() } ?: return null
    return KanbanCardRoute(board, task)
}
