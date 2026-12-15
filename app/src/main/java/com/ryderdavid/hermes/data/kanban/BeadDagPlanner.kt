package com.ryderdavid.hermes.data.kanban

import androidx.compose.runtime.Immutable

/**
 * Planned topological submission order for running a bead and its dependencies/children
 * as linked Kanban tasks.
 */
@Immutable
data class BeadDagPlan(
    /** Beads in execution order: every prerequisite appears before any bead that depends on it. */
    val ordered: List<ProjectBead>,
    /** For each bead id in [ordered], the prerequisite bead ids that must complete before it. */
    val parentEdges: Map<String, List<String>>,
    /** Closed beads encountered in the subgraph that were skipped. */
    val skippedClosed: List<String> = emptyList(),
    /** True if a dependency cycle was detected and broken deterministically. */
    val hasCycle: Boolean = false,
)

/** Result of submitting a [BeadDagPlan] to a Kanban board. */
@Immutable
data class BeadKanbanSubmission(
    val boardSlug: String,
    /** Created Kanban task ids keyed by bead id, in submission order. */
    val taskIdsByBead: Map<String, String>,
    /** Beads that already had an open card, which was reused instead of creating a second one. */
    val reused: Map<String, String> = emptyMap(),
    val skippedClosed: List<String>,
    val hasCycle: Boolean,
) {
    val count: Int get() = taskIdsByBead.size
}

/**
 * Computes a deterministic topological build order for a target bead and its reachable
 * dependencies and child beads.
 *
 * Edge semantics:
 * - If bead A has `dependencies = [B]`, then B must run BEFORE A (B -> A).
 * - If bead A has `children = [C]`, then child C must run BEFORE parent/epic A finishes (C -> A).
 */
object BeadDagPlanner {

    fun plan(
        rootBeadId: String,
        allBeads: Collection<ProjectBead>,
        includeClosed: Boolean = false,
    ): BeadDagPlan {
        val byId = allBeads.associateBy { it.id }
        val root = byId[rootBeadId] ?: return BeadDagPlan(emptyList(), emptyMap())

        // 1. Collect reachable subgraph (dependencies + children) from root.
        val visited = LinkedHashSet<String>()
        val skippedClosed = mutableListOf<String>()
        val queue = ArrayDeque<String>()
        queue.add(root.id)
        while (queue.isNotEmpty()) {
            val id = queue.removeFirst()
            if (!visited.add(id)) continue
            val bead = byId[id] ?: continue
            val isClosed = bead.bucket == BeadBucket.Closed
            if (isClosed && !includeClosed && id != root.id) {
                skippedClosed += id
                continue
            }
            for (dep in bead.dependencies) {
                if (dep in byId && dep !in visited) queue.add(dep)
            }
            for (child in bead.children) {
                if (child in byId && child !in visited) queue.add(child)
            }
        }

        val activeIds = visited.filter { id ->
            val b = byId[id] ?: return@filter false
            includeClosed || id == root.id || b.bucket != BeadBucket.Closed
        }.toSet()

        // 2. Build prerequisite edges: prereq -> dependent (only within activeIds).
        val prereqs = mutableMapOf<String, MutableSet<String>>()
        val dependents = mutableMapOf<String, MutableSet<String>>()
        for (id in activeIds) {
            prereqs[id] = linkedSetOf()
            dependents[id] = linkedSetOf()
        }
        for (id in activeIds) {
            val bead = byId[id] ?: continue
            val needed = (bead.dependencies + bead.children).filter { it in activeIds && it != id }
            for (pre in needed) {
                prereqs.getValue(id).add(pre)
                dependents.getValue(pre).add(id)
            }
        }

        // 3. Kahn's algorithm with deterministic tie-breaking (priority asc, then id asc).
        val inDegree = activeIds.associateWith { prereqs.getValue(it).size }.toMutableMap()
        val comparator = compareBy<String>({ byId[it]?.priority ?: Int.MAX_VALUE }, { it })
        val ready = java.util.PriorityQueue(comparator)
        for (id in activeIds) {
            if (inDegree.getValue(id) == 0) ready.add(id)
        }

        val orderedIds = mutableListOf<String>()
        while (ready.isNotEmpty()) {
            val current = ready.poll()!!
            orderedIds += current
            for (next in dependents.getValue(current)) {
                val deg = inDegree.getValue(next) - 1
                inDegree[next] = deg
                if (deg == 0) ready.add(next)
            }
        }

        // 4. Handle any cycle deterministically by appending remaining nodes in priority/id order.
        val hasCycle = orderedIds.size < activeIds.size
        if (hasCycle) {
            val remaining = (activeIds - orderedIds.toSet()).sortedWith(comparator)
            orderedIds.addAll(remaining)
        }

        val indexById = orderedIds.withIndex().associate { (idx, id) -> id to idx }
        val parentEdges = orderedIds.associateWith { id ->
            val myIdx = indexById.getValue(id)
            prereqs.getValue(id)
                .filter { pre -> (indexById[pre] ?: Int.MAX_VALUE) < myIdx }
                .sortedWith(comparator)
        }

        return BeadDagPlan(
            ordered = orderedIds.mapNotNull { byId[it] },
            parentEdges = parentEdges,
            skippedClosed = skippedClosed.distinct().sorted(),
            hasCycle = hasCycle,
        )
    }

    /**
     * Submits every bead in [plan] to [boardSlug] in topological order, wiring each task's
     * `parents` to the Kanban task ids created for its prerequisites. A bead that already has an
     * open card ([existing], bead id -> card id) keeps it: no second card, and its dependents wait
     * on that card. Cards run in the project's [folder] with the [WorkerCards] worker skill.
     */
    suspend fun submit(
        source: KanbanSource,
        boardSlug: String,
        plan: BeadDagPlan,
        assignee: String = WorkerCards.ASSIGNEE,
        folder: String? = null,
        existing: Map<String, String> = emptyMap(),
    ): BeadKanbanSubmission {
        val created = LinkedHashMap<String, String>()
        val reused = LinkedHashMap<String, String>()
        fun cardOf(id: String) = created[id] ?: reused[id]
        for (bead in plan.ordered) {
            existing[bead.id]?.let { reused[bead.id] = it; continue }
            val parentTaskIds = plan.parentEdges[bead.id].orEmpty().mapNotNull { cardOf(it) }
            val body = buildString {
                append("Bead: ${bead.id}")
                bead.openspecChange?.let { append("\nOpenSpec: $it") }
                bead.description?.takeIf { it.isNotBlank() }?.let {
                    append("\n\n")
                    append(it.trim())
                }
            }
            val taskId = source.createTask(
                board = boardSlug,
                title = "[${bead.id}] ${bead.title}",
                body = body,
                assignee = assignee,
                priority = kanbanPriorityFor(bead.priority),
                parents = parentTaskIds,
                skills = listOf(WorkerCards.SKILL),
                workspaceKind = WorkerCards.workspaceKind(folder),
                workspacePath = WorkerCards.workspacePath(folder),
            )
            created[bead.id] = taskId
        }
        return BeadKanbanSubmission(
            boardSlug = boardSlug,
            taskIdsByBead = created,
            reused = reused,
            skippedClosed = plan.skippedClosed,
            hasCycle = plan.hasCycle,
        )
    }

    /** Maps bead priority (P0 highest .. P4 lowest) to Kanban priority (higher = sooner). */
    fun kanbanPriorityFor(beadPriority: Int): Int = (4 - beadPriority.coerceIn(0, 4)) * 10
}
