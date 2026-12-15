package com.ryderdavid.hermes.ui.threads

import com.ryderdavid.hermes.ui.components.HermesTextField
import com.ryderdavid.hermes.ui.theme.LocalHermesColors
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ryderdavid.hermes.core.model.TranscriptItem
import com.ryderdavid.hermes.core.network.friendlyMessage
import com.ryderdavid.hermes.data.threads.AgentThreadState
import com.ryderdavid.hermes.data.threads.AgentThreadsController
import com.ryderdavid.hermes.data.threads.ThreadAnsweredBy
import com.ryderdavid.hermes.data.threads.ThreadMessageAnnotation
import com.ryderdavid.hermes.data.threads.ThreadQuestionClosedException
import com.ryderdavid.hermes.data.threads.ThreadQuestionState
import com.ryderdavid.hermes.data.threads.ThreadReplyWire
import com.ryderdavid.hermes.data.threads.ThreadReportEntry
import com.ryderdavid.hermes.data.threads.ThreadsState
import com.ryderdavid.hermes.ui.chat.MarkdownText
import com.ryderdavid.hermes.ui.components.TooltipIconButton
import com.ryderdavid.hermes.ui.components.segmentShape
import kotlinx.coroutines.launch

/** What a thread card needs from the chat around it. */
class ThreadCardActions(
    val controller: AgentThreadsController,
    /** Opens the thread's page. */
    val openThread: (String) -> Unit,
    /** Sends a prompt to the coordinator as the person (Let coordinator decide). */
    val sendPrompt: (String) -> Unit,
    /** Shows a short message (snackbar). */
    val notify: (String) -> Unit,
    /** False on a thread's own page, where "Open thread" would lead nowhere. */
    val canOpenThread: Boolean = true,
)

/** One thread decoration row of the chat transcript. */
@Composable
fun ThreadDecorationRow(item: TranscriptItem.Decoration, state: ThreadsState, actions: ThreadCardActions, modifier: Modifier = Modifier) {
    when (item) {
        is ThreadsStartedRow -> ThreadsStartedCard(item, state, actions, modifier)
        is ThreadMessageRow -> ThreadMessageCard(item.message, state, actions, modifier)
        is ThreadReportRow -> ThreadReportCard(item, state, actions, modifier)
        else -> Unit
    }
}

@Composable
private fun CardHeader(icon: ImageVector, title: String, modifier: Modifier = Modifier, tint: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.primary) {
    Row(modifier.padding(start = 4.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A row in a segmented group: state mark, title, status line and a chevron. */
@Composable
fun ThreadRow(
    title: String,
    supporting: String?,
    mark: @Composable () -> Unit,
    shape: androidx.compose.ui.graphics.Shape,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    Surface(shape = shape, color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = modifier.fillMaxWidth()) {
        Row(
            Modifier
                .then(if (onClick != null) Modifier.clickable(onClickLabel = "Open thread", onClick = onClick) else Modifier)
                .heightIn(min = 56.dp)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            mark()
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (supporting != null) {
                    Text(supporting, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            when {
                trailing != null -> trailing()
                onClick != null -> Icon(Icons.Rounded.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun ThreadsStartedCard(row: ThreadsStartedRow, state: ThreadsState, actions: ThreadCardActions, modifier: Modifier) {
    val threads = row.threadIds.mapNotNull(state::thread)
    if (threads.isEmpty()) return
    val now = rememberNow(threads.any { it.state.isLive })
    Column(modifier.fillMaxWidth()) {
        CardHeader(Icons.Rounded.AccountTree, if (threads.size == 1) "Started 1 thread" else "Started ${threads.size} threads")
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            threads.forEachIndexed { i, t ->
                val action = if (t.state.isLive) t.currentAction(now) else t.resultLine
                ThreadRow(
                    title = t.displayTitle,
                    supporting = listOfNotNull(threadStatusLine(t, now, state.queuePositions[t.id]), action).joinToString("\n"),
                    mark = { ThreadStateMark(t.state) },
                    shape = segmentShape(i, threads.size, outer = 20),
                    onClick = if (t.id.startsWith("failed:")) null else ({ actions.openThread(t.id) }),
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ThreadMessageCard(message: ThreadMessageAnnotation, state: ThreadsState, actions: ThreadCardActions, modifier: Modifier = Modifier) {
    val thread = state.thread(message.subagentId)
    val goal = message.goal ?: thread?.displayTitle ?: "Thread"
    val scope = rememberCoroutineScope()
    Column(modifier.fillMaxWidth()) {
        CardHeader(
            if (message.isQuestion) Icons.Rounded.HelpOutline else Icons.Rounded.Forum,
            if (message.isQuestion) "$goal asks" else "$goal · update",
            tint = if (message.isQuestion) LocalHermesColors.current.warning else MaterialTheme.colorScheme.primary,
        )
        Surface(
            shape = MaterialTheme.shapes.large,
            color = if (message.isQuestion) LocalHermesColors.current.warningContainer else MaterialTheme.colorScheme.surfaceContainerLow,
            contentColor = if (message.isQuestion) LocalHermesColors.current.onWarningContainer else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(16.dp).animateContentSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (message.text.isNotBlank()) MarkdownText(message.text)
                val qid = message.questionId
                if (message.isQuestion && qid != null) {
                    val record = state.questionRecord(message.subagentId, qid)
                    when (record.state) {
                        ThreadQuestionState.Pending -> {
                            var reply by rememberSaveable(qid) { mutableStateOf("") }
                            var sending by remember { mutableStateOf(false) }
                            fun send(text: String) {
                                if (text.isBlank() || sending) return
                                sending = true
                                scope.launch {
                                    try {
                                        actions.controller.reply(message.subagentId, qid, text.trim())
                                        reply = ""
                                    } catch (e: ThreadQuestionClosedException) {
                                        actions.notify(e.message ?: "No longer waiting for an answer.")
                                    } catch (e: Exception) {
                                        if (e is kotlinx.coroutines.CancellationException) throw e
                                        actions.notify("Couldn't send the answer: ${e.friendlyMessage()}")
                                    } finally {
                                        sending = false
                                    }
                                }
                            }
                            if (message.options.isNotEmpty()) {
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    message.options.forEach { option ->
                                        SuggestionChip(onClick = { send(option) }, label = { Text(option) }, enabled = !sending)
                                    }
                                }
                            }
                            HermesTextField(
                                value = reply,
                                onValueChange = { reply = it },
                                placeholder = { Text("Answer the thread…") },
                                enabled = !sending,
                                shape = MaterialTheme.shapes.extraLarge,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                                keyboardActions = KeyboardActions(onSend = { send(reply) }),
                                trailingIcon = { TooltipIconButton(Icons.AutoMirrored.Rounded.Send, "Send answer", { send(reply) }, enabled = reply.isNotBlank() && !sending) },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                FilledTonalButton(
                                    onClick = {
                                        actions.controller.markCoordinatorDeciding(message.subagentId, qid)
                                        actions.sendPrompt(ThreadReplyWire.coordinatorDecidePrompt(message.subagentId))
                                    },
                                    enabled = !sending,
                                ) { Text("Let coordinator decide") }
                                Spacer(Modifier.weight(1f))
                                if (actions.canOpenThread) TextButton(onClick = { actions.openThread(message.subagentId) }) { Text("Open thread") }
                            }
                        }
                        else -> {
                            Text(questionOutcome(record.state, record.answer, record.answeredBy), style = MaterialTheme.typography.labelLarge)
                            if (actions.canOpenThread) TextButton(onClick = { actions.openThread(message.subagentId) }) { Text("Open thread") }
                        }
                    }
                } else {
                    if (actions.canOpenThread) TextButton(onClick = { actions.openThread(message.subagentId) }, modifier = Modifier.align(Alignment.End)) { Text("Open thread") }
                }
            }
        }
    }
}

private fun questionOutcome(state: ThreadQuestionState, answer: String?, by: ThreadAnsweredBy?): String = when (state) {
    ThreadQuestionState.Deciding -> "Waiting for the coordinator to answer…"
    ThreadQuestionState.Answered -> {
        val who = if (by == ThreadAnsweredBy.Coordinator) "The coordinator answered" else "You answered"
        if (answer.isNullOrBlank()) who else "$who: $answer"
    }
    ThreadQuestionState.Expired -> "No answer in time. The thread went on without one."
    ThreadQuestionState.Cancelled -> "The thread stopped waiting."
    ThreadQuestionState.Closed -> "No longer waiting for an answer."
    ThreadQuestionState.Pending -> ""
}

@Composable
private fun ThreadReportCard(row: ThreadReportRow, state: ThreadsState, actions: ThreadCardActions, modifier: Modifier) {
    val entries = row.report.entries
    val title = when {
        row.report.earlyFailure -> "A thread failed"
        entries.size == 1 -> "Thread finished"
        else -> "${entries.size} threads finished"
    }
    Column(modifier.fillMaxWidth()) {
        CardHeader(Icons.Rounded.TaskAlt, title)
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            entries.forEachIndexed { i, entry -> ReportEntry(entry, state, actions, segmentShape(i, entries.size, outer = 20)) }
        }
    }
}

@Composable
private fun ReportEntry(entry: ThreadReportEntry, state: ThreadsState, actions: ThreadCardActions, shape: androidx.compose.ui.graphics.Shape) {
    val known = entry.subagentId?.let(state::thread)
    val threadState = known?.state?.takeIf { it.isActive } ?: reportState(entry.status)
    var expanded by rememberSaveable(entry.subagentId, entry.taskIndex) { mutableStateOf(false) }
    val meta = buildList {
        add(if (known?.state?.isActive == true) "Continued · ${stateLabel(known.state)}" else stateLabel(threadState))
        entry.toolCount?.takeIf { it > 0 }?.let { add(toolsLabel(it)) }
        entry.durationSeconds?.let { add(formatDuration((it * 1000).toLong())) }
    }.joinToString(" · ")
    Surface(shape = shape, color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp).animateContentSize()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ThreadStateMark(threadState)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(known?.displayTitle ?: entry.goal ?: "Thread", style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            val summary = entry.summary
            if (!summary.isNullOrBlank()) {
                Spacer(Modifier.size(8.dp))
                if (expanded) {
                    MarkdownText(summary)
                } else {
                    Text(summary, style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                if (!summary.isNullOrBlank() && summary.length > 160) {
                    TextButton(onClick = { expanded = !expanded }) { Text(if (expanded) "Show less" else "Show more") }
                }
                val id = entry.subagentId
                if (id != null && actions.canOpenThread) {
                    TextButton(onClick = {
                        actions.controller.rememberFinished(id, entry.goal, entry.status, entry.toolCount, entry.durationSeconds, entry.summary, entry.childSessionId)
                        actions.openThread(id)
                    }) { Text("Open thread") }
                }
            }
        }
    }
}

/** "2 running · 1 needs you", "3 threads · all done": what the composer pill says. */
fun threadsSummary(state: ThreadsState): String? {
    val total = state.threads.size + state.kanban.size
    if (total == 0) return null
    val parts = mutableListOf<String>()
    if (state.needsYouCount > 0) parts += "${state.needsYouCount} needs you"
    if (state.runningCount > 0) parts += "${state.runningCount} running"
    val queued = state.threads.values.count { it.state == AgentThreadState.Queued }
    if (queued > 0) parts += "$queued queued"
    if (parts.isEmpty()) return if (total == 1) "1 thread · done" else "$total threads · all done"
    return parts.joinToString(" · ")
}
