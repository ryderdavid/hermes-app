package com.ryderdavid.hermes.ui.chat

import com.ryderdavid.hermes.core.model.Role
import com.ryderdavid.hermes.core.model.TranscriptItem
import com.ryderdavid.hermes.data.chat.BranchPin
import com.ryderdavid.hermes.data.chat.PendingBranch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PendingBranchLabelTest {
    private val pin = BranchPin(TranscriptItem.Message("7", Role.Assistant, "a"))

    @Test fun labelsFollowThePendingState() {
        assertNull(pendingBranchLabel(PendingBranch.None))
        assertEquals("Branches when this turn finishes", pendingBranchLabel(PendingBranch.Waiting(pin, 0)))
        assertEquals("Branch refused while busy; trying again", pendingBranchLabel(PendingBranch.Waiting(pin, 1)))
        assertEquals("Branching now", pendingBranchLabel(PendingBranch.Firing(pin, 1, queued = true)))
        // An immediate branch keeps today's spinner only.
        assertNull(pendingBranchLabel(PendingBranch.Firing(pin, 1, queued = false)))
    }
}
