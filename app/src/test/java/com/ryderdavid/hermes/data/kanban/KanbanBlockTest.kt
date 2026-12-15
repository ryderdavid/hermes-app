package com.ryderdavid.hermes.data.kanban

import com.ryderdavid.hermes.core.json.HermesJson
import com.ryderdavid.hermes.core.json.obj
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Why a card stopped decides what the owner can do about it (t_fdaada47). */
class KanbanBlockTest {
    private fun task(status: String, kind: String?, summary: String? = null, failure: String? = null) =
        KanbanTask(id = "t_1", title = "Card", status = status, blockKind = kind, latestSummary = summary, lastFailureError = failure)

    private fun detail(
        task: KanbanTask,
        links: List<KanbanLinkedTask> = emptyList(),
        events: List<KanbanEvent> = emptyList(),
        runs: List<KanbanRun> = emptyList(),
    ) = KanbanTaskDetail(task, emptyList(), events, runs, parentIds = links.map { it.id }, linkTasks = links)

    private fun run(id: Long, outcome: String?, error: String? = null) =
        KanbanRun(id, "t_1", "default", outcome, outcome, null, error, 0, 1, null, null, null)

    private fun blocked(reason: String, id: Long = 9) =
        KanbanEvent(id, "t_1", null, "blocked", JsonObject(mapOf("reason" to JsonPrimitive(reason), "kind" to JsonPrimitive("needs_input"))), 0)

    @Test fun needsInputOffersResumeOnly() {
        val p = blockedPanelOf(detail(task("blocked", "needs_input"), events = listOf(blocked("Which colour? Options: red / blue."))))!!
        assertEquals(BlockedKind.NeedsYou, p.kind)
        assertEquals(listOf(BlockedAction.Resume), p.actions)
        assertEquals("Which colour? Options: red / blue.", p.reason)
    }

    @Test fun failedKindsOfferRetryRetryOnOpusAndClose() {
        for (kind in listOf("capability", "transient", null)) {
            val p = blockedPanelOf(detail(task("blocked", kind, summary = "no access")))!!
            assertEquals(kind.toString(), BlockedKind.Failed, p.kind)
            assertEquals(listOf(BlockedAction.Retry, BlockedAction.RetryOnOpus, BlockedAction.Close), p.actions)
        }
        assertEquals("claude-opus-5-5", BlockedAction.RetryOnOpus.model)
        assertEquals("anthropic", BlockedAction.RetryOnOpus.provider)
        assertEquals("Retry on Opus 5.5", BlockedAction.RetryOnOpus.label)
    }

    @Test fun aCrashedCardSaysSoAndShowsTheFailure() {
        val p = blockedPanelOf(detail(task("blocked", null, failure = "worker exited 1"), runs = listOf(run(3, "crashed", "exit 1"))))!!
        assertEquals("The worker crashed", p.headline)
        assertEquals("worker exited 1", p.reason)
        val t = blockedPanelOf(detail(task("blocked", null), runs = listOf(run(4, "timed_out", "max runtime"))))!!
        assertEquals("The run timed out", t.headline)
        assertEquals("max runtime", t.reason)
    }

    @Test fun aDependencyWaitLinksTheOpenParentsAndHasNoButton() {
        val links = listOf(KanbanLinkedTask("t_p1", "Parent one", "running"), KanbanLinkedTask("t_p2", "Parent two", "done"))
        val p = blockedPanelOf(detail(task("todo", "dependency"), links = links))!!
        assertEquals(BlockedKind.Waiting, p.kind)
        assertEquals(emptyList<BlockedAction>(), p.actions)
        assertEquals(listOf("t_p1"), p.waitingOn.map { it.id })
    }

    @Test fun noPanelWhenNothingBlocks() {
        assertNull(blockedPanelOf(detail(task("running", null))))
        assertNull(blockedPanelOf(detail(task("ready", "needs_input"))))
        // block_kind survives an unblock: a todo dependency card whose parents are all done is not waiting.
        assertNull(blockedPanelOf(detail(task("todo", "dependency"), links = listOf(KanbanLinkedTask("t_p", "P", "done")))))
    }

    @Test fun aBlockedDependencyWithNoOpenParentNeedsTheOwner() {
        val p = blockedPanelOf(detail(task("blocked", "dependency")))!!
        assertEquals(BlockedKind.NeedsYou, p.kind)
    }

    @Test fun theNewestBlockReasonWins() {
        val d = detail(task("blocked", "needs_input", summary = "old summary"), events = listOf(blocked("first", 1), blocked("second", 2)))
        assertEquals("second", d.blockReason)
        assertEquals("second", blockedPanelOf(d)!!.reason)
        assertEquals("old summary", blockedPanelOf(detail(task("blocked", "needs_input", summary = "old summary")))!!.reason)
    }

    @Test fun linkTasksParseFromTheCardReply() {
        val d = KanbanTaskDetail.parse(
            HermesJson.parseToJsonElement(
                """{"task":{"id":"t_1","status":"todo","block_kind":"dependency"},
                   "links":{"parents":["t_p"],"children":[]},
                   "link_tasks":[{"id":"t_p","title":"Parent","status":"running"}],
                   "events":[{"id":5,"task_id":"t_1","kind":"dependency_wait","payload":{"reason":"needs the API first","kind":"dependency"}}]}""",
            ).obj!!,
        )
        assertEquals(listOf(KanbanLinkedTask("t_p", "Parent", "running")), d.linkTasks)
        assertEquals("needs the API first", d.blockReason)
        assertEquals(listOf("t_p"), blockedPanelOf(d)!!.waitingOn.map { it.id })
    }
}
