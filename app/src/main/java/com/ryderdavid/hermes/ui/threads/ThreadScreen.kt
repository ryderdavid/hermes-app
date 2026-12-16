package com.ryderdavid.hermes.ui.threads

import com.ryderdavid.hermes.ui.components.HermesTextField
import com.ryderdavid.hermes.ui.components.belowHeader
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ryderdavid.hermes.core.model.Role as ChatRole
import com.ryderdavid.hermes.core.model.TranscriptItem
import com.ryderdavid.hermes.data.threads.AgentThread
import com.ryderdavid.hermes.data.threads.AgentThreadState
import com.ryderdavid.hermes.data.threads.ThreadMessageAnnotation
import com.ryderdavid.hermes.data.threads.ThreadMessageKind
import com.ryderdavid.hermes.data.threads.ThreadSteerStatus
import com.ryderdavid.hermes.ui.chat.AssistantMessage
import com.ryderdavid.hermes.ui.chat.MarkdownText
import com.ryderdavid.hermes.ui.chat.NoticeRow
import com.ryderdavid.hermes.ui.chat.ToolGroup
import com.ryderdavid.hermes.ui.chat.UserMessage
import com.ryderdavid.hermes.ui.components.HermesScaffold
import com.ryderdavid.hermes.ui.components.MessageState
import com.ryderdavid.hermes.ui.components.ReadableWidth
import com.ryderdavid.hermes.ui.components.TooltipIconButton
import com.ryderdavid.hermes.ui.navigation.ThreadRoute
import com.ryderdavid.hermes.ui.util.LocalWorkspace
import kotlinx.coroutines.launch

@Composable
fun ThreadScreen(route: ThreadRoute, onBack: () -> Unit) {
    val workspace = LocalWorkspace.current
    val vm = viewModel(key = "thread-${route.chatKey}-${route.threadId}") { ThreadViewModel(workspace, route.chatKey, route.threadId) }
    val thread by vm.thread.collectAsStateWithLifecycle()
    val body by vm.body.collectAsStateWithLifecycle()
    val steer by vm.steer.collectAsStateWithLifecycle()
    val controller = vm.controller
    val threadsState = controller?.state?.collectAsStateWithLifecycle()?.value
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    LaunchedEffect(vm) { vm.messages.collect { snackbar.showSnackbar(it) } }

    val t = thread
    val now = rememberNow(t?.state?.isLive == true)
    HermesScaffold(
        title = t?.displayTitle ?: "Thread",
        subtitle = route.chatTitle?.takeIf { it.isNotBlank() }?.let { "Thread of $it" } ?: "Thread",
        onBack = onBack,
        snackbarHostState = snackbar,
        collapsible = false,
        ownsBottomEdge = true,
        actions = {
            if (t?.state?.isLive == true) TooltipIconButton(Icons.Rounded.Stop, "Stop thread", vm::stop)
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).imePadding()) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp).belowHeader(),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    val m = Modifier.widthIn(max = ReadableWidth.dp).fillMaxWidth()
                    if (t != null) {
                        item(key = "status") { StatusPanel(t, now, threadsState?.queuePositions?.get(t.id), m) }
                        val question = t.pendingQuestion
                        if (question != null && controller != null && threadsState != null) {
                            item(key = "question-${question.questionId}") {
                                ThreadMessageCard(
                                    ThreadMessageAnnotation(
                                        messageId = question.questionId,
                                        kind = ThreadMessageKind.Question,
                                        text = question.text,
                                        subagentId = t.id,
                                        goal = t.displayTitle,
                                        questionId = question.questionId,
                                        options = question.options,
                                    ),
                                    threadsState,
                                    ThreadCardActions(
                                        controller = controller,
                                        openThread = {},
                                        canOpenThread = false,
                                        sendPrompt = { prompt -> workspace.chatByKey(route.chatKey)?.send(prompt) },
                                        notify = { msg -> scope.launch { snackbar.showSnackbar(msg) } },
                                    ),
                                    m,
                                )
                            }
                        }
                        if (t.goal.isNotBlank()) item(key = "task") { TaskDisclosure(t.goal, m) }
                    }
                    when (val b = body) {
                        ThreadBody.Loading -> item(key = "loading") { Box(m.padding(24.dp), contentAlignment = Alignment.Center) { LoadingIndicator() } }
                        is ThreadBody.Unavailable -> item(key = "unavailable") {
                            Text(b.reason, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = m.padding(8.dp))
                        }
                        is ThreadBody.Items -> items(b.items, key = { it.key }) { item ->
                            when (item) {
                                is TranscriptItem.Message -> if (item.role == ChatRole.User) UserMessage(item, m) else AssistantMessage(
                                    item, showReasoning = true, modifier = m,
                                    recoveredEdits = if (com.ryderdavid.hermes.data.chat.FileMutationNotices.mayContain(item.text)) {
                                        remember(b.items) { com.ryderdavid.hermes.data.chat.FileMutationNotices.recoveries(b.items) }[item.key].orEmpty()
                                    } else emptySet(),
                                )
                                is TranscriptItem.Tools -> ToolGroup(item, m)
                                is TranscriptItem.Notice -> NoticeRow(item, m)
                                else -> Unit
                            }
                        }
                    }
                    if (t == null && controller != null) {
                        item(key = "gone") { MessageState(Icons.Rounded.Stop, "Thread not found", body = "The chat no longer lists this thread.") }
                    }
                }
                // The list fades into the reply bar (the shared bottom fade, nothing solid under it).
                com.ryderdavid.hermes.ui.components.BottomFade(solid = 0.dp, modifier = Modifier.align(Alignment.BottomCenter))
            }
            if (t != null && controller != null && threadsState != null) {
                val support = threadsState.support
                when {
                    t.state.isLive && support.steer && t.acceptingSteer != false -> InputBar(
                        placeholder = "Steer this thread…",
                        actionLabel = "Send steer",
                        note = steer?.let { steerNote(it.status) },
                        draftKey = com.ryderdavid.hermes.data.chat.Drafts.key(workspace.connection.id, "thread:${route.chatKey}:${t.id}:steer"),
                        onSend = vm::steer,
                    )
                    t.state.isFinished && support.continueThreads && !t.id.startsWith("failed:") -> InputBar(
                        placeholder = "Send a follow-up…",
                        actionLabel = "Send follow-up",
                        note = null,
                        draftKey = com.ryderdavid.hermes.data.chat.Drafts.key(workspace.connection.id, "thread:${route.chatKey}:${t.id}:follow-up"),
                        onSend = vm::continueThread,
                    )
                }
            }
        }
    }
}

private fun steerNote(status: ThreadSteerStatus) = when (status) {
    ThreadSteerStatus.Sending -> "Sending…"
    ThreadSteerStatus.Sent -> "Queued for the thread's next step"
    ThreadSteerStatus.Acknowledged -> "The thread picked it up"
    ThreadSteerStatus.DidNotLand -> "The thread finished before it could take it"
}

@Composable
private fun StatusPanel(t: AgentThread, now: Long, queuePosition: Int?, modifier: Modifier) {
    Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainer, modifier = modifier) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ThreadStateMark(t.state, size = 32.dp)
                Spacer(Modifier.width(12.dp))
                Text(threadStatusLine(t, now, queuePosition), style = MaterialTheme.typography.titleMedium)
            }
            val action = if (t.state.isLive) t.currentAction(now) else t.resultLine
            if (!action.isNullOrBlank()) Text(action, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            val details = listOfNotNull(
                t.model?.let { "Model: $it" },
                t.lastTool?.takeIf { t.state.isLive }?.let { "Last tool: $it" },
                t.runtime?.agent?.let { "Runs on $it" },
            )
            if (details.isNotEmpty()) Text(details.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
            if (t.state == AgentThreadState.Failed && !t.summary.isNullOrBlank()) {
                Text(t.summary, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun TaskDisclosure(goal: String, modifier: Modifier) {
    var open by rememberSaveable { mutableStateOf(false) }
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = modifier) {
        Column(Modifier.animateContentSize()) {
            Row(
                Modifier
                    .clickable(role = Role.Button, onClickLabel = if (open) "Hide task" else "Show task") { open = !open }
                    .semantics { stateDescription = if (open) "Expanded" else "Collapsed" }
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Task from the coordinator", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                Icon(if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null)
            }
            if (open) MarkdownText(goal, Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp))
        }
    }
}

@Composable
private fun InputBar(placeholder: String, actionLabel: String, note: String?, draftKey: String, onSend: (String) -> Unit) {
    var field by com.ryderdavid.hermes.ui.components.rememberPersistedDraft(draftKey)
    val text = field.text
    val send = {
        if (text.isNotBlank()) {
            onSend(text.trim())
            field = androidx.compose.ui.text.input.TextFieldValue()
        }
    }
    Column(
        Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (note != null) Text(note, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 4.dp))
        HermesTextField(
            value = field,
            onValueChange = { field = it },
            placeholder = { Text(placeholder) },
            shape = MaterialTheme.shapes.extraLarge,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(onSend = { send() }),
            trailingIcon = { TooltipIconButton(Icons.AutoMirrored.Rounded.Send, actionLabel, { send() }, enabled = text.isNotBlank()) },
            modifier = Modifier.widthIn(max = 840.dp).fillMaxWidth(),
        )
    }
}
