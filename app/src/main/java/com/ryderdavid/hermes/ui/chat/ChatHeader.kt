package com.ryderdavid.hermes.ui.chat

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.border
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.positionOnScreen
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
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.AltRoute
import com.ryderdavid.hermes.ui.components.HermesIcons
import com.ryderdavid.hermes.ui.components.HeaderEdge
import com.ryderdavid.hermes.ui.components.headerToastSide
import com.ryderdavid.hermes.ui.components.headerToastTitle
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
    MetaSegment.NoProject -> "no project"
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
        MetaSegment.NoProject -> IconText(Icons.Rounded.FolderOff, "No project", muted)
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
    /** The chat's project lookup finished and found none: a "No project" detail row (chat-no-project-move). */
    val noProject: Boolean = false,
    /** Whether the chat belongs to a project, for "Move to another project…". */
    val inProject: Boolean = false,
    /** Opens the project picker; null when the chat cannot be moved (draft, no desktop gateway). */
    val onMoveToProject: (() -> Unit)? = null,
)

/** The chat menu's detail rows: folder (or "No project"), branch, model, context. */
private fun ChatMenuModel.detailRows(): List<Pair<ImageVector, String>> = listOfNotNull(
    folderPath?.let { Icons.Rounded.Folder to it } ?: (Icons.Rounded.FolderOff to "No project").takeIf { noProject },
    branchLine?.let { Icons.Rounded.AltRoute to it },
    model?.let { Icons.Rounded.AutoAwesome to it },
    contextLine?.let { Icons.Rounded.EditNote to it },
)

/** The chat menu's actions, in order; "Move to project…" follows Rename. */
internal fun ChatMenuModel.actionItems(): List<Triple<String, ImageVector, () -> Unit>> = buildList {
    add(Triple("New chat", Icons.Rounded.EditNote, onNewChat))
    onRename?.let { add(Triple("Rename", Icons.Rounded.DriveFileRenameOutline, it)) }
    onMoveToProject?.let {
        add(Triple(if (inProject) "Move to another project…" else "Move to project…", Icons.AutoMirrored.Rounded.DriveFileMove, it))
    }
    add(Triple("Refresh", Icons.Rounded.Refresh, onRefresh))
    onMapChat?.let { add(Triple("Map this chat", Icons.Rounded.AccountTree, it)) }
    add(Triple("Share transcript", Icons.Rounded.Share, onShare))
    add(Triple("Insert server file", Icons.Rounded.FolderOpen, onInsertFile))
}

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
    /** Notifications that take over the title pill (toast-in-title-pill); null = none. */
    toast: com.ryderdavid.hermes.ui.components.HeaderToast? = null,
    /** A Kanban job this chat started is blocked: the badge turns orange (kanban-jobs-in-chat). */
    threadsBlocked: Boolean = false,
) {
    // The menu is placed against the window as it is when it opens. With the keyboard up that
    // window is too short for it below the pill, so Material's positioner falls back to the top
    // margin and covers the pill. Close the keyboard first; open once its insets are gone.
    val density = androidx.compose.ui.platform.LocalDensity.current
    val imeBottom = androidx.compose.foundation.layout.WindowInsets.ime.getBottom(density)
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    var pendingOpen by remember { mutableStateOf(false) }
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
    // The menu morph: 0 = the pill, 1 = the open menu, on the expressive spatial spring (the
    // composer fold's). Every part of the morph keys off this one value. Reduced motion snaps.
    val reduced = com.ryderdavid.hermes.ui.components.reducedMotion()
    val motion = MaterialTheme.motionScheme
    val morph by animateFloatAsState(
        targetValue = if (menuOpen) 1f else 0f,
        animationSpec = if (reduced) snap() else motion.defaultSpatialSpec(),
        label = "chat-menu-morph",
    )
    var pillBounds by remember { mutableStateOf(androidx.compose.ui.geometry.Rect.Zero) }
    var pillScreenLeft by remember { mutableStateOf(0f) }
    val sideAlpha = 1f - morph.coerceIn(0f, 1f)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Left: 44dp circular Back (or focus/unfocus) button
        Surface(
            shape = CircleShape,
            color = com.ryderdavid.hermes.ui.components.floatingChromeColor(),
            shadowElevation = com.ryderdavid.hermes.ui.components.floatingChromeShadow(),
            border = com.ryderdavid.hermes.ui.components.floatingChromeBorder(),
            modifier = Modifier.size(44.dp).graphicsLayer { alpha = sideAlpha }.headerToastSide(toast, HeaderEdge.Start),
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
                        .onGloballyPositioned {
                            pillBounds = it.boundsInWindow()
                            pillScreenLeft = it.positionOnScreen().x
                        }
                        // While the menu is out, its details card is the pill (they match at 0).
                        .graphicsLayer { alpha = if (titlePillHidden(morph)) 0f else 1f }
                        .semantics { contentDescription = "Chat menu, $title" },
                ) {
                    // Centred: the pill is at least 44dp and a title with no meta line is shorter
                    // (a plain Box would pin it to the top, hermes-app-2ck).
                    Box(Modifier.headerToastTitle(toast), contentAlignment = Alignment.CenterStart) {
                        TitlePillRow(markId, title, meta, busy, connection, chevronRotation = 0f)
                    }
                }
                if (menuOpen || morph > 0f) {
                    ChatMenuMorphPopup(
                        menu = menu,
                        morph = morph,
                        onOpenChange = onMenuOpenChange,
                        pillBounds = pillBounds,
                        pillScreenLeft = pillScreenLeft,
                        floorPx = menuFloorPx,
                        header = { mod ->
                            TitlePillRow(
                                markId, title, meta, busy, connection,
                                chevronRotation = 180f * morph.coerceIn(0f, 1f),
                                modifier = mod,
                                markNudge = headerMarkNudge(morph, with(density) { pillBounds.height.toDp() }),
                            )
                        },
                    )
                }
            }
        }

        // Right: 44dp circular Threads button (always visible, even at 0 threads)
        Box(modifier = Modifier.size(44.dp).graphicsLayer { alpha = sideAlpha }.headerToastSide(toast, HeaderEdge.End), contentAlignment = Alignment.Center) {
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
                val tone = threadsBadgeTone(threadsRunning, threadsBlocked)
                val hermesColors = com.ryderdavid.hermes.ui.theme.LocalHermesColors.current
                val badgeBg = when (tone) {
                    ThreadsBadgeTone.Blocked -> hermesColors.warning
                    ThreadsBadgeTone.Running -> MaterialTheme.colorScheme.primary
                    ThreadsBadgeTone.Done -> hermesColors.success
                }
                val badgeFg = when (tone) {
                    ThreadsBadgeTone.Running -> MaterialTheme.colorScheme.onPrimary
                    else -> androidx.compose.ui.graphics.Color.White
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(18.dp)
                        .background(badgeBg, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    if (tone != ThreadsBadgeTone.Done) {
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
    if (toast != null) {
        // The title pill's slot: between the 44dp Back and Threads buttons and their 8dp gaps.
        com.ryderdavid.hermes.ui.components.HeaderToastOverlay(
            toast = toast,
            plainStart = 52.dp,
            plainEnd = 52.dp,
            modifier = Modifier.matchParentSize(),
        )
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

/**
 * The title pill's row: mark, title over folder · branch, chevron. The pill wraps it; the chat
 * menu's details card uses it as its header ([modifier] given: it fills the card's width, the
 * chevron riding the card's right edge), so at the start of the morph the two match exactly.
 */
@Composable
private fun TitlePillRow(
    markId: String,
    title: String,
    meta: List<MetaSegment>,
    busy: Boolean,
    connection: MarkConnection,
    chevronRotation: Float,
    modifier: Modifier? = null,
    /** Draw-time shift of the mark only (the open menu's corner clearance); layout unchanged. */
    markNudge: androidx.compose.ui.unit.DpOffset = androidx.compose.ui.unit.DpOffset.Zero,
) {
    Row(
        modifier = (modifier ?: Modifier).padding(start = PillMarkStart, end = 10.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ChatMark(
            markId, title, busy = busy, connection = connection, size = PillMarkSize,
            modifier = Modifier.testTag(TitlePillMarkTag).graphicsLayer {
                translationX = markNudge.x.toPx()
                translationY = markNudge.y.toPx()
            },
        )
        Spacer(Modifier.width(8.dp))
        Column(
            modifier = Modifier.weight(1f, fill = modifier != null),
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

/**
 * The chat menu, grown out of the title pill (container transform). The popup's top is the
 * pill's top; it is as wide as the open menu, centred in the window. [morph] (0 = pill, 1 =
 * open) places the details card over the pill at 0 and across the menu at 1, its corners going
 * from the pill's stadium to 28dp top / 8dp bottom; the detail rows fade in late, and the
 * actions card slides out from under it. The same values played backwards close it.
 */
@Composable
private fun ChatMenuMorphPopup(
    menu: ChatMenuModel,
    morph: Float,
    onOpenChange: (Boolean) -> Unit,
    pillBounds: androidx.compose.ui.geometry.Rect,
    pillScreenLeft: Float,
    floorPx: Int,
    header: @Composable (Modifier) -> Unit,
) {
    val view = androidx.compose.ui.platform.LocalView.current
    val density = androidx.compose.ui.platform.LocalDensity.current
    // The positioner anchors the popup at the pill's top, so vertically the card starts on the
    // pill. Horizontally the popup's window and the app's window need not share an origin: take
    // the pill's left relative to the morph area on screen, measured once the popup is laid out
    // (the popup stays invisible until then, a frame at most).
    val frame = remember(pillBounds) { android.graphics.Rect().also { view.getWindowVisibleDisplayFrame(it) } }
    val shadowPx = with(density) { MenuShadowRoom.roundToPx() }
    val openWidthPx = with(density) {
        chatMenuOpenWidthPx(frame.width(), MenuSideMargin.roundToPx(), MenuMaxWidth.roundToPx())
    }
    val popupWidthPx = openWidthPx + 2 * shadowPx
    var morphScreenLeft by remember { mutableStateOf<Float?>(null) }
    val pillLeft = morphScreenLeft?.let { Math.round(pillScreenLeft - it) } ?: 0
    val pillWidth = Math.round(pillBounds.width)
    val pillHeight = Math.round(pillBounds.height)
    val maxHeight = remember(frame, pillBounds, floorPx) {
        with(density) {
            menuMaxHeightPx(
                windowHeightPx = frame.height(),
                anchorBottomPx = Math.round(pillBounds.top),
                edgeMarginPx = MenuEdgeMargin.roundToPx(),
                floorPx = floorPx,
                floorGapPx = MenuComposerGap.roundToPx(),
            ).toDp() + MenuShadowRoom
        }
    }
    // Long titles end in an ellipsis in the header: then the details repeat the full title.
    val titleStyle = MaterialTheme.typography.titleSmall
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val titleCut = remember(menu.title, openWidthPx, titleStyle) {
        val room = openWidthPx - with(density) { HeaderChromeWidth.roundToPx() }
        measurer.measure(
            menu.title, titleStyle, maxLines = 1,
            constraints = androidx.compose.ui.unit.Constraints(maxWidth = room.coerceAtLeast(1)),
        ).hasVisualOverflow
    }
    val positioner = remember(shadowPx) {
        object : androidx.compose.ui.window.PopupPositionProvider {
            override fun calculatePosition(
                anchorBounds: androidx.compose.ui.unit.IntRect,
                windowSize: androidx.compose.ui.unit.IntSize,
                layoutDirection: androidx.compose.ui.unit.LayoutDirection,
                popupContentSize: androidx.compose.ui.unit.IntSize,
            ) = androidx.compose.ui.unit.IntOffset(
                (windowSize.width - popupContentSize.width) / 2,
                anchorBounds.top - shadowPx,
            )
        }
    }
    androidx.compose.ui.window.Popup(
        popupPositionProvider = positioner,
        onDismissRequest = { onOpenChange(false) },
        properties = androidx.compose.ui.window.PopupProperties(focusable = true),
    ) {
        // verticalScroll clips its content exactly along the scroll axis: the padding inside it
        // is the cards' shadow room (see the chat-menu-above-composer fix).
        Column(
            Modifier
                .graphicsLayer { alpha = if (morphScreenLeft == null) 0f else 1f }
                .width(with(density) { popupWidthPx.toDp() })
                .heightIn(max = maxHeight)
                .testTag(ChatMenuScrollTag)
                .verticalScroll(rememberScrollState())
                .padding(MenuShadowRoom),
        ) {
            ChatMenuMorph(
                modifier = Modifier.onGloballyPositioned { morphScreenLeft = it.positionOnScreen().x },
                morph = morph,
                pillLeft = pillLeft,
                pillWidth = pillWidth,
                pillHeight = pillHeight,
                card = {
                    MorphDetailsCard(morph, pillHeight) {
                        header(
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = 44.dp)
                                .clickable(onClickLabel = "Close chat menu", role = Role.Button) { onOpenChange(false) }
                                .semantics { contentDescription = "Close chat menu" },
                        )
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .graphicsLayer { alpha = morphPhase(morph, 0.35f, 1f) }
                                .padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                        ) {
                            if (titleCut) {
                                Text(
                                    menu.title, style = titleStyle, maxLines = 3, overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(top = 4.dp),
                                )
                            }
                            menu.detailRows().forEach { (icon, text) -> MenuDetailRow(icon, text) }
                            menu.beads.forEach { bead ->
                                MenuDetailRow(
                                    HermesIcons.Bead,
                                    bead.id + (bead.status?.let { " (${it.replace('_', ' ')})" } ?: "") + (bead.title?.let { " · $it" } ?: ""),
                                    dim = bead.closed,
                                )
                            }
                        }
                    }
                },
                actions = { MorphActionsCard(menu, onOpenChange) },
            )
        }
    }
}

/** Lays out the morph: the details card at its lerped box, the actions card sliding out under it. */
@Composable
private fun ChatMenuMorph(
    modifier: Modifier,
    morph: Float,
    pillLeft: Int,
    pillWidth: Int,
    pillHeight: Int,
    card: @Composable () -> Unit,
    actions: @Composable () -> Unit,
) {
    val density = androidx.compose.ui.platform.LocalDensity.current
    val gapPx = with(density) { MenuCardGap.roundToPx() }
    val slidePx = with(density) { ActionsSlide.toPx() }
    Layout(content = { card(); actions() }, modifier = modifier) { measurables, constraints ->
        val openWidth = constraints.maxWidth
        val box = morphCardBox(morph, pillLeft, pillWidth, openWidth)
        // The layout is as tall as the open menu from the first frame: the popup's window resizes
        // a frame or more behind its content, and a growing popup clipped the growing card to the
        // pill's height until the window caught up. Only the drawn cards move inside it.
        val openCardHeight = measurables[0].maxIntrinsicHeight(openWidth)
        val cardHeight = morphCardHeight(morph, pillHeight, openCardHeight)
        val cardPlaceable = measurables[0].measure(androidx.compose.ui.unit.Constraints.fixed(box.width, cardHeight))
        val actionsPlaceable = measurables[1].measure(androidx.compose.ui.unit.Constraints.fixedWidth(openWidth).copy(maxHeight = androidx.compose.ui.unit.Constraints.Infinity))
        val shown = morph.coerceIn(0f, 1f)
        val slide = morphPhase(morph, 0.25f, 0.75f)
        val height = maxOf(openCardHeight, cardHeight) + gapPx + actionsPlaceable.height
        layout(openWidth, height) {
            // Placed first so it draws under the details card it slides out from.
            actionsPlaceable.placeWithLayer(0, cardPlaceable.height + gapPx) {
                alpha = slide
                translationY = -(1f - shown) * slidePx
                scaleY = 0.6f + 0.4f * shown
                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 0f)
            }
            cardPlaceable.place(box.left, 0)
        }
    }
}

/**
 * The details card: the pill's surface at the size [ChatMenuMorph] gives it (from the pill's to
 * its content's height). Its content keeps its natural height and is clipped to the card.
 */
@Composable
private fun MorphDetailsCard(morph: Float, pillHeightPx: Int, content: @Composable () -> Unit) {
    val density = androidx.compose.ui.platform.LocalDensity.current
    val pillRadius = with(density) { (pillHeightPx / 2f).toDp() }
    val t = morph.coerceIn(0f, 1f)
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(
        topStart = androidx.compose.ui.unit.lerp(pillRadius, MenuOuterCorner, t),
        topEnd = androidx.compose.ui.unit.lerp(pillRadius, MenuOuterCorner, t),
        bottomEnd = androidx.compose.ui.unit.lerp(pillRadius, MenuInnerCorner, t),
        bottomStart = androidx.compose.ui.unit.lerp(pillRadius, MenuInnerCorner, t),
    )
    val border = com.ryderdavid.hermes.ui.components.floatingChromeBorder()
    Box(
        Modifier
            .testTag(ChatMenuDetailsTag)
            .shadow(androidx.compose.ui.unit.lerp(com.ryderdavid.hermes.ui.components.floatingChromeShadow(), MenuCardShadow, t), shape)
            .clip(shape)
            .background(com.ryderdavid.hermes.ui.components.floatingChromeColor())
            .border(border, shape)
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints.copy(minHeight = 0, maxHeight = androidx.compose.ui.unit.Constraints.Infinity))
                // A fixed height from the morph; unbounded (intrinsics) reports the content's.
                val height = if (constraints.hasBoundedHeight) constraints.maxHeight else placeable.height
                layout(placeable.width, height) { placeable.place(0, 0) }
            },
    ) {
        Column { content() }
    }
}

@Composable
private fun MorphActionsCard(menu: ChatMenuModel, onOpenChange: (Boolean) -> Unit) {
    Surface(
        shape = androidx.compose.foundation.shape.RoundedCornerShape(
            topStart = MenuInnerCorner, topEnd = MenuInnerCorner, bottomEnd = MenuOuterCorner, bottomStart = MenuOuterCorner,
        ),
        color = com.ryderdavid.hermes.ui.components.floatingChromeColor(),
        shadowElevation = MenuCardShadow,
        border = com.ryderdavid.hermes.ui.components.floatingChromeBorder(),
        modifier = Modifier.testTag(ChatMenuActionsTag),
    ) {
        Column(Modifier.padding(4.dp)) {
            val items = menu.actionItems()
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
}

/** The open menu keeps this much clear of the window's sides (mock C). */
private val MenuSideMargin = 12.dp
/** Widest the open menu gets (unfolded / tablet windows). */
private val MenuMaxWidth = 560.dp
/** Gap between the details and actions cards. */
private val MenuCardGap = 4.dp
/** How far up the actions card starts, tucked under the details card. */
private val ActionsSlide = 24.dp
private val MenuOuterCorner = 28.dp
private val MenuInnerCorner = 8.dp
/**
 * The open menu cards' shadow. A card this large blocks far more of the area light than the
 * 44-52dp chrome does, so at the chrome's 2dp it cast a darker, about twice as wide shadow (the
 * "muddy" look). 1dp gives the cards the composer's and header pills' edge (measured on the test
 * phone); the details card starts at the pill's 2dp and settles here as it opens.
 */
internal val MenuCardShadow = 1.dp
/** The title pill row's mark and its start padding. */
private val PillMarkSize = 30.dp
private val PillMarkStart = 6.dp
/** Test tag on the title pill's chat mark. */
internal const val TitlePillMarkTag = "title-pill-mark"

/**
 * The header mark's nudge at [morph]: the details card's top-start corner grows from the pill's
 * radius to [MenuOuterCorner], and the mark keeps the clearance it has from the pill's round end.
 */
private fun headerMarkNudge(morph: Float, pillHeight: androidx.compose.ui.unit.Dp): androidx.compose.ui.unit.DpOffset {
    val h = pillHeight.value
    if (h <= 0f) return androidx.compose.ui.unit.DpOffset.Zero
    val r = PillMarkSize.value / 2f
    val cx = PillMarkStart.value + r
    val corner = h / 2f + (MenuOuterCorner.value - h / 2f) * morph.coerceIn(0f, 1f)
    val (dx, dy) = markCornerNudge(corner, cx, h / 2f, r, pillMarkGap(h, cx, r))
    return androidx.compose.ui.unit.DpOffset(dx.dp, dy.dp)
}
/** Header width that is not the title: paddings, mark, spacers and chevron (6+30+8+4+18+10). */
private val HeaderChromeWidth = 76.dp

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
                menu.detailRows().forEach { (icon, text) -> MenuDetailRow(icon, text) }
                menu.beads.forEach { bead ->
                    MenuDetailRow(
                        HermesIcons.Bead,
                        bead.id + (bead.status?.let { " (${it.replace('_', ' ')})" } ?: "") + (bead.title?.let { " · $it" } ?: ""),
                        dim = bead.closed,
                    )
                }
            }
        }
        Spacer(Modifier.size(6.dp))
        DropdownMenuGroup(shapes = MenuDefaults.groupShape(1, 2), modifier = Modifier.testTag(ChatMenuActionsTag)) {
            val items = menu.actionItems()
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
