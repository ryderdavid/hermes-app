package com.ryderdavid.hermes.ui.voice

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.pm.PackageManager
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ryderdavid.hermes.data.prefs.ClientPreferences
import com.ryderdavid.hermes.data.voice.Dictation
import com.ryderdavid.hermes.data.voice.DictationState
import com.ryderdavid.hermes.data.voice.ReadAloud
import com.ryderdavid.hermes.ui.components.TooltipIconButton
import kotlinx.coroutines.launch

/**
 * The composer's microphone. Tapping starts dictation (asking for the
 * microphone first); words appear in the field as they are recognised, after
 * whatever was already typed. While listening the button is filled, pulses
 * with the input level and reads "Stop voice input"; [onListeningChange]
 * lets the composer show its own listening state.
 */
@Composable
fun DictationButton(
    text: TextFieldValue,
    onTextChange: (TextFieldValue) -> Unit,
    onListeningChange: (Boolean) -> Unit,
    onError: (String) -> Unit,
    enabled: Boolean = true,
) {
    val context = LocalContext.current
    val dictation = remember { Dictation(context) }
    val state by dictation.state.collectAsStateWithLifecycle()
    val listening = state is DictationState.Listening
    val currentText by rememberUpdatedState(text)
    val changeText by rememberUpdatedState(onTextChange)
    val reportError by rememberUpdatedState(onError)
    var base by remember { mutableStateOf("") }
    var locale by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val prefs = remember { ClientPreferences(context) }

    LaunchedEffect(listening) { onListeningChange(listening) }
    // The mic lives as long as the chat screen, so leaving the chat also stops
    // any reply being read aloud, as the Flutter chat screen does on dispose.
    DisposableEffect(Unit) {
        onDispose {
            dictation.cancel()
            ReadAloud.get(context).stop()
        }
    }

    fun put(transcript: String) {
        val joined = Dictation.appendTranscript(base, transcript)
        changeText(TextFieldValue(joined, TextRange(joined.length)))
    }

    val fallback = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let(::put)
        }
    }

    fun begin() {
        ReadAloud.get(context).stop()
        base = currentText.text
        if (dictation.isAvailable) {
            dictation.start(locale, onTranscript = { t, _ -> put(t) }, onError = { reportError(it) })
        } else {
            try {
                fallback.launch(Dictation.fallbackIntent(locale))
            } catch (_: ActivityNotFoundException) {
                reportError("Speech recognition is unavailable on this device.")
            }
        }
    }

    val askMic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) begin() else reportError("Hermes needs microphone access for voice input.")
    }

    val level by animateFloatAsState((state as? DictationState.Listening)?.level ?: 0f, label = "mic-level")
    val label = if (listening) "Stop voice input" else "Start voice input"
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
        tooltip = { PlainTooltip { Text(label) } },
        state = rememberTooltipState(),
    ) {
        if (listening) {
            FilledIconButton(
                onClick = { dictation.stop() },
                shapes = IconButtonDefaults.shapes(),
                modifier = Modifier.size(48.dp),
            ) {
                Icon(Icons.Rounded.Mic, label, Modifier.scale(1f + level * 0.35f))
            }
        } else {
            IconButton(
                onClick = {
                    scope.launch {
                        locale = prefs.current().voice.locale
                        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                            begin()
                        } else {
                            askMic.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    }
                },
                enabled = enabled,
                shapes = IconButtonDefaults.shapes(),
                modifier = Modifier.size(48.dp),
            ) { Icon(Icons.Rounded.Mic, label) }
        }
    }
}

/** "Read aloud" on a finished reply; becomes Stop while that reply is being read. */
@Composable
fun ReadAloudButton(key: String, markdown: String, onUnavailable: (() -> Unit)? = null) {
    val context = LocalContext.current
    val readAloud = remember { ReadAloud.get(context) }
    val speaking by readAloud.speaking.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val toastHost = com.ryderdavid.hermes.ui.components.LocalHeaderToastHost.current
    val active = speaking == key
    TooltipIconButton(
        if (active) Icons.Rounded.StopCircle else Icons.AutoMirrored.Rounded.VolumeUp,
        if (active) "Stop reading" else "Read aloud",
        {
            if (active) {
                readAloud.stop()
            } else {
                scope.launch {
                    if (!readAloud.speak(key, markdown)) {
                        // In the header's title pill, like every notification (toast-in-title-pill).
                        onUnavailable?.invoke() ?: toastHost?.showSnackbar("Read aloud is unavailable on this device.")
                    }
                }
            }
        },
    )
}
