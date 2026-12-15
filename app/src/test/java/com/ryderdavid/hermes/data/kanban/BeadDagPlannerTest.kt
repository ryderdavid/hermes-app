package com.ryderdavid.hermes.data.kanban

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BeadDagPlannerTest {

    private data class CreatedTask(
        val id: String,
        val board: String,
        val title: String,
        val body: String?,
        val assignee: String?,
        val priority: Int,
        val parents: List<String>,
        val skills: List<String> = emptyList(),
        val workspaceKind: String? = null,
        val workspacePath: String? = null,
    )

    private class RecordingKanbanSource : KanbanSource {
        val created = mutableListOf<CreatedTask>()
        private var seq = 1

        override suspend fun boards() = KanbanBoards(emptyList(), "default")
        override suspend fun board(board: String) = KanbanBoardSnapshot(emptyList(), 0, null)
        override suspend fun task(board: String, taskId: String) = error("unused")
        override suspend fun log(board: String, taskId: String, tailBytes: Int) = KanbanLog.NONE
        override suspend fun run(board: String, runId: Long) = error("unused")
        override suspend fun activeWorkers(board: String) = emptyMap<String, KanbanWorker>()
        override suspend fun comment(board: String, taskId: String, body: String) = Unit
        override suspend fun terminateRun(board: String, runId: Long, reason: String?) = Unit

        override suspend fun createTask(
            board: String,
            title: String,
            body: String?,
            assignee: String?,
            priority: Int,
            parents: List<String>,
            goalMode: Boolean,
            skills: List<String>,
            workspaceKind: String?, workspacePath: String?
        ): String {
            val id = "t_${seq++}"
            created += CreatedTask(id, board, title, body, assignee, priority, parents, skills, workspaceKind, workspacePath)
            return id
        }
    }

    @Test
    fun topologicalOrderPlacesDependenciesAndChildrenBeforeRoot() {
        val dep = ProjectBead(id = "b-dep", title = "Base schema", priority = 1)
        val child1 = ProjectBead(id = "b-c1", title = "API client", priority = 2, dependencies = listOf("b-dep"))
        val child2 = ProjectBead(id = "b-c2", title = "UI sheet", priority = 2, dependencies = listOf("b-c1"))
        val epic = ProjectBead(id = "b-epic", title = "Dual board", priority = 2, children = listOf("b-c1", "b-c2"))

        val plan = BeadDagPlanner.plan("b-epic", listOf(epic, child2, child1, dep))

        assertFalse(plan.hasCycle)
        assertEquals(listOf("b-dep", "b-c1", "b-c2", "b-epic"), plan.ordered.map { it.id })
        assertEquals(emptyList<String>(), plan.parentEdges["b-dep"])
        assertEquals(listOf("b-dep"), plan.parentEdges["b-c1"])
        assertEquals(listOf("b-c1"), plan.parentEdges["b-c2"])
        assertEquals(listOf("b-c1", "b-c2"), plan.parentEdges["b-epic"])
    }

    @Test
    fun skipsClosedDependenciesWhenPlanning() {
        val done = ProjectBead(id = "b-done", title = "Already done", status = "closed")
        val openDep = ProjectBead(id = "b-open", title = "Still open", status = "open", dependencies = listOf("b-done"))
        val root = ProjectBead(id = "b-root", title = "Target", status = "open", dependencies = listOf("b-open", "b-done"))

        val plan = BeadDagPlanner.plan("b-root", listOf(done, openDep, root))

        assertEquals(listOf("b-open", "b-root"), plan.ordered.map { it.id })
        assertEquals(listOf("b-done"), plan.skippedClosed)
        assertEquals(listOf("b-open"), plan.parentEdges["b-root"])
    }

    @Test
    fun detectsAndBreaksCyclesDeterministically() {
        val a = ProjectBead(id = "b-a", title = "A", priority = 1, dependencies = listOf("b-b"))
        val b = ProjectBead(id = "b-b", title = "B", priority = 2, dependencies = listOf("b-a"))

        val plan = BeadDagPlanner.plan("b-a", listOf(a, b))

        assertTrue(plan.hasCycle)
        assertEquals(listOf("b-a", "b-b"), plan.ordered.map { it.id })
    }

    @Test
    fun submitCreatesLinkedKanbanTasksInTopologicalOrder() = runTest {
        val dep = ProjectBead(id = "b-1", title = "Build planner", priority = 1, openspecChange = "project-dual-board-beads-kanban")
        val root = ProjectBead(id = "b-2", title = "Wire UI", priority = 2, dependencies = listOf("b-1"), description = "Connect switcher")
        val plan = BeadDagPlanner.plan("b-2", listOf(root, dep))
        val source = RecordingKanbanSource()

        val result = BeadDagPlanner.submit(source, "hermes-android", plan)

        assertEquals(2, result.count)
        assertEquals("t_1", result.taskIdsByBead["b-1"])
        assertEquals("t_2", result.taskIdsByBead["b-2"])

        assertEquals(2, source.created.size)
        val first = source.created[0]
        assertEquals("[b-1] Build planner", first.title)
        assertEquals(emptyList<String>(), first.parents)
        assertTrue(first.body!!.contains("OpenSpec: project-dual-board-beads-kanban"))

        val second = source.created[1]
        assertEquals("[b-2] Wire UI", second.title)
        assertEquals(listOf("t_1"), second.parents)
        assertTrue(second.body!!.contains("Connect switcher"))
    }

    @Test
    fun handedOverCardsStartInTheProjectFolderWithTheWorkerSkill() = runTest {
        val plan = BeadDagPlanner.plan("b-1", listOf(ProjectBead(id = "b-1", title = "Fix it", priority = 2)))
        val source = RecordingKanbanSource()
        BeadDagPlanner.submit(source, "voicebar", plan, folder = "/Users/me/Code/BubbleKeyboard")
        val card = source.created.single()
        assertEquals(WorkerCards.ASSIGNEE, card.assignee)
        assertEquals(listOf(WorkerCards.SKILL), card.skills)
        assertEquals("dir", card.workspaceKind)
        assertEquals("/Users/me/Code/BubbleKeyboard", card.workspacePath)
    }

    @Test
    fun aBeadWithAnOpenCardKeepsItAndItsDependentsWaitOnIt() = runTest {
        val dep = ProjectBead(id = "b-1", title = "Base", priority = 1)
        val root = ProjectBead(id = "b-2", title = "On top", priority = 2, dependencies = listOf("b-1"))
        val plan = BeadDagPlanner.plan("b-2", listOf(root, dep))
        val source = RecordingKanbanSource()
        val existing = WorkerCards.openCardsByBead(listOf(
            KanbanTask("t_old", "[b-1] Base", "running"),
            KanbanTask("t_done", "[b-2] On top", "done"),
        ))
        val result = BeadDagPlanner.submit(source, "hermes-android", plan, existing = existing)
        assertEquals(mapOf("b-1" to "t_old"), result.reused)
        assertEquals("[b-2] On top", source.created.single().title)
        assertEquals(listOf("t_old"), source.created.single().parents)
    }

    @Test
    fun projectBeadParsesOpenSpecDependenciesAndComments() {
        val raw = """
            {
              "id": "hermes-app-iui",
              "title": "Dual board",
              "status": "open",
              "priority": 1,
              "description": "Show Beads and Kanban",
              "labels": ["openspec:project-dual-board-beads-kanban"],
              "dependencies": [{"id": "hermes-app-100"}],
              "children": ["hermes-app-101"],
              "comments": [{"author": "Ryder", "text": "Approved Round 3", "created_at": "2026-12-14"}]
            }
        """.trimIndent()
        val parsed = ProjectBead.parse(Json.parseToJsonElement(raw).jsonObject)!!
        assertEquals("hermes-app-iui", parsed.id)
        assertEquals(1, parsed.priority)
        assertEquals("project-dual-board-beads-kanban", parsed.openspecChange)
        assertEquals(listOf("hermes-app-100"), parsed.dependencies)
        assertEquals(listOf("hermes-app-101"), parsed.children)
        assertEquals(1, parsed.comments.size)
        assertEquals("Approved Round 3", parsed.comments[0].text)
    }
}
