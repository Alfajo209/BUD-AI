package com.bud.ai.voice

import android.content.Context
import android.media.AudioAttributes
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

/** A selectable TTS voice. */
data class VoiceOption(
    val name: String,
    val label: String,
    val requiresNetwork: Boolean,
)

/** Voice parameters chosen by the user. [voiceName] null means the engine's default voice. */
data class SpeechStyle(
    val rate: Float = 1f,
    val pitch: Float = 1f,
    val voiceName: String? = null,
)

/**
 * Text-to-speech for BUD replies, using the phone's TTS engine (Google TTS on the HONOR X8a).
 * Speech is interruptible: [stop] silences it immediately.
 */
class SpeechOutput(context: Context) {

    enum class Availability { INITIALIZING, READY, UNAVAILABLE }

    private val _availability = MutableStateFlow(Availability.INITIALIZING)
    val availability: StateFlow<Availability> = _availability.asStateFlow()

    /** Id of the utterance being spoken, or null. */
    private val _speakingId = MutableStateFlow<Long?>(null)
    val speakingId: StateFlow<Long?> = _speakingId.asStateFlow()

    private val _voices = MutableStateFlow<List<VoiceOption>>(emptyList())
    val voices: StateFlow<List<VoiceOption>> = _voices.asStateFlow()

    private var tts: TextToSpeech? = null

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            val engine = tts
            if (status == TextToSpeech.SUCCESS && engine != null) {
                val lang = engine.setLanguage(Locale("en", "IN"))
                if (lang == TextToSpeech.LANG_MISSING_DATA || lang == TextToSpeech.LANG_NOT_SUPPORTED) {
                    engine.setLanguage(Locale.US)
                }
                engine.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build(),
                )
                engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String) {
                        _speakingId.value = utteranceId.toLongOrNull()
                    }

                    override fun onDone(utteranceId: String) = finished(utteranceId)

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String) = finished(utteranceId)

                    override fun onError(utteranceId: String, errorCode: Int) = finished(utteranceId)

                    override fun onStop(utteranceId: String, interrupted: Boolean) = finished(utteranceId)
                })
                _voices.value = englishVoices(engine)
                _availability.value = Availability.READY
            } else {
                _availability.value = Availability.UNAVAILABLE
            }
        }
    }

    private fun finished(utteranceId: String) {
        if (_speakingId.value == utteranceId.toLongOrNull()) _speakingId.value = null
    }

    /** Speaks [text] with [style]; returns false if TTS is not ready or refused the request. */
    fun speak(id: Long, text: String, style: SpeechStyle): Boolean {
        val engine = tts ?: return false
        if (_availability.value != Availability.READY || text.isBlank()) return false
        engine.setSpeechRate(style.rate)
        engine.setPitch(style.pitch)
        style.voiceName?.let { name -> engine.voices?.firstOrNull { it.name == name }?.let { engine.voice = it } }
        _speakingId.value = id
        val result = engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, id.toString())
        if (result != TextToSpeech.SUCCESS) {
            _speakingId.value = null
            return false
        }
        return true
    }

    fun stop() {
        tts?.stop()
        _speakingId.value = null
    }

    fun shutdown() {
        tts?.shutdown()
        tts = null
        _speakingId.value = null
    }

    private fun englishVoices(engine: TextToSpeech): List<VoiceOption> {
        val all: Set<Voice> = runCatching { engine.voices }.getOrNull().orEmpty()
        return all
            .filter { it.locale.language == "en" && !it.features.orEmpty().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) }
            .sortedWith(compareBy<Voice>({ it.locale.country != "IN" }, { it.isNetworkConnectionRequired }, { it.locale.toString() }, { it.name }))
            .map { voiceOption(it) }
    }

    companion object {
        /** Readable label, for example "English (India) · voice 3 · offline". */
        fun voiceOption(voice: Voice): VoiceOption {
            val region = voice.locale.getDisplayCountry(Locale.ENGLISH).ifBlank { voice.locale.country }
            val shortName = voice.name.substringAfterLast('-').ifBlank { voice.name }
            val mode = if (voice.isNetworkConnectionRequired) "online" else "offline"
            return VoiceOption(voice.name, "English ($region) · $shortName · $mode", voice.isNetworkConnectionRequired)
        }
    }
}
