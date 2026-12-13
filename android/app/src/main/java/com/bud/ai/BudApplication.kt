package com.bud.ai

import android.app.Application
import android.content.Context
import com.bud.ai.assistant.DeviceActions
import com.bud.ai.data.preferences.AssistantSettingsRepository
import com.bud.ai.data.preferences.ThemeRepository
import com.bud.ai.data.preferences.WallpaperStore
import com.bud.ai.data.preferences.budDataStore

class BudApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}

/** Manual dependency container for app-wide singletons. */
class AppContainer(context: Context) {
    val themeRepository = ThemeRepository(context.budDataStore)
    val settingsRepository = AssistantSettingsRepository(context.budDataStore)
    val wallpaperStore = WallpaperStore(context)
    val deviceActions by lazy { DeviceActions(context) }
}
