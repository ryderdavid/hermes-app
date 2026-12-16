package com.ryderdavid.hermes.ui.shell

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.input.TextFieldValue
import androidx.navigation3.runtime.NavKey
import com.ryderdavid.hermes.data.extensions.Kickoffs
import com.ryderdavid.hermes.ui.home.VisualModePrompt
import com.ryderdavid.hermes.ui.navigation.ChatRoute
import com.ryderdavid.hermes.ui.navigation.ChatsRoute
import com.ryderdavid.hermes.ui.navigation.HomeRoute
import com.ryderdavid.hermes.ui.navigation.ProjectRoute
import com.ryderdavid.hermes.ui.navigation.ProjectsRoute
import com.ryderdavid.hermes.ui.navigation.TopLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Home's chat box, hosted by the shell (unify-frame-and-dock, Option A). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class ShellComposerTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val home = shellComposerConfig(HomeRoute, HomeRoute)!!
    private val started = mutableListOf<ChatRoute>()

    private fun showHome(state: ShellComposerState, hasStarters: Boolean = true) {
        composeRule.setContent {
            MaterialTheme {
                ShellComposerBox(
                    config = home,
                    state = state,
                    onStartChat = { started += it },
                    onPickImages = {},
                    onPickFiles = {},
                    onOpenModels = {},
                    hasStarters = hasStarters,
                    modifier = Modifier.testTag("box"),
                )
            }
        }
    }

    @Test fun homeHasTheShellChatBoxWithHomesPlaceholder() {
        assertTrue(shouldShowShellComposer(HomeRoute, HomeRoute))
        assertEquals("home", home.key)
        assertEquals(HomeComposerPlaceholder, home.placeholder)
        assertTrue(home.launcher && home.visualModeToggle && home.starters)
        assertEquals("chats", shellComposerConfig(ChatsRoute, ChatsRoute)?.key)
        assertEquals("project:p1", shellComposerConfig(ProjectRoute(id = "p1", name = "p"), ProjectsRoute)?.key)
        assertNull(shellComposerConfig(ProjectsRoute, ProjectsRoute))
    }

    @Test fun tappingTheFoldedBoxUnfoldsIt() {
        val state = ShellComposerState()
        showHome(state)
        assertTrue(state.folded)
        composeRule.onNodeWithTag("box").performClick()
        composeRule.waitForIdle()
        assertFalse(state.folded)
    }

    @Test fun sendStartsANewChatWithTheTextInVisualMode() {
        val state = ShellComposerState()
        state.folded = false
        showHome(state)
        composeRule.onNodeWithText(HomeComposerPlaceholder).performTextInput("Plan my week")
        composeRule.onNodeWithContentDescription("Send").performClick()
        composeRule.waitForIdle()
        assertEquals(1, started.size)
        val kickoff = Kickoffs.take(started.single().kickoff!!)
        assertNotNull(kickoff)
        assertEquals(VisualModePrompt.apply("Plan my week", true), kickoff!!.prompt)
        assertEquals("", state.draft.text)
        assertTrue(state.folded)
    }

    @Test fun visualModeOffSendsThePlainText() {
        val state = ShellComposerState()
        state.visualMode = false
        state.draft = TextFieldValue("Plain")
        val route = shellComposerSend(home, state, autopilotAvailable = false)
        assertEquals("Plain", Kickoffs.take(route!!.kickoff!!)!!.prompt)
    }

    @Test fun startersButtonAsksForTheStartersSheet() {
        val state = ShellComposerState()
        state.folded = false
        showHome(state)
        composeRule.onNodeWithContentDescription("Starters").performClick()
        composeRule.waitForIdle()
        assertTrue(state.startersRequested)
    }

    @Test fun aChatsDraftDoesNotAppearOnHomeOrAProjectPage() {
        val states = ShellComposerStates { null }
        var route: Pair<NavKey, TopLevel> by mutableStateOf(ChatsRoute to ChatsRoute)
        composeRule.setContent {
            MaterialTheme {
                val config = shellComposerConfig(route.first, route.second)!!
                val state = remember(config.key) { states.forKey(config.key) }
                ShellComposerBox(
                    config = config,
                    state = state,
                    onStartChat = {},
                    onPickImages = {},
                    onPickFiles = {},
                    onOpenModels = {},
                )
            }
        }
        states.forKey("chats").folded = false
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Message Hermes").performTextInput("chats only")
        composeRule.onNodeWithText("chats only").assertExists()

        route = HomeRoute to HomeRoute
        composeRule.waitForIdle()
        composeRule.onNodeWithText("chats only").assertDoesNotExist()

        route = ProjectRoute(id = "p1", name = "p") to ProjectsRoute
        composeRule.waitForIdle()
        composeRule.onNodeWithText("chats only").assertDoesNotExist()

        route = ChatsRoute to ChatsRoute
        composeRule.waitForIdle()
        composeRule.onNodeWithText("chats only").assertExists()
    }
}
