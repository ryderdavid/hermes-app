package com.ryderdavid.hermes.ui.boards

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The worker thread's header uses the floating header's 52dp pills (unify-frame-and-dock). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class WorkerThreadTopBarTest {
    @get:Rule
    val composeRule = createComposeRule()

    private var backs = 0
    private var stops = 0

    private fun show(running: Boolean = true) {
        composeRule.setContent {
            MaterialTheme {
                WorkerThreadTopBar(
                    title = "Fix the bar",
                    assignee = "default",
                    taskId = "t_1",
                    running = running,
                    stopping = false,
                    onBack = { backs++ },
                    onStop = { stops++ },
                )
            }
        }
    }

    @Test fun backButtonGoesBackAndIsA52dpPill() {
        show()
        composeRule.onNodeWithContentDescription("Back").performClick()
        assertEquals(1, backs)
        val b = composeRule.onNodeWithContentDescription("Back").getBoundsInRoot()
        assertEquals(52f, (b.bottom - b.top).value, 4.5f)
    }

    @Test fun stopButtonAsksToStopWhileRunning() {
        show(running = true)
        composeRule.onNodeWithContentDescription("Stop worker", substring = true, ignoreCase = true).performClick()
        assertEquals(1, stops)
    }
}
