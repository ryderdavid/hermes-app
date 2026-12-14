package com.ryderdavid.hermes.ui.boards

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
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SyncProblem
import androidx.compose.material.icons.rounded.Token
import androidx.compose.material.icons.rounded.ViewKanban
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ryderdavid.hermes.data.kanban.BeadBucket
import com.ryderdavid.hermes.data.kanban.KanbanBoardState
import com.ryderdavid.hermes.data.kanban.KanbanColumn
import com.ryderdavid.hermes.data.kanban.KanbanLiveMode
import com.ryderdavid.hermes.data.kanban.KanbanLoad
import com.ryderdavid.hermes.data.kanban.KanbanTask
import com.ryderdavid.hermes.data.kanban.ProjectBead
import com.ryderdavid.hermes.ui.components.ReconnectingNote
import com.ryderdavid.hermes.ui.components.TooltipIconButton
import com.ryderdavid.hermes.ui.components.reconnectingLabel

/** Cards one column shows on the project page; the full board shows the rest. */
const val INLINE_CARD_LIMIT = 12

/** Which dual-board mode is active in the Project page Board section. */
enum class BoardViewMode { Beads, Kanban }

/** Dedicated autonomous worker queue columns for the Hermes Kanban tab. */
enum class KanbanQueueTab { Running, Queued, Review, Done }

val KanbanQueueOrder = listOf(KanbanQueueTab.Running, KanbanQueueTab.Queued, KanbanQueueTab.Review, KanbanQueueTab.Done)
val BeadBucketOrder = listOf(BeadBucket.Ready, BeadBucket.Blocked, BeadBucket.Closed)

fun kanbanQueueLabel(tab: KanbanQueueTab) = when (tab) {
    KanbanQueueTab.Running -> "Running"
    KanbanQueueTab.Queued -> "Queued"
    KanbanQueueTab.Review -> "Review"
    KanbanQueueTab.Done -> "Done"
}

fun beadBucketLabel(bucket: BeadBucket) = when (bucket) {
    BeadBucket.Ready -> "Ready"
    BeadBucket.Blocked -> "Blocked"
    BeadBucket.Closed -> "Closed"
}

/** Maps a Kanban task into its autonomous worker queue tab. */
fun kanbanQueueOf(status: String?): KanbanQueueTab = when (status) {
    "running" -> KanbanQueueTab.Running
    "ready", "todo", "triage", "scheduled" -> KanbanQueueTab.Queued
    "review", "blocked" -> KanbanQueueTab.Review
    "done", "archived" -> KanbanQueueTab.Done
    else -> KanbanQueueTab.Queued
}

fun KanbanBoardState.queueCards(tab: KanbanQueueTab): List<KanbanTask> =
    tasks.filter { kanbanQueueOf(it.status) == tab }

fun defaultQueueTab(state: KanbanBoardState?, chosen: KanbanQueueTab?): KanbanQueueTab =
    chosen ?: KanbanQueueOrder.firstOrNull { state?.queueCards(it)?.isNotEmpty() == true } ?: KanbanQueueTab.Running

fun defaultBeadBucket(state: KanbanBoardState?, chosen: BeadBucket?): BeadBucket =
    chosen ?: BeadBucketOrder.firstOrNull { state?.beads(it)?.isNotEmpty() == true } ?: BeadBucket.Ready

/** Callbacks the board section needs from the project page. */
class BoardSectionActions(
    val refresh: () -> Unit,
    val selectMode: (BoardViewMode) -> Unit = {},
    val selectBeadBucket: (BeadBucket) -> Unit = {},
    val selectQueueTab: (KanbanQueueTab) -> Unit = {},
    val selectColumn: (KanbanColumn) -> Unit = {},
    val openCard: (KanbanTask) -> Unit,
    val watchLive: (KanbanTask) -> Unit = {},
    val openBead: (ProjectBead) -> Unit = {},
    val workBeadInChat: (ProjectBead) -> Unit = {},
    val runBeadInKanban: (ProjectBead) -> Unit = {},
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
 * The project's dual Board section: M3E segmented switcher between Beads (backlog) and
 * Hermes Kanban (autonomous worker queue).
 */
fun LazyListScope.boardSection(
    state: KanbanBoardState,
    mode: BoardViewMode,
    beadBucket: BeadBucket,
    queueTab: KanbanQueueTab,
    wide: Boolean,
    now: Long,
    actions: BoardSectionActions,
    submittingBeadId: String? = null,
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
        KanbanLoad.Ready -> readyDualBoard(state, mode, beadBucket, queueTab, wide, now, actions, submittingBeadId)
    }
}

private fun LazyListScope.readyDualBoard(
    state: KanbanBoardState,
    mode: BoardViewMode,
    beadBucket: BeadBucket,
    queueTab: KanbanQueueTab,
    wide: Boolean,
    now: Long,
    actions: BoardSectionActions,
    submittingBeadId: String?,
) {
    if (state.staleSince != null) {
        item(key = "board-stale") {
            InlineNote(Icons.Rounded.SyncProblem, "Showing the last board read · reconnecting", modifier = Modifier.padding(bottom = 8.dp))
        }
    }
    item(key = "board-mode-switcher") {
        DualBoardSwitcher(
            selected = mode,
            beadsCount = state.openBeadCount,
            kanbanCount = state.openCount,
            onSelect = actions.selectMode,
            modifier = Modifier.padding(bottom = 8.dp),
        )
    }
    when (mode) {
        BoardViewMode.Beads -> beadsTabContent(state, beadBucket, actions, submittingBeadId)
        BoardViewMode.Kanban -> kanbanQueueContent(state, queueTab, wide, now, actions)
    }
}

/** M3E segmented Beads | Kanban switcher with live counts. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DualBoardSwitcher(
    selected: BoardViewMode,
    beadsCount: Int,
    kanbanCount: Int,
    onSelect: (BoardViewMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    SingleChoiceSegmentedButtonRow(modifier = modifier.fillMaxWidth()) {
        SegmentedButton(
            selected = selected == BoardViewMode.Beads,
            onClick = { onSelect(BoardViewMode.Beads) },
            shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
            icon = { SegmentedButtonDefaults.Icon(active = selected == BoardViewMode.Beads) { Icon(Icons.Rounded.Token, null, Modifier.size(18.dp)) } },
            label = { Text("Beads · $beadsCount", maxLines = 1) },
        )
        SegmentedButton(
            selected = selected == BoardViewMode.Kanban,
            onClick = { onSelect(BoardViewMode.Kanban) },
            shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
            icon = { SegmentedButtonDefaults.Icon(active = selected == BoardViewMode.Kanban) { Icon(Icons.Rounded.ViewKanban, null, Modifier.size(18.dp)) } },
            label = { Text("Kanban · $kanbanCount", maxLines = 1) },
        )
    }
}

private fun LazyListScope.beadsTabContent(
    state: KanbanBoardState,
    bucket: BeadBucket,
    actions: BoardSectionActions,
    submittingBeadId: String?,
) {
    item(key = "beads-bucket-chips") {
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(vertical = 4.dp),
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
        ) {
            items(BeadBucketOrder, key = { it.name }) { b ->
                FilterChip(
                    selected = b == bucket,
                    onClick = { actions.selectBeadBucket(b) },
                    label = { Text("${beadBucketLabel(b)}  ${state.beads(b).size}") },
                    leadingIcon = if (b == bucket) { { Icon(Icons.Rounded.Check, null, Modifier.size(FilterChipDefaults.IconSize)) } } else null,
                )
            }
        }
    }
    val beads = state.beads(bucket)
    if (beads.isEmpty()) {
        item(key = "beads-empty-$bucket") {
            Text(
                if (state.projectBeads.isEmpty()) "No project beads synced yet" else "No ${beadBucketLabel(bucket).lowercase()} beads",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
            )
        }
        return
    }
    items(beads.take(INLINE_CARD_LIMIT), key = { "bead-${it.id}" }, contentType = { "bead" }) { bead ->
        ProjectBeadTile(
            bead = bead,
            submitting = submittingBeadId == bead.id,
            onClick = { actions.openBead(bead) },
            onWorkInChat = { actions.workBeadInChat(bead) },
            onRunInKanban = { actions.runBeadInKanban(bead) },
            modifier = Modifier.padding(bottom = 8.dp).animateItem(),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProjectBeadTile(
    bead: ProjectBead,
    submitting: Boolean,
    onClick: () -> Unit,
    onWorkInChat: () -> Unit,
    onRunInKanban: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isBlocked = bead.bucket == BeadBucket.Blocked
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        color = if (isBlocked) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
        contentColor = if (isBlocked) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurface,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .semantics { contentDescription = "${bead.title}, P${bead.priority}, ${bead.id}" },
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    if (bead.children.isNotEmpty()) Icons.Rounded.AccountTree else Icons.Rounded.Token,
                    null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    bead.id,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                PriorityBadge(bead.priority)
            }
            Text(bead.title, style = MaterialTheme.typography.titleSmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
            if (bead.openspecChange != null || bead.dependencies.isNotEmpty() || bead.children.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    bead.openspecChange?.let { OpenSpecBadge(it) }
                    if (bead.dependencies.isNotEmpty()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.HourglassTop, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Depends on ${bead.dependencies.size}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    if (bead.children.isNotEmpty()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.AccountTree, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("${bead.children.size} subtasks", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = onWorkInChat,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Chat, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Work in chat", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                }
                if (bead.bucket != BeadBucket.Closed) {
                    FilledTonalButton(
                        onClick = onRunInKanban,
                        enabled = !submitting,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        if (submitting) {
                            LoadingIndicator(Modifier.size(16.dp))
                        } else {
                            Icon(Icons.Rounded.PlayArrow, null, modifier = Modifier.size(16.dp))
                        }
                        Spacer(Modifier.width(4.dp))
                        Text("Run in Kanban", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                    }
                }
            }
        }
    }
}

private fun LazyListScope.kanbanQueueContent(
    state: KanbanBoardState,
    queueTab: KanbanQueueTab,
    wide: Boolean,
    now: Long,
    actions: BoardSectionActions,
) {
    if (wide) {
        item(key = "kanban-queue-lanes") { InlineQueueLanes(state, now, actions) }
        return
    }
    item(key = "kanban-queue-chips") {
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(vertical = 4.dp),
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
        ) {
            items(KanbanQueueOrder, key = { it.name }) { tab ->
                FilterChip(
                    selected = tab == queueTab,
                    onClick = { actions.selectQueueTab(tab) },
                    label = { Text("${kanbanQueueLabel(tab)}  ${state.queueCards(tab).size}") },
                    leadingIcon = if (tab == queueTab) { { Icon(Icons.Rounded.Check, null, Modifier.size(FilterChipDefaults.IconSize)) } } else null,
                )
            }
        }
    }
    val cards = state.queueCards(queueTab)
    if (cards.isEmpty()) {
        item(key = "kanban-empty-$queueTab") {
            Text(
                "Nothing ${kanbanQueueLabel(queueTab).lowercase()}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
            )
        }
        return
    }
    val shown = cards.take(INLINE_CARD_LIMIT)
    items(shown, key = { "card-${it.id}" }, contentType = { "card" }) { task ->
        KanbanCardTile(
            task,
            state.worker(task.id),
            state.bead(task.id),
            now,
            onClick = { actions.openCard(task) },
            onWatchLive = if (task.running) ({ actions.watchLive(task) }) else null,
            modifier = Modifier.padding(bottom = 8.dp).animateItem(),
        )
    }
    val more = cards.size - shown.size
    if (more > 0) {
        item(key = "board-more") {
            TextButton(onClick = actions.openFullBoard) { Text("$more more in ${kanbanQueueLabel(queueTab)} · open the full board") }
        }
    }
}

/** Wide windows: the autonomous worker queue lanes side by side. */
@Composable
private fun InlineQueueLanes(state: KanbanBoardState, now: Long, actions: BoardSectionActions) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            listOf(KanbanQueueTab.Running, KanbanQueueTab.Queued, KanbanQueueTab.Review).forEach { tab ->
                val cards = state.queueCards(tab)
                Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.weight(1f)) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(Modifier.padding(start = 8.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(kanbanQueueLabel(tab), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            CountBadge(cards.size)
                        }
                        if (cards.isEmpty()) {
                            Text("Nothing here", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(8.dp))
                        }
                        cards.take(INLINE_CARD_LIMIT).forEach { task ->
                            KanbanCardTile(
                                task,
                                state.worker(task.id),
                                state.bead(task.id),
                                now,
                                onClick = { actions.openCard(task) },
                                onWatchLive = if (task.running) ({ actions.watchLive(task) }) else null,
                            )
                        }
                        if (cards.size > INLINE_CARD_LIMIT) {
                            TextButton(onClick = actions.openFullBoard) { Text("${cards.size - INLINE_CARD_LIMIT} more") }
                        }
                    }
                }
            }
        }
        val done = state.queueCards(KanbanQueueTab.Done).size
        TextButton(onClick = actions.openFullBoard, modifier = Modifier.padding(top = 4.dp)) {
            Text(if (done > 0) "$done done · open the full board" else "Open the full board")
        }
    }
}
