package com.ryderdavid.hermes.data.push

import com.ryderdavid.hermes.core.model.Connection
import com.ryderdavid.hermes.core.model.ConnectionSecrets
import com.ryderdavid.hermes.core.model.ResolvedConnection
import com.ryderdavid.hermes.core.network.DashboardApi
import com.ryderdavid.hermes.core.network.HttpException
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** The three calls of docs/push-protocol.md against a small gateway that follows it. */
class PushApiTest {
    private lateinit var server: MockWebServer
    private var hasRoute = true
    private var fcm = true
    private val devices = linkedMapOf<String, JsonObject>()
    private val seen = mutableListOf<String>()
    private lateinit var gateway: DashboardPushGateway

    @Before fun setUp() {
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.requestUrl!!.encodedPath
                seen += "${request.method} $path"
                if (!hasRoute || !path.startsWith("/api/push")) return MockResponse().setResponseCode(404).setBody("""{"detail":"Not Found"}""")
                if (path == "/api/push") {
                    return MockResponse().setBody("""{"providers":{"fcm":{"available":$fcm,"project_id":${if (fcm) "\"hermes-1234\"" else "null"}}},"devices":[]}""")
                }
                val id = path.removePrefix("/api/push/devices/")
                if (request.method == "DELETE") { devices.remove(id); return MockResponse().setResponseCode(204) }
                val body = Json.parseToJsonElement(request.body.readUtf8()) as JsonObject
                return when {
                    !PushWire.validDeviceId(id) || body["provider"]?.jsonPrimitive?.content != "fcm" -> MockResponse().setResponseCode(400).setBody("""{"detail":"bad request"}""")
                    !fcm -> MockResponse().setResponseCode(409).setBody("""{"detail":"Firebase is not set up on this gateway."}""")
                    body["project_id"]?.jsonPrimitive?.content != "hermes-1234" -> MockResponse().setResponseCode(409).setBody("""{"detail":"The app was built for another Firebase project."}""")
                    else -> { devices[id] = body; MockResponse().setBody("""{"device":{"id":"$id","provider":"fcm"}}""") }
                }
            }
        }
        server.start()
        val resolved = ResolvedConnection(Connection("c1", "Box", "127.0.0.1", port = server.port, dashboardPort = server.port, dashboardProxied = true), ConnectionSecrets())
        gateway = DashboardPushGateway { id -> if (id == "c1") DashboardApi(resolved) else null }
    }

    @After fun tearDown() = server.shutdown()

    private val registration = PushRegistration("fcm", "tok-1", "com.ryderdavid.hermes_you.compose.dev", "Fold8", "hermes-1234")

    @Test fun theGatewaySaysWhetherItCanSend() = runBlocking {
        assertEquals(PushCapabilities(true, "hermes-1234"), gateway.capabilities("c1"))
        fcm = false
        assertEquals(PushCapabilities(false, null), gateway.capabilities("c1"))
    }

    @Test fun aGatewayWithoutTheRouteOffersNothing() = runBlocking {
        hasRoute = false
        assertNull(gateway.capabilities("c1"))
        assertNull(gateway.capabilities("gone"))
    }

    @Test fun registeringPutsTheBodyTheContractAsksFor() = runBlocking {
        gateway.register("c1", "device-0001", registration)
        assertEquals("PUT /api/push/devices/device-0001", seen.last())
        val body = devices.getValue("device-0001")
        assertEquals(setOf("provider", "token", "app", "name", "project_id"), body.keys)
        assertEquals("tok-1", body["token"]!!.jsonPrimitive.content)
        assertEquals("com.ryderdavid.hermes_you.compose.dev", body["app"]!!.jsonPrimitive.content)
    }

    @Test fun anotherProjectOrAGatewayWithoutFirebaseIsA409WithItsSentence() = runBlocking {
        val wrong = runCatching { gateway.register("c1", "device-0001", registration.copy(projectId = "someone-else")) }.exceptionOrNull() as HttpException
        assertEquals(409, wrong.code)
        assertEquals("The app was built for another Firebase project.", wrong.message)
        fcm = false
        val off = runCatching { gateway.register("c1", "device-0001", registration) }.exceptionOrNull() as HttpException
        assertEquals("Firebase is not set up on this gateway.", off.message)
        assertTrue(devices.isEmpty())
    }

    @Test fun turningOffDeletesAndA204IsFine() = runBlocking {
        gateway.register("c1", "device-0001", registration)
        gateway.unregister("c1", "device-0001")
        assertEquals("DELETE /api/push/devices/device-0001", seen.last())
        assertTrue(devices.isEmpty())
        // Unknown device, and a server that is no longer saved: both quiet.
        gateway.unregister("c1", "device-0002")
        gateway.unregister("gone", "device-0001")
    }

    @Test fun theBodyLeavesOutAProjectTheBuildDoesNotKnow() {
        assertFalse("project_id" in PushWire.body(registration.copy(projectId = null)))
    }

    @Test fun theRegistrarAndTheGatewayWorkTogether() = runBlocking {
        val source = object : PushSource {
            override val id = "fcm"; override val projectId = "hermes-1234"
            override suspend fun enable() = "tok-9"
            override suspend fun disable() = Unit
        }
        val store = MemoryPushStore("device-0009")
        val registrar = PushRegistrar(source, gateway, store, "app", "phone")
        assertEquals(PushOutcome.Registered, registrar.enable("c1"))
        assertEquals("tok-9", devices.getValue("device-0009")["token"]!!.jsonPrimitive.content)
        registrar.disable()
        assertTrue(devices.isEmpty() && store.registered().isEmpty())
    }
}
