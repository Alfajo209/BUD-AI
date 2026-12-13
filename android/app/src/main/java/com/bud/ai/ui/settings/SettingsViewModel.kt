package com.bud.ai.ui.settings

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.bud.ai.AppContainer
import com.bud.ai.data.preferences.AssistantSettings
import com.bud.ai.data.preferences.RecognitionLanguage
import com.bud.ai.data.preferences.SpeakMode
import com.bud.ai.data.preferences.ThemeMode
import com.bud.ai.data.preferences.ThemePreferences
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Real capabilities of this device, shown in Settings. */
data class DeviceCapabilities(val flashlight: Boolean)

class SettingsViewModel(private val container: AppContainer, context: Context) : ViewModel() {

    val theme: StateFlow<ThemePreferences> = container.themeRepository.preferences
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ThemePreferences())
    val settings: StateFlow<AssistantSettings> = container.settingsRepository.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AssistantSettings())

    val capabilities = DeviceCapabilities(
        flashlight = container.deviceActions.hasFlashlight,
    )

    fun setThemeMode(mode: ThemeMode) = viewModelScope.launch { container.themeRepository.setThemeMode(mode) }
    fun setAnimations(enabled: Boolean) = viewModelScope.launch { container.themeRepository.setAnimationsEnabled(enabled) }
    fun setSpeakMode(value: SpeakMode) = viewModelScope.launch { container.settingsRepository.setSpeakMode(value) }
    fun setSpeechRate(value: Float) = viewModelScope.launch { container.settingsRepository.setSpeechRate(value) }
    fun setSpeechPitch(value: Float) = viewModelScope.launch { container.settingsRepository.setSpeechPitch(value) }
    fun setVoiceName(value: String?) = viewModelScope.launch { container.settingsRepository.setVoiceName(value) }
    fun setRecognitionLanguage(value: RecognitionLanguage) = viewModelScope.launch { container.settingsRepository.setRecognitionLanguage(value) }
    fun setPreferOnDevice(value: Boolean) = viewModelScope.launch { container.settingsRepository.setPreferOnDevice(value) }
    fun setShowTimestamps(value: Boolean) = viewModelScope.launch { container.settingsRepository.setShowTimestamps(value) }

    companion object {
        fun factory(container: AppContainer, context: Context) = viewModelFactory {
            initializer { SettingsViewModel(container, context.applicationContext) }
        }
    }
}
