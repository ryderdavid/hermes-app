package com.ryderdavid.hermes.ui.shell

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import com.ryderdavid.hermes.ui.components.HermesExtendedFab
import com.ryderdavid.hermes.ui.components.HermesScaffold
import com.ryderdavid.hermes.ui.components.ListEndGap
import com.ryderdavid.hermes.ui.components.belowHeader
import com.ryderdavid.hermes.ui.navigation.MoreRoute
import com.ryderdavid.hermes.ui.navigation.ProjectBoardRoute
import com.ryderdavid.hermes.ui.navigation.ProjectRoute
import com.ryderdavid.hermes.ui.navigation.ProjectsRoute
import com.ryderdavid.hermes.ui.navigation.SettingsRoute
import com.ryderdavid.hermes.ui.navigation.SkillsRoute
import com.ryderdavid.hermes.ui.navigation.TopLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** List content ends clear of the bottom chrome by measured size (unify-frame-and-dock). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class FramePaddingTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val items = 40

    @Composable
    private fun TestList() {
        LazyColumn(
            Modifier.fillMaxSize().testTag("list"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp).belowHeader(),
        ) {
            items(items) { i -> Text("Row $i", Modifier.fillMaxWidth().height(56.dp).testTag("row$i")) }
        }
    }

    private fun shell(top: NavKey, current: TopLevel, composerHeight: Dp = 60.dp, isBar: Boolean = true, content: @Composable () -> Unit) {
        composeRule.setContent {
            MaterialTheme {
                ShellFrame(
                    top = top,
                    current = current,
                    isBar = isBar,
                    showNav = isBar,
                    navBar = { m -> Box(m.fillMaxWidth().height(80.dp).testTag("navbar")) },
                    composer = { Box(Modifier.fillMaxWidth().height(composerHeight).testTag("composer")) },
                    onNewProject = {},
                    onContentScroll = {},
                ) { content() }
            }
        }
    }

    private fun lastRowBottom(): Float {
        composeRule.onNodeWithTag("list").performScrollToIndex(items - 1)
        composeRule.waitForIdle()
        return composeRule.onNodeWithTag("row${items - 1}").getBoundsInRoot().bottom.value
    }

    @Test fun lastItemOnATabEndsAboveTheDock() {
        shell(MoreRoute, MoreRoute) { HermesScaffold(title = "More", topLevel = true) { TestList() } }
        val bottom = lastRowBottom()
        val bar = composeRule.onNodeWithTag("navbar").getBoundsInRoot().top.value
        assertEquals(bar - ListEndGap.value, bottom, 0.5f)
    }

    @Test fun lastItemOnTheProjectPageEndsAboveTheUnfoldedChatBox() {
        shell(ProjectRoute(id = "p", name = "p"), ProjectsRoute, composerHeight = 180.dp) {
            HermesScaffold(title = "p", onBack = {}, collapsible = false) { TestList() }
        }
        val bottom = lastRowBottom()
        val box = composeRule.onNodeWithTag("composer").getBoundsInRoot().top.value
        assertTrue("last row ($bottom) must end above the chat box ($box)", bottom <= box)
    }

    @Test fun lastItemOnTheProjectBoardEndsAboveTheTabBar() {
        shell(ProjectBoardRoute(projectId = "p", projectName = "p"), ProjectsRoute) {
            HermesScaffold(title = "Board", onBack = {}, collapsible = false) { TestList() }
        }
        val bottom = lastRowBottom()
        val bar = composeRule.onNodeWithTag("navbar").getBoundsInRoot().top.value
        assertEquals(bar - ListEndGap.value, bottom, 0.5f)
    }

    @Test fun lastItemIsNotCoveredByTheActionButton() {
        shell(SettingsRoute, MoreRoute, isBar = false) {
            HermesScaffold(
                title = "Cron",
                onBack = {},
                floatingActionButton = { HermesExtendedFab("New job", Icons.Rounded.Add, onClick = {}) },
            ) { TestList() }
        }
        val bottom = lastRowBottom()
        val fab = composeRule.onNodeWithContentDescription("New job").getBoundsInRoot().top.value
        assertTrue("last row ($bottom) must end above the button ($fab)", bottom <= fab)
    }

    @Test fun twoPlainListsEndWithTheSameGap() {
        var which by mutableIntStateOf(0)
        shell(SettingsRoute, MoreRoute, isBar = false) {
            when (which) {
                0 -> HermesScaffold(title = "Settings", onBack = {}) { TestList() }
                else -> HermesScaffold(title = "Skills", onBack = {}, collapsible = false) { TestList() }
            }
        }
        val root = composeRule.onRoot().getBoundsInRoot().bottom.value
        val gapA = root - lastRowBottom()
        which = 1
        composeRule.waitForIdle()
        val gapB = root - lastRowBottom()
        assertEquals(gapA, gapB, 0.5f)
        assertEquals(ListEndGap.value, gapA, 0.5f)
    }
}
