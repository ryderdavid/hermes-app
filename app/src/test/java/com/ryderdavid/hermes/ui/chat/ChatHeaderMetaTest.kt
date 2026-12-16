package com.ryderdavid.hermes.ui.chat

import com.ryderdavid.hermes.data.workspace.ProjectLookup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChatHeaderMetaTest {
    @Test fun atRestShowsOnlyFolderAndBranch() {
        val m = chatHeaderMeta(null, folder = "hermes-app", branch = MetaSegment.Branch("fix/title-pill", worktree = true))
        assertEquals(listOf(MetaSegment.Folder("hermes-app"), MetaSegment.Branch("fix/title-pill", worktree = true)), m)
    }

    @Test fun noModelContextOrWorkingSegmentsAnyMore() {
        val m = chatHeaderMeta(null, folder = "hermes-app", branch = null)
        assertEquals(listOf(MetaSegment.Folder("hermes-app")), m)
    }

    @Test fun connectionWordComesFirstThenTheFolder() {
        val m = chatHeaderMeta(ConnectionWord.Reconnecting, folder = "hermes-app", branch = MetaSegment.Branch("main", false))
        assertEquals(listOf(MetaSegment.Connection(ConnectionWord.Reconnecting), MetaSegment.Folder("hermes-app")), m)
    }

    @Test fun chatsOutsideAProjectSkipTheFolder() {
        assertEquals(emptyList<MetaSegment>(), chatHeaderMeta(null, folder = null, branch = null))
    }

    @Test fun finishedLookupWithoutAProjectSaysNoProject() {
        assertEquals(listOf(MetaSegment.NoProject), chatHeaderMeta(null, folder = null, branch = null, noProject = true))
    }

    @Test fun connectionWordHidesNoProject() {
        assertEquals(
            listOf(MetaSegment.Connection(ConnectionWord.Reconnecting)),
            chatHeaderMeta(ConnectionWord.Reconnecting, folder = null, branch = null, noProject = true),
        )
    }

    @Test fun noProjectOnlyOnceTheLookupFoundNone() {
        assertEquals(false, showsNoProject(sessionId = "s", lookup = ProjectLookup.Pending))
        assertEquals(false, showsNoProject(sessionId = "s", lookup = ProjectLookup.Unknown))
        assertEquals(false, showsNoProject(sessionId = null, lookup = ProjectLookup.None))
        assertEquals(false, showsNoProject(sessionId = "s", lookup = ProjectLookup.Found("p", "/x")))
        assertEquals(true, showsNoProject(sessionId = "s", lookup = ProjectLookup.None))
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
        // No composer: the popup's window height (visible frame height) less Material's margin.
        assertEquals(2258 - 260 - 126, menuMaxHeightPx(2258, 260, 126))
        assertEquals(160, menuMaxHeightPx(400, 260, 126))
    }

    @Test fun menuMaxHeightStopsAboveTheComposer() {
        // Composer pill top at 1300, 21px gap: the menu ends at 1279.
        assertEquals(1300 - 21 - 260, menuMaxHeightPx(1574, 260, 126, floorPx = 1300, floorGapPx = 21))
        // A composer lower than the window margin does not loosen the cap.
        assertEquals(1574 - 126 - 260, menuMaxHeightPx(1574, 260, 126, floorPx = 1570, floorGapPx = 21))
        // No room left still leaves a scrollable minimum.
        assertEquals(160, menuMaxHeightPx(1574, 260, 126, floorPx = 300, floorGapPx = 21))
    }

    @Test fun folderLabelIsTheLastPathSegment() {
        assertEquals("hermes-compose", folderLabel("/Users/ryder/Code/hermes-compose/"))
        assertEquals("proj", folderLabel("C:\\work\\proj"))
        assertEquals(null, folderLabel(""))
    }
}
