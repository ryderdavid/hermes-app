package com.ryderdavid.hermes.data.projects

import com.ryderdavid.hermes.core.model.Session

/**
 * Tidying a project's chat list (spec: project-chat-cleanup): which chats count as automated,
 * which the list shows, and which "Clean up" archives.
 */

/** Session sources of background runs: Kanban workers, one-shot runs and cron jobs. */
val AUTOMATED_SOURCES: Set<String> = setOf("kanban", "oneshot", "cron")

/** Chats idle longer than this are offered to Clean up. */
const val CLEANUP_IDLE_DAYS = 14

private const val DAY_SECONDS = 86_400.0

fun isAutomated(s: Session): Boolean = s.source?.lowercase() in AUTOMATED_SOURCES

/** The project list: never archived chats; automated chats only when [showAutomated]. */
fun visibleProjectChats(sessions: List<Session>, showAutomated: Boolean): List<Session> =
    sessions.filter { !it.archived && (showAutomated || !isAutomated(it)) }

/**
 * Chats Clean up archives: idle more than [idleDays] days, and not pinned, archived, running
 * ([isRunning] or the server's active flag) or of unknown age.
 */
fun cleanupCandidates(
    sessions: List<Session>,
    nowSeconds: Double,
    isRunning: (Session) -> Boolean = { false },
    idleDays: Int = CLEANUP_IDLE_DAYS,
): List<Session> = sessions.filter { s ->
    val last = s.sortTime
    !s.archived && !s.pinned && last > 0.0 &&
        nowSeconds - last > idleDays * DAY_SECONDS &&
        !s.isActive(nowSeconds) && !isRunning(s)
}

fun cleanupPrompt(count: Int, idleDays: Int = CLEANUP_IDLE_DAYS): String =
    "Archive $count ${if (count == 1) "chat" else "chats"} idle more than $idleDays days?"

/**
 * Whether a chat from a flat session listing belongs to project [projectId]: the gateway assigned
 * it there, or (with no assignment) its folder is [projectPath] or below it.
 */
fun belongsToProject(s: Session, projectId: String, projectPath: String?): Boolean {
    if (s.projectId != null) return s.projectId == projectId
    val cwd = s.cwd?.trimEnd('/') ?: return false
    val root = projectPath?.trimEnd('/')?.takeIf { it.isNotEmpty() } ?: return false
    return cwd == root || cwd.startsWith("$root/")
}
