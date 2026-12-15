package com.ryderdavid.hermes.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A pushed screen (Project page) sits under the shell's floating dock (composer + nav row).
 * Its snackbar must rise above that dock, not hide beneath it (hermes-app-99g).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class, qualifiers = "w400dp-h800dp")
class ScaffoldSnackbarInsetTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun pushedScaffoldSnackbarClearsTheShellDock() {
        val dock = 180.dp
        val host = SnackbarHostState()
        composeRule.setContent {
            MaterialTheme {
                Box(Modifier.size(400.dp, 800.dp).testTag("root")) {
                    CompositionLocalProvider(LocalBottomBarInset provides dock) {
                        val scope = rememberCoroutineScope()
                        HermesScaffold(
                            title = "hermes-app",
                            subtitle = "Project",
                            onBack = {},
                            collapsible = false,
                            snackbarHostState = host,
                        ) {
                            Box(Modifier.fillMaxSize()) {
                                Text(
                                    "Hand to a worker",
                                    Modifier.testTag("hand"),
                                )
                            }
                        }
                        // The real button lives in the work list; this stands in for its onClick.
                        androidx.compose.material3.TextButton(
                            onClick = { scope.launch { host.showSnackbar("Queued hermes-app-1 on hermes-android") } },
                            modifier = Modifier.testTag("trigger"),
                        ) { Text("go") }
                    }
                }
            }
        }
        composeRule.onNodeWithTag("trigger").performClick()
        composeRule.waitForIdle()

        val root = composeRule.onNodeWithTag("root").getUnclippedBoundsInRoot()
        val bar = composeRule.onNodeWithText("Queued hermes-app-1 on hermes-android").getUnclippedBoundsInRoot()
        val dockTop = root.bottom - dock
        assertTrue("snackbar bottom ${bar.bottom} must sit above the dock top $dockTop", bar.bottom <= dockTop)
    }
}
