package com.ryderdavid.hermes.data.push

import com.ryderdavid.hermes.core.network.HttpException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PushRegistrarTest {
    private class Source(var token: String = "tok-1", var fails: Boolean = false) : PushSource {
        override val id = "fcm"
        override val projectId: String? = "hermes-1234"
        var disabled = 0
        override suspend fun enable(): String = if (fails) throw IllegalStateException("SERVICE_NOT_AVAILABLE") else token
        override suspend fun disable() { disabled++ }
    }

    private class Gateway : PushGateway {
        val calls = mutableListOf<String>()
        val bodies = mutableListOf<PushRegistration>()
        var refuse: Int? = null
        var down = false
        override suspend fun capabilities(connectionId: String) = PushCapabilities(true, "hermes-1234")
        override suspend fun register(connectionId: String, deviceId: String, registration: PushRegistration) {
            if (down) throw java.io.IOException("unreachable")
            refuse?.let { throw HttpException(it, "The app was built for another Firebase project.") }
            calls += "PUT $connectionId $deviceId"; bodies += registration
        }
        override suspend fun unregister(connectionId: String, deviceId: String) {
            if (down) throw java.io.IOException("unreachable")
            calls += "DELETE $connectionId $deviceId"
        }
    }

    private var clock = 1_000L
    private val source = Source()
    private val gateway = Gateway()
    private val store = MemoryPushStore("device-0001")
    private val registrar = PushRegistrar(source, gateway, store, "com.example.app.dev", "Fold8") { clock }

    @Test fun turningItOnRegistersThisPhoneWithItsTokenAppNameAndProject() = runBlocking {
        assertEquals(PushOutcome.Registered, registrar.enable("c1"))
        assertEquals(listOf("PUT c1 device-0001"), gateway.calls)
        assertEquals(PushRegistration("fcm", "tok-1", "com.example.app.dev", "Fold8", "hermes-1234"), gateway.bodies.single())
        assertEquals(mapOf("c1" to 1_000L), store.registered())
    }

    @Test fun aRefusalIsToldInTheGatewaysWordsAndNothingIsKept() = runBlocking {
        gateway.refuse = 409
        val outcome = registrar.enable("c1")
        assertEquals(PushOutcome.Refused("The app was built for another Firebase project."), outcome)
        assertTrue(store.registered().isEmpty())
    }

    @Test fun noTokenOrNoNetworkIsAFailureNotARegistration() = runBlocking {
        source.fails = true
        assertTrue(registrar.enable("c1") is PushOutcome.Failed)
        source.fails = false; gateway.down = true
        assertTrue(registrar.enable("c1") is PushOutcome.Failed)
        assertTrue(store.registered().isEmpty())
    }

    @Test fun aNewTokenGoesToEveryRegisteredGateway() = runBlocking {
        registrar.enable("c1"); registrar.enable("c2")
        gateway.calls.clear(); gateway.bodies.clear(); clock = 5_000
        registrar.onNewToken("tok-2")
        assertEquals(listOf("PUT c1 device-0001", "PUT c2 device-0001"), gateway.calls)
        assertTrue(gateway.bodies.all { it.token == "tok-2" })
        assertEquals(mapOf("c1" to 5_000L, "c2" to 5_000L), store.registered())
    }

    @Test fun theDailyRefreshRegistersAgainOnlyWhatIsADayOld() = runBlocking {
        registrar.enable("c1")
        clock += PushRegistrar.DAY_MS - 1
        registrar.enable("c2")
        gateway.calls.clear()
        assertTrue(registrar.refresh().isEmpty())
        clock += 1
        assertEquals(setOf("c1"), registrar.refresh().keys)
        assertEquals(listOf("PUT c1 device-0001"), gateway.calls)
    }

    @Test fun turningItOffDeletesEverywhereAndDropsTheTokenEvenWhenAGatewayIsUnreachable() = runBlocking {
        registrar.enable("c1"); registrar.enable("c2")
        gateway.calls.clear()
        registrar.disable()
        assertEquals(listOf("DELETE c1 device-0001", "DELETE c2 device-0001"), gateway.calls)
        assertTrue(store.registered().isEmpty())
        assertEquals(1, source.disabled)

        registrar.enable("c1"); gateway.down = true
        registrar.disable()
        assertTrue(store.registered().isEmpty())
        assertEquals(2, source.disabled)
    }

    @Test fun aMessageIsForTheServersThisPhoneRegisteredWith() = runBlocking {
        assertTrue(registrar.targets().isEmpty())
        registrar.enable("c1"); registrar.enable("c2")
        val data = mapOf("type" to "selfbuild.run", "run_id" to "sb_9", "state" to "ready")
        assertEquals(setOf("c1", "c2"), if (PushMessages.isSyncNow(data)) registrar.targets() else emptySet())
    }

    @Test fun aBuildWithoutTheExtensionRegistersNothing() = runBlocking {
        val bare = PushRegistrar(null, gateway, store, "app", "phone")
        assertTrue(bare.enable("c1") is PushOutcome.Failed)
        assertTrue(bare.onNewToken("t").isEmpty())
        assertTrue(gateway.calls.isEmpty())
    }
}
