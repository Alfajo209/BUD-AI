package com.bud.ai.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.delay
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
 * Read the returned state only inside draw or graphicsLayer lambdas: that redraws without
 * recomposing anything. [maxFps] throttles updates. Ticks are aligned to one global time grid, so
 * clocks at 60/30/15 fps all update on the same display frames instead of forcing extra frames.
 * When [enabled] is false the clock freezes, so animations stop and no frames are requested.
 */
private const val GRID_SHIFT_NANOS = 4_000_000L

@Composable
fun rememberAnimationClock(enabled: Boolean, maxFps: Int = 60): State<Float> {
    val time = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(enabled, maxFps) {
        if (!enabled) return@LaunchedEffect
        val stepNanos = 1_000_000_000L / maxFps
        val offset = time.floatValue
        var start = -1L
        var lastSlot = -1L
        // Sleep for most of each step instead of waking on every display refresh.
        val sleepMillis = (stepNanos / 1_000_000L - 20L).coerceAtLeast(0L)
        while (isActive) {
            val ticked = withFrameNanos { now ->
                if (start < 0) start = now
                // The same small shift for every rate keeps all grids aligned while keeping
                // vsync jitter away from slot boundaries.
                val slot = (now + GRID_SHIFT_NANOS) / stepNanos
                if (slot != lastSlot) {
                    lastSlot = slot
                    time.floatValue = offset + (now - start) / 1_000_000_000f
                    true
                } else {
                    false
                }
            }
            if (ticked && sleepMillis > 0) delay(sleepMillis)
        }
    }
    return time
}
