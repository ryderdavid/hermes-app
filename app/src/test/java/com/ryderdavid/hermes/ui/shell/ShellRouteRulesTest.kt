package com.ryderdavid.hermes.ui.shell

import com.ryderdavid.hermes.ui.chat.chatListBottomPaddingDp
import com.ryderdavid.hermes.ui.components.headerScrimAlphaStops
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

/** The shell's per-route dock rules and the scrim/padding helpers around them (pure functions). */
class ShellRouteRulesTest {

    @Test fun headerScrimUsesTightConcaveFalloff() {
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
        assertEquals(96f * 0.6f + 16f, scrim.fadeHeightDp, 0.01f)
        assertTrue(scrim.fadeHeightDp < 96f)
        assertEquals(0f, scrim.alphaStops.first().second, 0.001f)
        assertEquals(1f, scrim.alphaStops.last().second, 0.001f)
    }

    @Test fun bottomBubbleScrimFoldsCleanlyAboveAnchoredNavBar() {
        val scrim = bottomBubbleScrimSpec(barAreaDp = 172f, navInsetDp = 24f, solidFloorDp = 104f)
        assertTrue(scrim.fadeHeightDp > 128f)
        assertTrue(scrim.fadeHeightDp < 172f)
        val solidStartDpFromBottom = scrim.fadeHeightDp * (1f - scrim.alphaStops[2].first)
        assertTrue(solidStartDpFromBottom >= 127.9f)
    }

    @Test fun chatListBottomPaddingUsesStandardComposerClearance() {
        assertEquals(88f, chatListBottomPaddingDp(composerAreaDp = 80f), 0.01f)
        assertEquals(8f, chatListBottomPaddingDp(composerAreaDp = 0f), 0.01f)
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
        assertTrue(shouldShowShellComposer(ChatsRoute, ChatsRoute))
        assertTrue(shouldShowShellComposer(project, ProjectsRoute))
        assertFalse(shouldShowShellComposer(chat, ChatsRoute))
        assertFalse(shouldShowShellComposer(ProjectsRoute, ProjectsRoute))
        assertFalse(shouldShowShellComposer(board, ProjectsRoute))
        assertFalse(shouldShowShellComposer(MoreRoute, MoreRoute))

        assertEquals(AdjacentFabKind.NewProject, shouldShowStackedFab(ProjectsRoute))
        assertEquals(AdjacentFabKind.None, shouldShowStackedFab(HomeRoute))
        assertEquals(AdjacentFabKind.None, shouldShowStackedFab(project))
        assertEquals(AdjacentFabKind.None, shouldShowStackedFab(chat))
    }
}
