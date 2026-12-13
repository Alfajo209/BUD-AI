package com.bud.ai.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.isActive

object BudMotion {
    const val Short = 180
    const val Medium = 320
    const val Long = 600
    val Emphasized = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    val Standard = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)
}

/**
 * A running clock in seconds for continuous canvas effects.
 *
 * Read the returned state only inside draw lambdas: that redraws the canvas each frame without
 * recomposing anything. [maxFps] throttles updates for slow-moving effects such as the star field.
 * When [enabled] is false the clock freezes, so animations stop and no frames are requested.
 */
@Composable
fun rememberAnimationClock(enabled: Boolean, maxFps: Int = 60): State<Float> {
    val time = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(enabled, maxFps) {
        if (!enabled) return@LaunchedEffect
        val minStep = 1f / maxFps
        val offset = time.floatValue
        val start = withFrameNanos { it }
        while (isActive) {
            withFrameNanos { now ->
                val t = offset + (now - start) / 1_000_000_000f
                if (t - time.floatValue >= minStep * 0.9f) time.floatValue = t
            }
        }
    }
    return time
}
