package com.ryderdavid.hermes.ui.voice

import com.ryderdavid.hermes.ui.components.belowHeader
import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.tts.TextToSpeech
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.VoiceOverOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ryderdavid.hermes.data.prefs.ClientPreferences
import com.ryderdavid.hermes.data.prefs.ClientSettings
import com.ryderdavid.hermes.data.prefs.VoiceChoice
import com.ryderdavid.hermes.data.voice.ReadAloud
import com.ryderdavid.hermes.data.voice.VoiceOption
import com.ryderdavid.hermes.ui.components.HermesScaffold
import com.ryderdavid.hermes.ui.components.LoadingState
import com.ryderdavid.hermes.ui.components.MessageState
import com.ryderdavid.hermes.ui.components.segmentShape
import kotlinx.coroutines.launch

/**
 * Settings → Voice: the voice replies are read in (Flutter `_VoicePicker`).
 * Choosing a voice plays a short sample. Dictation listens in the same
 * voice's language.
 */
@Composable
fun VoicePickerScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { ClientPreferences(context) }
    val readAloud = remember { ReadAloud.get(context) }
    val settings by prefs.settings.collectAsStateWithLifecycle(initialValue = ClientSettings())
    val scope = rememberCoroutineScope()
    var voices by remember { mutableStateOf<List<VoiceOption>?>(null) }
    var loaded by remember { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }

    LaunchedEffect(Unit) {
        voices = readAloud.voices()
        loaded = true
    }

    fun choose(choice: VoiceChoice) {
        scope.launch {
            prefs.setVoice(choice)
            readAloud.preview(choice)
        }
    }

    HermesScaffold(title = "Voice", subtitle = "Read-aloud and dictation language", onBack = { readAloud.stop(); onBack() }) { padding ->
        val list = voices
        when {
            !loaded -> LoadingState(Modifier.padding(padding))
            list.isNullOrEmpty() -> MessageState(
                Icons.Rounded.VoiceOverOff,
                "No voices found",
                modifier = Modifier.padding(padding),
                body = "Install Google Text-to-Speech and download voice data.",
                actionLabel = "Text-to-speech settings",
                onAction = {
                    try {
                        context.startActivity(Intent("com.android.settings.TTS_SETTINGS").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    } catch (_: ActivityNotFoundException) {
                        context.startActivity(Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                },
            )
            else -> {
                val q = query.trim()
                val shown = if (q.isEmpty()) list else list.filter {
                    it.label.contains(q, ignoreCase = true) || it.locale.contains(q, ignoreCase = true) || it.name.contains(q, ignoreCase = true)
                }
                val selected = settings.voice.name
                LazyColumn(
                    Modifier.fillMaxSize().padding(padding),
                    contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 32.dp).belowHeader(),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    item(key = "search") {
                        OutlinedTextField(
                            value = query,
                            onValueChange = { query = it },
                            leadingIcon = { Icon(Icons.Rounded.Search, null) },
                            placeholder = { Text("Search voices or languages") },
                            singleLine = true,
                            shape = MaterialTheme.shapes.extraLarge,
                            modifier = Modifier.fillMaxWidth().padding(bottom = 14.dp),
                        )
                    }
                    item(key = "default") {
                        VoiceRow(
                            title = "Auto (device default)",
                            supporting = "The system's text-to-speech voice",
                            selected = selected == null,
                            index = 0, count = 1,
                            icon = { Icon(Icons.Rounded.Settings, null) },
                        ) { choose(VoiceChoice()) }
                        Spacer(Modifier.heightIn(min = 14.dp))
                    }
                    itemsIndexed(shown, key = { _, v -> "voice:" + v.name }) { i, v ->
                        VoiceRow(
                            title = v.label,
                            supporting = if (v.name == v.locale) v.locale else "${v.locale} · ${v.name}",
                            selected = selected == v.name,
                            index = i, count = shown.size,
                            icon = if (v.needsNetwork) ({ Icon(Icons.Rounded.Cloud, "Needs a network connection") }) else null,
                        ) { choose(VoiceChoice(v.name, v.locale)) }
                    }
                    if (shown.isEmpty()) item(key = "none") {
                        Text(
                            "No voice matches “$q”.",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun VoiceRow(
    title: String,
    supporting: String,
    selected: Boolean,
    index: Int,
    count: Int,
    icon: (@Composable () -> Unit)?,
    onClick: () -> Unit,
) {
    val shape = segmentShape(index, count)
    Surface(
        shape = shape,
        color = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth().clip(shape),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .selectable(selected, role = Role.RadioButton, onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RadioButton(selected = selected, onClick = null)
            Spacer(Modifier.width(16.dp))
            androidx.compose.foundation.layout.Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    supporting, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            if (icon != null) {
                Spacer(Modifier.width(12.dp))
                icon()
            }
        }
    }
}

/** The current voice in words, for the Settings row. */
fun voiceSummary(choice: VoiceChoice): String = when {
    choice.name == null -> "Auto (device default)"
    choice.name == choice.locale -> java.util.Locale.forLanguageTag(choice.name.replace('_', '-')).displayName
    else -> choice.locale?.let { java.util.Locale.forLanguageTag(it.replace('_', '-')).displayName + " · " + choice.name } ?: choice.name
}
