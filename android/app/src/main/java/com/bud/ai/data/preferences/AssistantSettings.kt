package com.bud.ai.data.preferences

/** When BUD reads its replies aloud. */
enum class SpeakMode(val label: String) {
    AFTER_VOICE("After voice input"),
    ALWAYS("Always"),
    NEVER("Never"),
    ;

    fun shouldSpeak(fromVoice: Boolean): Boolean = when (this) {
        ALWAYS -> true
        AFTER_VOICE -> fromVoice
        NEVER -> false
    }
}

/** Recognition languages offered in Settings. Indian English first (primary user). */
enum class RecognitionLanguage(val tag: String, val label: String) {
    ENGLISH_INDIA("en-IN", "English (India)"),
    ENGLISH_US("en-US", "English (US)"),
    ENGLISH_UK("en-GB", "English (UK)"),
}

/** Non-visual settings. Every field here is wired to working behaviour. */
data class AssistantSettings(
    val speakMode: SpeakMode = SpeakMode.AFTER_VOICE,
    val speechRate: Float = 1f,
    val speechPitch: Float = 1f,
    /** TTS voice name, or null for the engine default. */
    val voiceName: String? = null,
    val recognitionLanguage: RecognitionLanguage = RecognitionLanguage.ENGLISH_INDIA,
    val preferOnDeviceRecognition: Boolean = true,
    val showTimestamps: Boolean = true,
)
