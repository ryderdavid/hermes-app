package com.ryderdavid.hermes.data.chat

import com.ryderdavid.hermes.core.model.Role
import com.ryderdavid.hermes.core.model.TranscriptItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PendingBranchTest {
    private val reply = TranscriptItem.Message("m-41", Role.Assistant, "first answer")
    private val pin = BranchPin(reply)

    @Test
    fun anIdleChatBranchesAtOnce() {
        val t = PendingBranch.None.request(pin, busy = false)
        assertEquals(pin, t.fire)
        assertTrue(t.state is PendingBranch.Firing)
        assertEquals(false, (t.state as PendingBranch.Firing).queued)
    }

    @Test
    fun aBusyChatWaitsThenFiresOnIdleWithThePinnedReply() {
        val queued = PendingBranch.None.request(pin, busy = true)
        assertNull(queued.fire)
        assertEquals(PendingBranch.Waiting(pin, attempts = 0), queued.state)
        assertEquals(pin, queued.state.pending)

        val fired = queued.state.idle()
        assertEquals(pin, fired.fire)
        assertEquals(reply.key, fired.fire!!.item.key)
        assertEquals(PendingBranch.Firing(pin, attempts = 1, queued = true), fired.state)

        val done = fired.state.succeeded()
        assertEquals(PendingBranch.None, done.state)
        assertNull(done.error)
    }

    @Test
    fun idleWithNothingPendingDoesNothing() {
        val t = PendingBranch.None.idle()
        assertEquals(PendingBranch.None, t.state)
        assertNull(t.fire)
    }

    @Test
    fun cancellingAWaitingBranchSendsNothing() {
        val queued = PendingBranch.None.request(pin, busy = true).state
        val cancelled = queued.cancel()
        assertEquals(PendingBranch.None, cancelled.state)
        assertNull(cancelled.state.idle().fire)
    }

    @Test
    fun aRefusedQueuedBranchRetriesOnceThenShowsTheError() {
        val fired = PendingBranch.None.request(pin, busy = true).state.idle().state
        val refused = fired.refused("Session is busy")
        assertNull(refused.error)
        assertEquals(PendingBranch.Waiting(pin, attempts = 1), refused.state)
        assertTrue((refused.state as PendingBranch.Waiting).retrying)

        val retried = refused.state.idle()
        assertEquals(pin, retried.fire)
        val failed = retried.state.refused("Session is busy")
        assertEquals(PendingBranch.None, failed.state)
        assertEquals("Session is busy", failed.error)
    }

    @Test
    fun aRefusedRetryThatSucceedsClears() {
        val retried = PendingBranch.None.request(pin, busy = true).state.idle().state.refused("busy").state.idle().state
        assertEquals(PendingBranch.None, retried.succeeded().state)
    }

    @Test
    fun anImmediateBranchThatFailsShowsTheErrorWithoutRetry() {
        val fired = PendingBranch.None.request(pin, busy = false).state
        val failed = fired.refused("Nope")
        assertEquals(PendingBranch.None, failed.state)
        assertEquals("Nope", failed.error)
    }

    @Test
    fun aSecondRequestWhileOneIsPendingIsIgnored() {
        val queued = PendingBranch.None.request(pin, busy = true).state
        val other = BranchPin(TranscriptItem.Message("m-42", Role.Assistant, "x"))
        val t = queued.request(other, busy = false)
        assertEquals(queued, t.state)
        assertNull(t.fire)
    }

    @Test
    fun aPinFollowsItsReplyWhenHistoryReKeysIt() {
        val live = TranscriptItem.Message("live-a", Role.Assistant, "ALPHA")
        val reloaded = listOf(
            TranscriptItem.Message("m-40", Role.User, "q"),
            TranscriptItem.Message("m-41", Role.Assistant, "ALPHA"),
            TranscriptItem.Message("m-42", Role.User, "q2"),
            TranscriptItem.Message("m-43", Role.Assistant, "GAMMA"),
        )
        assertEquals("m-41", pinnedReply(reloaded, live)?.key)
        assertEquals("m-43", pinnedReply(reloaded, reloaded[3])?.key)
        assertNull(pinnedReply(reloaded, TranscriptItem.Message("live-x", Role.Assistant, "gone")))
        assertNull(pinnedReply(reloaded, null))
        // Re-keyed, the pinned branch cuts at the stored row.
        assertEquals(BranchCutoff.Through(41), branchCutoff(reloaded, pinnedReply(reloaded, live), pinned = true))
    }

    @Test
    fun storedRowIdsComeFromHistoryKeys() {
        // HistoryMapper keys stored messages "m-<id>"; a live reply has no row yet.
        assertEquals(41L, storedRowId("m-41"))
        assertEquals(41L, storedRowId("41"))
        assertNull(storedRowId("m-0"))
        assertNull(storedRowId("live-1"))
        assertNull(storedRowId("m-row3"))
    }

    @Test
    fun aQueuedBranchCutsThroughThePinnedReplyNotTheWholeChat() {
        val items = listOf(
            TranscriptItem.Message("m-40", Role.User, "q"),
            reply,
            TranscriptItem.Message("live-1", Role.User, "q2"),
            TranscriptItem.Message("live-2", Role.Assistant, "streaming", streaming = true),
        )
        // Today's rule: the last finished reply branches the whole chat.
        assertEquals(BranchCutoff.Whole, branchCutoff(items, reply))
        // A pinned reply always cuts at its own row, since newer replies arrive before it fires.
        assertEquals(BranchCutoff.Through(41), branchCutoff(items, reply, pinned = true))
        val live = TranscriptItem.Message("live-0", Role.Assistant, "streamed earlier")
        assertEquals(BranchCutoff.NeedsRefresh, branchCutoff(items + live, live, pinned = true))
    }
}
