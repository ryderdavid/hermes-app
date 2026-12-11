package com.ryderdavid.hermes.data.push

import android.content.Context
import com.ryderdavid.hermes.push.PushHost
import com.ryderdavid.hermes.push.PushProvider
import com.ryderdavid.hermes.push.PushProviders
import com.ryderdavid.hermes.service.StayConnectedService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FakeProvider : PushProvider {
    override val id = "fake"
    override fun start(context: Context, host: PushHost) = Unit
    override fun isAvailable(context: Context) = true
    override fun projectId(context: Context): String? = "p"
    override suspend fun enable(context: Context) = "token"
    override suspend fun disable(context: Context) = Unit
}

class DeliveryTest {
    @Test fun theChoiceIsStoredByNameAndAnUnknownValueIsOff() {
        DeliveryMode.entries.forEach { assertEquals(it, DeliveryMode.fromStorage(it.storage)) }
        assertEquals(DeliveryMode.Off, DeliveryMode.fromStorage(null))
        assertEquals(DeliveryMode.Off, DeliveryMode.fromStorage("carrier pigeon"))
    }

    @Test fun firebaseIsOfferedOnlyWithTheExtensionAndAGatewayThatCanSend() {
        assertTrue(Delivery.firebaseOffered(compiledIn = true, gatewayAvailable = true))
        assertFalse(Delivery.firebaseOffered(compiledIn = false, gatewayAvailable = true))
        assertFalse(Delivery.firebaseOffered(compiledIn = true, gatewayAvailable = false))
        // Unknown yet, or a gateway without /api/push.
        assertFalse(Delivery.firebaseOffered(compiledIn = true, gatewayAvailable = null))
    }

    @Test fun aBuildWithoutFirebaseShowsTwoChoices() {
        val rows = Delivery.choices(DeliveryMode.Off, firebaseOffered = false)
        assertEquals(listOf(DeliveryMode.Off, DeliveryMode.StayConnected), rows.map { it.mode })
        assertEquals("Keeps a small connection open. Shows a quiet ongoing notification.", rows[1].cost)
        assertTrue(rows.all { it.enabled })
    }

    @Test fun firebaseIsTheThirdChoiceWhenOffered() {
        val rows = Delivery.choices(DeliveryMode.StayConnected, firebaseOffered = true)
        assertEquals(listOf(DeliveryMode.Off, DeliveryMode.StayConnected, DeliveryMode.Firebase), rows.map { it.mode })
        assertTrue(rows[2].enabled)
    }

    @Test fun aStoredFirebaseChoiceThatCannotWorkHereStaysVisibleAndSaysSo() {
        val row = Delivery.choices(DeliveryMode.Firebase, firebaseOffered = false).single { it.mode == DeliveryMode.Firebase }
        assertFalse(row.enabled)
        assertEquals("Not available on this server. The 15-minute check is used.", row.cost)
    }

    @Test fun aServerWithoutASocketSaysStayConnectedHasNothingToHold() {
        val row = Delivery.choices(DeliveryMode.Off, firebaseOffered = false, hasSocket = false)[1]
        assertEquals("This server has no live connection, so the 15-minute check is used.", row.cost)
    }

    @Test fun theServiceRunsOnlyForStayConnectedWithImprovementNoticesOn() {
        assertTrue(Delivery.staysConnected(DeliveryMode.StayConnected, improvementNoticesOn = true))
        assertFalse(Delivery.staysConnected(DeliveryMode.StayConnected, improvementNoticesOn = false))
        assertFalse(Delivery.staysConnected(DeliveryMode.Firebase, true))
        assertFalse(Delivery.staysConnected(DeliveryMode.Off, true))
    }

    @Test fun onlyAKnownMessageTypeMeansSyncNow() {
        assertTrue(PushMessages.isSyncNow(mapOf("type" to "selfbuild.run", "run_id" to "sb_1", "state" to "ready")))
        assertFalse(PushMessages.isSyncNow(mapOf("type" to "marketing.blast")))
        assertFalse(PushMessages.isSyncNow(emptyMap()))
    }

    @Test fun theOngoingNotificationSaysWhatTheConnectionIsDoing() {
        assertEquals("Listening for updates from Studio", StayConnectedService.lines("Studio", connected = true).second)
        assertEquals("Reconnecting to Studio", StayConnectedService.lines("Studio", connected = false).second)
        assertEquals("Waiting for a server", StayConnectedService.lines(null, connected = false).second)
        assertTrue(StayConnectedService.lines("Studio", connected = true, live = false).second.contains("15 minutes"))
    }

    @Test fun anExtensionIsFoundByTheClassNameItsManifestGives() {
        assertEquals("fake", PushProviders.instantiate(FakeProvider::class.java.name)?.id)
        // No extension in the build, a class that is gone, or one that is not a provider.
        assertNull(PushProviders.instantiate(null))
        assertNull(PushProviders.instantiate("com.example.Gone"))
        assertNull(PushProviders.instantiate(String::class.java.name))
    }

    @Test fun aDeviceIdIsRandomAndFitsTheContract() {
        val a = DataStorePushStore.newDeviceId()
        val b = DataStorePushStore.newDeviceId()
        assertTrue(PushWire.validDeviceId(a))
        assertEquals(32, a.length)
        assertFalse(a == b)
        assertFalse(PushWire.validDeviceId("short"))
        assertFalse(PushWire.validDeviceId("has spaces in it"))
        assertEquals(mapOf("c1" to 5L), DataStorePushStore.parse("""{"c1":5,"c2":"x"}"""))
        assertEquals(emptyMap<String, Long>(), DataStorePushStore.parse("not json"))
    }

    @Test fun `a server notice carries its own words, and nothing else is one`() {
        val notice = PushMessages.serverNotice(mapOf("type" to "server.notice", "key" to "restart", "state" to "s1", "title" to "Hermes is about to restart", "body" to "A deploy starts now."))
        assertEquals(ServerNotice("restart", "Hermes is about to restart", "A deploy starts now."), notice)
        assertEquals(null, PushMessages.serverNotice(mapOf("type" to "selfbuild.run")))
        assertEquals(null, PushMessages.serverNotice(mapOf("type" to "server.notice", "title" to " ")))
        // A notice is shown, not treated as "go and ask the gateway".
        assertEquals(false, PushMessages.isSyncNow(mapOf("type" to "server.notice")))
    }
}
