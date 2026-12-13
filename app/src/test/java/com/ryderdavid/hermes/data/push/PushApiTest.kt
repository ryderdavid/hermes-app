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

/**
 * Pairing with the gateway's mobile connector and registering with the push relay, against a
 * small gateway and a small relay that follow hermes-push-relay docs/NOTES.md §2 and §5.
 */
class PushApiTest {
    private lateinit var dashboard: MockWebServer
    private lateinit var relay: MockWebServer
    private var connector = true
    private var fcm = true
    private var gatewayKey = "k".repeat(40)
    private var relayKeys = setOf("k".repeat(40))
    private var relayServesInstall = true
    private val devices = linkedMapOf<String, JsonObject>()
    private val pairBodies = mutableListOf<JsonObject>()
    private val relaySeen = mutableListOf<String>()
    private val store = MemoryPairingStore()
    private lateinit var gateway: RelayPushGateway

    @Before fun setUp() {
        dashboard = MockWebServer()
        dashboard.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.requestUrl!!.encodedPath
                if (!connector || path != "/api/plugins/hermes-mobile-app-connector/pair") {
                    return MockResponse().setResponseCode(404).setBody("""{"detail":"Plugin not found"}""")
                }
                if (request.method != "POST" || request.getHeader("Content-Type")?.startsWith("application/json") != true) {
                    return MockResponse().setResponseCode(415)
                }
                pairBodies += Json.parseToJsonElement(request.body.readUtf8()) as JsonObject
                val preview = java.util.Base64.getEncoder().encodeToString(ByteArray(32) { it.toByte() })
                return MockResponse().setBody(
                    """{"install_key":"$gatewayKey","install_id":"install-1","preview_key":"$preview","relay_url":"http://127.0.0.1:9140","source":"environment","notifications_ready":true}""",
                )
            }
        }
        relay = MockWebServer()
        relay.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.requestUrl!!.encodedPath
                relaySeen += "${request.method} $path ${request.getHeader("Authorization")}"
                val key = request.getHeader("Authorization")?.removePrefix("Bearer ")
                if (key !in relayKeys) return MockResponse().setResponseCode(401).setBody("""{"detail":"bad install key"}""")
                if (!relayServesInstall) return MockResponse().setResponseCode(403).setBody("""{"detail":"install not served"}""")
                if (path == "/api/push") {
                    return MockResponse().setBody("""{"providers":{"fcm":{"available":$fcm,"project_id":${if (fcm) "\"hermes-1234\"" else "null"}}},"devices":[]}""")
                }
                if (!path.startsWith("/api/push/devices/")) return MockResponse().setResponseCode(404)
                val id = path.removePrefix("/api/push/devices/")
                if (request.method == "DELETE") {
                    return if (devices.remove(id) != null) MockResponse().setResponseCode(204) else MockResponse().setResponseCode(404).setBody("""{"detail":"no such device"}""")
                }
                val body = Json.parseToJsonElement(request.body.readUtf8()) as JsonObject
                return when {
                    body["provider"]?.jsonPrimitive?.content != "fcm" -> MockResponse().setResponseCode(400).setBody("""{"detail":"bad request"}""")
                    !fcm -> MockResponse().setResponseCode(409).setBody("""{"detail":"Firebase is not set up on this relay."}""")
                    body["project_id"]?.jsonPrimitive?.content != "hermes-1234" -> MockResponse().setResponseCode(409).setBody("""{"detail":"The app was built for another Firebase project."}""")
                    else -> { devices[id] = body; MockResponse().setBody("""{"device":{"id":"$id","provider":"fcm"}}""") }
                }
            }
        }
        dashboard.start()
        relay.start()
        val connection = Connection(
            "c1", "Box", "127.0.0.1", port = dashboard.port, dashboardPort = dashboard.port, dashboardProxied = true,
            pushRelayUrl = "http://127.0.0.1:${relay.port}",
        )
        val resolved = ResolvedConnection(connection, ConnectionSecrets())
        gateway = RelayPushGateway(
            dashboard = { id -> if (id == "c1") DashboardApi(resolved) else null },
            connection = { id -> if (id == "c1") connection else null },
            store = store,
        )
    }

    @After fun tearDown() {
        dashboard.shutdown()
        relay.shutdown()
    }

    private val registration = PushRegistration("fcm", "tok-1", "com.ryderdavid.hermes_you.compose.dev", "Fold8", "hermes-1234")

    @Test fun firstUsePairsOnceAndAsksTheRelayWithTheInstallKey() = runBlocking {
        assertEquals(PushCapabilities(true, "hermes-1234"), gateway.capabilities("c1"))
        assertEquals(PushCapabilities(true, "hermes-1234"), gateway.capabilities("c1"))
        assertEquals("paired once", 1, pairBodies.size)
        // A loopback relay URL is sent as it is; no install key the first time.
        assertEquals("http://127.0.0.1:${relay.port}", pairBodies[0]["relay_url"]!!.jsonPrimitive.content)
        assertFalse("install_key" in pairBodies[0])
        assertTrue(relaySeen.all { it.endsWith("Bearer ${"k".repeat(40)}") })
        val stored = store.get("c1")!!
        assertEquals("install-1", stored.installId)
        assertFalse("toString never shows the key", stored.toString().contains("kkkk"))
        fcm = false
        assertEquals(PushCapabilities(false, null), gateway.capabilities("c1"))
    }

    @Test fun aServerWithoutTheConnectorOffersNothing() = runBlocking {
        connector = false
        assertNull(gateway.capabilities("c1"))
        assertNull(gateway.capabilities("gone"))
        val refused = runCatching { gateway.register("c1", "device-0001", registration) }.exceptionOrNull() as HttpException
        assertEquals(409, refused.code)
        assertTrue(relaySeen.isEmpty())
    }

    @Test fun registeringPutsTheSameBodyOnTheRelay() = runBlocking {
        gateway.register("c1", "device-0001", registration)
        assertTrue(relaySeen.last().startsWith("PUT /api/push/devices/device-0001 Bearer "))
        val body = devices.getValue("device-0001")
        assertEquals(setOf("provider", "token", "app", "name", "project_id"), body.keys)
        assertEquals("tok-1", body["token"]!!.jsonPrimitive.content)
    }

    @Test fun anotherProjectOrARelayWithoutFirebaseIsA409WithItsSentence() = runBlocking {
        val wrong = runCatching { gateway.register("c1", "device-0001", registration.copy(projectId = "someone-else")) }.exceptionOrNull() as HttpException
        assertEquals(409, wrong.code)
        assertEquals("The app was built for another Firebase project.", wrong.message)
        fcm = false
        val off = runCatching { gateway.register("c1", "device-0001", registration) }.exceptionOrNull() as HttpException
        assertEquals("Firebase is not set up on this relay.", off.message)
        assertTrue(devices.isEmpty())
    }

    @Test fun aStaleKeyIsReplacedByPairingAgainOnce() = runBlocking {
        store.put("c1", PushPairing("s".repeat(40), "install-old", null))
        gateway.register("c1", "device-0001", registration)
        assertEquals(1, pairBodies.size)
        assertEquals("k".repeat(40), store.get("c1")!!.installKey)
        assertTrue(devices.containsKey("device-0001"))
    }

    @Test fun aRelayThatDoesNotServeThisInstallIsARefusal() = runBlocking {
        relayServesInstall = false
        val e = runCatching { gateway.register("c1", "device-0001", registration) }.exceptionOrNull() as HttpException
        assertEquals(409, e.code)
    }

    @Test fun turningOffDeletesAndUnknownDevicesAreQuiet() = runBlocking {
        gateway.register("c1", "device-0001", registration)
        gateway.unregister("c1", "device-0001")
        assertTrue(relaySeen.last().startsWith("DELETE /api/push/devices/device-0001"))
        assertTrue(devices.isEmpty())
        gateway.unregister("c1", "device-0002")
        gateway.unregister("gone", "device-0001")
    }

    @Test fun theBodyLeavesOutAProjectTheBuildDoesNotKnow() {
        assertFalse("project_id" in PushWire.body(registration.copy(projectId = null)))
    }

    @Test fun theRegistrarAndTheRelayWorkTogether() = runBlocking {
        val source = object : PushSource {
            override val id = "fcm"; override val projectId = "hermes-1234"
            override suspend fun enable() = "tok-9"
            override suspend fun disable() = Unit
        }
        val pushStore = MemoryPushStore("device-0009")
        val registrar = PushRegistrar(source, gateway, pushStore, "app", "phone")
        assertEquals(PushOutcome.Registered, registrar.enable("c1"))
        assertEquals("tok-9", devices.getValue("device-0009")["token"]!!.jsonPrimitive.content)
        registrar.disable()
        assertTrue(devices.isEmpty() && pushStore.registered().isEmpty())
    }

    @Test fun relayUrlsDefaultToTheServerHostOnPort9140() {
        val c = Connection("c", "Box", "mac.tail.ts.net", port = 8642)
        assertEquals("http://mac.tail.ts.net:9140", RelayUrls.forPhone(c))
        assertEquals("https://mac.tail.ts.net:9140", RelayUrls.forPhone(c.copy(useHttps = true, port = 443)))
        assertEquals("http://127.0.0.1:9140", RelayUrls.forPhone(c.copy(pushRelayUrl = "127.0.0.1:9140/")))
        assertNull(RelayUrls.normalize("ftp://x"))
        assertNull(RelayUrls.normalize("  "))
        // The gateway takes only https or loopback http: a LAN address becomes loopback.
        assertEquals(RelayUrls.GATEWAY_LOOPBACK, RelayUrls.forPairing("http://192.168.1.20:9140"))
        assertEquals("https://relay.example.net", RelayUrls.forPairing("https://relay.example.net"))
        assertEquals("http://localhost:9140", RelayUrls.forPairing("http://localhost:9140"))
    }
}
