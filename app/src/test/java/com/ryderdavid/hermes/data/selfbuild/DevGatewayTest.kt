package com.ryderdavid.hermes.data.selfbuild

import com.ryderdavid.hermes.core.model.Connection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DevGatewayTest {
    private val live = Connection(id = "live", label = "Studio", host = "studio.example", port = 8642, dashboardPort = 9119, dashboardProxied = true, gatewayProfile = "main")

    @Test fun aSavedServerOnThatHostAndPortIsReused() {
        val dev = live.copy(id = "dev", label = "Studio dev", port = 8652, dashboardPort = 9121)
        val found = DevGateway.server(GatewayInfo("http://STUDIO.example:9121", 8652, true), live, listOf(live, dev), "new")
        assertEquals(DevGatewayServer.Saved(dev), found)
    }

    @Test fun otherwiseTheServerInUseIsCopiedWithTheDevAddress() {
        val made = DevGateway.server(GatewayInfo("https://studio.example:9121", 8652, true), live, listOf(live), "new")
        assertTrue(made is DevGatewayServer.New)
        val c = (made as DevGatewayServer.New).connection
        assertEquals("new", c.id)
        assertEquals("Studio dev", c.label)
        assertEquals("studio.example", c.host)
        assertTrue(c.useHttps)
        assertEquals(8652, c.port)
        assertEquals(9121, c.dashboardPort)
        // The proxy setting and the profile carry over; the server in use is untouched.
        assertTrue(c.dashboardProxied)
        assertEquals("main", c.gatewayProfile)
        assertEquals(9119, live.dashboardPort)
    }

    @Test fun aUrlWithoutAPortUsesItsSchemesPort() {
        val c = (DevGateway.server(GatewayInfo("https://dev.example", null, null), live, emptyList(), "n") as DevGatewayServer.New).connection
        assertEquals(443, c.dashboardPort)
        assertEquals(8642, c.port)
    }

    @Test fun aBuildThatDoesNotSayWhereItRunsOpensNothing() {
        assertNull(DevGateway.server(null, live, emptyList(), "n"))
        assertNull(DevGateway.server(GatewayInfo("  ", 1, true), live, emptyList(), "n"))
        assertNull(DevGateway.server(GatewayInfo("http://", 1, true), live, emptyList(), "n"))
    }

    @Test fun aChannelNeverOffersToRollBackToWhatItAlreadyRuns() {
        val six = appBuild("app-dev-0006", "3.0.0-compose.16-dev.6")
        val seven = appBuild()
        assertEquals(six, Channel(current = seven, previous = six).rollbackTo)
        assertNull(Channel(current = seven, previous = null).rollbackTo)
        assertNull(Channel(current = seven, previous = seven).rollbackTo)
        // Another build id carrying the same version is the same thing to the owner.
        assertNull(Channel(current = seven, previous = six.copy(version = seven.version)).rollbackTo)
        assertNull(Channel(current = null, previous = six).rollbackTo)
    }
}
