package com.ryderdavid.hermes.ui.chat

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.ryderdavid.hermes.data.chat.BranchChat
import com.ryderdavid.hermes.data.chat.BranchLink
import com.ryderdavid.hermes.data.prefs.Appearance
import com.ryderdavid.hermes.data.prefs.ThemeMode
import com.ryderdavid.hermes.ui.theme.HermesTheme

/**
 * A made-up family of nine chats for previews and the debug viewer: a trunk, three
 * branches, one automatic, one merged back, one nested two deep, two running, one deleted.
 */
internal object BranchMapSample {
    const val CONNECTION = "sample"
    const val CURRENT = "cabinets"

    fun links(now: Long = System.currentTimeMillis()): List<BranchLink> {
        val hour = 3_600_000L
        fun link(parent: String, parentTitle: String, child: String, title: String, hoursAgo: Double, about: String, auto: Boolean = false, merged: Boolean = false, trigger: Boolean = false) =
            BranchLink(
                CONNECTION, child, parent, parentTitle, title, excerpt = if (auto || trigger) null else about,
                createdAt = now - (hoursAgo * hour).toLong(), auto = auto, summary = if (auto) about else null,
                anchorKey = null, trigger = if (trigger) about else null, mergedBackAt = if (merged) now - hour / 2 else null,
            )
        return listOf(
            link("kitchen", "Kitchen remodel plan", "cabinets", "Cabinet quotes", 26.0, "Three makers quoted; compare lead times and what each price leaves out"),
            link("cabinets", "Cabinet quotes", "fronts", "Oak or walnut fronts", 22.0, "Which wood holds up near the hob, and what it does to the price", auto = true),
            link("fronts", "Oak or walnut fronts", "hinges", "Soft-close hinge hardware", 20.0, "Blum against Hettich for the tall doors"),
            link("cabinets", "Cabinet quotes", "installer", "Installer availability", 5.0, "Can the fitter start before the worktop template is cut?", trigger = true),
            link("kitchen", "Kitchen remodel plan", "permit", "Permit questions", 19.0, "Does moving the gas line need a permit in this borough?", merged = true),
            link("permit", "Permit questions", "inspector", "Inspector checklist", 17.5, "What the inspector looks at on the first visit"),
            link("kitchen", "Kitchen remodel plan", "budget", "Budget spreadsheet", 3.0, "A running total with a 12% contingency line"),
            link("budget", "Budget spreadsheet", "appliances", "Appliance allowances", 0.4, "Room for an induction hob without cutting the extractor", auto = true),
        )
    }

    fun chats(now: Long = System.currentTimeMillis()): List<BranchChat> {
        val s = now / 1000.0
        return listOf(
            BranchChat("kitchen", "Kitchen remodel plan", s - 2 * 3600, messageCount = 48),
            BranchChat("cabinets", "Cabinet quotes", s - 120, running = true, messageCount = 21),
            BranchChat("fronts", "Oak or walnut fronts", s - 20 * 3600, messageCount = 9),
            BranchChat("hinges", "Soft-close hinge hardware", s - 19 * 3600, messageCount = 6),
            BranchChat("installer", "Installer availability", s - 4 * 3600, messageCount = 4),
            BranchChat("permit", "Permit questions", s - 1800, messageCount = 14),
            BranchChat("inspector", "Inspector checklist", s - 17 * 3600, messageCount = 5),
            // "budget" was deleted on the server.
            BranchChat("appliances", "Appliance allowances", s - 30, running = true, messageCount = 3),
        )
    }
}

@Composable
private fun SampleMap(dark: Boolean, current: String? = BranchMapSample.CURRENT) {
    HermesTheme(Appearance(themeMode = if (dark) ThemeMode.Dark else ThemeMode.Light)) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
            BranchMapContent(
                BranchMapSample.links(), BranchMapSample.CONNECTION, current, BranchMapSample.chats(),
                onOpen = {}, onMergeBack = {}, modifier = Modifier.padding(top = 16.dp),
            )
        }
    }
}

@Preview(name = "Branch map", widthDp = 360)
@Composable
private fun BranchMapLightPreview() = SampleMap(dark = false)

@Preview(name = "Branch map, dark", widthDp = 360)
@Composable
private fun BranchMapDarkPreview() = SampleMap(dark = true)

@Preview(name = "Branch map, unfolded", widthDp = 840)
@Composable
private fun BranchMapWidePreview() = SampleMap(dark = false)

@Preview(name = "Branch map, no family", widthDp = 360)
@Composable
private fun BranchMapEmptyPreview() = SampleMap(dark = false, current = "alone")

@Preview(name = "Inline branch marker", widthDp = 360)
@Composable
private fun BranchRailMarkerPreview() {
    HermesTheme(Appearance(themeMode = ThemeMode.Light)) {
        Surface {
            Column(Modifier.padding(16.dp)) {
                BranchMapSample.links().filter { it.parentId == "cabinets" }.forEach { BranchRailMarker(it, onOpen = {}) }
                BranchMapButton(count = 8, onClick = {})
            }
        }
    }
}
