package com.ryderdavid.hermes.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The pull-to-refresh spinner must rest fully below the floating header's top-edge fade,
 * not half inside it between the header pills (t_59ae7005).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class, qualifiers = "w400dp-h800dp")
class RefreshIndicatorPlacementTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val refreshing = Load(data = List(30) { "Row $it" }, loading = false, refreshing = true)

    @Composable
    private fun RefreshingList(padding: PaddingValues) {
        LoadContent(refreshing, onRefresh = {}, modifier = Modifier.padding(padding)) { rows ->
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 8.dp).belowHeader()) {
                items(rows.size) { Text(rows[it]) }
            }
        }
    }

    private fun assertRestsBelowFade() {
        composeRule.mainClock.advanceTimeBy(2_000)
        composeRule.waitForIdle()
        val root = composeRule.onNodeWithTag("root").getUnclippedBoundsInRoot()
        val spinner = composeRule.onNodeWithTag(RefreshIndicatorTag, useUnmergedTree = true).getUnclippedBoundsInRoot()
        // The M3 indicator clips to its slot top, so the slot top is the highest it ever draws.
        // No status bar under Robolectric, so the fade ends at headerFadeBottom(0.dp).
        val fadeBottom = root.top + headerFadeBottom(0.dp)
        assertTrue("spinner top ${spinner.top} must rest at or below the fade bottom $fadeBottom", spinner.top >= fadeBottom)
    }

    @Test
    fun topLevelTabSpinnerRestsBelowTheFade() {
        composeRule.setContent {
            MaterialTheme {
                Box(Modifier.size(400.dp, 800.dp).testTag("root")) {
                    HermesScaffold(title = "Chats", topLevel = true) { RefreshingList(it) }
                }
            }
        }
        assertRestsBelowFade()
    }

    @Test
    fun pushedScreenSpinnerRestsBelowTheFade() {
        composeRule.setContent {
            MaterialTheme {
                Box(Modifier.size(400.dp, 800.dp).testTag("root")) {
                    HermesScaffold(title = "Skills", onBack = {}) { RefreshingList(it) }
                }
            }
        }
        assertRestsBelowFade()
    }
}
