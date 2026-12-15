package com.ryderdavid.hermes.data.needsyou

import com.ryderdavid.hermes.data.kanban.KanbanFixtures
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

/** The needs-you plugin's REST as the app calls it, through the dashboard's auth. */
class NeedsYouClientTest {
    private lateinit var server: MockWebServer
    private lateinit var client: NeedsYouClient

    @Before fun start() {
        server = MockWebServer()
        server.start()
        client = NeedsYouClient(KanbanFixtures.dashboard(server))
    }

    @After fun stop() = server.shutdown()

    private fun ok(body: String) = MockResponse().setHeader("Content-Type", "application/json").setBody(body)

    @Test fun readsQuestions() = runBlocking {
        server.enqueue(ok("""{"ok":true,"sessions":[{"session_id":"s1","question":"Ship it?","asked_at":12.5},{"session_id":"","question":"x"}]}"""))
        assertEquals(listOf(QuestionEntry("s1", "Ship it?", 12.5)), client.questions())
        assertEquals("/api/plugins/needs-you/sessions", server.takeRequest().path)
    }

    @Test fun absentPluginIsNull() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(404).setBody("""{"detail":"Not Found"}"""))
        assertNull(client.questions())
    }

    @Test fun markHandledPostsTheSession() = runBlocking {
        server.enqueue(ok("""{"ok":true,"cleared":true}"""))
        client.markHandled("local-a/b")
        val req = server.takeRequest()
        assertEquals("POST", req.method)
        assertEquals("/api/plugins/needs-you/sessions/local-a%2Fb/handled", req.path)
    }
}
