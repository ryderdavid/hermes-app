package com.ryderdavid.hermes.ui.shell

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import com.ryderdavid.hermes.ui.components.BottomFadeTag
import com.ryderdavid.hermes.ui.components.HermesScaffold
import com.ryderdavid.hermes.ui.navigation.ChatRoute
import com.ryderdavid.hermes.ui.navigation.ChatsRoute
import com.ryderdavid.hermes.ui.navigation.HomeRoute
import com.ryderdavid.hermes.ui.navigation.MoreRoute
import com.ryderdavid.hermes.ui.navigation.ProjectBoardRoute
import com.ryderdavid.hermes.ui.navigation.ProjectsRoute
import com.ryderdavid.hermes.ui.navigation.SettingsRoute
import com.ryderdavid.hermes.ui.navigation.TopLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Every screen has exactly one bottom fade, drawn by the shared component (unify-frame-and-dock). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class ShellFrameFadeTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun shell(
        top: NavKey,
        current: TopLevel,
        isBar: Boolean = true,
        showNav: Boolean = true,
        content: @androidx.compose.runtime.Composable () -> Unit = {},
    ) {
        composeRule.setContent {
            MaterialTheme {
                ShellFrame(
                    top = top,
                    current = current,
                    isBar = isBar,
                    showNav = showNav,
                    navBar = { m -> Box(m.fillMaxWidth().height(80.dp).testTag("navbar")) },
                    composer = { Box(Modifier.fillMaxWidth().height(60.dp).testTag("composer")) },
                    onNewProject = {},
                    onContentScroll = {},
                ) { Box(Modifier.fillMaxSize()) { content() } }
            }
        }
    }

    private fun assertOneFadeSpanningTheDock(top: NavKey, current: TopLevel) {
        shell(top, current)
        composeRule.onAllNodesWithTag(BottomFadeTag).assertCountEquals(1)
        val fade = composeRule.onNodeWithTag(BottomFadeTag).getBoundsInRoot()
        val bar = composeRule.onNodeWithTag("navbar").getBoundsInRoot()
        val root = composeRule.onRoot().getBoundsInRoot()
        assertTrue("fade must rise above the tab bar on $top (fade ${fade.top}, bar ${bar.top})", fade.top < bar.top)
        assertEquals("fade must reach the bottom edge on $top", root.bottom.value, fade.bottom.value, 0.5f)
    }

    @Test fun homeHasTheShellFade() = assertOneFadeSpanningTheDock(HomeRoute, HomeRoute)

    @Test fun chatsHasTheShellFade() = assertOneFadeSpanningTheDock(ChatsRoute, ChatsRoute)

    @Test fun projectsHasTheShellFade() = assertOneFadeSpanningTheDock(ProjectsRoute, ProjectsRoute)

    @Test fun moreHasTheShellFade() = assertOneFadeSpanningTheDock(MoreRoute, MoreRoute)

    @Test fun projectBoardHasTheShellFade() =
        assertOneFadeSpanningTheDock(ProjectBoardRoute(projectId = "p", projectName = "p"), ProjectsRoute)

    @Test fun railTabHasAFadeToo() {
        shell(MoreRoute, MoreRoute, isBar = false)
        composeRule.onAllNodesWithTag(BottomFadeTag).assertCountEquals(1)
    }

    @Test fun chatDrawsItsOwnFadeSoTheShellDrawsNone() {
        shell(ChatRoute(sessionId = "s"), ChatsRoute)
        composeRule.onAllNodesWithTag(BottomFadeTag).assertCountEquals(0)
    }

    @Test fun pushedPageGetsExactlyOneFadeFromItsFrame() {
        shell(SettingsRoute, MoreRoute, isBar = false, showNav = false) {
            HermesScaffold(title = "Settings", onBack = {}) { Box(Modifier.fillMaxSize()) }
        }
        composeRule.onAllNodesWithTag(BottomFadeTag).assertCountEquals(1)
        val fade = composeRule.onNodeWithTag(BottomFadeTag).getBoundsInRoot()
        val root = composeRule.onRoot().getBoundsInRoot()
        assertEquals(root.bottom.value, fade.bottom.value, 0.5f)
    }

    @Test fun tabFrameDrawsNoSecondFade() {
        shell(MoreRoute, MoreRoute) {
            HermesScaffold(title = "More", topLevel = true) { Box(Modifier.fillMaxSize()) }
        }
        composeRule.onAllNodesWithTag(BottomFadeTag).assertCountEquals(1)
    }
}
