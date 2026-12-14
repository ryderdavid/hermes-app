package com.ryderdavid.hermes.ui.chat

/** A connection problem the chat header spells out in words (floating-headers D4). */
enum class ConnectionWord { Connecting, Reconnecting, Disconnected }

/** One piece of the chat header's second line, in display order. */
sealed interface MetaSegment {
    data class Folder(val name: String) : MetaSegment
    data class Working(val elapsed: String) : MetaSegment
    data class Model(val label: String) : MetaSegment
    data class ContextLeft(val percentLeft: Int, val warm: Boolean) : MetaSegment
    data class Connection(val word: ConnectionWord) : MetaSegment
}

/** Above this share of context used, "N% left" takes the warning colour. */
internal const val WarmContextUsed = 80

/**
 * The chat header's second line. At rest: folder · model · context left. While a turn runs,
 * Working replaces the folder. With a connection problem, its word replaces the model and
 * context. Absent values are skipped.
 */
internal fun chatHeaderMeta(
    connection: ConnectionWord?,
    running: Boolean,
    elapsed: String,
    folder: String?,
    model: String?,
    contextUsed: Long?,
    contextMax: Long?,
): List<MetaSegment> {
    val folderSeg = folder?.takeIf { it.isNotBlank() }?.let { MetaSegment.Folder(it) }
    if (connection != null) return listOfNotNull(MetaSegment.Connection(connection), folderSeg)
    val ctx = if (contextUsed != null && contextMax != null && contextMax > 0) {
        val used = (contextUsed * 100 / contextMax).toInt().coerceIn(0, 100)
        MetaSegment.ContextLeft(100 - used, used > WarmContextUsed)
    } else null
    val modelSeg = model?.takeIf { it.isNotBlank() }?.let { MetaSegment.Model(it) }
    val lead = if (running) MetaSegment.Working(elapsed) else folderSeg
    return listOfNotNull(lead, modelSeg, ctx)
}

/** The folder name shown for a project path: its last segment. */
internal fun folderLabel(path: String?): String? =
    path?.trimEnd('/', '\\')?.substringAfterLast('/')?.substringAfterLast('\\')?.takeIf { it.isNotBlank() }

/** Target chevron rotation in degrees for the centered chat title pill. */
internal fun titlePillChevronRotation(menuOpen: Boolean): Float = if (menuOpen) 180f else 0f

/** Combined badge count shown on the always-visible top-bar Threads button. */
internal fun threadsBadgeCount(branchCount: Int, activeWorkerCount: Int, kanbanCount: Int): Int =
    branchCount.coerceAtLeast(0) + activeWorkerCount.coerceAtLeast(0) + kanbanCount.coerceAtLeast(0)

/** Whether the Threads sheet can offer "Branch from last reply". */
internal fun canBranchFromLastReply(canBranch: Boolean, running: Boolean, hasFinishedReply: Boolean): Boolean =
    canBranch && !running && hasFinishedReply
