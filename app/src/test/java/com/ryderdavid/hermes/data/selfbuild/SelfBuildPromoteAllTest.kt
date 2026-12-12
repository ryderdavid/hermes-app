package com.ryderdavid.hermes.data.selfbuild

import com.ryderdavid.hermes.core.json.HermesJson
import com.ryderdavid.hermes.core.network.RpcException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The list's `actions` and `selfbuild.promote_all` (protocol §4): several ready fixes, one release. */
@OptIn(ExperimentalCoroutinesApi::class)
class SelfBuildPromoteAllTest {
    private fun runJson(run: Run): JsonObject = HermesJson.encodeToJsonElement(Run.serializer(), run).jsonObject
    private fun listJson(vararg runs: Run, actions: List<String>? = null): JsonElement = buildJsonObject {
        put("runs", buildJsonArray { runs.forEach { add(runJson(it)) } })
        if (actions != null) put("actions", buildJsonArray { actions.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } })
    }

    private class Backend(override val hasSocket: Boolean = true, var answer: suspend (String, JsonObject) -> JsonElement) : SelfBuildBackend {
        val sent = mutableListOf<Pair<String, JsonObject>>()
        override val socketReady get() = hasSocket
        override suspend fun rpc(method: String, params: JsonObject): JsonElement { sent += method to params; return answer(method, params) }
        override suspend fun restList(limit: Int): JsonElement = answer("REST", JsonObject(emptyMap()))
    }

    private fun ready(id: String, created: Double) = run(id, "ready", created = created, build = appBuild(), actions = listOf("promote"))

    @Test fun theListsActionsAreReadAndAnOlderGatewayHasNone() {
        assertEquals(listOf("promote_all"), SelfBuildWire.list(listJson(actions = listOf("promote_all"))).actions)
        assertEquals(emptyList<String>(), SelfBuildWire.list(listJson()).actions)
        assertEquals(emptyList<String>(), SelfBuildWire.list(HermesJson.parseToJsonElement("""{"runs":[],"actions":"promote_all"}""")).actions)
        assertEquals(listOf("promote_all", "later"), SelfBuildWire.list(HermesJson.parseToJsonElement("""{"runs":[],"actions":["promote_all",7,"later"]}""")).actions)
    }

    @Test fun theRepositoryOffersTheListsActionsOnlyThroughTheSocket() = runTest(UnconfinedTestDispatcher()) {
        val list = listJson(ready("a", 1.0), ready("b", 2.0), actions = listOf("promote_all"))
        val socket = SelfBuildRepository(backgroundScope, Backend { _, _ -> list }, emptyFlow(), emptyFlow(), MemorySelfBuildStore(), "c1")
        socket.refresh()
        assertEquals(listOf("promote_all"), socket.listActions.value)

        val older = SelfBuildRepository(backgroundScope, Backend { _, _ -> listJson(ready("a", 1.0), ready("b", 2.0)) }, emptyFlow(), emptyFlow(), MemorySelfBuildStore(), "c1")
        older.refresh()
        assertEquals(emptyList<String>(), older.listActions.value)

        // Only the REST list answers: nothing it lists can be done from here.
        val rest = SelfBuildRepository(backgroundScope, Backend(hasSocket = false) { _, _ -> list }, emptyFlow(), emptyFlow(), MemorySelfBuildStore(), "c1")
        rest.refresh()
        assertEquals(2, rest.runs.value.size)
        assertEquals(emptyList<String>(), rest.listActions.value)
    }

    @Test fun releasingTogetherSendsTheIdsAndShowsTheRunsPromotingAtOnce() = runTest(UnconfinedTestDispatcher()) {
        val backend = Backend { method, _ ->
            if (method == "selfbuild.list") listJson(ready("a", 1.0), ready("b", 2.0), ready("c", 3.0), actions = listOf("promote_all"))
            else buildJsonObject {
                put("runs", buildJsonArray {
                    add(runJson(run("a", "promoting", created = 1.0, updated = 500.0, build = appBuild(), phase = "Promoting to main")))
                    add(runJson(run("b", "promoting", created = 2.0, updated = 500.0, build = appBuild(), phase = "Releasing with Fix it")))
                })
                put("left_out", buildJsonArray { })
            }
        }
        val repo = SelfBuildRepository(backgroundScope, backend, emptyFlow(), emptyFlow(), MemorySelfBuildStore(), "c1")
        repo.refresh()

        val runs = repo.promoteAll(listOf("a", "b"))

        val (method, params) = backend.sent.last()
        assertEquals("selfbuild.promote_all", method)
        assertEquals(listOf("a", "b"), params["ids"]!!.jsonArray.map { it.jsonPrimitive.content })
        assertEquals(listOf("a", "b"), runs?.map { it.id })
        assertEquals(mapOf("a" to RunState.Promoting, "b" to RunState.Promoting, "c" to RunState.Ready), repo.runs.value.associate { it.id to it.state })
        assertEquals("Releasing with Fix it", repo.run("b")?.phaseText)
    }

    @Test fun aRefusalPutsTheFixesBackAndALostConnectionDoesNot() = runTest(UnconfinedTestDispatcher()) {
        var answer: suspend () -> JsonElement = { throw RpcException(5081, "Nothing was changed. The main checkout has changed files.", null) }
        val backend = Backend { method, _ ->
            if (method == "selfbuild.list") listJson(ready("a", 1.0), ready("b", 2.0), actions = listOf("promote_all")) else answer()
        }
        val repo = SelfBuildRepository(backgroundScope, backend, emptyFlow(), emptyFlow(), MemorySelfBuildStore(), "c1")
        repo.refresh()

        val refused = runCatching { repo.promoteAll(listOf("a", "b")) }.exceptionOrNull()
        assertTrue(refused is SelfBuildRefused)
        assertEquals("Nothing was changed. The main checkout has changed files.", refused?.message)
        assertEquals(listOf(RunState.Ready, RunState.Ready), repo.runs.value.map { it.state })
        assertTrue(repo.runs.value.all { it.can(RunAction.PROMOTE) })

        // A gateway deploy restarts the gateway: the lost answer is not a failure, the list after says how it ended.
        answer = { throw RpcException(-1, "Connection closed", "transport_closed") }
        assertNull(repo.promoteAll(listOf("a", "b")))
        assertEquals(listOf(RunState.Promoting, RunState.Promoting), repo.runs.value.map { it.state })
    }
}
