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
}

/**
 * The chat header's second line (chat-title-context-pill): folder · branch. Claimed beads are
 * listed in the chat menu only. The model,
 * the context share and the working timer live in the composer and the timeline, not here. With
 * a connection problem, its word comes first and only the folder follows. Absent values are skipped.
 */
internal fun chatHeaderMeta(
    connection: ConnectionWord?,
    folder: String?,
    branch: MetaSegment.Branch?,
): List<MetaSegment> {
    val folderSeg = folder?.takeIf { it.isNotBlank() }?.let { MetaSegment.Folder(it) }
    if (connection != null) return listOfNotNull(MetaSegment.Connection(connection), folderSeg)
    return listOfNotNull(folderSeg, branch)
}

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

/** Combined badge count shown on the always-visible top-bar Threads button. */
internal fun threadsBadgeCount(branchCount: Int, activeWorkerCount: Int, kanbanCount: Int): Int =
    branchCount.coerceAtLeast(0) + activeWorkerCount.coerceAtLeast(0) + kanbanCount.coerceAtLeast(0)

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
