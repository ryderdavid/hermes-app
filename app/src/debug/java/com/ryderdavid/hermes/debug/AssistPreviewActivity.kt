package com.ryderdavid.hermes.debug

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ryderdavid.hermes.core.model.AnsweredBy
import com.ryderdavid.hermes.core.model.TranscriptItem
import com.ryderdavid.hermes.data.chat.BranchLink
import com.ryderdavid.hermes.data.prefs.Appearance
import com.ryderdavid.hermes.data.prefs.ThemeMode
import com.ryderdavid.hermes.ui.chat.AutoRouteRow
import com.ryderdavid.hermes.ui.chat.BranchOfferRow
import com.ryderdavid.hermes.ui.chat.BranchOrigin
import com.ryderdavid.hermes.ui.chat.CaptureCard
import com.ryderdavid.hermes.ui.chat.RouteLine
import com.ryderdavid.hermes.ui.theme.HermesTheme

/** Debug builds only: every assist row in its states, over made-up data. */
class AssistPreviewActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val theme = when (intent.getStringExtra("theme")) { "dark" -> ThemeMode.Dark; "light" -> ThemeMode.Light; else -> ThemeMode.System }
        val notes = listOf(
            TranscriptItem.Capture.Note("c1", "Build folder is safe to delete", "fact", "build/ holds only generated output. Deleting it forces a clean rebuild.", listOf("build"), 0.9),
            TranscriptItem.Capture.Note("c2", "Prefer the wrapper script", "decision", "Use ./gradlew rather than a system Gradle so versions match.", listOf("tooling"), 0.8),
        )
        setContent {
            HermesTheme(Appearance(themeMode = theme)) {
                var auto by remember { mutableStateOf(true) }
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
                    Column(Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Column(Modifier.widthIn(max = 560.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            AutoRouteRow(auto, "Gemini Flash-Lite", { auto = it })
                            BranchOrigin(BranchLink("c", "b", "a", parentTitle = "Kitchen refit", auto = true), {}, onUndo = {})
                            Text("Rename it with mv old new. Add -i to be asked before overwriting.", style = MaterialTheme.typography.bodyLarge)
                            RouteLine(AnsweredBy("Gemini Flash-Lite", "quick"), "Claude Opus 5.5", {})
                            RouteLine(AnsweredBy("Claude Haiku 5.5", "delegate"), null, {})
                            BranchOfferRow(TranscriptItem.BranchOffer("o1", "m1", "What about a trip to Lisbon in May?", "Trip to Lisbon"), {}, {})
                            BranchOfferRow(TranscriptItem.BranchOffer("o2", "m2", "x", "Trip to Lisbon", busy = true), {}, {})
                            CaptureCard(TranscriptItem.Capture("k1", notes), {}, {}, {})
                            CaptureCard(TranscriptItem.Capture("k2", notes, saving = true), {}, {}, {})
                            CaptureCard(TranscriptItem.Capture("k3", notes, saved = listOf("a", "b")), {}, {}, {})
                            CaptureCard(TranscriptItem.Capture("k4", notes.take(1), error = "The wiki folder is read-only."), {}, {}, {})
                        }
                    }
                }
            }
        }
    }
}
