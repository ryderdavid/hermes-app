package com.ryderdavid.hermes.ui.threads

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.material.icons.rounded.PauseCircle
import androidx.compose.material.icons.rounded.RateReview
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material.icons.rounded.ViewKanban
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ryderdavid.hermes.data.threads.AgentThread
import com.ryderdavid.hermes.data.threads.AgentThreadState
import com.ryderdavid.hermes.data.threads.KanbanThreadStatus
import com.ryderdavid.hermes.ui.theme.LocalHermesColors
import kotlinx.coroutines.delay

/** "12s", "3m 04s", "1h 02m". */
fun formatDuration(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return when {
        s < 60 -> "${s}s"
        s < 3600 -> "${s / 60}m ${(s % 60).toString().padStart(2, '0')}s"
        else -> "${s / 3600}h ${((s / 60) % 60).toString().padStart(2, '0')}m"
    }
}

fun toolsLabel(count: Int) = if (count == 1) "1 tool" else "$count tools"

fun stateLabel(state: AgentThreadState): String = when (state) {
    AgentThreadState.Queued -> "Queued"
    AgentThreadState.Running -> "Running"
    AgentThreadState.NeedsYou -> "Needs you"
    AgentThreadState.Done -> "Done"
    AgentThreadState.Failed -> "Failed"
    AgentThreadState.Stopped -> "Stopped"
}

/** "Running · 3 tools · 1m 04s", with the queue place for a queued thread. */
fun threadStatusLine(thread: AgentThread, now: Long, queuePosition: Int? = null): String {
    val parts = mutableListOf(stateLabel(thread.state))
    if (thread.state == AgentThreadState.Queued && queuePosition != null) parts += "#$queuePosition in line"
    if (thread.toolCount > 0) parts += toolsLabel(thread.toolCount)
    if (thread.state != AgentThreadState.Queued) thread.elapsedMs(now)?.let { parts += formatDuration(it) }
    return parts.joinToString(" · ")
}

/** A clock that ticks every second while [ticking]. */
@Composable
fun rememberNow(ticking: Boolean): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(ticking) {
        now = System.currentTimeMillis()
        while (ticking) {
            delay(1000)
            now = System.currentTimeMillis()
        }
    }
    return now
}

private data class Mark(val icon: ImageVector, val tint: Color)

@Composable
private fun markOf(state: AgentThreadState): Mark? = when (state) {
    AgentThreadState.Running -> null
    AgentThreadState.Queued -> Mark(Icons.Rounded.Schedule, MaterialTheme.colorScheme.outline)
    AgentThreadState.NeedsYou -> Mark(Icons.Rounded.HelpOutline, LocalHermesColors.current.warning)
    AgentThreadState.Done -> Mark(Icons.Rounded.CheckCircle, LocalHermesColors.current.success)
    AgentThreadState.Failed -> Mark(Icons.Rounded.ErrorOutline, MaterialTheme.colorScheme.error)
    AgentThreadState.Stopped -> Mark(Icons.Rounded.StopCircle, MaterialTheme.colorScheme.onSurfaceVariant)
}

/** The thread's state as a small mark: the expressive loading indicator while it runs. */
@Composable
fun ThreadStateMark(state: AgentThreadState, modifier: Modifier = Modifier, size: Dp = 24.dp) {
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        val mark = markOf(state)
        if (mark == null) {
            LoadingIndicator(Modifier.size(size))
        } else {
            Icon(mark.icon, contentDescription = stateLabel(state), tint = mark.tint, modifier = Modifier.size(size * 0.85f))
        }
    }
}

/** A report entry's state, from its raw status. */
fun reportState(status: String?): AgentThreadState =
    com.ryderdavid.hermes.data.threads.ThreadOutcome.finishedState(status)

fun kanbanStatusLabel(status: KanbanThreadStatus) = com.ryderdavid.hermes.data.threads.kanbanJobStatusLabel(status)

/** A Kanban card's status mark. A block is not a question for the person, so it does not borrow Needs you. */
@Composable
fun KanbanStateMark(status: KanbanThreadStatus, modifier: Modifier = Modifier, size: Dp = 24.dp) {
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        val mark = when (status) {
            KanbanThreadStatus.Running -> null
            KanbanThreadStatus.Queued -> Mark(Icons.Rounded.Schedule, MaterialTheme.colorScheme.outline)
            KanbanThreadStatus.Blocked -> Mark(Icons.Rounded.PauseCircle, LocalHermesColors.current.warning)
            KanbanThreadStatus.Review -> Mark(Icons.Rounded.RateReview, MaterialTheme.colorScheme.primary)
            KanbanThreadStatus.Done -> Mark(Icons.Rounded.CheckCircle, LocalHermesColors.current.success)
            KanbanThreadStatus.Closed -> Mark(Icons.Rounded.Archive, MaterialTheme.colorScheme.outline)
            KanbanThreadStatus.Unknown -> Mark(Icons.Rounded.ViewKanban, MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (mark == null) {
            LoadingIndicator(Modifier.size(size))
        } else {
            Icon(mark.icon, contentDescription = kanbanStatusLabel(status), tint = mark.tint, modifier = Modifier.size(size * 0.85f))
        }
    }
}
