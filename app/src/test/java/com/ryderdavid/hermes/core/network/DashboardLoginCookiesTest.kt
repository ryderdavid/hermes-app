package com.ryderdavid.hermes.core.network

import com.ryderdavid.hermes.core.model.Connection
import com.ryderdavid.hermes.core.model.ConnectionSecrets
import com.ryderdavid.hermes.core.model.ResolvedConnection
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * A password login on the gateway's own Webapp sets a session cookie and a sign-in binding cookie,
 * both named with the gateway's id. Later requests must carry both, and not the cookies it cleared.
 */
class DashboardLoginCookiesTest {
    @Test
    fun `later requests carry every cookie the login set`() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse().setBody("""{"ok":true,"next":"/"}""")
                .addHeader("Set-Cookie", "__Host-hermes_session_at_0123abcd=TOKEN; Path=/; HttpOnly; Secure")
                .addHeader("Set-Cookie", "__Host-hermes_webapp_signin_0123abcd=BINDING; Path=/; HttpOnly; Secure")
                .addHeader("Set-Cookie", "__Host-hermes_session_pkce_0123abcd=; Max-Age=0; Path=/"),
        )
        server.enqueue(MockResponse().setBody("""{"provider":"p","model":"m"}"""))
        server.start()
        try {
            val connection = Connection(id = "c", label = "c", host = "localhost", dashboardUsername = "ryder")
            val api = DashboardApi(
                ResolvedConnection(connection, ConnectionSecrets(dashboardPassword = "pw")),
                baseOverride = server.url("/").toString().trimEnd('/'),
            )
            assertEquals("m", api.modelInfo().model)
            server.takeRequest()
            assertEquals(
                "__Host-hermes_session_at_0123abcd=TOKEN; __Host-hermes_webapp_signin_0123abcd=BINDING",
                server.takeRequest().getHeader("Cookie"),
            )
        } finally {
            server.shutdown()
        }
    }
}
