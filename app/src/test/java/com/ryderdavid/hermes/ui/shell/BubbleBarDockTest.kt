package com.ryderdavid.hermes.ui.shell

import com.ryderdavid.hermes.ui.chat.chatListBottomPaddingDp
import com.ryderdavid.hermes.ui.components.headerScrimAlphaStops
import com.ryderdavid.hermes.ui.navigation.ChatsRoute
import com.ryderdavid.hermes.ui.navigation.HomeRoute
import com.ryderdavid.hermes.ui.navigation.MoreRoute
import com.ryderdavid.hermes.ui.navigation.ProjectsRoute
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

    @Test fun bubbleBarDocksFabBesideBarNeverAbove() {
        val spec = bubbleBarLayoutSpec(hasAdjacentFab = true)
        assertFalse(spec.showLabels)
        assertTrue("FAB must sit beside the bubble bar", spec.fabBesideBar)
        assertFalse("FAB must never stack above the bubble bar", spec.fabStackedAboveBar)
        assertEquals(58, spec.fabSizeDp)
        assertEquals(12, spec.dockGapDp)
    }

    @Test fun headerScrimUsesTightConcaveFalloffMatchingBottomSoftEdge() {
        val darkStops = headerScrimAlphaStops(solidDp = 84f, fadeDp = 10f, isDark = true)
        assertEquals(4, darkStops.size)
        assertEquals(0f, darkStops[0].first, 0.0001f)
        assertEquals(1f, darkStops[0].second, 0.0001f)
        // Solid through the header pill edge (~89.4% of 94dp)
        assertEquals(84f / 94f, darkStops[1].first, 0.001f)
        assertEquals(1f, darkStops[1].second, 0.0001f)
        // Concave midpoint in dark mode is 0.22f
        assertEquals(0.22f, darkStops[2].second, 0.001f)
        assertEquals(1f, darkStops[3].first, 0.0001f)
        assertEquals(0f, darkStops[3].second, 0.0001f)

        val lightStops = headerScrimAlphaStops(solidDp = 84f, fadeDp = 10f, isDark = false)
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

    @Test fun adjacentNewChatFabShowsOnHomeAndChatsOnly() {
        assertTrue(shouldShowAdjacentNewChatFab(HomeRoute))
        assertTrue(shouldShowAdjacentNewChatFab(ChatsRoute))
        assertFalse(shouldShowAdjacentNewChatFab(ProjectsRoute))
        assertFalse(shouldShowAdjacentNewChatFab(MoreRoute))
    }

    @Test fun chatListBottomPaddingClearsComposerAndActionRow() {
        // At end of chat, add 40dp clearance above the measured composer area so message action icons are never blocked
        assertEquals(120f, chatListBottomPaddingDp(composerAreaDp = 80f), 0.01f)
        assertEquals(40f, chatListBottomPaddingDp(composerAreaDp = 0f), 0.01f)
    }
}
