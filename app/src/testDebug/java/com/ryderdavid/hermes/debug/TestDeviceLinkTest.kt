package com.ryderdavid.hermes.debug

import com.ryderdavid.hermes.core.json.HermesJson
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The hand-over self-build writes for its test device, and what the app says back. */
class TestDeviceLinkTest {
    private val given =
        """{"token":"t0k3n","label":"Dev gateway (test device)","host":"127.0.0.1","port":8652,"dashboard_port":9121,
           "dashboard_username":"dev","api_key":"made-up-key","dashboard_password":"made-up-password","a_new_field":1}"""

    @Test fun theHandOverBecomesOneServerOnThisDevice() {
        val provision = Provision.parse(given)!!
        val connection = provision.connection()
        assertEquals(TEST_DEVICE_SERVER_ID, connection.id)
        assertEquals("http://127.0.0.1:8652", connection.gatewayBaseUrl)
        assertEquals("http://127.0.0.1:9121", connection.dashboardBaseUrl)
        assertEquals("dev", connection.dashboardUsername)
        val secrets = provision.secrets()
        assertEquals("made-up-key", secrets.apiKey)
        assertEquals("made-up-password", secrets.dashboardPassword)
        // With the dashboard's user and password the app talks over the socket, whose state is the proof.
        assertTrue(connection.usesWebSocket(secrets.dashboardPassword))
    }

    @Test fun aSecondHandOverReplacesTheSameServer() {
        val again = Provision.parse(given.replace("9121", "9555"))!!.connection()
        assertEquals(Provision.parse(given)!!.connection().id, again.id)
        assertEquals(9555, again.effectiveDashboardPort)
    }

    @Test fun aDashboardThatAsksForNoSignInOpensItsSocketWithoutOne() {
        // The mock in tools/mock has no sign-in: a hand-over can say so, and the socket still opens.
        val mock = Provision.parse("""{"token":"t","host":"10.0.2.2","port":18877,"dashboard_port":18878,"dashboard_proxied":true}""")!!
        assertTrue(mock.connection().usesWebSocket(mock.secrets().dashboardPassword))
        assertFalse(Provision.parse("""{"token":"t","host":"10.0.2.2","port":18877,"dashboard_port":18878}""")!!.connection().usesWebSocket(null))
    }

    @Test fun aFileThatIsNotAHandOverIsIgnored() {
        assertNull(Provision.parse(""))
        assertNull(Provision.parse("not json"))
        assertNull(Provision.parse("""{"host":"127.0.0.1","port":8652}"""))
        assertNull(Provision.parse("""{"token":"t","host":"","port":8652}"""))
        assertNull(Provision.parse("""{"token":"t","host":"127.0.0.1","port":0}"""))
    }

    @Test fun theStatusEchoesTheTokenAndCarriesNoCredential() {
        val provision = Provision.parse(given)!!
        val json = DeviceStatus(provision.token, "Ready", "127.0.0.1:9121", 1L).json()
        val fields = HermesJson.parseToJsonElement(json).jsonObject
        assertEquals(setOf("token", "socket", "server", "at"), fields.keys)
        assertFalse(json.contains("made-up-key") || json.contains("made-up-password"))
    }
}
