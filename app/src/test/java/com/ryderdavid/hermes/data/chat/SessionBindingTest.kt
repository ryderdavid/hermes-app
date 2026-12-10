package com.ryderdavid.hermes.data.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** hc-ydb: a blank draft is not re-resumed on reconnect (that saved an empty chat); it rebinds on first use. */
class SessionBindingTest {
    @Test fun blankDraftSkipsResumeOnReconnectAndRebindsOnFirstUse() {
        val b = SessionBinding()
        b.created("rt-1", "20261209_224234_4dea73", 0)
        assertNull(b.pendingRebind())
        assertNull(b.onReconnect())
        assertNull(b.runtimeId)
        assertEquals("20261209_224234_4dea73", b.pendingRebind())
        b.resumed("rt-2", "20261209_224234_4dea73", 0, running = false)
        assertNull(b.pendingRebind())
        assertEquals("rt-2", b.runtimeId)
    }

    @Test fun sentDraftResumesOnReconnect() {
        val b = SessionBinding()
        b.created("rt-1", "s1", null)
        b.markUsed()
        assertEquals("s1", b.onReconnect())
        assertEquals("rt-1", b.runtimeId)
    }

    @Test fun reopenedChatWithMessagesResumesOnReconnect() {
        val b = SessionBinding()
        b.resumed("rt-1", "s1", 17, running = false)
        assertEquals("s1", b.onReconnect())
    }

    @Test fun reopenWithoutCountOrWithRunningTurnCountsAsConversation() {
        val noCount = SessionBinding().apply { resumed("rt", "a", null, running = false) }
        assertEquals("a", noCount.onReconnect())
        val running = SessionBinding().apply { resumed("rt", "b", 0, running = true) }
        assertEquals("b", running.onReconnect())
    }

    @Test fun reopenedBlankDraftStaysLazy() {
        val b = SessionBinding().apply { resumed("rt", "c", 0, running = false) }
        assertNull(b.onReconnect())
    }

    @Test fun unboundChatHasNothingToResume() {
        val b = SessionBinding()
        assertNull(b.onReconnect())
        assertNull(b.pendingRebind())
    }

    @Test fun createdWithoutStoredIdUsesRuntimeId() {
        val b = SessionBinding().apply { created("rt-9", null, 0) }
        assertEquals("rt-9", b.storedId)
    }
}
