package com.bud.ai.ui.settings

import android.content.Context
import android.speech.SpeechRecognizer
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.bud.ai.AppContainer
import com.bud.ai.data.preferences.AssistantSettings
import com.bud.ai.data.preferences.ThemeMode
import com.bud.ai.data.preferences.ThemePreferences
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Real capabilities of this device, shown in Settings. */
data class DeviceCapabilities(val speechRecognizer: Boolean, val flashlight: Boolean)

class SettingsViewModel(private val container: AppContainer, context: Context) : ViewModel() {

    val theme: StateFlow<ThemePreferences> = container.themeRepository.preferences
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ThemePreferences())
    val settings: StateFlow<AssistantSettings> = container.settingsRepository.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AssistantSettings())

    val capabilities = DeviceCapabilities(
        speechRecognizer = SpeechRecognizer.isRecognitionAvailable(context),
        flashlight = container.deviceActions.hasFlashlight,
    )

    fun setThemeMode(mode: ThemeMode) = viewModelScope.launch { container.themeRepository.setThemeMode(mode) }
    fun setAnimations(enabled: Boolean) = viewModelScope.launch { container.themeRepository.setAnimationsEnabled(enabled) }
    fun setSpeakResponses(value: Boolean) = viewModelScope.launch { container.settingsRepository.setSpeakResponses(value) }
    fun setSpeechRate(value: Float) = viewModelScope.launch { container.settingsRepository.setSpeechRate(value) }
    fun setShowTimestamps(value: Boolean) = viewModelScope.launch { container.settingsRepository.setShowTimestamps(value) }

    companion object {
        fun factory(container: AppContainer, context: Context) = viewModelFactory {
            initializer { SettingsViewModel(container, context.applicationContext) }
        }
    }
}
