package com.ryderdavid.hermes.data.kanban

import androidx.compose.runtime.Immutable

/**
 * Which Kanban board shows an app project (a `projects.list` project: id, name, primary folder).
 *
 * Stock Kanban links the two itself: a board can be scoped to a project (`project_id` on the
 * board, set in the dashboard's board settings), and a card can carry a `project_id`. In order:
 *
 * 1. a live board scoped to the project (`board.project_id == project.id`);
 * 2. a live board whose default folder is the project's primary folder;
 * 3. the active board, showing only the cards whose `project_id` is the project's.
 *
 * Several matches at one step: the one with the most cards, then the active one, then by slug.
 * When step 3 finds no cards the project has no board, and the page shows its empty state.
 */
@Immutable
data class ProjectBoardTarget(
    val slug: String,
    val name: String,
    /** Show only cards with this `project_id` (step 3); null shows every card on the board. */
    val cardsOfProject: String? = null,
    /** The project's primary folder: a card whose workspace is here and that names a project bead is the project's. */
    val folder: String? = null,
    /**
     * Another board whose cards for [folder] and the project's beads also show (the default board,
     * where dev-loop files its cards). Null when the shown board is that board, or there is no folder.
     */
    val sharedBoard: String? = null,
)

object ProjectKanbanBoard {
    /** Where dev-loop files its cards (project_id unset, workspace the project's folder). */
    const val SHARED_BOARD = "default"

    fun target(projectId: String, projectFolder: String?, boards: KanbanBoards): ProjectBoardTarget? {
        val live = boards.boards.filterNot { it.archived }
        val folder = normalize(projectFolder)
        fun shared(slug: String) = SHARED_BOARD.takeIf { folder != null && slug != it && live.any { b -> b.slug == it } }
        fun own(b: KanbanBoardInfo) = ProjectBoardTarget(b.slug, b.name, folder = folder, sharedBoard = shared(b.slug))
        val order = compareByDescending<KanbanBoardInfo> { it.total }.thenByDescending { it.isCurrent }.thenBy { it.slug }
        live.filter { it.projectId == projectId }.sortedWith(order).firstOrNull()?.let { return own(it) }
        if (folder != null) {
            live.filter { normalize(it.defaultWorkdir) == folder }.sortedWith(order).firstOrNull()?.let { return own(it) }
        }
        val current = boards.current ?: live.firstOrNull { it.isCurrent }?.slug ?: return null
        val name = live.firstOrNull { it.slug == current }?.name ?: current
        return ProjectBoardTarget(current, name, cardsOfProject = projectId, folder = folder)
    }

    /** `/a/b/` and `/a/b` are one folder; macOS's `/private/tmp` is `/tmp`. */
    internal fun normalize(path: String?): String? {
        val p = path?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val trimmed = p.trimEnd('/').ifEmpty { "/" }
        return if (trimmed.startsWith("/private/")) trimmed.removePrefix("/private") else trimmed
    }
}
