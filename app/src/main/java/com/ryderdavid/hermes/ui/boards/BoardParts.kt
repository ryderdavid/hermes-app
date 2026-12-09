package com.ryderdavid.hermes.ui.boards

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Construction
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ryderdavid.hermes.data.boards.BeadRow
import com.ryderdavid.hermes.data.boards.BoardColumn
import com.ryderdavid.hermes.data.boards.EpicRunSummary
import com.ryderdavid.hermes.data.boards.LiveCard
import com.ryderdavid.hermes.data.boards.LivePhase
import com.ryderdavid.hermes.ui.theme.LocalHermesColors

/** Board columns in the order a lane row or tab row shows them. */
val BoardColumnOrder = listOf(BoardColumn.InProgress, BoardColumn.Ready, BoardColumn.Blocked, BoardColumn.Other, BoardColumn.Done)

fun columnLabel(column: BoardColumn) = when (column) {
    BoardColumn.InProgress -> "In progress"
    BoardColumn.Ready -> "Ready"
    BoardColumn.Blocked -> "Blocked"
    BoardColumn.Done -> "Done"
    BoardColumn.Other -> "Other open"
}

fun phaseLabel(phase: LivePhase, fallback: String) = when (phase) {
    LivePhase.Queued -> "Queued"
    LivePhase.Working -> "Working"
    LivePhase.HandedOff -> "Handed off"
    LivePhase.Verifying -> "Verifying"
    LivePhase.Landing -> "Landing"
    LivePhase.Landed -> "Landed"
    LivePhase.Done -> "Done"
    LivePhase.NeedsYou -> "Needs you"
    LivePhase.Other -> fallback
}

fun typeIcon(type: String?): ImageVector = when (type) {
    "bug" -> Icons.Rounded.BugReport
    "feature" -> Icons.Rounded.Star
    "epic" -> Icons.Rounded.AccountTree
    "chore" -> Icons.Rounded.Construction
    else -> Icons.Rounded.TaskAlt
}

/** "b-12 · task · P1". */
fun issueIdLine(row: BeadRow) = listOfNotNull(row.id, row.issueType, row.priority?.let { "P$it" }).joinToString(" · ")

/** "updated just now", "updated 4 min ago". */
fun updatedLabel(readAt: Long?, now: Long): String? {
    val at = readAt ?: return null
    val minutes = ((now - at) / 60_000).coerceAtLeast(0)
    return if (minutes < 1) "updated just now" else "updated $minutes min ago"
}

/** The container and content colours of a phase chip, from scheme roles only. */
@Composable
fun phaseColors(phase: LivePhase): Pair<Color, Color> {
    val scheme = MaterialTheme.colorScheme
    val hermes = LocalHermesColors.current
    return when (phase) {
        LivePhase.Working -> scheme.primaryContainer to scheme.onPrimaryContainer
        LivePhase.NeedsYou -> scheme.errorContainer to scheme.onErrorContainer
        LivePhase.HandedOff, LivePhase.Verifying, LivePhase.Landing -> scheme.secondaryContainer to scheme.onSecondaryContainer
        LivePhase.Landed, LivePhase.Done -> hermes.successContainer to hermes.onSuccessContainer
        LivePhase.Queued, LivePhase.Other -> scheme.surfaceContainerHighest to scheme.onSurfaceVariant
    }
}

/** A live card's phase: "Working · attempt 2". */
@Composable
fun PhaseChip(card: LiveCard, modifier: Modifier = Modifier) {
    val (container, content) = phaseColors(card.phase)
    Surface(shape = CircleShape, color = container, contentColor = content, modifier = modifier) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            if (card.live && card.phase == LivePhase.Working) {
                LoadingIndicator(Modifier.size(16.dp), color = content)
                Spacer(Modifier.width(6.dp))
            }
            val attempt = card.attempt?.takeIf { it > 1 }?.let { " · attempt $it" }.orEmpty()
            Text(phaseLabel(card.phase, card.phaseLabel) + attempt, style = MaterialTheme.typography.labelMedium, maxLines = 1)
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

/** One issue on the board. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun IssueCard(row: BeadRow, card: LiveCard?, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val needsYou = card?.needsYou == true
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        color = if (needsYou) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
        contentColor = if (needsYou) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurface,
        modifier = modifier.fillMaxWidth().heightIn(min = 48.dp).semantics { contentDescription = "${row.title}, ${row.id}" },
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(typeIcon(row.issueType), null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(issueIdLine(row), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(row.title, style = MaterialTheme.typography.titleSmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
            if (card != null) PhaseChip(card)
            val hasMeta = row.waitingOn > 0 || row.unlocks > 0 || row.assignee != null || row.labels.isNotEmpty()
            if (hasMeta) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (row.waitingOn > 0) Meta(Icons.Rounded.HourglassTop, "Waiting on ${row.waitingOn}")
                    if (row.unlocks > 0) Meta(Icons.Rounded.LockOpen, "Unlocks ${row.unlocks}")
                    row.assignee?.let { Meta(Icons.Rounded.Person, it) }
                    row.labels.take(3).forEach { Meta(Icons.Rounded.Flag, it) }
                }
            }
        }
    }
}

/** An epic run's progress, with a filter that shows only its issues. */
@Composable
fun RunStrip(run: EpicRunSummary, epicTitle: String?, filtered: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier) {
    Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.secondaryContainer, contentColor = MaterialTheme.colorScheme.onSecondaryContainer, modifier = modifier) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Epic run · ${epicTitle ?: run.epicId}", style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val needs = if (run.needsYou > 0) " · ${run.needsYou} need you" else ""
                    Text("${run.done} of ${run.total} done · ${run.live} being worked on$needs", style = MaterialTheme.typography.bodySmall)
                }
                Spacer(Modifier.width(8.dp))
                if (filtered) {
                    FilledTonalButton(onClick = onToggle) { Text("Show all") }
                } else {
                    OutlinedButton(onClick = onToggle) { Text("Watch") }
                }
            }
            val progress = if (run.total > 0) run.done.toFloat() / run.total else 0f
            LinearWavyProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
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
