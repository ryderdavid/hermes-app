package com.ryderdavid.hermes.debug

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ryderdavid.hermes.data.chat.branchFamilyCount
import com.ryderdavid.hermes.data.prefs.Appearance
import com.ryderdavid.hermes.data.prefs.ThemeMode
import com.ryderdavid.hermes.ui.chat.BranchMapButton
import com.ryderdavid.hermes.ui.chat.BranchMapSample
import com.ryderdavid.hermes.ui.chat.BranchMapSheet
import com.ryderdavid.hermes.ui.chat.BranchRailMarker
import com.ryderdavid.hermes.ui.theme.HermesTheme

/** Debug builds only: the branch map and the inline branch marker over made-up data, no gateway needed. */
class BranchMapPreviewActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val mode = intent.getStringExtra("mode") ?: "sheet"
        val theme = when (intent.getStringExtra("theme")) {
            "dark" -> ThemeMode.Dark
            "light" -> ThemeMode.Light
            else -> ThemeMode.System
        }
        val current = if (mode == "empty") "alone" else intent.getStringExtra("current") ?: BranchMapSample.CURRENT
        setContent {
            HermesTheme(Appearance(themeMode = theme)) {
                val links = remember { BranchMapSample.links() }
                val chats = remember { BranchMapSample.chats() }
                var sheet by remember { mutableStateOf(mode != "inline") }
                // Preview only: no header here to host a notification (toast-in-title-pill), so log it.
                fun say(text: String) { android.util.Log.i("BranchMapPreview", text) }
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
                    Column(Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Column(Modifier.widthIn(max = 720.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text("Cabinet quotes", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                                BranchMapButton(branchFamilyCount(links, BranchMapSample.CONNECTION, current), onClick = { sheet = true })
                            }
                            Bubble("Here are the three quotes side by side. Harlow is cheapest but leaves out fitting; Marsh & Co includes it and has the shortest lead time.")
                            links.filter { it.parentId == "cabinets" }.forEach { link -> BranchRailMarker(link, onOpen = { say("Open $it") }) }
                            Bubble("Shall I ask Marsh & Co whether the price holds if you change the door fronts?")
                            links.filter { it.parentId == "kitchen" }.forEach { link -> BranchRailMarker(link, onOpen = { say("Open $it") }) }
                            Button(onClick = { sheet = true }) { Text("Open branch map") }
                        }
                    }
                }
                if (sheet) {
                    BranchMapSheet(
                        links, BranchMapSample.CONNECTION, current, chats,
                        onOpen = { say("Open $it") },
                        onDismiss = { sheet = false },
                        onMergeBack = { say("Bring back ${it.childTitle}") },
                    )
                }
            }
        }
    }
}

@Composable
private fun Bubble(text: String) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = MaterialTheme.shapes.large) {
        Text(text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp))
    }
}
