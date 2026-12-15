package com.ryderdavid.hermes.ui.shell

import com.ryderdavid.hermes.ui.chat.chatListBottomPaddingDp
import com.ryderdavid.hermes.ui.components.headerScrimAlphaStops
import com.ryderdavid.hermes.ui.navigation.ArtifactsRoute
import com.ryderdavid.hermes.ui.navigation.ChatRoute
import com.ryderdavid.hermes.ui.navigation.ChatsRoute
import com.ryderdavid.hermes.ui.navigation.HomeRoute
import com.ryderdavid.hermes.ui.navigation.MoreRoute
import com.ryderdavid.hermes.ui.navigation.ProjectBoardRoute
import com.ryderdavid.hermes.ui.navigation.ProjectRoute
import com.ryderdavid.hermes.ui.navigation.ProjectsRoute
import com.ryderdavid.hermes.ui.navigation.SettingsRoute
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BubbleBarDockTest {

    @Test fun bubbleBarOmitsTextLabelsAndDoesNotCollapseOnScroll() {
        val spec = bubbleBarLayoutSpec(hasAdjacentFab = false)
        assertFalse("Bubble bar must be icon-only with no text labels", spec.showLabels)
        assertFalse("Bubble bar must not collapse on scroll", spec.collapsesOnScroll)
        assertEquals(58, spec.barHeightDp)
        assertFalse(spec.fabStackedAboveBar)
        assertFalse(spec.fabBesideBar)
    }

    @Test fun bubbleBarStacksFabAboveBarNeverBeside() {
        val spec = bubbleBarLayoutSpec(hasAdjacentFab = true)
        assertFalse(spec.showLabels)
        assertFalse("FAB must never sit beside the bubble bar", spec.fabBesideBar)
        assertTrue("Applicable FAB must stack above the bubble bar", spec.fabStackedAboveBar)
        assertEquals(58, spec.fabSizeDp)
        assertEquals(12, spec.dockGapDp)
    }

    @Test fun headerScrimUsesTightConcaveFalloffMatchingBottomSoftEdge() {
        val statusTop = 32f
        val fade = 8f + 52f * 0.85f
        val total = statusTop + fade
        val darkStops = headerScrimAlphaStops(solidDp = statusTop, fadeDp = fade, isDark = true)
        assertEquals(4, darkStops.size)
        assertEquals(0f, darkStops[0].first, 0.0001f)
        assertEquals(1f, darkStops[0].second, 0.0001f)
        // Solid only behind the status bar; dissolves behind the header pills without bleeding onto cards below
        assertEquals(statusTop / total, darkStops[1].first, 0.001f)
        assertEquals(1f, darkStops[1].second, 0.0001f)
        assertEquals(0.22f, darkStops[2].second, 0.001f)
        assertEquals(1f, darkStops[3].first, 0.0001f)
        assertEquals(0f, darkStops[3].second, 0.0001f)

        val lightStops = headerScrimAlphaStops(solidDp = statusTop, fadeDp = fade, isDark = false)
        assertEquals(0.38f, lightStops[2].second, 0.001f)
    }

    @Test fun bottomBubbleScrimAllowsScrollUnderBarBeforeFadingOut() {
        val scrim = bottomBubbleScrimSpec(barAreaDp = 96f, navInsetDp = 24f)
        // Matches ChatScreen: fadeHeight = barArea * 0.6 + 16dp (73.6dp < 96dp), so cards pass under the bar first
        assertEquals(96f * 0.6f + 16f, scrim.fadeHeightDp, 0.01f)
        assertTrue("Fade height must be shorter than full bar area so content scrolls under the bubble", scrim.fadeHeightDp < 96f)
        assertEquals(0f, scrim.alphaStops.first().second, 0.001f)
        assertEquals(1f, scrim.alphaStops.last().second, 0.001f)
    }

    @Test fun bottomBubbleScrimFoldsCleanlyAboveAnchoredNavBar() {
        val scrim = bottomBubbleScrimSpec(barAreaDp = 172f, navInsetDp = 24f, solidFloorDp = 104f)
        assertTrue("Scrim must cover the nav bar and composer gap", scrim.fadeHeightDp > 128f)
        assertTrue("Scrim must remain shorter than full dock so cards fold under composer", scrim.fadeHeightDp < 172f)
        val solidStartDpFromBottom = scrim.fadeHeightDp * (1f - scrim.alphaStops[2].first)
        assertTrue("Scrim must be solid across nav bar + composer bottom edge", solidStartDpFromBottom >= 127.9f)
    }

    @Test fun adjacentFabMatchesEachTopLevelTab() {
        assertEquals(AdjacentFabKind.NewChat, adjacentFabKind(HomeRoute))
        assertEquals(AdjacentFabKind.NewChat, adjacentFabKind(ChatsRoute))
        assertEquals(AdjacentFabKind.NewProject, adjacentFabKind(ProjectsRoute))
        assertEquals(AdjacentFabKind.None, adjacentFabKind(ArtifactsRoute))
        assertEquals(AdjacentFabKind.None, adjacentFabKind(MoreRoute))
    }

    @Test fun chatListBottomPaddingUsesStandardComposerClearance() {
        assertEquals(88f, chatListBottomPaddingDp(composerAreaDp = 80f), 0.01f)
        assertEquals(8f, chatListBottomPaddingDp(composerAreaDp = 0f), 0.01f)
    }

    @Test fun composeFabStateTracksOpenDraftAndAttachmentTransitions() {
        assertEquals(ComposeFabState.ClosedEmpty, composeFabState(open = false, draft = ""))
        assertEquals(ComposeFabState.ClosedEmpty, composeFabState(open = false, draft = "   "))
        assertEquals(ComposeFabState.OpenEmpty, composeFabState(open = true, draft = ""))
        assertEquals(ComposeFabState.OpenWithDraft, composeFabState(open = true, draft = "Hello Hermes"))
        assertEquals(ComposeFabState.ClosedWithDraft, composeFabState(open = false, draft = "Hello Hermes"))
        assertEquals(ComposeFabState.OpenWithDraft, composeFabState(open = true, draft = "", hasAttachments = true))
        assertEquals(ComposeFabState.ClosedWithDraft, composeFabState(open = false, draft = "", hasAttachments = true))
    }

    @Test fun kickoffsPreserveModelAndAttachmentsAndConsumeOnce() {
        val model = com.ryderdavid.hermes.core.model.ModelOption(
            provider = "google",
            id = "gemini-2.5-pro",
            label = "Gemini 2.5 Pro",
        )
        val attachment = com.ryderdavid.hermes.data.chat.Attachment(
            name = "photo.jpg",
            mimeType = "image/jpeg",
            dataUrl = "data:image/jpeg;base64,AAAA",
            previewUri = "content://media/1",
        )
        val token = com.ryderdavid.hermes.data.extensions.Kickoffs.put(
            prompt = "Describe this image",
            model = model,
            attachments = listOf(attachment),
        )
        val taken = com.ryderdavid.hermes.data.extensions.Kickoffs.take(token)
        assertEquals("Describe this image", taken?.prompt)
        assertEquals(model, taken?.model)
        assertEquals(listOf(attachment), taken?.attachments)
        assertEquals(null, com.ryderdavid.hermes.data.extensions.Kickoffs.take(token))
    }

    @Test fun bottomNavStaysVisibleOnProjectBoardAndChatPages() {
        assertTrue(shouldShowBottomNav(HomeRoute, compact = true))
        assertTrue(shouldShowBottomNav(ProjectRoute(id = "p1", name = "hermes-app"), compact = true))
        assertTrue(shouldShowBottomNav(ProjectBoardRoute(projectId = "p1", projectName = "hermes-app"), compact = true))
        assertTrue(shouldShowBottomNav(ChatRoute(sessionId = "s1"), compact = true))
        assertFalse(shouldShowBottomNav(SettingsRoute, compact = true))
        assertTrue(shouldShowBottomNav(SettingsRoute, compact = false))
    }

    @Test fun bottomNavHidesForImeOnComposerRoutes() {
        val chat = ChatRoute(sessionId = "s1")
        val project = ProjectRoute(id = "p1", name = "hermes-app")
        assertTrue(shouldHideBottomNavForIme(chat, imeVisible = true))
        assertFalse(shouldHideBottomNavForIme(chat, imeVisible = false))
        assertTrue(shouldHideBottomNavForIme(project, imeVisible = true))
        assertTrue(shouldHideBottomNavForIme(HomeRoute, imeVisible = true))
        assertFalse(shouldHideBottomNavForIme(ProjectsRoute, imeVisible = true))
    }

    @Test fun shellComposerAndStackedFabMatchEachRoute() {
        val chat = ChatRoute(sessionId = "s1")
        val project = ProjectRoute(id = "p1", name = "hermes-app")
        val board = ProjectBoardRoute(projectId = "p1", projectName = "hermes-app")
        assertFalse(shouldShowShellComposer(HomeRoute, HomeRoute)) // Home has its own composer (d41fb11)
        assertTrue(shouldShowShellComposer(ChatsRoute, ChatsRoute))
        assertTrue(shouldShowShellComposer(project, ProjectsRoute))
        assertFalse(shouldShowShellComposer(chat, ChatsRoute))
        assertFalse(shouldShowShellComposer(ProjectsRoute, ProjectsRoute))
        assertFalse(shouldShowShellComposer(board, ProjectsRoute))
        assertFalse(shouldShowShellComposer(MoreRoute, MoreRoute))

        assertEquals(AdjacentFabKind.NewProject, shouldShowStackedFab(ProjectsRoute, ProjectsRoute))
        assertEquals(AdjacentFabKind.None, shouldShowStackedFab(HomeRoute, HomeRoute))
        assertEquals(AdjacentFabKind.None, shouldShowStackedFab(project, ProjectsRoute))
        assertEquals(AdjacentFabKind.None, shouldShowStackedFab(chat, ChatsRoute))
    }
}
