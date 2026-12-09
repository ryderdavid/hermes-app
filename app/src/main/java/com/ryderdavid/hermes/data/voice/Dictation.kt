package com.ryderdavid.hermes.data.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Where dictation is. [Listening.level] is the input level, 0..1, for the mic animation. */
sealed interface DictationState {
    data object Idle : DictationState
    data class Listening(val level: Float = 0f) : DictationState
}

/**
 * Dictation into the composer with Android's [SpeechRecognizer], the native
 * counterpart of the Flutter client's speech_to_text adapter: free-form
 * dictation, partial results while speaking, a 3 s pause ends it, and the
 * locale follows the chosen read-aloud voice. Must be used on the main thread.
 * The caller holds RECORD_AUDIO before calling [start].
 */
class Dictation(private val context: Context) {
    private var recognizer: SpeechRecognizer? = null
    private val _state = MutableStateFlow<DictationState>(DictationState.Idle)
    val state: StateFlow<DictationState> = _state.asStateFlow()

    /** Whether an on-device or service recognizer exists; otherwise use [fallbackIntent]. */
    val isAvailable: Boolean get() = SpeechRecognizer.isRecognitionAvailable(context)

    /**
     * Starts listening. [onTranscript] gets the words heard so far (replacing
     * the previous call's), then once more with `isFinal`; [onError] gets a
     * sentence fit to show, or nothing when the person just said nothing.
     */
    fun start(locale: String?, onTranscript: (text: String, isFinal: Boolean) -> Unit, onError: (String) -> Unit) {
        cancel()
        val r = SpeechRecognizer.createSpeechRecognizer(context)
        recognizer = r
        var heard = ""
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { _state.value = DictationState.Listening() }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {
                if (_state.value is DictationState.Listening) {
                    _state.value = DictationState.Listening(((rmsdB + 2f) / 12f).coerceIn(0f, 1f))
                }
            }
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onError(error: Int) {
                finish()
                errorMessage(error)?.let(onError)
                if (heard.isNotEmpty()) onTranscript(heard, true)
            }
            override fun onResults(results: Bundle?) {
                val text = best(results) ?: heard
                finish()
                onTranscript(text, true)
            }
            override fun onPartialResults(partialResults: Bundle?) {
                best(partialResults)?.takeIf { it.isNotEmpty() }?.let { heard = it; onTranscript(it, false) }
            }
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        _state.value = DictationState.Listening()
        r.startListening(recognizerIntent(locale))
    }

    /** Stops listening; what was heard so far arrives as the final transcript. */
    fun stop() {
        recognizer?.stopListening() ?: run { _state.value = DictationState.Idle }
    }

    /** Drops the session without a final transcript. */
    fun cancel() {
        recognizer?.let { runCatching { it.cancel() }; runCatching { it.destroy() } }
        recognizer = null
        _state.value = DictationState.Idle
    }

    private fun finish() {
        recognizer?.let { runCatching { it.destroy() } }
        recognizer = null
        _state.value = DictationState.Idle
    }

    private fun best(bundle: Bundle?): String? =
        bundle?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim()

    companion object {
        fun recognizerIntent(locale: String?): Intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 3000L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 3000L)
            dictationLocale(locale)?.let { putExtra(RecognizerIntent.EXTRA_LANGUAGE, it) }
        }

        /** The system's own speech dialog, for devices whose recognizer is not exposed as a service. */
        fun fallbackIntent(locale: String?): Intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak to Hermes")
            dictationLocale(locale)?.let { putExtra(RecognizerIntent.EXTRA_LANGUAGE, it) }
        }

        /** Flutter stores `en-GB` or `en_GB`; the recognizer wants a BCP 47 tag. */
        internal fun dictationLocale(locale: String?): String? = locale?.trim()?.replace('_', '-')?.takeIf { it.isNotEmpty() }

        /** Joins dictated words onto what was already typed, with one space between. */
        fun appendTranscript(base: String, transcript: String): String = when {
            transcript.isBlank() -> base
            base.isBlank() -> transcript.trim()
            base.last().isWhitespace() -> base + transcript.trim()
            else -> base + " " + transcript.trim()
        }

        internal fun errorMessage(code: Int): String? = when (code) {
            SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> null
            SpeechRecognizer.ERROR_CLIENT -> null
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Hermes needs microphone access for voice input."
            SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT, SpeechRecognizer.ERROR_SERVER ->
                "Speech recognition needs a network connection."
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "The speech recognizer is busy. Try again in a moment."
            SpeechRecognizer.ERROR_AUDIO -> "The microphone could not be read."
            SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE ->
                "Speech recognition does not support the chosen voice's language."
            else -> "Speech recognition is unavailable."
        }
    }
}
