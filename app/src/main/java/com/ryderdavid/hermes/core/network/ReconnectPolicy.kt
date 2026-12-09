package com.ryderdavid.hermes.core.network

/** What [GatewaySocket.reconnectNow] should do. */
enum class ReconnectAction {
    /** Leave the socket alone: it is connected and recently heard from, or its attempt has only just started. */
    None,

    /** Connected, but silent for a while: ping it and replace it only if it stays silent. */
    Probe,

    /** Not connected: drop the backoff wait or the stale attempt and start a fresh one now. */
    Restart,
}

/**
 * The pure rule behind [GatewaySocket.reconnectNow], kept apart so it can be tested.
 *
 * - Not connected and waiting out a backoff: restart at once.
 * - Not connected with an attempt in flight: restart unless that attempt began
 *   under [freshAttemptMs] ago (it was started for the same reason a moment ago).
 * - Connected and heard from in the last [staleAfterMs]: nothing to do.
 * - Connected but silent longer than that: probe; never tear down on silence alone.
 */
object ReconnectPolicy {
    const val STALE_AFTER_MS = 20_000L
    const val FRESH_ATTEMPT_MS = 2_000L

    fun decide(
        state: SocketState,
        inBackoff: Boolean,
        attemptStartedAt: Long,
        lastFrameAt: Long,
        now: Long,
        staleAfterMs: Long = STALE_AFTER_MS,
        freshAttemptMs: Long = FRESH_ATTEMPT_MS,
    ): ReconnectAction = when (state) {
        SocketState.Ready -> if (now - lastFrameAt > staleAfterMs) ReconnectAction.Probe else ReconnectAction.None
        SocketState.Idle -> ReconnectAction.Restart
        SocketState.Connecting, SocketState.Reconnecting, SocketState.Failed -> when {
            inBackoff -> ReconnectAction.Restart
            now - attemptStartedAt < freshAttemptMs -> ReconnectAction.None
            else -> ReconnectAction.Restart
        }
    }

    /** A screen whose load failed while the socket was down reloads when it comes back. */
    fun shouldReloadOnReady(wasReady: Boolean, isReady: Boolean, loadFailed: Boolean): Boolean =
        isReady && !wasReady && loadFailed
}
