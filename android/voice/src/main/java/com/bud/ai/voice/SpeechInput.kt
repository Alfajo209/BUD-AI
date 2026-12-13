package com.bud.ai.voice

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn

/** What the recogniser reports while BUD is listening. */
sealed interface RecognitionEvent {
    /** The microphone is open. [onDevice] is true when recognition runs entirely on the phone. */
    data class Ready(val onDevice: Boolean) : RecognitionEvent
    data object SpeechStarted : RecognitionEvent
    /** Microphone level, 0..1, for the orb's waveform. */
    data class Level(val level: Float) : RecognitionEvent
    /** Live, not-yet-final transcript. */
    data class Partial(val text: String) : RecognitionEvent
    data object EndOfSpeech : RecognitionEvent
    /**
     * Final transcript. [confidence] is 0..1 when the recogniser provides it, otherwise null.
     * [alternatives] are other hypotheses, best first, excluding [text].
     */
    data class Final(val text: String, val confidence: Float?, val alternatives: List<String>) : RecognitionEvent
    data class Failed(val error: RecognitionError) : RecognitionEvent
}

enum class RecognitionError(val message: String, val retryable: Boolean) {
    NO_MATCH("I didn't catch that. Please try again.", true),
    SPEECH_TIMEOUT("I didn't hear anything.", true),
    NETWORK("Speech recognition needs a network connection right now.", true),
    AUDIO("The microphone isn't available. Another app may be using it.", true),
    PERMISSION("BUD needs microphone permission to listen.", false),
    BUSY("Speech recognition is busy. Try again in a moment.", true),
    LANGUAGE_UNAVAILABLE("That recognition language isn't available on this phone.", false),
    NOT_AVAILABLE("No speech recogniser is available on this phone.", false),
    UNKNOWN("Speech recognition failed.", true),
    ;

    companion object {
        /** Maps SpeechRecognizer.ERROR_* codes (some are API 31+, so numeric values are used). */
        fun fromCode(code: Int): RecognitionError = when (code) {
            SpeechRecognizer.ERROR_NO_MATCH -> NO_MATCH
            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> SPEECH_TIMEOUT
            SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
            SpeechRecognizer.ERROR_SERVER, 11 /* SERVER_DISCONNECTED */ -> NETWORK
            SpeechRecognizer.ERROR_AUDIO -> AUDIO
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> PERMISSION
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY, 10 /* TOO_MANY_REQUESTS */ -> BUSY
            12 /* LANGUAGE_NOT_SUPPORTED */, 13 /* LANGUAGE_UNAVAILABLE */ -> LANGUAGE_UNAVAILABLE
            else -> UNKNOWN
        }

        /** Errors after which the standard recogniser is worth trying instead of the on-device one. */
        fun shouldFallBackFromOnDevice(code: Int): Boolean =
            code == 12 || code == 13 || code == 14 || code == SpeechRecognizer.ERROR_CLIENT ||
                code == SpeechRecognizer.ERROR_SERVER || code == 11
    }
}

data class ListenConfig(
    /** BCP-47 language tag, for example en-IN. */
    val languageTag: String = "en-IN",
    val preferOnDevice: Boolean = true,
)

/** Which recognisers this phone offers. */
data class RecognitionAvailability(val standard: Boolean, val onDevice: Boolean) {
    val any: Boolean get() = standard || onDevice
}

/**
 * Push-to-talk speech recognition through Android's SpeechRecognizer.
 *
 * Prefers the on-device recogniser when the phone has one (no audio leaves the phone) and falls back
 * to the standard recogniser if the on-device one cannot handle the request. BUD never stores audio.
 * Must be used from the main thread.
 */
class SpeechInput(context: Context) {

    private val app = context.applicationContext
    private var active: SpeechRecognizer? = null

    fun availability(): RecognitionAvailability = RecognitionAvailability(
        standard = SpeechRecognizer.isRecognitionAvailable(app),
        onDevice = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && SpeechRecognizer.isOnDeviceRecognitionAvailable(app),
    )

    /** Listens once. The flow completes after a [RecognitionEvent.Final] or [RecognitionEvent.Failed]. */
    fun listen(config: ListenConfig): Flow<RecognitionEvent> = callbackFlow {
        val available = availability()
        if (!available.any) {
            trySend(RecognitionEvent.Failed(RecognitionError.NOT_AVAILABLE))
            close()
            return@callbackFlow
        }

        var heardSpeech = false

        fun start(onDevice: Boolean) {
            val recognizer = if (onDevice && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                SpeechRecognizer.createOnDeviceSpeechRecognizer(app)
            } else {
                SpeechRecognizer.createSpeechRecognizer(app)
            }
            active = recognizer
            recognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    trySend(RecognitionEvent.Ready(onDevice))
                }

                override fun onBeginningOfSpeech() {
                    heardSpeech = true
                    trySend(RecognitionEvent.SpeechStarted)
                }

                override fun onRmsChanged(rmsdB: Float) {
                    trySend(RecognitionEvent.Level(normalizeRms(rmsdB)))
                }

                override fun onBufferReceived(buffer: ByteArray?) = Unit

                override fun onEndOfSpeech() {
                    trySend(RecognitionEvent.EndOfSpeech)
                }

                override fun onError(error: Int) {
                    recognizer.destroy()
                    if (active === recognizer) active = null
                    if (onDevice && !heardSpeech && available.standard && RecognitionError.shouldFallBackFromOnDevice(error)) {
                        start(onDevice = false)
                        return
                    }
                    trySend(RecognitionEvent.Failed(RecognitionError.fromCode(error)))
                    close()
                }

                override fun onResults(results: Bundle?) {
                    val final = parseResults(
                        results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION),
                        results?.getFloatArray(SpeechRecognizer.CONFIDENCE_SCORES),
                    )
                    trySend(final ?: RecognitionEvent.Failed(RecognitionError.NO_MATCH))
                    close()
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val text = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                    if (!text.isNullOrBlank()) trySend(RecognitionEvent.Partial(text))
                }

                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            })
            recognizer.startListening(recognizerIntent(config.languageTag))
        }

        start(onDevice = config.preferOnDevice && available.onDevice)

        awaitClose {
            active?.let {
                it.cancel()
                it.destroy()
            }
            active = null
        }
    }.flowOn(Dispatchers.Main)

    /** Stops recording and asks for the final result of what was heard so far. */
    fun stop() {
        active?.stopListening()
    }

    private fun recognizerIntent(languageTag: String) =
        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, app.packageName)
        }

    companion object {
        /** Typical recogniser RMS values run from about -2 dB (silence) to 10 dB (loud speech). */
        fun normalizeRms(rmsdB: Float): Float = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)

        /** Picks the best hypothesis; recognisers report -1 or 0 when confidence is unknown. */
        fun parseResults(texts: List<String>?, scores: FloatArray?): RecognitionEvent.Final? {
            val cleaned = texts?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()
            if (cleaned.isEmpty()) return null
            val confidence = scores?.firstOrNull()?.takeIf { it > 0f && it <= 1f }
            return RecognitionEvent.Final(cleaned.first(), confidence, cleaned.drop(1).distinct().filter { it != cleaned.first() })
        }
    }
}
