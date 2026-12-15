package com.ryderdavid.hermes.data.kanban

import com.ryderdavid.hermes.core.json.obj
import com.ryderdavid.hermes.core.network.DashboardApi
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** A dashboard REST call: method, path under `/api/`, query, JSON body. [DashboardApi.request] in the app. */
fun interface DashboardRequester {
    suspend fun request(method: String, endpoint: String, query: Map<String, Any?>, body: JsonElement?): JsonElement
}

/** The fields of a `PATCH /tasks/{id}` the app sends; null ones are left out. */
data class KanbanTaskUpdate(
    val status: String? = null,
    val modelOverride: String? = null,
    val providerOverride: String? = null,
    /** The hand-off recorded with `status: done`. */
    val summary: String? = null,
    /** Why the card stopped, recorded with `status: blocked`. */
    val blockReason: String? = null,
)

/** [DashboardApi] as a [DashboardRequester]: its auth, 401 sign-in retry and error messages; no profile scoping (boards are shared by every profile). */
fun DashboardApi.requester() = DashboardRequester { method, endpoint, query, body -> request(method, endpoint, query, body, scoped = false) }

/** What the board and card screens read and do. Tests pass a fake. */
interface KanbanSource {
    suspend fun boards(): KanbanBoards
    suspend fun board(board: String): KanbanBoardSnapshot
    suspend fun task(board: String, taskId: String): KanbanTaskDetail
    /** The worker log's last [tailBytes] bytes; [KanbanLog.NONE] when the card never spawned a worker. */
    suspend fun log(board: String, taskId: String, tailBytes: Int = DEFAULT_LOG_TAIL): KanbanLog
    suspend fun run(board: String, runId: Long): KanbanRun
    suspend fun activeWorkers(board: String): Map<String, KanbanWorker>
    /** The new card's id. [goalMode], [skills] and [workspaceKind] are sent only when set (stock `CreateTaskBody`). */
    suspend fun createTask(
        board: String,
        title: String,
        body: String?,
        assignee: String? = null,
        priority: Int = 0,
        parents: List<String> = emptyList(),
        goalMode: Boolean = false,
        skills: List<String> = emptyList(),
        workspaceKind: String? = null,
        /** With [workspaceKind] `dir`: the folder the worker runs in (the project's folder). */
        workspacePath: String? = null,
    ): String
    /** A comment is how the owner steers a run: the worker reads the card's comments. */
    suspend fun comment(board: String, taskId: String, body: String)
    suspend fun terminateRun(board: String, runId: Long, reason: String?)
    /** `PATCH /tasks/{id}`: unblock (`ready`), complete (`done`), close (`archived`) or park (`blocked` with a reason), optionally with a model override. */
    suspend fun updateTask(board: String, taskId: String, update: KanbanTaskUpdate): Unit =
        throw UnsupportedOperationException("updateTask")

    /** [updateTask] with just a status: `ready` re-opens a blocked card, `blocked` parks it with [blockReason]. */
    suspend fun setStatus(board: String, taskId: String, status: String, blockReason: String? = null) =
        updateTask(board, taskId, KanbanTaskUpdate(status = status, blockReason = blockReason))

    companion object {
        const val DEFAULT_LOG_TAIL = 64 * 1024
    }
}

/**
 * The stock Kanban plugin's REST API (`/api/plugins/kanban/…` on the dashboard origin), as
 * Hermes v1.0.3 ships it. Every read names its board: the plugin's "current board" is a
 * dashboard setting the app should not depend on.
 */
class KanbanClient(private val http: DashboardRequester) : KanbanSource {
    constructor(dashboard: DashboardApi) : this(dashboard.requester())

    private suspend fun get(path: String, query: Map<String, Any?> = emptyMap()): JsonObject =
        http.request("GET", "$BASE/$path", query, null).obj ?: throw KanbanFormatException("$path: not an object")

    private suspend fun post(path: String, query: Map<String, Any?>, body: JsonElement?): JsonObject =
        http.request("POST", "$BASE/$path", query, body).obj ?: JsonObject(emptyMap())

    override suspend fun boards() = KanbanBoards.parse(get("boards"))

    override suspend fun board(board: String) = KanbanBoardSnapshot.parse(get("board", mapOf("board" to board)))

    override suspend fun task(board: String, taskId: String) = KanbanTaskDetail.parse(get("tasks/${seg(taskId)}", mapOf("board" to board)))

    override suspend fun log(board: String, taskId: String, tailBytes: Int): KanbanLog = try {
        KanbanLog.parse(get("tasks/${seg(taskId)}/log", mapOf("board" to board, "tail" to tailBytes)))
    } catch (e: com.ryderdavid.hermes.core.network.HttpException) {
        if (e.code == 404) KanbanLog.NONE else throw e
    }

    override suspend fun run(board: String, runId: Long): KanbanRun {
        val o = get("runs/$runId", mapOf("board" to board))
        return KanbanRun.parse(o["run"] as? JsonObject ?: throw KanbanFormatException("no run")) ?: throw KanbanFormatException("bad run")
    }

    override suspend fun activeWorkers(board: String) = KanbanWorker.parseList(get("workers/active", mapOf("board" to board)))

    override suspend fun createTask(
        board: String,
        title: String,
        body: String?,
        assignee: String?,
        priority: Int,
        parents: List<String>,
        goalMode: Boolean,
        skills: List<String>,
        workspaceKind: String?,
        workspacePath: String?,
    ): String {
        val reply = post(
            "tasks",
            mapOf("board" to board),
            buildJsonObject {
                put("title", title)
                body?.takeIf { it.isNotBlank() }?.let { put("body", it) }
                assignee?.takeIf { it.isNotBlank() }?.let { put("assignee", it) }
                put("priority", priority)
                if (parents.isNotEmpty()) {
                    put("parents", kotlinx.serialization.json.JsonArray(parents.map { kotlinx.serialization.json.JsonPrimitive(it) }))
                }
                if (goalMode) put("goal_mode", true)
                if (skills.isNotEmpty()) {
                    put("skills", kotlinx.serialization.json.JsonArray(skills.map { kotlinx.serialization.json.JsonPrimitive(it) }))
                }
                workspaceKind?.takeIf { it.isNotBlank() }?.let { put("workspace_kind", it) }
                workspacePath?.takeIf { it.isNotBlank() }?.let { put("workspace_path", it) }
            },
        )
        val task = reply["task"] as? JsonObject ?: throw KanbanFormatException("the card was not created")
        return KanbanTask.parse(task).id
    }

    override suspend fun comment(board: String, taskId: String, body: String) {
        post("tasks/${seg(taskId)}/comments", mapOf("board" to board), buildJsonObject { put("body", body) })
    }

    override suspend fun terminateRun(board: String, runId: Long, reason: String?) {
        post("runs/$runId/terminate", mapOf("board" to board), buildJsonObject { reason?.let { put("reason", it) } })
    }

    override suspend fun updateTask(board: String, taskId: String, update: KanbanTaskUpdate) {
        http.request(
            "PATCH",
            "$BASE/tasks/${seg(taskId)}",
            mapOf("board" to board),
            buildJsonObject {
                update.status?.let { put("status", it) }
                update.modelOverride?.let { put("model_override", it) }
                update.providerOverride?.let { put("provider_override", it) }
                update.summary?.let { put("summary", it) }
                update.blockReason?.let { put("block_reason", it) }
            },
        )
    }

    private companion object {
        const val BASE = "plugins/kanban"

        /** Card ids are `t_<hex>`; encode anyway so a stray character cannot change the path. */
        fun seg(id: String): String = java.net.URLEncoder.encode(id, "UTF-8").replace("+", "%20")
    }
}
