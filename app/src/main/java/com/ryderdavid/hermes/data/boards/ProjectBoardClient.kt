package com.ryderdavid.hermes.data.boards

import com.ryderdavid.hermes.core.json.obj
import com.ryderdavid.hermes.core.network.GatewaySocket
import com.ryderdavid.hermes.core.network.RpcException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** The gateway has no such board method yet (JSON-RPC -32601). */
class ProjectBoardUnsupported(val method: String) : Exception("Not available on this Hermes yet")

/** A board read the gateway refused. 5062 no such project, 5063 bad argument, 5064 read failure, 5065 no such issue or run. */
class ProjectBoardError(val method: String, val code: Int?, message: String) : Exception(message) {
    val notFound: Boolean get() = code == 5062 || code == 5065
}

/** The board reads. Tests pass a fake. */
interface ProjectBoardSource {
    suspend fun board(projectId: String): ProjectBoard
    suspend fun issue(projectId: String, issueId: String): BeadDetail
    /** Empty when the gateway has no epic runs. */
    suspend fun live(projectId: String): LiveRuns
    suspend fun card(projectId: String, runId: String, issueId: String): CardJourney
}

/** [ProjectBoardSource] over the workspace socket. */
class ProjectBoardClient(private val socket: GatewaySocket) : ProjectBoardSource {
    override suspend fun board(projectId: String) = ProjectBoard.parse(request("projects.beads", buildJsonObject { put("id", projectId) }))

    override suspend fun issue(projectId: String, issueId: String) =
        BeadDetail.parse(request("projects.beads.issue", buildJsonObject { put("id", projectId); put("issue_id", issueId) }))

    override suspend fun live(projectId: String): LiveRuns = try {
        LiveRuns.parse(request("epic_runs.live", buildJsonObject { put("id", projectId) }))
    } catch (_: ProjectBoardUnsupported) {
        LiveRuns.EMPTY
    }

    override suspend fun card(projectId: String, runId: String, issueId: String) = CardJourney.parse(
        request("epic_runs.card", buildJsonObject { put("id", projectId); put("run_id", runId); put("issue_id", issueId) }),
    )

    private suspend fun request(method: String, params: JsonObject): JsonObject {
        socket.awaitReady()
        val result = try {
            socket.call(method, params)
        } catch (e: RpcException) {
            if (e.code == UNKNOWN_METHOD) throw ProjectBoardUnsupported(method)
            if (e.code > 0) throw ProjectBoardError(method, e.code, e.message ?: "The board read failed")
            throw e
        }
        return result.obj ?: throw BoardFormatException("no result")
    }

    private companion object {
        const val UNKNOWN_METHOD = -32601
    }
}
