package com.ryderdavid.hermes.data.selfbuild

import com.ryderdavid.hermes.core.json.HermesJson
import com.ryderdavid.hermes.core.model.Connection
import com.ryderdavid.hermes.core.network.RpcException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** `selfbuild.dev_gateway` (protocol §15). Every value here is made up. */
private const val ANSWER = """
{"url": "https://studio.made-up.ts.net:9121", "host": "studio.made-up.ts.net", "https": true, "api_port": 8652,
 "dashboard_port": 9121, "api_key": "made-up-dev-key", "dashboard_username": "dev",
 "dashboard_password": "made-up-dev-password", "healthy": true, "problem": null, "later_field": 1}
"""

@OptIn(ExperimentalCoroutinesApi::class)
class DevGatewayAccessTest {
    private class Backend(var answer: suspend (String, JsonObject) -> JsonElement) : SelfBuildBackend {
        val sent = mutableListOf<Pair<String, JsonObject>>()
        override val hasSocket = true
        override val socketReady = true
        override suspend fun rpc(method: String, params: JsonObject): JsonElement { sent += method to params; return answer(method, params) }
        override suspend fun restList(limit: Int): JsonElement = JsonObject(emptyMap())
    }

    private fun repo(backend: Backend, scope: kotlinx.coroutines.CoroutineScope) =
        SelfBuildRepository(scope, backend, emptyFlow(), emptyFlow(), MemorySelfBuildStore(), "c1")

    @Test fun `the answer becomes a server of its own with the dev gateway's own sign-in`() = runTest {
        val backend = Backend { _, _ -> HermesJson.parseToJsonElement(ANSWER) }
        val access = repo(backend, backgroundScope).devGateway()!!
        assertEquals("selfbuild.dev_gateway", backend.sent.single().first)

        val server = access.connection("new-id", "Hermes dev")
        assertEquals("https://studio.made-up.ts.net:8652", server.gatewayBaseUrl)
        assertEquals("https://studio.made-up.ts.net:9121", server.dashboardBaseUrl)
        assertEquals("dev", server.dashboardUsername)
        assertEquals("made-up-dev-key", access.secrets.apiKey)
        assertEquals("made-up-dev-password", access.secrets.dashboardPassword)
        assertTrue(access.healthy)
        // Nothing of another server is in it: no prefix, no proxy, no desktop address, no profile.
        assertEquals(Connection(id = "new-id", label = "Hermes dev", host = "studio.made-up.ts.net", port = 8652,
            useHttps = true, dashboardPort = 9121, dashboardUsername = "dev"), server)
    }

    @Test fun `a saved server on that host and dashboard port is the dev gateway`() {
        val access = DevGatewayAccess.from(HermesJson.parseToJsonElement(ANSWER))!!
        assertTrue(access.isAt(access.connection("a", "x")))
        assertTrue(access.isAt(Connection(id = "b", label = "y", host = "STUDIO.made-up.ts.net", port = 1, useHttps = true, dashboardPort = 9121)))
        assertFalse(access.isAt(Connection(id = "c", label = "main", host = "studio.made-up.ts.net", port = 8443, useHttps = true, dashboardPort = 9119)))
    }

    @Test fun `the key and the password are not in its text`() {
        val text = DevGatewayAccess.from(HermesJson.parseToJsonElement(ANSWER)).toString()
        assertFalse("made-up-dev-key" in text)
        assertFalse("made-up-dev-password" in text)
    }

    @Test fun `an answer without an address or a key is no answer`() = runTest {
        assertNull(DevGatewayAccess.from(HermesJson.parseToJsonElement("""{"host": "h", "api_port": 1, "dashboard_port": 2}""")))
        assertNull(DevGatewayAccess.from(HermesJson.parseToJsonElement("""{"api_key": "made-up", "api_port": 1, "dashboard_port": 2}""")))
        assertNull(DevGatewayAccess.from(null))
        val backend = Backend { _, _ -> JsonObject(emptyMap()) }
        try { repo(backend, backgroundScope).devGateway(); fail("no answer was taken for one") } catch (e: SelfBuildUnavailable) {
            assertEquals("The gateway did not say where the dev gateway is.", e.message)
        }
    }

    @Test fun `the dev gateway's refusal is said in its words, and an older gateway has none to give`() = runTest {
        val backend = Backend { _, _ -> throw RpcException(5081, "The dev gateway's address and sign-in are given out by the main gateway only.", null) }
        try { repo(backend, backgroundScope).devGateway(); fail("a refusal was taken for an answer") } catch (e: SelfBuildRefused) {
            assertEquals("The dev gateway's address and sign-in are given out by the main gateway only.", e.message)
        }
        backend.answer = { _, _ -> throw RpcException(-32601, "Method not found", null) }
        assertNull(repo(backend, backgroundScope).devGateway())
    }

    @Test fun `the repository says when the gateway that answers is a dev gateway`() = runTest {
        val backend = Backend { _, _ -> HermesJson.parseToJsonElement("""{"runs": [], "gateway": {"role": "dev"}}""") }
        val repo = repo(backend, backgroundScope)
        assertFalse(repo.onDevGateway.value)
        repo.refresh()
        assertTrue(repo.onDevGateway.value)
        backend.answer = { _, _ -> HermesJson.parseToJsonElement("""{"runs": []}""") }
        repo.refresh()
        assertFalse(repo.onDevGateway.value)
    }
}
