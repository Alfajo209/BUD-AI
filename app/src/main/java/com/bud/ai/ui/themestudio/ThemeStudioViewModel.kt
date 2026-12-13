package com.bud.ai.ui.themestudio

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.bud.ai.AppContainer
import com.bud.ai.data.preferences.ThemePreferences
import com.bud.ai.data.preferences.ThemeRepository
import com.bud.ai.data.preferences.WallpaperOption
import com.bud.ai.data.preferences.WallpaperStore
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Theme Studio edits a draft copy of the theme. The live preview renders the draft; nothing
 * changes app-wide (or on disk) until [apply].
 */
class ThemeStudioViewModel(
    private val repository: ThemeRepository,
    private val wallpapers: WallpaperStore,
) : ViewModel() {

    val saved: StateFlow<ThemePreferences?> = repository.preferences
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val _draft = MutableStateFlow<ThemePreferences?>(null)
    val draft: StateFlow<ThemePreferences?> = _draft.asStateFlow()

    private val _importing = MutableStateFlow(false)
    val importing: StateFlow<Boolean> = _importing.asStateFlow()

    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()

    init {
        viewModelScope.launch { _draft.value = repository.preferences.first() }
    }

    fun update(transform: (ThemePreferences) -> ThemePreferences) = _draft.update { it?.let(transform) }

    fun importWallpaper(uri: Uri) = viewModelScope.launch {
        _importing.value = true
        runCatching { wallpapers.import(uri) }
            .onSuccess { path -> update { it.copy(wallpaper = WallpaperOption.CUSTOM, customWallpaperPath = path) } }
            .onFailure { _messages.send("Couldn't import that image.") }
        _importing.value = false
    }

    fun apply() = viewModelScope.launch {
        val d = _draft.value ?: return@launch
        repository.save(d)
        wallpapers.cleanUp(keepPath = d.customWallpaperPath)
        _messages.send("Theme applied")
    }

    fun discard() {
        _draft.value = saved.value
    }

    fun restoreDefaults() = viewModelScope.launch {
        repository.restoreDefaults()
        wallpapers.cleanUp(keepPath = null)
        _draft.value = ThemePreferences()
        _messages.send("Default Cosmic Blue theme restored")
    }

    companion object {
        fun factory(container: AppContainer) = viewModelFactory {
            initializer { ThemeStudioViewModel(container.themeRepository, container.wallpaperStore) }
        }
    }
}
