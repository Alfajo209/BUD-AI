package com.bud.ai

import android.graphics.Color
import android.content.Intent
import android.os.Bundle
import androidx.activity.viewModels
import com.bud.ai.ui.assistant.AssistantViewModel
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bud.ai.data.preferences.ThemeMode
import com.bud.ai.ui.navigation.BudApp
import com.bud.ai.ui.theme.BudTheme
import androidx.compose.ui.graphics.Color as ComposeColor

class MainActivity : ComponentActivity() {
    // Same activity-scoped instance that BudApp gets from viewModel().
    private val assistant: AssistantViewModel by viewModels {
        AssistantViewModel.factory((application as BudApplication).container, this)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val container = (application as BudApplication).container
        if (savedInstanceState == null) handleEntry(intent)

        setContent {
            val prefs by container.themeRepository.preferences.collectAsStateWithLifecycle(initialValue = null)
            val current = prefs
            if (current == null) {
                // Saved theme not read yet (a few ms): keep the OLED-black window.
                Box(Modifier.fillMaxSize().background(ComposeColor.Black))
            } else {
                val light = current.themeMode == ThemeMode.LIGHT
                LaunchedEffect(light) {
                    val style = if (light) {
                        SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.dark(Color.TRANSPARENT)
                    }
                    enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                }
                BudTheme(current) { BudApp(container) }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleEntry(intent)
    }

    /** Assistant gesture, "Talk to BUD" shortcut and the Quick Settings tile all start push-to-talk. */
    private fun handleEntry(intent: Intent?) {
        if (intent?.action == Intent.ACTION_ASSIST || intent?.action == ACTION_LISTEN) assistant.requestListen()
    }

    companion object {
        const val ACTION_LISTEN = "com.bud.ai.action.LISTEN"
    }
}
