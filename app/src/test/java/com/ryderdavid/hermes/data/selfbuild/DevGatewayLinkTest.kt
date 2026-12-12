package com.ryderdavid.hermes.data.selfbuild

import com.ryderdavid.hermes.core.json.HermesJson
import com.ryderdavid.hermes.core.model.Connection
import com.ryderdavid.hermes.core.model.ConnectionSecrets
import com.ryderdavid.hermes.core.model.ResolvedConnection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The dev gateway and the main gateway as two saved servers that lead to each other. Every value is made up. */
class DevGatewayLinkTest {
    private val main = Connection(
        id = "m1", label = "Studio", host = "studio.made-up.ts.net", port = 8443, useHttps = true, dashboardPort = 9119,
        gatewayPrefix = "/gw", dashboardProxied = true, desktopGatewayUrl = "https://studio.made-up.ts.net:9119",
        dashboardUsername = "ryder", gatewayProfile = "default",
    )
    private val mainSecrets = ConnectionSecrets("made-up-main-key", "made-up-main-password")
    private fun access(healthy: Boolean = true) = DevGatewayAccess(
        url = "https://studio.made-up.ts.net:9121", host = "studio.made-up.ts.net", https = true, apiPort = 8652, dashboardPort = 9121,
        apiKey = "made-up-dev-key", dashboardUsername = "dev", dashboardPassword = "made-up-dev-password", healthy = healthy,
        problem = if (healthy) null else "connection refused",
    )

    @Test fun `the dev server is its own server and leads back to the main one`() {
        val dev = DevGatewayLink.devServer(access(), main, listOf(main), "new")
        assertEquals(
            Connection(id = "new", label = "Studio dev", host = "studio.made-up.ts.net", port = 8652, useHttps = true,
                dashboardPort = 9121, dashboardUsername = "dev", mainConnectionId = "m1"),
            dev,
        )
        // Nothing of the main server's sign-in or routing is in it.
        assertNull(dev.gatewayPrefix)
        assertNull(dev.desktopGatewayUrl)
        assertFalse(dev.dashboardProxied)
        assertEquals(ConnectionSecrets("made-up-dev-key", "made-up-dev-password"), access().secrets)
        assertFalse(access().secrets.apiKey == mainSecrets.apiKey)
        assertEquals(main, DevGatewayLink.mainOf(dev, listOf(main, dev)))
    }

    @Test fun `a saved server at that address is kept and brought up to date`() {
        val old = Connection(id = "d7", label = "My dev box", host = "STUDIO.made-up.ts.net", port = 1, useHttps = true, dashboardPort = 9121, dashboardUsername = "someone")
        val dev = DevGatewayLink.devServer(access(), main, listOf(main, old), "new")
        assertEquals("d7", dev.id)
        assertEquals("My dev box", dev.label)
        assertEquals(8652, dev.port)
        assertEquals("dev", dev.dashboardUsername)
        assertEquals("m1", dev.mainConnectionId)
    }

    @Test fun `the main server is never taken for the dev gateway`() {
        // A main gateway that happens to answer on the same host and dashboard port.
        val same = main.copy(dashboardPort = 9121)
        assertEquals("new", DevGatewayLink.devServer(access(), same, listOf(same), "new").id)
    }

    @Test fun `a server that is not a dev gateway, or whose main one is gone, has no way back`() {
        val dev = DevGatewayLink.devServer(access(), main, listOf(main), "new")
        assertNull(DevGatewayLink.mainOf(main, listOf(main, dev)))
        assertNull(DevGatewayLink.mainOf(dev, listOf(dev)))
        assertNull(DevGatewayLink.mainOf(dev.copy(mainConnectionId = dev.id), listOf(dev)))
    }

    @Test fun `a saved server written before this field still reads, and the field survives saving`() {
        val before = HermesJson.decodeFromString(Connection.serializer(), """{"id":"a","label":"Box","host":"h"}""")
        assertNull(before.mainConnectionId)
        val dev = DevGatewayLink.devServer(access(), main, emptyList(), "new")
        assertEquals(dev, HermesJson.decodeFromString(Connection.serializer(), HermesJson.encodeToString(Connection.serializer(), dev)))
    }

    // ── a dev build opened from the main app (DevHandoff) ──

    private val resolved = ResolvedConnection(main, mainSecrets)

    @Test fun `a dev build starts on the dev gateway with the main gateway saved beside it`() {
        val servers = DevHandoff.servers(resolved, access())
        assertEquals("studio.made-up.ts.net", servers.selected.connection.host)
        assertEquals(8652, servers.selected.connection.port)
        assertEquals("Studio dev", servers.selected.connection.label)
        assertEquals(ConnectionSecrets("made-up-dev-key", "made-up-dev-password"), servers.selected.secrets)
        assertEquals(resolved, servers.other)
        assertNull(servers.note)
        // The dev build keeps each under forDev's id, and the dev server's way back names that id.
        val keptMain = DevHandoff.forDev(servers.other!!.connection)
        val keptDev = DevHandoff.forDev(servers.selected.connection)
        assertEquals(keptMain, DevGatewayLink.mainOf(keptDev, listOf(keptMain, keptDev)))
    }

    @Test fun `when the dev gateway is not healthy it starts on the main gateway and says so`() {
        val servers = DevHandoff.servers(resolved, access(healthy = false))
        assertEquals(resolved, servers.selected)
        assertEquals(8652, servers.other!!.connection.port)
        assertEquals("The dev gateway is not answering. This is the main gateway.", servers.note)
    }

    @Test fun `without a dev gateway from the main gateway it gets the server in use, as before`() {
        assertEquals(DevHandoff.Servers(resolved), DevHandoff.servers(resolved, null))
        assertTrue(DevHandoff.servers(resolved, null).other == null)
    }
}
