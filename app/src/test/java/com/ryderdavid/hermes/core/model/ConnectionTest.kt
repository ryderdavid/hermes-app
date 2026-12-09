package com.ryderdavid.hermes.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ConnectionTest {
    @Test fun bareHostUsesPortFieldOrDefault() {
        assertEquals(HostInput("box.local", 8642, false, null), parseHostInput("box.local", ""))
        assertEquals(HostInput("box.local", 9000, false, null), parseHostInput("  box.local ", "9000"))
    }

    @Test fun portInTextWinsOverField() {
        assertEquals(HostInput("10.0.0.2", 7000, false, null), parseHostInput("10.0.0.2:7000", "9000"))
    }

    @Test fun httpsUrlDefaultsTo443AndKeepsPath() {
        assertEquals(HostInput("hermes.example.com", 443, true, "gw/api"), parseHostInput("https://hermes.example.com/gw/api/", ""))
    }

    @Test fun rejectsBlankAndBadPort() {
        assertNull(parseHostInput("   ", ""))
        assertNull(parseHostInput("box.local", "70000"))
    }

    @Test fun derivesUrls() {
        val c = Connection(id = "1", label = "Box", host = "box.local", gatewayPrefix = "/hermes/")
        assertEquals("http://box.local:8642/hermes", c.gatewayBaseUrl)
        assertEquals("http://box.local:9119", c.dashboardBaseUrl)
        val https = c.copy(useHttps = true, port = 443, gatewayPrefix = null, dashboardPrefix = "dash")
        assertEquals("https://box.local:443/dash", https.dashboardBaseUrl)
    }

    @Test fun desktopGatewayOnlyWhenAnotherHost() {
        val c = Connection(id = "1", label = "Box", host = "box.local", desktopGatewayUrl = "desk.example.com/ws")
        assertEquals("https://desk.example.com:443/ws", c.desktopGatewayBaseUrl)
        val same = c.copy(desktopGatewayUrl = "http://box.local:1234")
        assertEquals(same.dashboardBaseUrl, same.desktopGatewayBaseUrl)
    }

    @Test fun webSocketNeedsDesktopUrlOrDashboardAuth() {
        val c = Connection(id = "1", label = "Box", host = "box.local")
        assertFalse(c.usesWebSocket(null))
        assertFalse(c.copy(dashboardUsername = "me").usesWebSocket(""))
        assertTrue(c.copy(dashboardUsername = "me").usesWebSocket("pw"))
        assertTrue(c.copy(dashboardProxied = true).usesWebSocket(null))
        assertTrue(c.copy(desktopGatewayUrl = "x.example").usesWebSocket(null))
    }
}
