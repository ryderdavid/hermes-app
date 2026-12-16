package com.ryderdavid.hermes.ui.shell

import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.ryderdavid.hermes.ui.navigation.HomeRoute
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Appearance > Show tab labels (hermes-app-1vt): the phone bar drops its labels and shrinks. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class NavBarLabelsTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val names = listOf("Home", "Chats", "Projects", "Artifacts", "More")

    private fun show(labels: Boolean) {
        composeRule.setContent {
            MaterialTheme {
                HermesNavBar(
                    current = HomeRoute,
                    showLabels = labels,
                    icon = { d -> Icon(d.icon, null) },
                    onSelect = {},
                    modifier = Modifier.testTag("navbar"),
                )
            }
        }
    }

    @Test
    fun labelsOffShowsIconsOnlyInA64dpBar() {
        show(labels = false)
        names.forEach { name ->
            composeRule.onAllNodesWithText(name).assertCountEquals(0)
            composeRule.onNodeWithContentDescription(name).assertExists()
        }
        val h = composeRule.onNodeWithTag("navbar").getBoundsInRoot().let { it.bottom - it.top }
        assertEquals(64f, h.value, 0.5f)
    }

    @Test
    fun labelsOnKeepsTheNamesAndThe80dpBar() {
        show(labels = true)
        names.forEach { name ->
            composeRule.onAllNodesWithText(name).assertCountEquals(1)
            composeRule.onNodeWithContentDescription(name).assertExists()
        }
        val h = composeRule.onNodeWithTag("navbar").getBoundsInRoot().let { it.bottom - it.top }
        assertEquals(80f, h.value, 0.5f)
    }
}
