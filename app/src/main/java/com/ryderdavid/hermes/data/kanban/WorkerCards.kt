package com.ryderdavid.hermes.data.kanban

/**
 * What every card the app hands to a worker needs so that it starts, runs in the right place and
 * lands cleanly, whichever button made it (Autopilot, Hand to a worker, New card) and whichever
 * project it is for:
 *
 * - an assignee: the dispatcher never starts an unassigned card;
 * - a `dir` workspace at the project's folder: a scratch workspace has no repository in it;
 * - the any-project worker skill, which builds on a branch and lands through the merge queue (for
 *   the Hermes app it hands over to the app's own worker skill);
 * - for a bead, a `[bead] ` title prefix, which the Work list joins on.
 */
object WorkerCards {
    /** The Hermes profile that runs worker cards (the one dev-loop's cards use). */
    const val ASSIGNEE = "default"

    /** Builds the change on a branch and lands it through the merge queue, in any project. */
    const val SKILL = "merge-queue:project-worker"

    fun workspaceKind(folder: String?): String? = folder?.takeIf { it.isNotBlank() }?.let { "dir" }

    fun workspacePath(folder: String?): String? = folder?.takeIf { it.isNotBlank() }

    private val BEAD_PREFIX = Regex("""^\[([^\]\s]+)]\s""")
    private val BEAD_LINE = Regex("""^Bead:\s*(\S+)""")

    /** The bead a `[bead] title` card is for, or null. */
    fun beadOf(title: String): String? = BEAD_PREFIX.find(title)?.groupValues?.get(1)

    /**
     * The bead ids a card names, strongest first: its `[bead] ` title prefix, then the first
     * `Bead: <id>` body line (any line; dev-loop writes `Bead: <id> (store: …)` after its header).
     */
    fun beadCandidates(task: KanbanTask): List<String> = listOfNotNull(
        beadOf(task.title),
        task.body?.lineSequence()?.firstNotNullOfOrNull { BEAD_LINE.find(it.trim())?.groupValues?.get(1) },
    )

    /**
     * Bead id -> its card that is still open (not done or archived). Handing a bead over again
     * reuses that card instead of starting a second worker on the same bead.
     */
    fun openCardsByBead(tasks: List<KanbanTask>): Map<String, String> =
        tasks.filter { it.column != KanbanColumn.Done }
            .mapNotNull { t -> beadOf(t.title)?.let { it to t.id } }
            .toMap()
}
