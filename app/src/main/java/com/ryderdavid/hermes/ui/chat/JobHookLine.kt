package com.ryderdavid.hermes.ui.chat

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.PauseCircle
import androidx.compose.material.icons.rounded.RateReview
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.ViewKanban
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ryderdavid.hermes.data.threads.ChatJobView
import com.ryderdavid.hermes.data.threads.KanbanThreadStatus
import com.ryderdavid.hermes.ui.navigation.KanbanCardRoute
import com.ryderdavid.hermes.ui.theme.LocalHermesColors

/** Test tag of a hook line drawn with the running shimmer. */
const val JobHookShimmerTag = "jobHookShimmer"

/** The route a job's line opens: its card screen (Watch live from there). Null without a board. */
fun jobCardRoute(job: ChatJobView): KanbanCardRoute? =
    job.board?.takeIf { it.isNotBlank() }?.let { KanbanCardRoute(it, job.job.card, job.title) }

/**
 * The quiet line under the reply that started a Kanban job (kanban-jobs-in-chat): an elbow hooked
 * to the reply, the board icon, the card's title and its status mark. While the card runs there is
 * no mark: the whole line carries the tool-use shimmer instead. Tapping it opens the card.
 */
@Composable
fun JobHookLine(job: ChatJobView, onOpen: ((KanbanCardRoute) -> Unit)?, modifier: Modifier = Modifier) {
    val running = job.status == KanbanThreadStatus.Running
    val closed = job.status == KanbanThreadStatus.Closed
    val route = jobCardRoute(job)
    val label = job.statusLabel
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val textColor = when {
        running -> MaterialTheme.colorScheme.onSurface
        closed -> MaterialTheme.colorScheme.outline
        else -> muted
    }
    Row(
        modifier = modifier
            .padding(start = 10.dp)
            .clip(MaterialTheme.shapes.small)
            .then(if (route != null && onOpen != null) Modifier.clickable(role = Role.Button, onClickLabel = "Open card") { onOpen(route) } else Modifier)
            .heightIn(min = 32.dp)
            .padding(end = 6.dp)
            .semantics { contentDescription = listOfNotNull("Kanban job", job.title, label).joinToString(", ") }
            .then(if (running) Modifier.testTag(JobHookShimmerTag) else Modifier)
            .toolShimmer(running),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Start,
    ) {
        HookElbow(MaterialTheme.colorScheme.outline)
        Spacer(Modifier.width(6.dp))
        Icon(Icons.Rounded.ViewKanban, contentDescription = null, tint = muted, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(
            job.title,
            style = MaterialTheme.typography.bodyMedium,
            color = textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        if (!running) {
            if (closed) {
                Spacer(Modifier.width(6.dp))
                Text("Closed", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.outline, maxLines = 1)
            } else {
                jobMark(job)?.let { (icon, tint) ->
                    Spacer(Modifier.width(6.dp))
                    Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(14.dp))
                }
            }
        }
    }
}

/** A job's status mark; null while it runs (the shimmer shows that), when closed, or unknown. */
@Composable
internal fun jobMark(job: ChatJobView): Pair<ImageVector, Color>? = when (job.status) {
    KanbanThreadStatus.Done -> Icons.Rounded.CheckCircle to LocalHermesColors.current.success
    KanbanThreadStatus.Blocked -> Icons.Rounded.PauseCircle to LocalHermesColors.current.warning
    KanbanThreadStatus.Queued -> Icons.Rounded.Schedule to MaterialTheme.colorScheme.outline
    KanbanThreadStatus.Review -> Icons.Rounded.RateReview to MaterialTheme.colorScheme.primary
    KanbanThreadStatus.Running, KanbanThreadStatus.Closed, KanbanThreadStatus.Unknown -> null
}

/** The 12dp elbow joining the line to the reply above it. */
@Composable
private fun HookElbow(color: Color, width: Dp = 12.dp, height: Dp = 14.dp) {
    Canvas(Modifier.size(width, height).offset(y = (-5).dp)) {
        val stroke = 1.5.dp.toPx()
        val r = 7.dp.toPx()
        val x = stroke / 2
        val bottom = size.height - stroke / 2
        val path = Path().apply {
            moveTo(x, 0f)
            lineTo(x, bottom - r)
            arcTo(Rect(Offset(x, bottom - 2 * r), androidx.compose.ui.geometry.Size(2 * r, 2 * r)), 180f, -90f, false)
            lineTo(size.width, bottom)
        }
        drawPath(path, color, style = Stroke(width = stroke))
    }
}
