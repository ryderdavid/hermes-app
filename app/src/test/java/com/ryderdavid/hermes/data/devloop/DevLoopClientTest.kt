package com.ryderdavid.hermes.data.devloop

import com.ryderdavid.hermes.data.kanban.KanbanFixtures
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.nio.file.Files

/** The plugin's REST as the app calls it, through the dashboard's auth. */
class DevLoopClientTest {
    private lateinit var server: MockWebServer
    private lateinit var client: DevLoopClient

    @Before fun start() {
        server = MockWebServer()
        server.start()
        client = DevLoopClient(KanbanFixtures.dashboard(server))
    }

    @After fun stop() = server.shutdown()

    private fun ok(body: String) = MockResponse().setHeader("Content-Type", "application/json").setBody(body)

    @Test fun absentPluginIsFalseOtherFailuresUnknown() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(404).setBody("""{"detail":"Plugin not found"}"""))
        assertEquals(false, client.present())
        assertEquals("/api/plugins/dev-loop/health", server.takeRequest().path)
        server.enqueue(MockResponse().setResponseCode(500).setBody("""{"detail":"boom"}"""))
        assertNull(client.present())
        server.enqueue(ok("""{"ok":true,"version":"0.2.0"}"""))
        assertEquals(true, client.present())
    }

    @Test fun requestMessageComesFromThePlugin() = runBlocking {
        server.enqueue(ok("""{"ok":true,"started":false,"chat_message":"Use the dev-loop:request skill for this change I want: a clock"}"""))
        assertEquals("Use the dev-loop:request skill for this change I want: a clock", client.requestMessage("a clock"))
        val req = server.takeRequest()
        assertEquals("POST", req.method)
        assertEquals("/api/plugins/dev-loop/requests", req.path)
        assertEquals("""{"text":"a clock"}""", req.body.readUtf8())
    }

    @Test fun approveAndRefuseSendWho() = runBlocking {
        server.enqueue(ok("""{"ok":true,"offer":${offerJson(state = "approved")}}"""))
        assertEquals(OfferState.Approved, client.approve("off_20261213143547_b575f7", "owner on Pixel 9").state)
        val req = server.takeRequest()
        assertEquals("/api/plugins/dev-loop/offers/off_20261213143547_b575f7/approve", req.path)
        assertEquals("""{"by":"owner on Pixel 9"}""", req.body.readUtf8())
        server.enqueue(ok("""{"ok":true,"offer":${offerJson(state = "refused")}}"""))
        assertEquals(OfferState.Refused, client.refuse("off_20261213143547_b575f7", "owner on Pixel 9").state)
        assertEquals("/api/plugins/dev-loop/offers/off_20261213143547_b575f7/refuse", server.takeRequest().path)
    }

    @Test fun pendingAndStartBuild(): Unit = runBlocking {
        server.enqueue(ok(pendingJson()))
        val p = client.pending()
        assertEquals(MAIN, p.main)
        assertEquals(2, p.changes.size)
        assertEquals("/api/plugins/dev-loop/pending", server.takeRequest().path)

        server.enqueue(ok("""{"ok": true, "build": ${buildJson("building")}}""").setResponseCode(202))
        assertEquals(BuildRunState.Building, client.startBuild("owner on Pixel 9")?.state)
        val req = server.takeRequest()
        assertEquals("POST", req.method)
        assertEquals("/api/plugins/dev-loop/pending/build", req.path)
        assertEquals("""{"by":"owner on Pixel 9"}""", req.body.readUtf8())

        server.enqueue(ok("""{"ok": false, "error": "a build is already running", "build": ${buildJson("building")}}""").setResponseCode(409))
        assertNull(client.startBuild("owner"))
        assertEquals("/api/plugins/dev-loop/pending/build", server.takeRequest().path)
    }

    @Test fun offersAndApkWithItsChecksumHeader() = runBlocking {
        server.enqueue(ok("""{"ok":true,"offers":[${offerJson()}]}"""))
        assertEquals(1, client.offers().size)
        server.enqueue(MockResponse().setHeader("X-Content-SHA256", sha256Of(APK_BYTES)).setBody(Buffer().write(APK_BYTES)))
        val dir = Files.createTempDirectory("devloop-client").toFile()
        try {
            val file = java.io.File(dir, "a.apk")
            assertEquals(sha256Of(APK_BYTES), client.downloadApk("off_20261213143547_b575f7", file))
            assertTrue(APK_BYTES.contentEquals(file.readBytes()))
            server.takeRequest()
            assertEquals("/api/plugins/dev-loop/offers/off_20261213143547_b575f7/apk", server.takeRequest().path)
        } finally {
            dir.deleteRecursively()
        }
    }
}
