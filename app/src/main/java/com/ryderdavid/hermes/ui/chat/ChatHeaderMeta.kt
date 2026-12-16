package com.ryderdavid.hermes.ui.chat

import com.ryderdavid.hermes.core.model.Role
import com.ryderdavid.hermes.core.model.TranscriptItem

/** A connection problem the chat header spells out in words (floating-headers D4). */
enum class ConnectionWord { Connecting, Reconnecting, Disconnected }

/** One piece of the chat header's second line, in display order. */
sealed interface MetaSegment {
    data class Folder(val name: String) : MetaSegment

    /** The git branch the chat works on; [worktree] when it is a linked worktree, not the main tree. */
    data class Branch(val name: String, val worktree: Boolean) : MetaSegment

    data class Connection(val word: ConnectionWord) : MetaSegment

    /** The chat belongs to no project (its lookup finished and found none). */
    data object NoProject : MetaSegment
}

/**
 * The chat header's second line (chat-title-context-pill): folder · branch. Claimed beads are
 * listed in the chat menu only. The model,
 * the context share and the working timer live in the composer and the timeline, not here. With
 * a connection problem, its word comes first and only the folder follows. Absent values are skipped;
 * with [noProject] (chat-no-project-move), "No project" stands in for the folder.
 */
internal fun chatHeaderMeta(
    connection: ConnectionWord?,
    folder: String?,
    branch: MetaSegment.Branch?,
    noProject: Boolean = false,
): List<MetaSegment> {
    val folderSeg = folder?.takeIf { it.isNotBlank() }?.let { MetaSegment.Folder(it) }
    if (connection != null) return listOfNotNull(MetaSegment.Connection(connection), folderSeg)
    return listOfNotNull(folderSeg ?: MetaSegment.NoProject.takeIf { noProject }, branch)
}

/** "No project" shows only for a stored chat whose project lookup finished and found none. */
internal fun showsNoProject(sessionId: String?, lookup: com.ryderdavid.hermes.data.workspace.ProjectLookup): Boolean =
    sessionId != null && lookup == com.ryderdavid.hermes.data.workspace.ProjectLookup.None

/**
 * Widths for the folder and branch segments in [room]: natural when both fit, else shared in
 * proportion to their natural widths with the folder kept at [minFolder] or more.
 */
internal fun shareMetaRoom(room: Int, folderNatural: Int, branchNatural: Int, minFolder: Int): Pair<Int, Int> {
    if (folderNatural + branchNatural <= room) return folderNatural to branchNatural
    if (branchNatural == 0) return minOf(folderNatural, room) to 0
    if (folderNatural == 0) return 0 to minOf(branchNatural, room)
    val proportional = room * folderNatural / (folderNatural + branchNatural)
    val folder = minOf(folderNatural, maxOf(minOf(minFolder, folderNatural), proportional), room)
    return folder to minOf(branchNatural, (room - folder).coerceAtLeast(0))
}

/** Share of context left, 0..100; null when the chat has not reported it. */
internal fun contextPercentLeft(used: Long?, max: Long?): Int? {
    if (used == null || max == null || max <= 0) return null
    return 100 - (used * 100 / max).toInt().coerceIn(0, 100)
}

/** The model pill's context ring colour tier (Option 4). */
enum class RingTier { Primary, Warning, Error }

internal fun contextRingTier(percentLeft: Int): RingTier = when {
    percentLeft <= 10 -> RingTier.Error
    percentLeft <= 25 -> RingTier.Warning
    else -> RingTier.Primary
}

/** The folder name shown for a project path: its last segment. */
internal fun folderLabel(path: String?): String? =
    path?.trimEnd('/', '\\')?.substringAfterLast('/')?.substringAfterLast('\\')?.takeIf { it.isNotBlank() }

/** Target chevron rotation in degrees for the centered chat title pill. */
internal fun titlePillChevronRotation(menuOpen: Boolean): Float = if (menuOpen) 180f else 0f

/** What a tap on the title pill does. */
enum class TitlePillTap { Close, Open, HideKeyboardThenOpen }

/** With the keyboard up, the menu waits for it to close (else it is placed over the pill). */
internal fun titlePillTap(menuOpen: Boolean, imeVisible: Boolean): TitlePillTap = when {
    menuOpen -> TitlePillTap.Close
    imeVisible -> TitlePillTap.HideKeyboardThenOpen
    else -> TitlePillTap.Open
}

/**
 * The tallest the chat menu may be and still fit below its anchor and above the composer, never
 * under 160px. All values are in the popup's space: [windowHeightPx] is the visible frame's
 * height (what Compose's Popup hands the positioner), the anchor and floor are window px.
 * [floorPx] is the composer pill's top (0 = no composer), kept [floorGapPx] clear.
 */
internal fun menuMaxHeightPx(
    windowHeightPx: Int,
    anchorBottomPx: Int,
    edgeMarginPx: Int,
    floorPx: Int = 0,
    floorGapPx: Int = 0,
): Int {
    val windowLimit = windowHeightPx - edgeMarginPx
    val bottom = if (floorPx > 0) minOf(windowLimit, floorPx - floorGapPx) else windowLimit
    return (bottom - anchorBottomPx).coerceAtLeast(160)
}

/**
 * Where [p] (the menu morph's spring, 0 = pill, 1 = open, may overshoot) sits in the window
 * [start]..[end], clamped to 0..1. Fades and slides key off the one spring this way, so an
 * interrupted open turns around smoothly and the close is the exact reverse.
 */
internal fun morphPhase(p: Float, start: Float, end: Float): Float =
    ((p - start) / (end - start)).coerceIn(0f, 1f)

/** Horizontal placement of the morphing details card, in the open menu's coordinates. */
internal data class MorphBox(val left: Int, val width: Int)

/** At p = 0 the card covers the pill exactly ([pillLeft], [pillWidth]); at 1 it spans the menu. */
internal fun morphCardBox(p: Float, pillLeft: Int, pillWidth: Int, openWidth: Int): MorphBox = MorphBox(
    left = lerpPx(pillLeft, 0, p),
    width = lerpPx(pillWidth, openWidth, p).coerceAtLeast(1),
)

/** The card's height: the pill's at p = 0, its content's at p = 1. */
internal fun morphCardHeight(p: Float, pillHeight: Int, contentHeight: Int): Int =
    lerpPx(pillHeight, contentHeight, p).coerceAtLeast(1)

/** The open menu's width: the window minus [sideMarginPx] each side, at most [maxWidthPx]. */
internal fun chatMenuOpenWidthPx(windowWidthPx: Int, sideMarginPx: Int, maxWidthPx: Int): Int =
    (windowWidthPx - 2 * sideMarginPx).coerceIn(1, maxWidthPx)

/**
 * How far the title pill's mark (centre at [markCenterX], vertically centred, radius
 * [markRadius]) clears the pill's round end: a circle of radius pillHeight/2 at (r, r).
 */
internal fun pillMarkGap(pillHeight: Float, markCenterX: Float, markRadius: Float): Float {
    val r = pillHeight / 2f
    return r - kotlin.math.abs(r - markCenterX) - markRadius
}

/**
 * The (dx, dy) nudge that keeps the header mark [gap] clear of a top-start corner of radius
 * [cornerRadius] (arc centred at (R, R)): when the mark's centre is farther than R - r - gap from
 * that centre, it moves straight towards it by the excess. Zero when the corner is no closer
 * than [gap] already, and when the mark is not inside the corner's square (straight edges).
 */
internal fun markCornerNudge(
    cornerRadius: Float,
    markCenterX: Float,
    markCenterY: Float,
    markRadius: Float,
    gap: Float,
): Pair<Float, Float> {
    if (markCenterX >= cornerRadius || markCenterY >= cornerRadius) return 0f to 0f
    val vx = cornerRadius - markCenterX
    val vy = cornerRadius - markCenterY
    val d = kotlin.math.hypot(vx, vy)
    val allowed = (cornerRadius - markRadius - gap).coerceAtLeast(0f)
    if (d <= allowed || d == 0f) return 0f to 0f
    val k = (d - allowed) / d
    return vx * k to vy * k
}

/** Once the morph moves, the popup's card stands in for the pill (they match exactly at 0). */
internal fun titlePillHidden(p: Float): Boolean = p > 0.02f

private fun lerpPx(a: Int, b: Int, p: Float): Int = Math.round(a + (b - a) * p)

/** Combined badge count shown on the always-visible top-bar Threads button. */
internal fun threadsBadgeCount(branchCount: Int, activeWorkerCount: Int, kanbanCount: Int): Int =
    branchCount.coerceAtLeast(0) + activeWorkerCount.coerceAtLeast(0) + kanbanCount.coerceAtLeast(0)

/**
 * The Kanban jobs' share of the Threads badge: the unfinished ones while any is, else all of them
 * (the badge then shows its green check).
 */
internal fun kanbanBadgeCount(statuses: List<com.ryderdavid.hermes.data.threads.KanbanThreadStatus>): Int {
    val open = statuses.count { !it.finished }
    return if (open > 0) open else statuses.size
}

/** The Threads badge's colour: blocked work (orange count) wins over running (count), else done (green check). */
enum class ThreadsBadgeTone { Blocked, Running, Done }

internal fun threadsBadgeTone(running: Boolean, blocked: Boolean): ThreadsBadgeTone = when {
    blocked -> ThreadsBadgeTone.Blocked
    running -> ThreadsBadgeTone.Running
    else -> ThreadsBadgeTone.Done
}

/**
 * Whether the Threads sheet can offer "Branch from last reply". A busy chat can too: the branch
 * waits for the turn to end (queued-branch); not while another branch is already pending.
 */
internal fun canBranchFromLastReply(canBranch: Boolean, branchPending: Boolean, hasFinishedReply: Boolean): Boolean =
    canBranch && !branchPending && hasFinishedReply

/**
 * The reply a branch from "the last turn" pins: the newest finished reply, or while a turn
 * runs, the newest finished reply before that turn's question (not a mid-turn interim message).
 */
internal fun lastTurnReply(items: List<TranscriptItem>, running: Boolean): TranscriptItem.Message? {
    val upTo = if (running) items.indexOfLast { it is TranscriptItem.Message && it.role == Role.User } else items.size
    if (upTo < 0) return null
    return items.subList(0, upTo).lastOrNull { it is TranscriptItem.Message && it.role != Role.User && !it.streaming } as TranscriptItem.Message?
}
