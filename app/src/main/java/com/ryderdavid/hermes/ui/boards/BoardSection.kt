package com.ryderdavid.hermes.ui.boards

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SyncProblem
import com.ryderdavid.hermes.ui.components.HermesIcons
import androidx.compose.material.icons.rounded.ViewKanban
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SplitButtonDefaults
import androidx.compose.material3.SplitButtonLayout
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonShapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ryderdavid.hermes.data.kanban.BeadBucket
import com.ryderdavid.hermes.data.kanban.BeadState
import com.ryderdavid.hermes.data.kanban.KanbanBoardState
import com.ryderdavid.hermes.data.kanban.KanbanColumn
import com.ryderdavid.hermes.data.kanban.KanbanLiveMode
import com.ryderdavid.hermes.data.kanban.KanbanLoad
import com.ryderdavid.hermes.data.kanban.KanbanTask
import com.ryderdavid.hermes.data.kanban.KanbanWorker
import com.ryderdavid.hermes.data.kanban.ProjectBead
import com.ryderdavid.hermes.ui.components.ReconnectingNote
import com.ryderdavid.hermes.ui.components.TooltipIconButton
import com.ryderdavid.hermes.ui.components.reconnectingLabel
import com.ryderdavid.hermes.ui.theme.HermesExtendedColors
import com.ryderdavid.hermes.ui.theme.LocalHermesColors

/** Cards one column shows on the project page; the full board shows the rest. */
const val INLINE_CARD_LIMIT = 12

/** Whether the Work list shows individual tickets or epics with child rows. */
enum class BeadKindFilter { Tickets, Epics }

/** Test tags for the Work section header row and bead tiles. */
object WorkTestTags {
    const val BeadKindSplit = "work-bead-kind-split"
    const val StagePill = "work-stage-pill"
    const val BeadTicketIcon = "bead-ticket-icon"
}

fun beadKindLabel(kind: BeadKindFilter) = when (kind) {
    BeadKindFilter.Tickets -> "Tickets"
    BeadKindFilter.Epics -> "Epics"
}

/** Extracts the compact suffix (e.g. ".1", ".2") of a child bead relative to its epic. */
fun childSuffixOf(childId: String, parentId: String): String = when {
    childId.startsWith("$parentId.") -> childId.removePrefix(parentId)
    '.' in childId -> ".${childId.substringAfterLast('.')}"
    else -> childId
}

/** Callbacks the Work section needs from the project page. */
class BoardSectionActions(
    val refresh: () -> Unit,
    val selectBeadKind: (BeadKindFilter) -> Unit = {},
    /** A stage pill; null goes back to the default (the first stage with rows, or the lanes when wide). */
    val selectStage: (WorkStage?) -> Unit = {},
    val openCard: (KanbanTask) -> Unit,
    val watchLive: (KanbanTask) -> Unit = {},
    val openBead: (ProjectBead) -> Unit = {},
    val workBeadInChat: (ProjectBead) -> Unit = {},
    /** "Hand to a worker": queue the bead and what it waits on as Kanban cards. */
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
 * The project's Work section (openspec: unified-work-list): one list where a bead is the row and
 * its Kanban card is the row's state. [stage] is the pill the owner chose, or null for the default.
 */
fun LazyListScope.boardSection(
    state: KanbanBoardState,
    stage: WorkStage?,
    wide: Boolean,
    now: Long,
    actions: BoardSectionActions,
    beadKind: BeadKindFilter = BeadKindFilter.Tickets,
    submittingBeadId: String? = null,
    reconnect: BoardReconnect? = null,
    openingChatBeadId: String? = null,
) {
    item(key = "board-head", contentType = "header") {
        SectionHeader("Work", workSubtitle(state, now)) {
            TooltipIconButton(Icons.Rounded.Refresh, "Refresh work", actions.refresh)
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
            InlineNote(Icons.Rounded.CloudOff, "This Hermes has no Kanban board.", detail = "Turn on the Kanban plugin in Hermes to see this project's work here.")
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
        KanbanLoad.Ready -> workList(state, stage, beadKind, wide, now, actions, submittingBeadId, openingChatBeadId)
    }
}

private fun LazyListScope.workList(
    state: KanbanBoardState,
    chosen: WorkStage?,
    kind: BeadKindFilter,
    wide: Boolean,
    now: Long,
    actions: BoardSectionActions,
    submittingBeadId: String?,
    openingChatBeadId: String?,
) {
    val all = workItems(state)
    val beadsById = state.projectBeads.associateBy { it.id }
    if (state.staleSince != null) {
        item(key = "board-stale") {
            InlineNote(Icons.Rounded.SyncProblem, "Showing the last board read · reconnecting", modifier = Modifier.padding(bottom = 8.dp))
        }
    }
    // Wide windows show the open stages as lanes; a stage is listed in full only when asked for.
    val stage = if (wide) chosen else defaultWorkStage(all, chosen, kind)
    item(key = "work-filters") {
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            contentPadding = PaddingValues(vertical = 4.dp),
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
        ) {
            item(key = "bead-kind-split") {
                BeadKindSplitDropdown(
                    selected = kind,
                    ticketCount = all.count { !it.isEpic && it.stage != WorkStage.Done },
                    epicCount = all.count { it.isEpic && it.stage != WorkStage.Done },
                    onSelect = actions.selectBeadKind,
                )
            }
            if (!wide) {
                items(WorkStageOrder, key = { it.name }) { s ->
                    val rows = all.inStage(s, kind)
                    ExpressiveFilterPill(
                        label = workStageLabel(s),
                        count = rows.size,
                        selected = s == stage,
                        leadingDot = s == WorkStage.Active && rows.any { it.phase == WorkPhase.Running },
                        onClick = { actions.selectStage(s) },
                    )
                }
            }
        }
    }
    if (wide) {
        item(key = "work-lanes") { WorkLanes(all, kind, state, now, actions, submittingBeadId, beadsById, openingChatBeadId) }
        item(key = "work-wide-more") {
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                if (stage == null) {
                    TextButton(onClick = { actions.selectStage(WorkStage.Done) }) {
                        Text("Show done (${all.inStage(WorkStage.Done, kind).size})")
                    }
                } else {
                    Text("All ${workStageLabel(stage).lowercase()}", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f).padding(start = 4.dp))
                    TextButton(onClick = { actions.selectStage(null) }) { Text("Hide") }
                }
            }
        }
    }
    if (stage == null) return
    val rows = all.inStage(stage, kind)
    if (rows.isEmpty()) {
        item(key = "work-empty-$stage-$kind") {
            Text(
                if (all.isEmpty()) "No work in this project yet" else "Nothing ${workStageLabel(stage).lowercase()}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
            )
        }
        return
    }
    items(rows, key = { it.key }, contentType = { "work" }) { row ->
        WorkItemTile(
            item = row,
            state = state,
            now = now,
            actions = actions,
            submitting = submittingBeadId != null && submittingBeadId == row.bead?.id,
            openingChat = openingChatBeadId != null && openingChatBeadId == row.bead?.id,
            showChildList = kind == BeadKindFilter.Epics,
            beadsById = beadsById,
            modifier = Modifier.padding(bottom = 8.dp).animateItem(),
        )
    }
}

/** Wide windows: Active, Up next and Blocked side by side. */
@Composable
private fun WorkLanes(
    all: List<WorkItem>,
    kind: BeadKindFilter,
    state: KanbanBoardState,
    now: Long,
    actions: BoardSectionActions,
    submittingBeadId: String?,
    beadsById: Map<String, ProjectBead>,
    openingChatBeadId: String? = null,
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
        listOf(WorkStage.Active, WorkStage.UpNext, WorkStage.Blocked).forEach { stage ->
            val rows = all.inStage(stage, kind)
            Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.weight(1f)) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.padding(start = 8.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(workStageLabel(stage), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        CountBadge(rows.size)
                    }
                    if (rows.isEmpty()) {
                        Text("Nothing here", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(8.dp))
                    }
                    rows.take(INLINE_CARD_LIMIT).forEach { row ->
                        WorkItemTile(
                            item = row,
                            state = state,
                            now = now,
                            actions = actions,
                            submitting = submittingBeadId != null && submittingBeadId == row.bead?.id,
                            openingChat = openingChatBeadId != null && openingChatBeadId == row.bead?.id,
                            showChildList = kind == BeadKindFilter.Epics,
                            beadsById = beadsById,
                            stackActions = true,
                        )
                    }
                    if (rows.size > INLINE_CARD_LIMIT) {
                        TextButton(onClick = { actions.selectStage(stage) }) { Text("${rows.size - INLINE_CARD_LIMIT} more") }
                    }
                }
            }
        }
    }
}

/**
 * One row of the Work list. A bead row carries its card's state as a strip and offers the action
 * that state needs; a card with no bead is the plain Kanban card tile.
 */
@Composable
fun WorkItemTile(
    item: WorkItem,
    state: KanbanBoardState,
    now: Long,
    actions: BoardSectionActions,
    modifier: Modifier = Modifier,
    submitting: Boolean = false,
    showChildList: Boolean = false,
    beadsById: Map<String, ProjectBead> = emptyMap(),
    stackActions: Boolean = false,
    openingChat: Boolean = false,
) {
    val task = item.task
    val bead = item.bead
    val worker = task?.let { state.worker(it.id) }
    if (bead == null) {
        if (task != null) {
            KanbanCardTile(
                task,
                worker,
                null,
                now,
                onClick = { actions.openCard(task) },
                onWatchLive = if (task.running) ({ actions.watchLive(task) }) else null,
                modifier = modifier,
            )
        }
        return
    }
    val line = workerLine(item, worker, now)
    ProjectBeadTile(
        bead = bead,
        onClick = { actions.openBead(bead) },
        modifier = modifier,
        blocked = item.phase == WorkPhase.Blocked,
        showChildList = showChildList,
        beadsById = beadsById,
        onOpenChild = actions.openBead,
        stackActions = stackActions,
        status = if (line != null) ({ WorkerStrip(item.phase, line) }) else null,
        actions = if (item.phase == WorkPhase.Done) null else ({ button -> WorkRowActions(item, submitting, actions, button, openingChat) }),
    )
}

/** A Work tile's container and content colours: a low container so tone-90 strips and pills stand out; blocked tiles are error tiles. */
internal fun workTileColors(scheme: ColorScheme, blocked: Boolean): Pair<Color, Color> =
    if (blocked) scheme.errorContainer to scheme.onErrorContainer else scheme.surfaceContainerLow to scheme.onSurface

/**
 * A status strip's fill and ink, or null for a plain line. Live states (a worker running, someone on it in a chat)
 * are solid roles, like the chat list's solid primary "Live", so the strip outweighs the card (>= 3:1 against it).
 */
internal fun workerStripColors(phase: WorkPhase, scheme: ColorScheme, hermes: HermesExtendedColors): Pair<Color, Color>? = when (phase) {
    WorkPhase.Running -> scheme.primary to scheme.onPrimary
    WorkPhase.Review -> hermes.warningContainer to hermes.onWarningContainer
    WorkPhase.InChat -> scheme.tertiary to scheme.onTertiary
    WorkPhase.Queued -> scheme.surfaceContainerHighest to scheme.onSurfaceVariant
    else -> null
}

/**
 * An outlined tile button's label: the tile's ink on error tiles (primary would not hold 4.5:1 there), otherwise
 * primary. Expressive's OutlinedButton defaults to onSurfaceVariant, which reads as disabled on a tile.
 */
internal fun outlinedTileLabelColor(scheme: ColorScheme, onErrorTile: Boolean, tileContent: Color): Color =
    if (onErrorTile) tileContent else scheme.primary

/** What the row's card is doing, on the colour of its state. A blocked row is already an error tile, so its line is plain. */
@Composable
private fun WorkerStrip(phase: WorkPhase, line: String) {
    val colors = workerStripColors(phase, MaterialTheme.colorScheme, LocalHermesColors.current)
    if (colors == null) {
        Text(line, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        return
    }
    Surface(shape = MaterialTheme.shapes.medium, color = colors.first, contentColor = colors.second, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (phase == WorkPhase.Running) {
                PulsingLiveDot(color = colors.second)
            } else {
                Box(Modifier.size(8.dp).clip(CircleShape).background(colors.second))
            }
            Text(line, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        }
    }
}

private enum class TileActionStyle { Outlined, Tonal, Filled }

@Composable
private fun TileAction(
    label: String,
    icon: ImageVector,
    style: TileActionStyle,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
    onErrorTile: Boolean = false,
) {
    val padding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
    val content: @Composable RowScope.() -> Unit = {
        if (loading) LoadingIndicator(Modifier.size(16.dp)) else Icon(icon, null, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    when (style) {
        // Error tiles: the label follows the tile's ink (primary would not hold 4.5:1 there). Elsewhere a primary label on an
        // outlineVariant border, so the button does not read as disabled.
        TileActionStyle.Outlined -> OutlinedButton(
            onClick, modifier, enabled,
            contentPadding = padding,
            colors = ButtonDefaults.outlinedButtonColors(contentColor = outlinedTileLabelColor(MaterialTheme.colorScheme, onErrorTile, LocalContentColor.current)),
            border = if (onErrorTile) ButtonDefaults.outlinedButtonBorder(enabled) else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            content = content,
        )
        TileActionStyle.Tonal -> FilledTonalButton(onClick, modifier, enabled, contentPadding = padding, content = content)
        TileActionStyle.Filled -> Button(onClick, modifier, enabled, contentPadding = padding, content = content)
    }
}

/** The buttons a bead row offers for where it stands. [button] sizes each one for the row or the stacked lane. */
@Composable
private fun WorkRowActions(item: WorkItem, submitting: Boolean, actions: BoardSectionActions, button: Modifier, openingChat: Boolean = false) {
    val bead = item.bead ?: return
    val task = item.task
    val onErrorTile = item.phase == WorkPhase.Blocked
    val chat = @Composable { TileAction("Work in chat", Icons.AutoMirrored.Rounded.Chat, TileActionStyle.Outlined, { if (!openingChat) actions.workBeadInChat(bead) }, button, loading = openingChat, onErrorTile = onErrorTile) }
    val card = @Composable { style: TileActionStyle, label: String, icon: ImageVector ->
        if (task != null) TileAction(label, icon, style, { actions.openCard(task) }, button, onErrorTile = onErrorTile)
    }
    when (item.phase) {
        WorkPhase.Running -> {
            card(TileActionStyle.Outlined, "Open card", Icons.Rounded.ViewKanban)
            if (task != null) TileAction("Watch live", Icons.Rounded.Visibility, TileActionStyle.Filled, { actions.watchLive(task) }, button)
        }
        WorkPhase.Review -> {
            chat()
            card(TileActionStyle.Tonal, "Review", Icons.Rounded.Check)
        }
        WorkPhase.Queued -> card(TileActionStyle.Outlined, "Open card", Icons.Rounded.ViewKanban)
        WorkPhase.InChat -> chat()
        WorkPhase.UpNext -> {
            chat()
            TileAction("Hand to a worker", Icons.Rounded.PlayArrow, TileActionStyle.Tonal, { actions.runBeadInKanban(bead) }, button, enabled = !submitting, loading = submitting)
        }
        WorkPhase.Blocked -> {
            chat()
            card(TileActionStyle.Tonal, "Open card", Icons.Rounded.ViewKanban)
        }
        WorkPhase.Done -> Unit
    }
}

/** M3E expressive tonal toggle pill with morphing corner radius on selection. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ExpressiveFilterPill(
    label: String,
    count: Int,
    selected: Boolean,
    onClick: () -> Unit,
    leadingDot: Boolean = false,
) {
    ToggleButton(
        checked = selected,
        onCheckedChange = { onClick() },
        shapes = ToggleButtonShapes(
            shape = RoundedCornerShape(12.dp),
            pressedShape = RoundedCornerShape(8.dp),
            checkedShape = CircleShape,
        ),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
        // 48dp floor (material-expressive-design: accessibility floors); the pill drew at 43dp.
        modifier = Modifier.heightIn(min = 48.dp).testTag(WorkTestTags.StagePill).semantics { contentDescription = "$label, $count" },
    ) {
        if (leadingDot) {
            Box(
                Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.tertiary),
            )
            Spacer(Modifier.width(6.dp))
        }
        Text("$label  $count", style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
}

/** M3E SplitButton dropdown selector for switching Beads between Tickets and Epics. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun BeadKindSplitDropdown(
    selected: BeadKindFilter,
    ticketCount: Int,
    epicCount: Int,
    onSelect: (BeadKindFilter) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        SplitButtonLayout(
            // Same 48dp floor as the stage pills beside it, so the Work header row is one height.
            modifier = Modifier.testTag(WorkTestTags.BeadKindSplit),
            leadingButton = {
                SplitButtonDefaults.LeadingButton(
                    onClick = {
                        onSelect(if (selected == BeadKindFilter.Tickets) BeadKindFilter.Epics else BeadKindFilter.Tickets)
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                    contentPadding = PaddingValues(start = 12.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
                ) {
                    Icon(
                        if (selected == BeadKindFilter.Epics) Icons.Rounded.AccountTree else HermesIcons.Bead,
                        null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(beadKindLabel(selected), style = MaterialTheme.typography.labelLarge, maxLines = 1)
                }
            },
            trailingButton = {
                SplitButtonDefaults.TrailingButton(
                    checked = expanded,
                    onCheckedChange = { expanded = it },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Icon(
                        Icons.Rounded.KeyboardArrowDown,
                        contentDescription = "Choose Tickets or Epics",
                        modifier = Modifier.size(18.dp),
                    )
                }
            },
        )
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            shape = MaterialTheme.shapes.large,
        ) {
            DropdownMenuItem(
                text = { Text("Tickets ($ticketCount)") },
                leadingIcon = { Icon(HermesIcons.Bead, null, Modifier.size(18.dp)) },
                trailingIcon = if (selected == BeadKindFilter.Tickets) {
                    { Icon(Icons.Rounded.Check, null, Modifier.size(18.dp)) }
                } else null,
                onClick = {
                    expanded = false
                    onSelect(BeadKindFilter.Tickets)
                },
            )
            DropdownMenuItem(
                text = { Text("Epics ($epicCount)") },
                leadingIcon = { Icon(Icons.Rounded.AccountTree, null, Modifier.size(18.dp)) },
                trailingIcon = if (selected == BeadKindFilter.Epics) {
                    { Icon(Icons.Rounded.Check, null, Modifier.size(18.dp)) }
                } else null,
                onClick = {
                    expanded = false
                    onSelect(BeadKindFilter.Epics)
                },
            )
        }
    }
}

@Composable
private fun BeadLabelPill(label: String, modifier: Modifier = Modifier) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f),
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = modifier.semantics { contentDescription = "Label $label" },
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProjectBeadTile(
    bead: ProjectBead,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    blocked: Boolean = bead.bucket == BeadBucket.Blocked,
    showChildList: Boolean = false,
    beadsById: Map<String, ProjectBead> = emptyMap(),
    onOpenChild: (ProjectBead) -> Unit = {},
    /** Buttons stacked full width (narrow lanes) instead of side by side. */
    stackActions: Boolean = false,
    /** What the bead's card is doing, under its badges. */
    status: (@Composable () -> Unit)? = null,
    /** The row's buttons; each takes the modifier that sizes it. Null: no buttons. */
    actions: (@Composable (button: Modifier) -> Unit)? = null,
) {
    val isBlocked = blocked
    val childBeads = if (showChildList) {
        val prefix = "${bead.id}."
        val derivedIds = beadsById.keys.filter { it.startsWith(prefix) }
        val allChildIds = (bead.children + derivedIds).distinct().sortedWith(
            compareBy<String> { childSuffixOf(it, bead.id).removePrefix(".").toIntOrNull() ?: Int.MAX_VALUE }
                .thenBy { it },
        )
        allChildIds.map { childId ->
            beadsById[childId] ?: ProjectBead(id = childId, title = childId)
        }
    } else {
        emptyList()
    }
    val tileColors = workTileColors(MaterialTheme.colorScheme, isBlocked)
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        color = tileColors.first,
        contentColor = tileColors.second,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .semantics { contentDescription = "${bead.title}, P${bead.priority}, ${bead.id}" },
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(
                    if (bead.isEpic) Icons.Rounded.AccountTree else HermesIcons.Bead,
                    null,
                    tint = if (bead.isEpic) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp).then(if (bead.isEpic) Modifier else Modifier.testTag(WorkTestTags.BeadTicketIcon)),
                )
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
            if (bead.openspecChange != null || bead.displayLabels.isNotEmpty() || bead.dependencies.isNotEmpty() || bead.children.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    bead.openspecChange?.let { OpenSpecBadge(it) }
                    bead.displayLabels.forEach { BeadLabelPill(it) }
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
            status?.invoke()
            if (childBeads.isNotEmpty()) {
                var childrenExpanded by remember(bead.id) { mutableStateOf(false) }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f))
                Column(
                    modifier = Modifier.fillMaxWidth().animateContentSize(),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    val toggleLabel = if (childrenExpanded) {
                        "Hide children"
                    } else if (childBeads.size == 1) {
                        "Show 1 child"
                    } else {
                        "Show ${childBeads.size} children"
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { childrenExpanded = !childrenExpanded }
                            .padding(horizontal = 4.dp, vertical = 4.dp),
                    ) {
                        Text(
                            toggleLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f),
                        )
                        Icon(
                            if (childrenExpanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                            contentDescription = toggleLabel,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    if (childrenExpanded) {
                        childBeads.forEach { child ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                    .clickable { onOpenChild(child) }
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                            ) {
                                val dotColor = when (child.state) {
                                    BeadState.InProgress -> MaterialTheme.colorScheme.tertiary
                                    BeadState.Closed -> MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
                                    BeadState.Blocked -> MaterialTheme.colorScheme.error
                                    else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
                                }
                                Box(Modifier.size(7.dp).clip(CircleShape).background(dotColor))
                                Text(
                                    childSuffixOf(child.id, bead.id),
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold,
                                    ),
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    child.title,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
            }
            if (actions != null) {
                if (stackActions) {
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) { actions(Modifier.fillMaxWidth()) }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) { actions(Modifier.weight(1f)) }
                }
            }
        }
    }
}
