package com.ryderdavid.hermes.core.network

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Stock Hermes answers 4001 for every refusal; only some of them mean "resume the session". */
class SessionGoneTest {
    @Test fun missingSessionIsGone() = assertTrue(RpcException(4001, "not_found", "not_found").sessionGone)

    @Test fun resumeRequiredIsGone() = assertTrue(RpcException(4001, "permission_denied", "permission_denied").sessionGone)

    @Test fun refusedParameterIsNotGone() = assertFalse(RpcException(4001, "invalid_params", "invalid_params").sessionGone)

    @Test fun fullQueueIsNotGone() = assertFalse(RpcException(4001, "queue_full", "queue_full").sessionGone)

    @Test fun olderGatewayWithoutReasonIsGone() = assertTrue(RpcException(4001, "session not found").sessionGone)
}
