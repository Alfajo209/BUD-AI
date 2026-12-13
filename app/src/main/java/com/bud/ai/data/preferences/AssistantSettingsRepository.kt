package com.bud.ai.data.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.io.IOException

class AssistantSettingsRepository(private val dataStore: DataStore<Preferences>) {

    private object Keys {
        val speak = booleanPreferencesKey("speak_responses")
        val speechRate = floatPreferencesKey("speech_rate")
        val timestamps = booleanPreferencesKey("show_timestamps")
    }

    val settings: Flow<AssistantSettings> = dataStore.data
        .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
        .map { p ->
            val d = AssistantSettings()
            AssistantSettings(
                speakResponses = p[Keys.speak] ?: d.speakResponses,
                speechRate = (p[Keys.speechRate] ?: d.speechRate).coerceIn(0.5f, 2f),
                showTimestamps = p[Keys.timestamps] ?: d.showTimestamps,
            )
        }
        .distinctUntilChanged()

    suspend fun setSpeakResponses(value: Boolean) = dataStore.edit { it[Keys.speak] = value }
    suspend fun setSpeechRate(value: Float) = dataStore.edit { it[Keys.speechRate] = value.coerceIn(0.5f, 2f) }
    suspend fun setShowTimestamps(value: Boolean) = dataStore.edit { it[Keys.timestamps] = value }
}
