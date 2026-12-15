package com.ryderdavid.hermes.ui.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChatHeaderMetaTest {
    @Test fun atRestShowsFolderBranchAndBeads() {
        val m = chatHeaderMeta(null, folder = "hermes-app", branch = MetaSegment.Branch("fix/title-pill", worktree = true), beads = listOf("hermes-app-9yb"))
        assertEquals(
            listOf(MetaSegment.Folder("hermes-app"), MetaSegment.Branch("fix/title-pill", worktree = true), MetaSegment.Beads(listOf("hermes-app-9yb"))),
            m,
        )
    }

    @Test fun noModelContextOrWorkingSegmentsAnyMore() {
        val m = chatHeaderMeta(null, folder = "hermes-app", branch = null, beads = emptyList())
        assertEquals(listOf(MetaSegment.Folder("hermes-app")), m)
    }

    @Test fun connectionWordComesFirstThenTheFolder() {
        val m = chatHeaderMeta(ConnectionWord.Reconnecting, folder = "hermes-app", branch = MetaSegment.Branch("main", false), beads = listOf("x-1"))
        assertEquals(listOf(MetaSegment.Connection(ConnectionWord.Reconnecting), MetaSegment.Folder("hermes-app")), m)
    }

    @Test fun chatsOutsideAProjectSkipTheFolder() {
        assertEquals(emptyList<MetaSegment>(), chatHeaderMeta(null, folder = null, branch = null, beads = emptyList()))
    }

    @Test fun beadsLabelShowsFirstShortIdAndTheRestAsACount() {
        assertEquals("9yb", MetaSegment.Beads(listOf("hermes-app-9yb")).label)
        assertEquals("9yb +2", MetaSegment.Beads(listOf("hermes-app-9yb", "a-1", "b-2")).label)
    }

    @Test fun folderAndBranchShareTightRoom() {
        assertEquals(75 to 120, shareMetaRoom(room = 300, folderNatural = 75, branchNatural = 120, minFolder = 48))
        assertEquals(48 to 71, shareMetaRoom(room = 119, folderNatural = 75, branchNatural = 120, minFolder = 48))
        assertEquals(60 to 0, shareMetaRoom(room = 60, folderNatural = 75, branchNatural = 0, minFolder = 48))
        assertEquals(0 to 50, shareMetaRoom(room = 50, folderNatural = 0, branchNatural = 120, minFolder = 48))
    }

    @Test fun contextRingTiers() {
        assertEquals(RingTier.Primary, contextRingTier(66))
        assertEquals(RingTier.Primary, contextRingTier(26))
        assertEquals(RingTier.Warning, contextRingTier(25))
        assertEquals(RingTier.Warning, contextRingTier(11))
        assertEquals(RingTier.Error, contextRingTier(10))
        assertEquals(RingTier.Error, contextRingTier(0))
    }

    @Test fun contextPercentLeft() {
        assertEquals(66, contextPercentLeft(68_000, 200_000))
        assertNull(contextPercentLeft(null, 200_000))
        assertNull(contextPercentLeft(1, 0))
        assertEquals(0, contextPercentLeft(300, 200))
    }

    @Test fun pillTapWithKeyboardUpHidesItFirst() {
        assertEquals(TitlePillTap.HideKeyboardThenOpen, titlePillTap(menuOpen = false, imeVisible = true))
        assertEquals(TitlePillTap.Open, titlePillTap(menuOpen = false, imeVisible = false))
        assertEquals(TitlePillTap.Close, titlePillTap(menuOpen = true, imeVisible = true))
    }

    @Test fun menuMaxHeightIsTheRoomBelowTheAnchor() {
        assertEquals(2340 - 260 - 126, menuMaxHeightPx(2340, 260, 126))
        assertEquals(160, menuMaxHeightPx(400, 260, 126))
    }

    @Test fun folderLabelIsTheLastPathSegment() {
        assertEquals("hermes-compose", folderLabel("/Users/ryder/Code/hermes-compose/"))
        assertEquals("proj", folderLabel("C:\\work\\proj"))
        assertEquals(null, folderLabel(""))
    }
}
