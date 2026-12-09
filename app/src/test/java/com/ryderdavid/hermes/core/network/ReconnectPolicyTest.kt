package com.ryderdavid.hermes.core.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReconnectPolicyTest {
    private val now = 1_000_000L

    private fun decide(state: SocketState, inBackoff: Boolean = false, attemptAgeMs: Long = 60_000, silentMs: Long = 0) =
        ReconnectPolicy.decide(state, inBackoff, attemptStartedAt = now - attemptAgeMs, lastFrameAt = now - silentMs, now = now)

    @Test
    fun healthyReadySocketIsLeftAlone() {
        assertEquals(ReconnectAction.None, decide(SocketState.Ready, silentMs = 5_000))
        assertEquals(ReconnectAction.None, decide(SocketState.Ready, silentMs = ReconnectPolicy.STALE_AFTER_MS))
    }

    @Test
    fun silentReadySocketIsProbedNotTornDown() {
        assertEquals(ReconnectAction.Probe, decide(SocketState.Ready, silentMs = ReconnectPolicy.STALE_AFTER_MS + 1))
        assertEquals(ReconnectAction.Probe, decide(SocketState.Ready, silentMs = 10 * 60_000))
    }

    @Test
    fun backoffIsAbandoned() {
        for (state in listOf(SocketState.Connecting, SocketState.Reconnecting, SocketState.Failed)) {
            assertEquals(state.name, ReconnectAction.Restart, decide(state, inBackoff = true, attemptAgeMs = 100))
        }
    }

    @Test
    fun staleInFlightAttemptIsReplaced() {
        // Paused in the background mid-attempt: on return the attempt is old and would wait out its ready timeout.
        assertEquals(ReconnectAction.Restart, decide(SocketState.Reconnecting, attemptAgeMs = 12_000))
        assertEquals(ReconnectAction.Restart, decide(SocketState.Connecting, attemptAgeMs = ReconnectPolicy.FRESH_ATTEMPT_MS))
    }

    @Test
    fun freshInFlightAttemptIsKept() {
        assertEquals(ReconnectAction.None, decide(SocketState.Reconnecting, attemptAgeMs = 500))
        assertEquals(ReconnectAction.None, decide(SocketState.Connecting, attemptAgeMs = 0))
    }

    @Test
    fun idleSocketStarts() {
        assertEquals(ReconnectAction.Restart, decide(SocketState.Idle))
    }

    @Test
    fun screensReloadOnlyWhenTheSocketComesBackAfterAFailedLoad() {
        assertTrue(ReconnectPolicy.shouldReloadOnReady(wasReady = false, isReady = true, loadFailed = true))
        assertFalse(ReconnectPolicy.shouldReloadOnReady(wasReady = false, isReady = true, loadFailed = false))
        assertFalse(ReconnectPolicy.shouldReloadOnReady(wasReady = true, isReady = true, loadFailed = true))
        assertFalse(ReconnectPolicy.shouldReloadOnReady(wasReady = true, isReady = false, loadFailed = true))
        assertFalse(ReconnectPolicy.shouldReloadOnReady(wasReady = false, isReady = false, loadFailed = true))
    }
}
