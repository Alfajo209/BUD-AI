package com.bud.ai.data.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.io.IOException

class AssistantSettingsRepository(private val dataStore: DataStore<Preferences>) {

    private object Keys {
        /** Stage 1 stored a boolean; kept so an existing "on" choice maps to ALWAYS. */
        val legacySpeak = booleanPreferencesKey("speak_responses")
        val speakMode = stringPreferencesKey("speak_mode")
        val speechRate = floatPreferencesKey("speech_rate")
        val speechPitch = floatPreferencesKey("speech_pitch")
        val voiceName = stringPreferencesKey("voice_name")
        val language = stringPreferencesKey("recognition_language")
        val onDevice = booleanPreferencesKey("prefer_on_device_recognition")
        val timestamps = booleanPreferencesKey("show_timestamps")
    }

    val settings: Flow<AssistantSettings> = dataStore.data
        .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
        .map { p ->
            val d = AssistantSettings()
            val legacy = p[Keys.legacySpeak]
            AssistantSettings(
                speakMode = enumOrDefault(p[Keys.speakMode], if (legacy == true) SpeakMode.ALWAYS else d.speakMode),
                speechRate = (p[Keys.speechRate] ?: d.speechRate).coerceIn(0.5f, 2f),
                speechPitch = (p[Keys.speechPitch] ?: d.speechPitch).coerceIn(0.5f, 2f),
                voiceName = p[Keys.voiceName],
                recognitionLanguage = enumOrDefault(p[Keys.language], d.recognitionLanguage),
                preferOnDeviceRecognition = p[Keys.onDevice] ?: d.preferOnDeviceRecognition,
                showTimestamps = p[Keys.timestamps] ?: d.showTimestamps,
            )
        }
        .distinctUntilChanged()

    suspend fun setSpeakMode(value: SpeakMode) = dataStore.edit { it[Keys.speakMode] = value.name }
    suspend fun setSpeechRate(value: Float) = dataStore.edit { it[Keys.speechRate] = value.coerceIn(0.5f, 2f) }
    suspend fun setSpeechPitch(value: Float) = dataStore.edit { it[Keys.speechPitch] = value.coerceIn(0.5f, 2f) }
    suspend fun setVoiceName(value: String?) = dataStore.edit { if (value == null) it.remove(Keys.voiceName) else it[Keys.voiceName] = value }
    suspend fun setRecognitionLanguage(value: RecognitionLanguage) = dataStore.edit { it[Keys.language] = value.name }
    suspend fun setPreferOnDevice(value: Boolean) = dataStore.edit { it[Keys.onDevice] = value }
    suspend fun setShowTimestamps(value: Boolean) = dataStore.edit { it[Keys.timestamps] = value }
}
