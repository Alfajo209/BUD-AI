package com.bud.ai

import android.app.Application
import android.content.Context
import com.bud.ai.data.preferences.AssistantSettingsRepository
import com.bud.ai.data.preferences.ThemeRepository
import com.bud.ai.data.preferences.WallpaperStore
import com.bud.ai.data.preferences.budDataStore
import com.bud.ai.data.server.BudServerClient
import com.bud.ai.data.server.ServerConfig
import com.bud.ai.data.server.ServerPlanning
import com.bud.ai.data.server.ServerRepository
import com.bud.ai.tools.device.BudTools
import kotlinx.coroutines.flow.first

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
    /** Tool registry wrapped in the executor (validation + confirmation layer). */
    val tools by lazy { BudTools.create(context) }
    val serverRepository = ServerRepository(context.budDataStore)

    private var client: Pair<ServerConfig, BudServerClient>? = null

    /** The paired BUD server if one is paired and switched on; null means "understand on the phone". */
    suspend fun serverPlanner(): ServerPlanning? {
        val state = serverRepository.state.first()
        val config = state.config?.takeIf { state.enabled } ?: return null
        client?.let { (c, cl) -> if (c == config) return cl }
        return BudServerClient(config).also { client = config to it }
    }
}
