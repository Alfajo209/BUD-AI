package com.bud.ai.ui.navigation

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavBackStackEntry
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.bud.ai.AppContainer
import com.bud.ai.ui.assistant.AssistantViewModel
import com.bud.ai.ui.capabilities.CapabilitiesScreen
import com.bud.ai.ui.components.CosmicBackground
import com.bud.ai.ui.conversation.ConversationScreen
import com.bud.ai.ui.home.HomeScreen
import com.bud.ai.ui.settings.SettingsScreen
import com.bud.ai.ui.theme.BudMotion
import com.bud.ai.ui.theme.BudTheme
import com.bud.ai.ui.themestudio.ThemeStudioScreen

object Routes {
    const val HOME = "home"
    const val CONVERSATION = "conversation"
    const val SETTINGS = "settings"
    const val THEME_STUDIO = "theme_studio"
    const val CAPABILITIES = "capabilities"
}

/** Root of BUD's UI: one shared cosmic background behind all screens. */
@Composable
fun BudApp(container: AppContainer) {
    val context = LocalContext.current
    // Activity-scoped, so home and conversation share one assistant session.
    val assistant: AssistantViewModel = viewModel(factory = AssistantViewModel.factory(container, context))
    val nav = rememberNavController()
    val animate = BudTheme.prefs.animationsEnabled
    // An entry point asked BUD to listen while another screen is open: go back to the home screen, which listens.
    val listenRequest by assistant.listenRequests.collectAsStateWithLifecycle()
    LaunchedEffect(listenRequest) {
        val route = nav.currentDestination?.route
        if (listenRequest > 0 && route != null && route != Routes.HOME && route != Routes.CONVERSATION) {
            nav.popBackStack(Routes.HOME, inclusive = false)
        }
    }

    Box(Modifier.fillMaxSize()) {
        CosmicBackground(Modifier.fillMaxSize())
        NavHost(
            navController = nav,
            startDestination = Routes.HOME,
            enterTransition = { if (animate) enter(forward = true) else EnterTransition.None },
            exitTransition = { if (animate) exit(forward = true) else ExitTransition.None },
            popEnterTransition = { if (animate) enter(forward = false) else EnterTransition.None },
            popExitTransition = { if (animate) exit(forward = false) else ExitTransition.None },
        ) {
            composable(Routes.HOME) { entry ->
                HomeScreen(
                    viewModel = assistant,
                    onOpenConversation = { entry.ifResumed { nav.navigate(Routes.CONVERSATION) } },
                    onOpenSettings = { entry.ifResumed { nav.navigate(Routes.SETTINGS) } },
                    onOpenCapabilities = { entry.ifResumed { nav.navigate(Routes.CAPABILITIES) } },
                )
            }
            composable(Routes.CONVERSATION) { entry ->
                ConversationScreen(assistant, onBack = { entry.ifResumed { nav.popBackStack() } })
            }
            composable(Routes.SETTINGS) { entry ->
                SettingsScreen(
                    container = container,
                    assistant = assistant,
                    onBack = { entry.ifResumed { nav.popBackStack() } },
                    onOpenThemeStudio = { entry.ifResumed { nav.navigate(Routes.THEME_STUDIO) } },
                    onOpenCapabilities = { entry.ifResumed { nav.navigate(Routes.CAPABILITIES) } },
                )
            }
            composable(Routes.CAPABILITIES) { entry ->
                CapabilitiesScreen(container, onBack = { entry.ifResumed { nav.popBackStack() } })
            }
            composable(Routes.THEME_STUDIO) { entry ->
                ThemeStudioScreen(container, onBack = { entry.ifResumed { nav.popBackStack() } })
            }
        }
    }
}

/** Ignores repeated taps while a screen transition is in progress. */
private inline fun NavBackStackEntry.ifResumed(block: () -> Unit) {
    if (lifecycle.currentState == Lifecycle.State.RESUMED) block()
}

private fun AnimatedContentTransitionScope<NavBackStackEntry>.enter(forward: Boolean): EnterTransition =
    fadeIn(tween(BudMotion.Medium)) +
        slideInHorizontally(tween(BudMotion.Medium, easing = BudMotion.Emphasized)) { w -> if (forward) w / 10 else -w / 10 }

private fun AnimatedContentTransitionScope<NavBackStackEntry>.exit(forward: Boolean): ExitTransition =
    fadeOut(tween(BudMotion.Short)) +
        slideOutHorizontally(tween(BudMotion.Medium, easing = BudMotion.Emphasized)) { w -> if (forward) -w / 10 else w / 10 }

