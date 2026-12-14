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
import com.bud.ai.data.server.BudServerClient
import com.bud.ai.data.server.ServerPairing
import com.bud.ai.data.server.ServerState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(private val container: AppContainer, context: Context) : ViewModel() {

    val theme: StateFlow<ThemePreferences> = container.themeRepository.preferences
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ThemePreferences())
    val settings: StateFlow<AssistantSettings> = container.settingsRepository.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AssistantSettings())

    fun setThemeMode(mode: ThemeMode) = viewModelScope.launch { container.themeRepository.setThemeMode(mode) }
    fun setAnimations(enabled: Boolean) = viewModelScope.launch { container.themeRepository.setAnimationsEnabled(enabled) }
    fun setSpeakMode(value: SpeakMode) = viewModelScope.launch { container.settingsRepository.setSpeakMode(value) }
    fun setSpeechRate(value: Float) = viewModelScope.launch { container.settingsRepository.setSpeechRate(value) }
    fun setSpeechPitch(value: Float) = viewModelScope.launch { container.settingsRepository.setSpeechPitch(value) }
    fun setVoiceName(value: String?) = viewModelScope.launch { container.settingsRepository.setVoiceName(value) }
    fun setRecognitionLanguage(value: RecognitionLanguage) = viewModelScope.launch { container.settingsRepository.setRecognitionLanguage(value) }
    fun setPreferOnDevice(value: Boolean) = viewModelScope.launch { container.settingsRepository.setPreferOnDevice(value) }
    fun setShowTimestamps(value: Boolean) = viewModelScope.launch { container.settingsRepository.setShowTimestamps(value) }

    // ---------------------------------------------------------------- BUD server (Phase 8)

    val server: StateFlow<ServerState> = container.serverRepository.state
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ServerState())
    private val _serverCheck = MutableStateFlow<ServerCheck>(ServerCheck.Idle)
    val serverCheck: StateFlow<ServerCheck> = _serverCheck.asStateFlow()

    /** Saves the pairing only after the server answered over the pinned connection and accepted the token. */
    fun pairServer(code: String) = viewModelScope.launch {
        when (val parsed = ServerPairing.parse(code)) {
            is ServerPairing.Parsed.Bad -> _serverCheck.value = ServerCheck.Problem(parsed.reason)
            is ServerPairing.Parsed.Ok -> {
                _serverCheck.value = ServerCheck.Checking
                val problem = BudServerClient(parsed.config).check()
                _serverCheck.value = if (problem == null) {
                    container.serverRepository.save(parsed.config)
                    ServerCheck.Ok("Paired. The server answered and accepted this phone.")
                } else {
                    ServerCheck.Problem("Not paired: $problem.")
                }
            }
        }
    }

    fun testServer() = viewModelScope.launch {
        val config = container.serverRepository.state.first().config ?: return@launch
        _serverCheck.value = ServerCheck.Checking
        val problem = BudServerClient(config).check()
        _serverCheck.value = if (problem == null) ServerCheck.Ok("Connected. The model is loaded.") else ServerCheck.Problem("Can't use the server: $problem.")
    }

    fun setServerEnabled(value: Boolean) = viewModelScope.launch { container.serverRepository.setEnabled(value) }

    fun forgetServer() = viewModelScope.launch {
        container.serverRepository.forget()
        _serverCheck.value = ServerCheck.Idle
    }

    companion object {
        fun factory(container: AppContainer, context: Context) = viewModelFactory {
            initializer { SettingsViewModel(container, context.applicationContext) }
        }
    }
}
