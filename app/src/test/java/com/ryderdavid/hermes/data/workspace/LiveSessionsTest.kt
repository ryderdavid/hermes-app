package com.ryderdavid.hermes.data.workspace

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveSessionsTest {
    @Test fun parsesActiveListBySessionKeyAndId() {
        val raw = Json.parseToJsonElement(
            """{"sessions":[
              {"id":"rt-1","session_key":"local-aaa","status":"working","title":"A"},
              {"id":"rt-2","session_key":"local-bbb","status":"idle"},
              {"id":"rt-3","session_key":"local-ccc","status":"waiting"},
              {"id":"rt-4","session_key":"local-ddd","status":"starting"},
              {"id":"rt-5","status":"mystery"}]}""",
        )
        val m = parseActiveList(raw)!!
        assertEquals(LiveStatus.Working, m["local-aaa"])
        assertEquals(LiveStatus.Working, m["rt-1"])
        assertEquals(LiveStatus.Idle, m["local-bbb"])
        assertEquals(LiveStatus.Waiting, m["local-ccc"])
        assertEquals(LiveStatus.Working, m["local-ddd"])
        assertEquals(LiveStatus.Idle, m["rt-5"])
    }

    @Test fun unparseableReplyIsUnknown() {
        assertNull(parseActiveList(Json.parseToJsonElement("""{"nope":1}""")))
    }

    @Test fun mergesLocalControllersAndGateway() {
        val a = sessionActivity(
            localWorking = setOf("draft-123", "local-mine"),
            localWaiting = setOf("local-asks"),
            gateway = mapOf("local-cli" to LiveStatus.Working, "local-idle" to LiveStatus.Idle, "local-wait" to LiveStatus.Waiting),
        )
        assertTrue(a.isWorking("local-mine"))
        assertTrue(a.isWorking("local-cli"))
        assertFalse(a.isWorking("local-idle"))
        assertTrue(a.isWaiting("local-wait"))
        assertTrue(a.isWaiting("local-asks"))
        assertTrue(a.gatewayKnown)
    }

    @Test fun waitingBeatsWorking() {
        val a = sessionActivity(setOf("x"), emptySet(), mapOf("x" to LiveStatus.Waiting))
        assertTrue(a.isWaiting("x"))
        assertFalse(a.isWorking("x"))
    }

    @Test fun liveFallsBackToRecentActivityOnlyWithoutGateway() {
        val known = sessionActivity(emptySet(), emptySet(), mapOf("y" to LiveStatus.Idle))
        assertFalse(known.isLive("y", recentlyActive = true))
        val unknown = sessionActivity(emptySet(), emptySet(), null)
        assertTrue(unknown.isLive("y", recentlyActive = true))
        assertFalse(unknown.isLive("y", recentlyActive = false))
        assertTrue(known.isLive("z", recentlyActive = false).not())
    }

    /** hermes-app-awg: a paused chat has queued input, which `session.active_list` reports `starting`. */
    @Test fun aPausedChatIsNotWorkingThoughTheGatewaySaysStarting() {
        val a = sessionActivity(
            localWorking = emptySet(),
            localWaiting = emptySet(),
            gateway = mapOf("local-paused" to LiveStatus.Working, "local-busy" to LiveStatus.Working),
            localPaused = setOf("chat-key", "local-paused"),
        )
        assertFalse(a.isWorking("local-paused"))
        assertFalse(a.isWorking("chat-key"))
        assertFalse(a.isLive("local-paused", recentlyActive = true))
        assertTrue(a.isWorking("local-busy"))
    }

    @Test fun aPausedChatIsNotLiveFromRecentActivityEither() {
        val a = sessionActivity(emptySet(), emptySet(), null, localPaused = setOf("p"))
        assertFalse(a.isLive("p", recentlyActive = true))
    }
}
