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
import com.ryderdavid.hermes.data.kanban.KanbanBoardState
import com.ryderdavid.hermes.data.kanban.KanbanColumn
import com.ryderdavid.hermes.data.kanban.KanbanLiveMode
import com.ryderdavid.hermes.data.kanban.KanbanLoad
import com.ryderdavid.hermes.data.kanban.KanbanTask
import com.ryderdavid.hermes.ui.components.ReconnectingNote
import com.ryderdavid.hermes.ui.components.TooltipIconButton
import com.ryderdavid.hermes.ui.components.reconnectingLabel

/** Cards one column shows on the project page; the full board shows the rest. */
const val INLINE_CARD_LIMIT = 12

/** Open columns shown side by side as lanes on wide windows. Done stays a link to the full board. */
private val LaneColumns = listOf(KanbanColumn.InProgress, KanbanColumn.Ready, KanbanColumn.Blocked, KanbanColumn.Other)

/** Callbacks the board section needs from the project page. */
class BoardSectionActions(
    val refresh: () -> Unit,
    val selectColumn: (KanbanColumn) -> Unit,
    val openCard: (KanbanTask) -> Unit,
    val openFullBoard: () -> Unit,
    /** Opens a project chat that asks Hermes to make a Kanban board for this project. */
    val askToSetUpBoard: () -> Unit,
)

/**
 * The socket is down while the board section waits: say so by server name.
 * [tryNow] null when another note on the page already offers "Try now".
 */
class BoardReconnect(val serverName: String, val tryNow: (() -> Unit)?)

/** The column the phone layout shows: the chosen one, else the first with cards. */
fun defaultColumn(state: KanbanBoardState?, chosen: KanbanColumn?): KanbanColumn =
    chosen ?: BoardColumnOrder.firstOrNull { state?.cards(it)?.isNotEmpty() == true } ?: KanbanColumn.Ready

/** "board-slug · 3 open · live", or "… · updated 2 min ago" when the board is polled. */
fun boardSubtitle(state: KanbanBoardState?, now: Long): String? {
    if (state?.load != KanbanLoad.Ready) return null
    val fresh = if (state.live == KanbanLiveMode.Streaming && state.staleSince == null) "live" else updatedLabel(state.readAt, now)
    return listOfNotNull(state.target?.name, "${state.openCount} open", fresh).joinToString(" · ")
}

/** A page section's heading: "Chats · 11 in this project", "Board · 14 open · live". */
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
 * The project's Kanban board as part of the project page (hc-81a): always shown, below the chats.
 * It reads the stock Kanban plugin on the dashboard origin, so it needs no desktop socket.
 */
fun LazyListScope.boardSection(
    state: KanbanBoardState,
    column: KanbanColumn,
    wide: Boolean,
    now: Long,
    actions: BoardSectionActions,
    reconnect: BoardReconnect? = null,
) {
    item(key = "board-head", contentType = "header") {
        SectionHeader("Board", boardSubtitle(state, now)) {
            TooltipIconButton(Icons.Rounded.Refresh, "Refresh board", actions.refresh)
        }
    }
    if (reconnect != null && (state.load == KanbanLoad.Loading || state.load == KanbanLoad.Failed)) {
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
        KanbanLoad.Loading -> item(key = "board-loading") {
            Box(Modifier.fillMaxWidth().padding(vertical = 32.dp), contentAlignment = Alignment.Center) { LoadingIndicator(Modifier.size(48.dp)) }
        }
        KanbanLoad.Unavailable -> item(key = "board-note") {
            InlineNote(Icons.Rounded.CloudOff, "This Hermes has no Kanban board.", detail = "Turn on the Kanban plugin in Hermes to see this project's cards here.")
        }
        KanbanLoad.NoBoard -> item(key = "board-note") {
            InlineNote(
                Icons.Rounded.Inventory2,
                "No Kanban board for this project yet.",
                detail = "A board scoped to this project, or one whose folder is the project's, shows here.",
                actionLabel = "Ask Hermes to set up a board",
                actionIcon = Icons.Rounded.AutoAwesome,
                onAction = actions.askToSetUpBoard,
            )
        }
        KanbanLoad.Failed -> item(key = "board-note") {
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
        KanbanLoad.Ready -> readyBoard(state, column, wide, now, actions)
    }
}

private fun LazyListScope.readyBoard(state: KanbanBoardState, column: KanbanColumn, wide: Boolean, now: Long, actions: BoardSectionActions) {
    if (state.staleSince != null) {
        item(key = "board-stale") {
            InlineNote(Icons.Rounded.SyncProblem, "Showing the last board read · reconnecting", modifier = Modifier.padding(bottom = 8.dp))
        }
    }
    if (wide) {
        item(key = "board-lanes") { InlineLanes(state, now, actions) }
        return
    }
    item(key = "board-chips") { ColumnChips(state, column, actions.selectColumn) }
    val cards = state.cards(column)
    if (cards.isEmpty()) {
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
    val shown = cards.take(INLINE_CARD_LIMIT)
    items(shown, key = { "card-${it.id}" }, contentType = { "card" }) { task ->
        KanbanCardTile(task, state.worker(task.id), state.bead(task.id), now, onClick = { actions.openCard(task) }, modifier = Modifier.padding(bottom = 8.dp).animateItem())
    }
    val more = cards.size - shown.size
    if (more > 0) {
        item(key = "board-more") {
            TextButton(onClick = actions.openFullBoard) { Text("$more more in ${columnLabel(column)} · open the full board") }
        }
    }
}

/** Phones: one chip per column with its count; the chosen column's cards follow. */
@Composable
private fun ColumnChips(state: KanbanBoardState, selected: KanbanColumn, onSelect: (KanbanColumn) -> Unit) {
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(vertical = 4.dp),
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
    ) {
        items(BoardColumnOrder, key = { it.name }) { column ->
            FilterChip(
                selected = column == selected,
                onClick = { onSelect(column) },
                label = { Text("${columnLabel(column)}  ${state.cards(column).size}") },
                leadingIcon = if (column == selected) { { Icon(Icons.Rounded.Check, null, Modifier.size(FilterChipDefaults.IconSize)) } } else null,
            )
        }
    }
}

/** Wide windows: the open columns side by side, each with its first cards. */
@Composable
private fun InlineLanes(state: KanbanBoardState, now: Long, actions: BoardSectionActions) {
    val lanes = LaneColumns.filter { it != KanbanColumn.Other || state.cards(it).isNotEmpty() }
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            lanes.forEach { column ->
                val cards = state.cards(column)
                Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.weight(1f)) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(Modifier.padding(start = 8.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(columnLabel(column), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            CountBadge(cards.size)
                        }
                        if (cards.isEmpty()) {
                            Text("Nothing here", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(8.dp))
                        }
                        cards.take(INLINE_CARD_LIMIT).forEach { task ->
                            KanbanCardTile(task, state.worker(task.id), state.bead(task.id), now, onClick = { actions.openCard(task) })
                        }
                        if (cards.size > INLINE_CARD_LIMIT) {
                            TextButton(onClick = actions.openFullBoard) { Text("${cards.size - INLINE_CARD_LIMIT} more") }
                        }
                    }
                }
            }
        }
        val done = state.cards(KanbanColumn.Done).size
        TextButton(onClick = actions.openFullBoard, modifier = Modifier.padding(top = 4.dp)) {
            Text(if (done > 0) "$done done · open the full board" else "Open the full board")
        }
    }
}
