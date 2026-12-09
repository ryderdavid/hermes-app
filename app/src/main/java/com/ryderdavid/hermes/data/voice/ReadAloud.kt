package com.ryderdavid.hermes.data.voice

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import com.ryderdavid.hermes.data.prefs.ClientPreferences
import com.ryderdavid.hermes.data.prefs.VoiceChoice
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.Locale

/** A voice the picker can offer. [name] equal to [locale] means "a language, no specific voice". */
data class VoiceOption(val name: String, val locale: String, val label: String, val needsNetwork: Boolean = false)

/**
 * Reads replies aloud with Android's [TextToSpeech], in the voice chosen in
 * Settings (Flutter `voice_name` / `voice_locale`). One engine per process,
 * started on first use. [speaking] names the message being read, so its
 * button can turn into Stop.
 */
class ReadAloud private constructor(private val context: Context) {
    private val prefs = ClientPreferences(context)
    private val lock = Mutex()
    private var tts: TextToSpeech? = null
    private var ready: CompletableDeferred<Boolean>? = null
    @Volatile private var lastUtterance: String? = null

    private val _speaking = MutableStateFlow<String?>(null)
    val speaking: StateFlow<String?> = _speaking.asStateFlow()

    private suspend fun engine(): TextToSpeech? = lock.withLock {
        tts?.let { existing -> return@withLock if (ready?.await() == true) existing else null }
        val deferred = CompletableDeferred<Boolean>()
        ready = deferred
        val engine = withContext(Dispatchers.Main) {
            TextToSpeech(context) { status -> deferred.complete(status == TextToSpeech.SUCCESS) }
        }
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) {
                if (utteranceId != null && utteranceId == lastUtterance) _speaking.value = null
            }
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) = settle(utteranceId)
            override fun onError(utteranceId: String?, errorCode: Int) = settle(utteranceId)
            override fun onStop(utteranceId: String?, interrupted: Boolean) = settle(utteranceId)
        })
        tts = engine
        if (deferred.await()) engine else {
            runCatching { engine.shutdown() }
            tts = null
            null
        }
    }

    /** An utterance that failed or was cut off ends its message's reading, unless another took over. */
    private fun settle(utteranceId: String?) {
        val key = utteranceId?.substringBefore('#') ?: return
        _speaking.compareAndSet(key, null)
    }

    /** Speaks [markdown] (stripped to plain speech). False when the device has no usable engine. */
    suspend fun speak(key: String, markdown: String): Boolean {
        val text = SpeechText.fromMarkdown(markdown)
        if (text.isBlank()) return true
        val engine = engine() ?: return false
        applyVoice(engine, prefs.current().voice)
        // flutter_tts doubles the rate it is given on Android; Flutter asks for 0.48.
        engine.setSpeechRate(0.96f)
        engine.setPitch(1f)
        _speaking.value = key
        val chunks = chunk(text, TextToSpeech.getMaxSpeechInputLength())
        var ok = true
        lastUtterance = "$key#${chunks.lastIndex}"
        chunks.forEachIndexed { i, part ->
            val mode = if (i == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            ok = ok && engine.speak(part, mode, null, "$key#$i") == TextToSpeech.SUCCESS
        }
        if (!ok) _speaking.value = null
        return ok
    }

    /** Speaks a short sample in [choice], for the picker. */
    suspend fun preview(choice: VoiceChoice): Boolean {
        val engine = engine() ?: return false
        applyVoice(engine, choice)
        _speaking.value = PREVIEW_KEY
        lastUtterance = "$PREVIEW_KEY#0"
        return engine.speak("Hello, I'm Hermes. This is how replies will sound.", TextToSpeech.QUEUE_FLUSH, null, "$PREVIEW_KEY#0") == TextToSpeech.SUCCESS
    }

    fun stop() {
        runCatching { tts?.stop() }
        _speaking.value = null
    }

    /** Installed voices, sorted by locale; falls back to bare languages when an engine lists no voices. */
    suspend fun voices(): List<VoiceOption>? {
        val engine = engine() ?: return null
        val voices = runCatching { engine.voices }.getOrNull().orEmpty()
            .filterNot { it.features?.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) == true }
        if (voices.isNotEmpty()) {
            return voices.map { v ->
                val tag = v.locale.toLanguageTag()
                VoiceOption(v.name, tag, voiceLabel(v), v.isNetworkConnectionRequired)
            }.sortedWith(compareBy({ it.locale }, { it.needsNetwork }, { it.name }))
        }
        return runCatching { engine.availableLanguages }.getOrNull().orEmpty()
            .map { it.toLanguageTag() }.distinct().sorted()
            .map { VoiceOption(it, it, Locale.forLanguageTag(it).displayName) }
    }

    private fun voiceLabel(v: Voice): String {
        val n = v.name.lowercase()
        val gender = when {
            "female" in n -> " · female"
            "male" in n -> " · male"
            else -> ""
        }
        return v.locale.displayName + gender
    }

    private fun applyVoice(engine: TextToSpeech, choice: VoiceChoice) {
        val name = choice.name
        if (name == null) {
            runCatching { engine.voice = engine.defaultVoice }
            return
        }
        if (name == choice.locale) {
            runCatching { engine.language = Locale.forLanguageTag(name) }
            return
        }
        val voice = runCatching { engine.voices }.getOrNull()?.firstOrNull { it.name == name }
        if (voice != null) {
            runCatching { engine.voice = voice }
        } else {
            choice.locale?.takeIf { it.isNotEmpty() }?.let { runCatching { engine.language = Locale.forLanguageTag(it.replace('_', '-')) } }
        }
    }

    companion object {
        const val PREVIEW_KEY = "voice-preview"

        // Holds the application context only, which lives as long as the process.
        @android.annotation.SuppressLint("StaticFieldLeak")
        @Volatile private var instance: ReadAloud? = null

        fun get(context: Context): ReadAloud =
            instance ?: synchronized(this) { instance ?: ReadAloud(context.applicationContext).also { instance = it } }

        /** Splits on sentence ends so no piece exceeds the engine's input limit. */
        internal fun chunk(text: String, max: Int): List<String> {
            if (text.length <= max) return listOf(text)
            val out = mutableListOf<String>()
            var rest = text
            while (rest.length > max) {
                val window = rest.substring(0, max)
                val cut = maxOf(window.lastIndexOf(". "), window.lastIndexOf("? "), window.lastIndexOf("! "))
                    .takeIf { it > max / 3 }?.plus(1)
                    ?: window.lastIndexOf(' ').takeIf { it > max / 3 }
                    ?: max
                out += rest.substring(0, cut).trim()
                rest = rest.substring(cut).trimStart()
            }
            if (rest.isNotBlank()) out += rest
            return out
        }
    }
}
