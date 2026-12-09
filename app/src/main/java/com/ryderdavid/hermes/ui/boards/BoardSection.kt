package com.ryderdavid.hermes.ui.boards

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SyncProblem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ryderdavid.hermes.data.boards.BeadRow
import com.ryderdavid.hermes.data.boards.BoardColumn
import com.ryderdavid.hermes.data.boards.BoardLoad
import com.ryderdavid.hermes.data.boards.BoardState
import com.ryderdavid.hermes.ui.components.ReconnectingNote
import com.ryderdavid.hermes.ui.components.TooltipIconButton
import com.ryderdavid.hermes.ui.components.reconnectingLabel

/** Cards one column shows on the project page; the full board shows the rest. */
const val INLINE_CARD_LIMIT = 12

/** Open columns shown side by side as lanes on wide windows. Done stays a chip-free link to the full board. */
private val LaneColumns = listOf(BoardColumn.InProgress, BoardColumn.Ready, BoardColumn.Blocked, BoardColumn.Other)

/** Callbacks the board section needs from the project page. */
class BoardSectionActions(
    val refresh: () -> Unit,
    val selectColumn: (BoardColumn) -> Unit,
    val toggleRun: (String) -> Unit,
    val openIssue: (BeadRow) -> Unit,
    val openFullBoard: () -> Unit,
    val askToSetUpBeads: () -> Unit,
)

/**
 * The socket is down while the board section waits: say so by server name.
 * [tryNow] null when another note on the page already offers "Try now".
 */
class BoardReconnect(val serverName: String, val tryNow: (() -> Unit)?)

/** The column the phone layout shows: the chosen one, else the first with issues. */
fun defaultColumn(state: BoardState?, chosen: BoardColumn?): BoardColumn =
    chosen ?: BoardColumnOrder.firstOrNull { state?.issues(it)?.isNotEmpty() == true } ?: BoardColumn.Ready

fun boardSubtitle(state: BoardState?, now: Long): String? {
    if (state?.load != BoardLoad.Ready) return null
    val open = state.board?.issues?.count { it.column != BoardColumn.Done } ?: return null
    return listOfNotNull("$open open", updatedLabel(state.readAt, now)).joinToString(" · ")
}

/** A page section's heading: "Chats · 11 in this project", "Board · 14 open · updated 2 min ago". */
@Composable
fun SectionHeader(title: String, subtitle: String?, modifier: Modifier = Modifier, action: @Composable () -> Unit = {}) {
    Row(modifier.fillMaxWidth().padding(start = 4.dp, top = 20.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleLargeEmphasized)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        action()
    }
}

/** A state shown inside a section (empty, unavailable, error) without taking the whole page. */
@Composable
fun InlineNote(
    icon: ImageVector,
    text: String,
    modifier: Modifier = Modifier,
    detail: String? = null,
    isError: Boolean = false,
    actionLabel: String? = null,
    actionIcon: ImageVector? = null,
    onAction: (() -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = if (isError) scheme.errorContainer else scheme.surfaceContainerLow,
        contentColor = if (isError) scheme.onErrorContainer else scheme.onSurface,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Icon(icon, null, tint = if (isError) scheme.onErrorContainer else scheme.onSurfaceVariant, modifier = Modifier.size(24.dp))
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(text, style = MaterialTheme.typography.bodyLarge)
                    if (!detail.isNullOrBlank()) {
                        Text(detail, style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            if (actionLabel != null && onAction != null) {
                FilledTonalButton(onClick = onAction, modifier = Modifier.padding(start = 40.dp)) {
                    if (actionIcon != null) {
                        Icon(actionIcon, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(actionLabel)
                }
            }
        }
    }
}

/**
 * The project's Beads board as part of the project page (hc-81a): always shown, below the chats.
 * [state] is null without the desktop gateway, which is the only place boards live.
 */
fun LazyListScope.boardSection(
    state: BoardState?,
    column: BoardColumn,
    wide: Boolean,
    now: Long,
    actions: BoardSectionActions,
    reconnect: BoardReconnect? = null,
) {
    item(key = "board-head", contentType = "header") {
        SectionHeader("Board", boardSubtitle(state, now)) {
            if (state != null) TooltipIconButton(Icons.Rounded.Refresh, "Refresh board", actions.refresh)
        }
    }
    if (state == null) {
        item(key = "board-note") { InlineNote(Icons.Rounded.CloudOff, "Project boards need the Hermes desktop gateway.") }
        return
    }
    if (reconnect != null && (state.load == BoardLoad.Loading || state.load == BoardLoad.Failed)) {
        item(key = "board-reconnecting") {
            if (reconnect.tryNow != null) {
                ReconnectingNote(reconnectingLabel(reconnect.serverName), onTryNow = reconnect.tryNow)
            } else {
                ReconnectingNote("The board loads once the connection is back.")
            }
        }
        return
    }
    when (state.load) {
        BoardLoad.Loading -> item(key = "board-loading") {
            Box(Modifier.fillMaxWidth().padding(vertical = 32.dp), contentAlignment = Alignment.Center) { LoadingIndicator(Modifier.size(48.dp)) }
        }
        BoardLoad.Unsupported -> item(key = "board-note") {
            InlineNote(Icons.Rounded.CloudOff, "This Hermes can't read project boards yet.", detail = "Update Hermes to see this project's issues here.")
        }
        BoardLoad.NoBeads -> item(key = "board-note") {
            InlineNote(
                Icons.Rounded.Inventory2,
                "No Beads in this project's folder yet.",
                actionLabel = "Ask Hermes to set up Beads",
                actionIcon = Icons.Rounded.AutoAwesome,
                onAction = actions.askToSetUpBeads,
            )
        }
        BoardLoad.Failed -> item(key = "board-note") {
            InlineNote(
                Icons.Rounded.ErrorOutline,
                "Couldn't read the board. Chats above still work.",
                detail = state.error,
                isError = true,
                actionLabel = "Retry",
                actionIcon = Icons.Rounded.Refresh,
                onAction = actions.refresh,
            )
        }
        BoardLoad.Ready -> readyBoard(state, column, wide, actions)
    }
}

private fun LazyListScope.readyBoard(state: BoardState, column: BoardColumn, wide: Boolean, actions: BoardSectionActions) {
    val stale = state.staleSince
    if (stale != null) {
        item(key = "board-stale") {
            InlineNote(Icons.Rounded.SyncProblem, "Showing the last board read · reconnecting", modifier = Modifier.padding(bottom = 8.dp))
        }
    }
    items(state.live.runs, key = { "run-${it.runId}" }) { run ->
        val epic = state.board?.issues?.firstOrNull { it.id == run.epicId }?.title
        RunStrip(
            run,
            epic,
            filtered = state.runFilter == run.runId,
            onToggle = { actions.toggleRun(run.runId) },
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
        )
    }
    if (wide) {
        item(key = "board-lanes") { InlineLanes(state, actions) }
        return
    }
    item(key = "board-chips") { ColumnChips(state, column, actions.selectColumn) }
    val rows = state.issues(column)
    if (rows.isEmpty()) {
        item(key = "board-empty-$column") {
            Text(
                "Nothing ${columnLabel(column).lowercase()}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
            )
        }
        return
    }
    val shown = rows.take(INLINE_CARD_LIMIT)
    items(shown, key = { "issue-${it.id}" }, contentType = { "issue" }) { row ->
        IssueCard(row, state.cardFor(row.id), onClick = { actions.openIssue(row) }, modifier = Modifier.padding(bottom = 8.dp).animateItem())
    }
    val more = (if (column == BoardColumn.Done) state.board?.doneTotal ?: rows.size else rows.size) - shown.size
    if (more > 0) {
        item(key = "board-more") {
            TextButton(onClick = actions.openFullBoard) { Text("$more more in ${columnLabel(column)} · open the full board") }
        }
    }
}

/** Phones: one chip per column with its count; the chosen column's cards follow. */
@Composable
private fun ColumnChips(state: BoardState, selected: BoardColumn, onSelect: (BoardColumn) -> Unit) {
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(vertical = 4.dp),
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
    ) {
        items(BoardColumnOrder, key = { it.name }) { column ->
            val count = if (column == BoardColumn.Done) state.board?.doneTotal ?: state.issues(column).size else state.issues(column).size
            FilterChip(
                selected = column == selected,
                onClick = { onSelect(column) },
                label = { Text("${columnLabel(column)}  $count") },
                leadingIcon = if (column == selected) { { Icon(Icons.Rounded.Check, null, Modifier.size(FilterChipDefaults.IconSize)) } } else null,
            )
        }
    }
}

/** Wide windows: the open columns side by side, each with its newest cards. */
@Composable
private fun InlineLanes(state: BoardState, actions: BoardSectionActions) {
    val lanes = LaneColumns.filter { it != BoardColumn.Other || state.issues(it).isNotEmpty() }
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            lanes.forEach { column ->
                val rows = state.issues(column)
                Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.weight(1f)) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(Modifier.padding(start = 8.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(columnLabel(column), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            CountBadge(rows.size)
                        }
                        if (rows.isEmpty()) {
                            Text("Nothing here", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(8.dp))
                        }
                        rows.take(INLINE_CARD_LIMIT).forEach { row ->
                            IssueCard(row, state.cardFor(row.id), onClick = { actions.openIssue(row) })
                        }
                        if (rows.size > INLINE_CARD_LIMIT) {
                            TextButton(onClick = actions.openFullBoard) { Text("${rows.size - INLINE_CARD_LIMIT} more") }
                        }
                    }
                }
            }
        }
        val done = state.board?.doneTotal ?: state.issues(BoardColumn.Done).size
        TextButton(onClick = actions.openFullBoard, modifier = Modifier.padding(top = 4.dp)) {
            Text(if (done > 0) "$done done · open the full board" else "Open the full board")
        }
    }
}
