package com.ryderdavid.hermes.ui.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class M3eChromePolishTest {
    @Test fun attachButtonRotates45DegreesWhenExpanded() {
        assertEquals(0f, attachButtonRotation(expanded = false), 0.001f)
        assertEquals(45f, attachButtonRotation(expanded = true), 0.001f)
    }

    @Test fun composerAttachOptionsIncludePhotosAndFilesWithSubtitles() {
        assertEquals(2, ComposerAttachOptions.size)
        assertEquals("Photos", ComposerAttachOptions[0].title)
        assertTrue(ComposerAttachOptions[0].subtitle.isNotBlank())
        assertEquals("Files", ComposerAttachOptions[1].title)
        assertTrue(ComposerAttachOptions[1].subtitle.isNotBlank())
    }

    @Test fun titlePillChevronRotates180DegreesWhenMenuOpens() {
        assertEquals(0f, titlePillChevronRotation(menuOpen = false), 0.001f)
        assertEquals(180f, titlePillChevronRotation(menuOpen = true), 0.001f)
    }

    @Test fun threadsBadgeCountSumsBranchesWorkersAndKanbanSafely() {
        assertEquals(0, threadsBadgeCount(branchCount = 0, activeWorkerCount = 0, kanbanCount = 0))
        assertEquals(6, threadsBadgeCount(branchCount = 2, activeWorkerCount = 3, kanbanCount = 1))
        assertEquals(2, threadsBadgeCount(branchCount = -1, activeWorkerCount = 2, kanbanCount = -3))
    }

    @Test fun branchFromLastReplyRequiresCapabilityIdleAndFinishedReply() {
        assertTrue(canBranchFromLastReply(canBranch = true, running = false, hasFinishedReply = true))
        assertFalse(canBranchFromLastReply(canBranch = false, running = false, hasFinishedReply = true))
        assertFalse(canBranchFromLastReply(canBranch = true, running = true, hasFinishedReply = true))
        assertFalse(canBranchFromLastReply(canBranch = true, running = false, hasFinishedReply = false))
    }
}
