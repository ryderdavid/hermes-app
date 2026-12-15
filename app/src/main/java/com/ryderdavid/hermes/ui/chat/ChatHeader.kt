package com.ryderdavid.hermes.ui.chat

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.AltRoute
import androidx.compose.material.icons.rounded.Token
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorPosition
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.foundation.layout.ime
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ryderdavid.hermes.ui.components.ChatMark
import com.ryderdavid.hermes.ui.components.MarkConnection
import com.ryderdavid.hermes.ui.theme.LocalHermesColors

/** Chat name (14sp) over the folder · branch · beads line; tapping it opens the chat menu. */
@Composable
fun ChatHeaderTitle(title: String, meta: List<MetaSegment>, onOpenMenu: () -> Unit) {
    Column(
        Modifier
            .clip(MaterialTheme.shapes.small)
            .clickable(onClickLabel = "Chat details", role = Role.Button, onClick = onOpenMenu),
    ) {
        Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (meta.isNotEmpty()) ChatMetaLine(meta, Modifier.padding(top = 2.dp))
    }
}

/**
 * The second line: folder · branch. Both shrink (ellipsis) when the pill is narrow, sharing the
 * room in proportion to their widths with the folder kept at [MinFolder] or more. Connection
 * words always show.
 */
@Composable
fun ChatMetaLine(meta: List<MetaSegment>, modifier: Modifier = Modifier) {
    val gap = 8.dp
    Layout(
        content = { meta.forEach { Segment(it) } },
        modifier = modifier.semantics { contentDescription = meta.joinToString(", ") { it.spoken() } },
    ) { measurables, constraints ->
        val gapPx = gap.roundToPx()
        val folderIx = meta.indexOfFirst { it is MetaSegment.Folder }
        val branchIx = meta.indexOfFirst { it is MetaSegment.Branch }
        val natural = measurables.map { it.maxIntrinsicWidth(constraints.maxHeight) }
        val fixed = natural.indices.filter { it != folderIx && it != branchIx }.sumOf { natural[it] }
        val room = (constraints.maxWidth - fixed - gapPx * (meta.size - 1)).coerceAtLeast(0)
        val (folderW, branchW) = shareMetaRoom(
            room,
            folderNatural = if (folderIx >= 0) natural[folderIx] else 0,
            branchNatural = if (branchIx >= 0) natural[branchIx] else 0,
            minFolder = MinFolder.roundToPx(),
        )
        val placeables = measurables.mapIndexed { i, m ->
            when (i) {
                folderIx -> m.measure(constraints.copy(minWidth = 0, maxWidth = folderW))
                branchIx -> m.measure(constraints.copy(minWidth = 0, maxWidth = branchW))
                else -> m.measure(constraints.copy(minWidth = 0))
            }
        }
        val height = placeables.maxOfOrNull { it.height } ?: 0
        layout(constraints.maxWidth.coerceAtMost(placeables.sumOf { it.width } + gapPx * (placeables.size - 1)).coerceAtLeast(0), height) {
            var x = 0
            placeables.forEach { p ->
                p.placeRelative(x, (height - p.height) / 2)
                x += p.width + gapPx
            }
        }
    }
}

private val MinFolder = 48.dp

private fun MetaSegment.spoken(): String = when (this) {
    is MetaSegment.Folder -> "folder $name"
    is MetaSegment.Branch -> if (worktree) "worktree branch $name" else "branch $name"
    is MetaSegment.Connection -> word.name.lowercase()
}

@Composable
private fun Segment(seg: MetaSegment) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val warn = LocalHermesColors.current.warning
    val style = MaterialTheme.typography.bodySmall
    when (seg) {
        is MetaSegment.Folder -> IconText(Icons.Rounded.Folder, seg.name, muted, shrink = true)
        // A linked worktree takes the primary colour: the chat works off the main tree.
        is MetaSegment.Branch -> IconText(Icons.Rounded.AltRoute, seg.name, if (seg.worktree) MaterialTheme.colorScheme.primary else muted, shrink = true)
        is MetaSegment.Connection -> Text(
            when (seg.word) {
                ConnectionWord.Connecting -> "Connecting"
                ConnectionWord.Reconnecting -> "Reconnecting"
                ConnectionWord.Disconnected -> "Disconnected"
            },
            style = style,
            fontWeight = FontWeight.SemiBold,
            color = when (seg.word) {
                ConnectionWord.Connecting -> muted
                ConnectionWord.Reconnecting -> warn
                ConnectionWord.Disconnected -> MaterialTheme.colorScheme.error
            },
            maxLines = 1,
        )
    }
}

@Composable
private fun IconText(icon: ImageVector, text: String, color: Color, shrink: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(14.dp), tint = color)
        Spacer(Modifier.size(4.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = color, maxLines = 1, overflow = if (shrink) TextOverflow.Ellipsis else TextOverflow.Clip)
    }
}

/** Everything the chat menu shows and does. */
class ChatMenuModel(
    val title: String,
    val folderPath: String?,
    val model: String?,
    val contextLine: String?,
    val onNewChat: () -> Unit,
    val onRename: (() -> Unit)?,
    val onRefresh: () -> Unit,
    val onShare: () -> Unit,
    val onInsertFile: () -> Unit,
    /** Draws a mind map of the chat; null when the gateway cannot. */
    val onMapChat: (() -> Unit)? = null,
    /** "fix/x · worktree .worktrees/x" or the main tree's branch; null outside git. */
    val branchLine: String? = null,
    /** Beads the chat claimed, closed ones included. */
    val beads: List<com.ryderdavid.hermes.data.chat.ChatBead> = emptyList(),
)

/**
 * The chat mark at the trailing edge of the chat header: a 48dp button that opens the chat
 * menu (details, then New chat, Rename, Refresh, Share transcript, Insert server file).
 */
@Composable
fun ChatMarkMenuButton(
    markId: String,
    menu: ChatMenuModel,
    busy: Boolean,
    connection: MarkConnection,
    open: Boolean,
    onOpenChange: (Boolean) -> Unit,
) {
    Box {
        Box(
            Modifier
                .size(52.dp)
                .clip(CircleShape)
                .clickable(onClickLabel = "Open chat menu", role = Role.Button) { onOpenChange(true) }
                .semantics { contentDescription = "Chat menu, ${menu.title}" },
            contentAlignment = Alignment.Center,
        ) {
            ChatMark(markId, menu.title, busy = busy, connection = connection, size = 46.dp)
        }
        ChatSplitMenuPopup(menu = menu, open = open, onOpenChange = onOpenChange)
    }
}

/**
 * Symmetrical M3E chat top bar: 44dp circular Back and Threads buttons framing a centered
 * Title Pill (leading thematic icon + title/meta + chevron) with the centered split Chat Menu
 * anchored directly underneath.
 */
@Composable
fun SymmetricalChatTopBar(
    navigationIcon: @Composable () -> Unit,
    markId: String,
    title: String,
    meta: List<MetaSegment>,
    menu: ChatMenuModel,
    busy: Boolean,
    connection: MarkConnection,
    menuOpen: Boolean,
    onMenuOpenChange: (Boolean) -> Unit,
    threadsCount: Int,
    threadsRunning: Boolean,
    onOpenThreads: () -> Unit,
    modifier: Modifier = Modifier,
    /** Top of the composer pill in window px; the chat menu ends above it. 0 = no composer. */
    menuFloorPx: Int = 0,
) {
    // The menu is placed against the window as it is when it opens. With the keyboard up that
    // window is too short for it below the pill, so Material's positioner falls back to the top
    // margin and covers the pill. Close the keyboard first; open once its insets are gone.
    val density = androidx.compose.ui.platform.LocalDensity.current
    val imeBottom = androidx.compose.foundation.layout.WindowInsets.ime.getBottom(density)
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    var pendingOpen by remember { mutableStateOf(false) }
    var anchorBottomPx by remember { mutableIntStateOf(0) }
    LaunchedEffect(pendingOpen, imeBottom) {
        if (!pendingOpen) return@LaunchedEffect
        // A floating keyboard may never report zero insets: open anyway after its hide animation.
        if (imeBottom > 0) kotlinx.coroutines.delay(KeyboardHideFallbackMs)
        pendingOpen = false
        onMenuOpenChange(true)
    }
    val onPillTap: () -> Unit = {
        when (titlePillTap(menuOpen, imeVisible = imeBottom > 0)) {
            TitlePillTap.Close -> onMenuOpenChange(false)
            TitlePillTap.Open -> onMenuOpenChange(true)
            TitlePillTap.HideKeyboardThenOpen -> {
                pendingOpen = true
                focus.clearFocus()
                keyboard?.hide()
            }
        }
    }
    val chevronRotation by animateFloatAsState(
        targetValue = titlePillChevronRotation(menuOpen),
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 440f),
        label = "chat-title-chevron",
    )
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Left: 44dp circular Back (or focus/unfocus) button
        Surface(
            shape = CircleShape,
            color = com.ryderdavid.hermes.ui.components.floatingChromeColor(),
            shadowElevation = com.ryderdavid.hermes.ui.components.floatingChromeShadow(),
            border = com.ryderdavid.hermes.ui.components.floatingChromeBorder(),
            modifier = Modifier.size(44.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                navigationIcon()
            }
        }

        // Center: Title Pill with leading thematic icon + chevron, anchoring the centered split Chat Menu
        Box(
            modifier = Modifier.weight(1f),
            contentAlignment = Alignment.Center,
        ) {
            Box {
                Surface(
                    onClick = onPillTap,
                    shape = CircleShape,
                    color = com.ryderdavid.hermes.ui.components.floatingChromeColor(),
                    shadowElevation = com.ryderdavid.hermes.ui.components.floatingChromeShadow(),
                    border = com.ryderdavid.hermes.ui.components.floatingChromeBorder(),
                    modifier = Modifier
                        .heightIn(min = 44.dp)
                        .onGloballyPositioned { anchorBottomPx = it.boundsInWindow().bottom.toInt() }
                        .semantics { contentDescription = "Chat menu, $title" },
                ) {
                    Row(
                        modifier = Modifier.padding(start = 6.dp, end = 10.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ChatMark(markId, title, busy = busy, connection = connection, size = 30.dp)
                        Spacer(Modifier.width(8.dp))
                        Column(
                            modifier = Modifier.weight(1f, fill = false),
                            horizontalAlignment = Alignment.Start,
                        ) {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (meta.isNotEmpty()) {
                                ChatMetaLine(meta, Modifier.padding(top = 1.dp))
                            }
                        }
                        Spacer(Modifier.width(4.dp))
                        Icon(
                            Icons.Rounded.ExpandMore,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .size(18.dp)
                                .graphicsLayer { rotationZ = chevronRotation },
                        )
                    }
                }
                ChatSplitMenuPopup(
                    menu = menu,
                    open = menuOpen,
                    onOpenChange = onMenuOpenChange,
                    anchorBottomPx = anchorBottomPx,
                    floorPx = menuFloorPx,
                )
            }
        }

        // Right: 44dp circular Threads button (always visible, even at 0 threads)
        Box(modifier = Modifier.size(44.dp), contentAlignment = Alignment.Center) {
            Surface(
                onClick = onOpenThreads,
                shape = CircleShape,
                color = if (threadsRunning) MaterialTheme.colorScheme.secondaryContainer else com.ryderdavid.hermes.ui.components.floatingChromeColor(),
                contentColor = if (threadsRunning) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
                shadowElevation = com.ryderdavid.hermes.ui.components.floatingChromeShadow(),
                border = com.ryderdavid.hermes.ui.components.floatingChromeBorder(),
                modifier = Modifier
                    .size(44.dp)
                    .semantics {
                        contentDescription = if (threadsCount > 0) "Threads, $threadsCount" else "Threads"
                    },
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.AccountTree, contentDescription = null, modifier = Modifier.size(20.dp))
                }
            }
            if (threadsCount > 0) {
                val badgeBg = if (threadsRunning) MaterialTheme.colorScheme.primary else com.ryderdavid.hermes.ui.theme.LocalHermesColors.current.success
                val badgeFg = if (threadsRunning) MaterialTheme.colorScheme.onPrimary else androidx.compose.ui.graphics.Color.White
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(18.dp)
                        .background(badgeBg, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    if (threadsRunning) {
                        Text(
                            text = if (threadsCount > 9) "9+" else "$threadsCount",
                            style = MaterialTheme.typography.labelSmall,
                            color = badgeFg,
                            maxLines = 1,
                        )
                    } else {
                        Icon(
                            Icons.Rounded.Check,
                            contentDescription = "Threads finished",
                            tint = badgeFg,
                            modifier = Modifier.size(12.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatSplitMenuPopup(
    menu: ChatMenuModel,
    open: Boolean,
    onOpenChange: (Boolean) -> Unit,
    anchorBottomPx: Int = 0,
    floorPx: Int = 0,
) {
    // Cap the menu to the room below the anchor and above the composer, so the positioner can
    // always place it below (it falls back to covering the anchor when the menu does not fit).
    // Popup measures that room as the visible frame's height with the anchor in window px, so
    // use frame.height(), not frame.bottom (which adds the status bar on edge-to-edge windows).
    val view = androidx.compose.ui.platform.LocalView.current
    val density = androidx.compose.ui.platform.LocalDensity.current
    val maxHeight = remember(open, anchorBottomPx, floorPx) {
        val frame = android.graphics.Rect().also { view.getWindowVisibleDisplayFrame(it) }
        with(density) {
            menuMaxHeightPx(
                windowHeightPx = frame.height(),
                anchorBottomPx = anchorBottomPx,
                edgeMarginPx = MenuEdgeMargin.roundToPx(),
                floorPx = floorPx,
                floorGapPx = MenuComposerGap.roundToPx(),
            ).toDp() + MenuShadowRoom
        }
    }
    // verticalScroll clips its content exactly along the scroll axis, which cut the groups'
    // bottom shadows flat. Pad the scrolled content so a shadow always has room inside the
    // clip, and lift the popup by the same amount so the first group sits where it did.
    DropdownMenuPopup(
        expanded = open,
        onDismissRequest = { onOpenChange(false) },
        popupPositionProvider = MenuDefaults.rememberDropdownMenuPopupPositionProvider(
            MenuAnchorPosition.Below,
            offset = androidx.compose.ui.unit.DpOffset(0.dp, -MenuShadowRoom),
        ),
    ) {
        Column(
            Modifier
                .heightIn(max = maxHeight)
                .testTag(ChatMenuScrollTag)
                .verticalScroll(rememberScrollState())
                .padding(vertical = MenuShadowRoom),
        ) {
            ChatMenuContent(menu, onOpenChange)
        }
    }
}

/** Test tag on the chat menu's scrolling column. */
internal const val ChatMenuScrollTag = "chat-menu-scroll"
internal const val ChatMenuDetailsTag = "chat-menu-details"
internal const val ChatMenuActionsTag = "chat-menu-actions"

/** Material's dropdown keeps this much clear of the window edges. */
private val MenuEdgeMargin = 48.dp
/** Clearance between the chat menu and the composer pill below it. */
private val MenuComposerGap = 8.dp
/** Room inside the menu's scroll area above and below the groups for their shadows. */
private val MenuShadowRoom = 8.dp
private const val KeyboardHideFallbackMs = 600L

@Composable
private fun ChatMenuContent(menu: ChatMenuModel, onOpenChange: (Boolean) -> Unit) {
        DropdownMenuGroup(shapes = MenuDefaults.groupShape(0, 2), modifier = Modifier.testTag(ChatMenuDetailsTag)) {
            Column(Modifier.widthIn(max = 320.dp).padding(horizontal = 16.dp, vertical = 12.dp)) {
                Text(menu.title, style = MaterialTheme.typography.titleSmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
                listOfNotNull(
                    menu.folderPath?.let { Icons.Rounded.Folder to it },
                    menu.branchLine?.let { Icons.Rounded.AltRoute to it },
                    menu.model?.let { Icons.Rounded.AutoAwesome to it },
                    menu.contextLine?.let { Icons.Rounded.EditNote to it },
                ).forEach { (icon, text) -> MenuDetailRow(icon, text) }
                menu.beads.forEach { bead ->
                    MenuDetailRow(
                        Icons.Rounded.Token,
                        bead.id + (bead.status?.let { " (${it.replace('_', ' ')})" } ?: "") + (bead.title?.let { " · $it" } ?: ""),
                        dim = bead.closed,
                    )
                }
            }
        }
        Spacer(Modifier.size(6.dp))
        DropdownMenuGroup(shapes = MenuDefaults.groupShape(1, 2), modifier = Modifier.testTag(ChatMenuActionsTag)) {
            val items = buildList {
                add(Triple("New chat", Icons.Rounded.EditNote, menu.onNewChat))
                menu.onRename?.let { add(Triple("Rename", Icons.Rounded.DriveFileRenameOutline, it)) }
                add(Triple("Refresh", Icons.Rounded.Refresh, menu.onRefresh))
                menu.onMapChat?.let { add(Triple("Map this chat", Icons.Rounded.AccountTree, it)) }
                add(Triple("Share transcript", Icons.Rounded.Share, menu.onShare))
                add(Triple("Insert server file", Icons.Rounded.FolderOpen, menu.onInsertFile))
            }
            items.forEachIndexed { i, (label, icon, action) ->
                DropdownMenuItem(
                    text = { Text(label) },
                    leadingIcon = { Icon(icon, null) },
                    onClick = { onOpenChange(false); action() },
                    shape = MenuDefaults.itemShape(i, items.size).shape,
                )
            }
        }
}

@Composable
private fun MenuDetailRow(icon: ImageVector, text: String, dim: Boolean = false) {
    val color = MaterialTheme.colorScheme.onSurfaceVariant.let { if (dim) it.copy(alpha = 0.6f) else it }
    Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(18.dp), tint = color)
        Spacer(Modifier.size(10.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = color, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}
