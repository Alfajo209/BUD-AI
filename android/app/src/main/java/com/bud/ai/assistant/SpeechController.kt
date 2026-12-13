package com.bud.ai.assistant

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

/** Text-to-speech for BUD replies, using the device's TTS engine. */
class SpeechController(context: Context) {

    enum class Availability { INITIALIZING, READY, UNAVAILABLE }

    private val _availability = MutableStateFlow(Availability.INITIALIZING)
    val availability: StateFlow<Availability> = _availability.asStateFlow()

    /** Id of the message currently being spoken, or null. */
    private val _speakingId = MutableStateFlow<Long?>(null)
    val speakingId: StateFlow<Long?> = _speakingId.asStateFlow()

    private var tts: TextToSpeech? = null

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            val engine = tts
            if (status == TextToSpeech.SUCCESS && engine != null) {
                val lang = engine.setLanguage(Locale.getDefault())
                if (lang == TextToSpeech.LANG_MISSING_DATA || lang == TextToSpeech.LANG_NOT_SUPPORTED) {
                    engine.setLanguage(Locale.US)
                }
                engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String) {
                        _speakingId.value = utteranceId.toLongOrNull()
                    }

                    override fun onDone(utteranceId: String) = finished(utteranceId)

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String) = finished(utteranceId)

                    override fun onStop(utteranceId: String, interrupted: Boolean) = finished(utteranceId)
                })
                _availability.value = Availability.READY
            } else {
                _availability.value = Availability.UNAVAILABLE
            }
        }
    }

    private fun finished(utteranceId: String) {
        if (_speakingId.value == utteranceId.toLongOrNull()) _speakingId.value = null
    }

    /** Speaks [text]; returns false if TTS is not ready. */
    fun speak(messageId: Long, text: String, rate: Float): Boolean {
        val engine = tts ?: return false
        if (_availability.value != Availability.READY) return false
        engine.setSpeechRate(rate)
        _speakingId.value = messageId
        val result = engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, messageId.toString())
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
}
