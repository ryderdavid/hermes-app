package com.ryderdavid.hermes.ui.boards

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material.icons.rounded.Token
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ryderdavid.hermes.data.kanban.BeadLink
import com.ryderdavid.hermes.data.kanban.BeadState
import com.ryderdavid.hermes.data.kanban.KanbanColumn
import com.ryderdavid.hermes.data.kanban.KanbanTask
import com.ryderdavid.hermes.data.kanban.KanbanWorker
import com.ryderdavid.hermes.ui.theme.LocalHermesColors

/** Board columns in the order a lane row or tab row shows them. */
val BoardColumnOrder = listOf(KanbanColumn.InProgress, KanbanColumn.Ready, KanbanColumn.Blocked, KanbanColumn.Other, KanbanColumn.Done)

fun columnLabel(column: KanbanColumn) = when (column) {
    KanbanColumn.InProgress -> "In progress"
    KanbanColumn.Ready -> "Ready"
    KanbanColumn.Blocked -> "Blocked"
    KanbanColumn.Done -> "Done"
    KanbanColumn.Other -> "Other open"
}

/** A Kanban status in words. */
fun statusLabel(status: String) = when (status) {
    "triage" -> "Triage"
    "todo" -> "To do"
    "scheduled" -> "Scheduled"
    "ready" -> "Ready"
    "running" -> "Running"
    "blocked" -> "Blocked"
    "review" -> "In review"
    "done" -> "Done"
    "archived" -> "Archived"
    else -> status.replace('_', ' ').replaceFirstChar { it.uppercase() }
}

fun beadStateLabel(state: BeadState, raw: String?) = when (state) {
    BeadState.Open -> "open"
    BeadState.InProgress -> "in progress"
    BeadState.Blocked -> "blocked"
    BeadState.Closed -> "closed"
    BeadState.Other -> raw ?: "unknown"
}

/** "t_af5870a6 · P2". */
fun cardIdLine(task: KanbanTask) = listOfNotNull(task.id, task.priority.takeIf { it != 0 }?.let { "P$it" }).joinToString(" · ")

/** "updated just now", "updated 4 min ago". */
fun updatedLabel(readAt: Long?, now: Long): String? {
    val at = readAt ?: return null
    val minutes = ((now - at) / 60_000).coerceAtLeast(0)
    return if (minutes < 1) "updated just now" else "updated $minutes min ago"
}

/** "40 s", "4 min", "1 h 12 min" from seconds. */
fun durationLabel(seconds: Long): String = when {
    seconds < 60 -> "${seconds.coerceAtLeast(0)} s"
    seconds < 3600 -> "${seconds / 60} min"
    else -> "${seconds / 3600} h ${(seconds % 3600) / 60} min"
}

/** What the card's worker is doing or last did, in one line. [nowMs] is the phone's clock. */
fun runLine(task: KanbanTask, worker: KanbanWorker?, nowMs: Long): String? {
    val now = nowMs / 1000
    return when {
        task.running -> {
            val started = worker?.startedAt ?: task.currentRunStartedAt
            listOfNotNull(
                (worker?.profile ?: task.assignee)?.let { "Worker $it" } ?: "Worker",
                started?.let { "running ${durationLabel(now - it)}" } ?: "running",
                (worker?.lastHeartbeatAt ?: task.lastHeartbeatAt)?.let { "heartbeat ${durationLabel(now - it)} ago" },
            ).joinToString(" · ")
        }
        task.consecutiveFailures > 0 && task.lastFailureError != null -> "Last run failed: ${task.lastFailureError}"
        task.status == "blocked" -> task.latestSummary?.let { "Blocked: $it" } ?: task.blockKind?.let { "Blocked: ${it.replace('_', ' ')}" }
        task.status == "ready" && task.assignee != null -> "Waiting for a worker"
        else -> task.latestSummary
    }
}

/** The container and content colours of a status chip, from scheme roles only. */
@Composable
fun statusColors(status: String): Pair<Color, Color> {
    val scheme = MaterialTheme.colorScheme
    val hermes = LocalHermesColors.current
    return when (status) {
        "running" -> scheme.primaryContainer to scheme.onPrimaryContainer
        "blocked" -> scheme.errorContainer to scheme.onErrorContainer
        "review" -> scheme.secondaryContainer to scheme.onSecondaryContainer
        "done" -> hermes.successContainer to hermes.onSuccessContainer
        else -> scheme.surfaceContainerHighest to scheme.onSurfaceVariant
    }
}

/** A card's status: "Running · run 4" with a loading mark while a worker runs. */
@Composable
fun StatusChip(task: KanbanTask, modifier: Modifier = Modifier) {
    val (container, content) = statusColors(task.status)
    Surface(shape = CircleShape, color = container, contentColor = content, modifier = modifier) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            if (task.running) {
                LoadingIndicator(Modifier.size(16.dp), color = content)
                Spacer(Modifier.width(6.dp))
            }
            val run = task.currentRunId?.takeIf { task.running }?.let { " · run $it" }.orEmpty()
            Text(statusLabel(task.status) + run, style = MaterialTheme.typography.labelMedium, maxLines = 1)
        }
    }
}

/** The card's bead: "ext-trial-1lq · closed". */
@Composable
fun BeadChip(beadId: String, state: BeadState, raw: String?, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val hermes = LocalHermesColors.current
    val (container, content) = when (state) {
        BeadState.Closed -> hermes.successContainer to hermes.onSuccessContainer
        BeadState.Blocked -> scheme.errorContainer to scheme.onErrorContainer
        BeadState.InProgress -> scheme.tertiaryContainer to scheme.onTertiaryContainer
        else -> scheme.surfaceContainerHigh to scheme.onSurfaceVariant
    }
    Surface(shape = CircleShape, color = container, contentColor = content, modifier = modifier.semantics { contentDescription = "Bead $beadId, ${beadStateLabel(state, raw)}" }) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Token, null, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(4.dp))
            Text("$beadId · ${beadStateLabel(state, raw)}", style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun Meta(icon: ImageVector, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(4.dp))
        Text(text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
}

/** Pulsing circular indicator for live running workers. */
@Composable
fun PulsingLiveDot(
    color: Color = MaterialTheme.colorScheme.primary,
    modifier: Modifier = Modifier,
) {
    val transition = rememberInfiniteTransition(label = "live-dot")
    val alpha by transition.animateFloat(
        initialValue = 1f,
        targetValue = 0.25f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "live-dot-alpha",
    )
    Box(
        modifier
            .size(8.dp)
            .alpha(alpha)
            .clip(CircleShape)
            .background(color),
    )
}

/** One Kanban card on the board: status, worker and run, and its bead when the bridge knows one. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun KanbanCardTile(
    task: KanbanTask,
    worker: KanbanWorker?,
    bead: BeadLink?,
    now: Long,
    onClick: () -> Unit,
    onWatchLive: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val needsYou = task.status == "blocked"
    val elapsed = if (task.running) {
        (worker?.startedAt ?: task.currentRunStartedAt)?.let { durationLabel((now / 1000) - it) }
    } else null
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        color = if (needsYou) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
        contentColor = if (needsYou) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurface,
        modifier = modifier.fillMaxWidth().heightIn(min = 48.dp).semantics { contentDescription = "${task.title}, ${statusLabel(task.status)}, ${task.id}" },
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(if (task.children > 0) Icons.Rounded.AccountTree else Icons.Rounded.TaskAlt, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(cardIdLine(task), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                if (task.running) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    ) {
                        Row(
                            Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            PulsingLiveDot(color = MaterialTheme.colorScheme.onPrimaryContainer)
                            Text(
                                text = elapsed?.let { "Live · $it" } ?: "Live",
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
            Text(task.title, style = MaterialTheme.typography.titleSmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                StatusChip(task)
                bead?.let { BeadChip(it.beadId, it.state, it.linkState) }
            }
            runLine(task, worker, now)?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            val hasMeta = task.assignee != null || task.parents > 0 || task.commentCount > 0 || (task.running && onWatchLive != null)
            if (hasMeta) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        task.assignee?.let { Meta(Icons.Rounded.Person, it) }
                        if (task.parents > 0) Meta(Icons.Rounded.HourglassTop, "Depends on ${task.parents}")
                        if (task.commentCount > 0) Meta(Icons.Rounded.ChatBubbleOutline, "${task.commentCount}")
                    }
                    if (task.running && onWatchLive != null) {
                        FilledTonalButton(
                            onClick = onWatchLive,
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            ),
                        ) {
                            Icon(Icons.Rounded.PlayArrow, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Watch Live", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

/** The small count badge beside a column name. */
@Composable
fun CountBadge(count: Int, modifier: Modifier = Modifier) {
    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHighest, modifier = modifier) {
        Text("$count", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp))
    }
}
