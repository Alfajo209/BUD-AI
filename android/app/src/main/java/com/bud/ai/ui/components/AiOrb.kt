package com.bud.ai.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.bud.ai.assistant.OrbState
import com.bud.ai.data.preferences.OrbStyle
import com.bud.ai.ui.theme.BudColors
import com.bud.ai.ui.theme.BudTheme
import com.bud.ai.ui.theme.rememberAnimationClock
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

private const val TAU = (2 * PI).toFloat()

/** Mutable per-orb scratch objects, reused across frames to avoid allocation. */
private class OrbScratch {
    val clip = Path()
    val wave = Path()
    val check = Path()
    val checkPart = Path()
    val measure = PathMeasure()
    var lastT = 0f
    /** Smoothed microphone level. */
    var level = 0f
    var phase = 0f
}

/**
 * BUD's animated assistant orb.
 *
 * [state] comes from the assistant's execution pipeline; [progress] (0..1) drives the
 * EXECUTING ring when the task reports it. All motion is drawn on a single canvas.
 */
@Composable
fun AiOrb(
    state: OrbState,
    modifier: Modifier = Modifier,
    progress: Float? = null,
    /** Live microphone level 0..1 while listening. Read during drawing only, so it never recomposes. */
    level: () -> Float = { 0f },
    style: OrbStyle = BudTheme.prefs.orbStyle,
    animationsEnabled: Boolean = BudTheme.prefs.animationsEnabled,
) {
    val palette = BudTheme.palette
    // Idle and error motion is slow: 30 fps is enough. Active states get 60 fps.
    val calm = state == OrbState.IDLE || state == OrbState.ERROR || state == OrbState.WAITING_CONFIRMATION
    val clock = rememberAnimationClock(animationsEnabled, maxFps = if (calm) 30 else 60)
    val scratch = remember { OrbScratch() }
    // Time the current state began; read without subscribing so the clock never recomposes us.
    val stateStart = remember(state) { Snapshot.withoutReadObservation { clock.value } }

    val targetColor = when (state) {
        OrbState.ERROR -> palette.error
        OrbState.SUCCESS -> lerp(palette.accent, palette.success, 0.55f)
        OrbState.WAITING_CONFIRMATION -> lerp(palette.accent, BudColors.Attention, 0.6f)
        else -> palette.accent
    }
    val color by animateColorAsState(targetColor, tween(600), label = "orbColor")
    val energy by animateFloatAsState(
        when (state) {
            OrbState.IDLE -> 0.38f
            OrbState.LISTENING -> 0.8f
            OrbState.PROCESSING -> 1f
            OrbState.PLANNING -> 0.75f
            OrbState.EXECUTING -> 0.85f
            OrbState.SPEAKING -> 0.9f
            OrbState.WAITING_CONFIRMATION -> 0.6f
            OrbState.SUCCESS -> 0.8f
            OrbState.ERROR -> 0.45f
        },
        tween(700),
        label = "orbEnergy",
    )
    val flowSpeed by animateFloatAsState(
        when (state) {
            OrbState.IDLE -> 0.35f
            OrbState.LISTENING -> 0.9f
            OrbState.PROCESSING -> 2.2f
            OrbState.PLANNING -> 0.9f
            OrbState.EXECUTING -> 1.3f
            OrbState.SPEAKING -> 1.1f
            OrbState.WAITING_CONFIRMATION -> 0.4f
            OrbState.SUCCESS -> 0.6f
            OrbState.ERROR -> 0.2f
        },
        tween(800),
        label = "orbFlow",
    )
    val progressAnim by animateFloatAsState(progress ?: 0f, tween(400), label = "orbProgress")
    val isLight = !palette.isDark

    val glowScale = (if (style == OrbStyle.MINIMAL) 0.6f else 1f) * (if (isLight) 0.7f else 1f)

    Box(modifier.semantics { contentDescription = "BUD assistant: ${state.statusLabel}" }) {
        // Glow: the largest painted area, so it is rasterised once into a cached offscreen layer.
        // Breathing and energy only change the layer's scale/alpha, which costs no re-painting.
        Canvas(
            Modifier
                .matchParentSize()
                .graphicsLayer {
                    compositingStrategy = CompositingStrategy.Offscreen
                    val t = clock.value
                    val e = if (animationsEnabled) t - stateStart else 10f
                    val s = breathe(state, t, e) * (1.85f + 0.2f * energy) / GLOW_MAX
                    scaleX = s
                    scaleY = s
                    alpha = energy.coerceIn(0f, 1f)
                },
        ) {
            val glowR = size.minDimension * 0.3f * GLOW_MAX
            val c = color
            drawCircle(
                Brush.radialGradient(
                    0f to c.copy(alpha = 0.45f * glowScale),
                    0.5f to c.copy(alpha = 0.14f * glowScale),
                    1f to Color.Transparent,
                    center = center,
                    radius = glowR,
                ),
                radius = glowR,
            )
        }

        // Everything that genuinely changes every frame.
        Canvas(Modifier.matchParentSize().graphicsLayer()) {
            drawOrbBody(state, style, color, clock.value, stateStart, animationsEnabled, flowSpeed, progress, progressAnim, level(), scratch)
        }
    }
}

/** Largest glow radius as a multiple of the core radius (energy = 1). */
private const val GLOW_MAX = 2.05f

private fun breathe(state: OrbState, t: Float, e: Float): Float = when (state) {
    OrbState.IDLE -> 1f + 0.02f * sin(t * 1.3f)
    OrbState.LISTENING -> 1f + 0.03f * sin(t * 3f)
    OrbState.SPEAKING -> 1f + 0.045f * abs(sin(t * 5.2f)) * (0.6f + 0.4f * sin(t * 1.7f))
    OrbState.SUCCESS -> 1f + 0.06f * (1f - (e / 0.6f)).coerceIn(0f, 1f)
    OrbState.ERROR -> 1f + 0.012f * sin(t * 2f)
    OrbState.WAITING_CONFIRMATION -> 1f + 0.025f * sin(t * 1.8f)
    else -> 1f + 0.015f * sin(t * 2.2f)
}

private fun DrawScope.drawOrbBody(
    state: OrbState,
    style: OrbStyle,
    c: Color,
    t: Float,
    stateStart: Float,
    animationsEnabled: Boolean,
    flowSpeed: Float,
    progress: Float?,
    progressAnim: Float,
    micLevel: Float,
    scratch: OrbScratch,
) {
    run {
        val e = if (animationsEnabled) t - stateStart else 10f
        val dt = (t - scratch.lastT).coerceIn(0f, 0.1f)
        scratch.lastT = t
        scratch.phase += dt * flowSpeed
        val phase = scratch.phase
        val r = size.minDimension * 0.3f * breathe(state, t, e)

        // Behind-the-core overlays.
        when (state) {
            OrbState.LISTENING -> drawListeningRings(c, r, t, animationsEnabled)
            OrbState.PLANNING -> drawParticles(c, r, phase, front = false)
            else -> Unit
        }

        drawCore(style, c, r, phase, scratch)

        // In-front overlays.
        when (state) {
            OrbState.LISTENING -> drawWaveform(r, t, micLevel, scratch)
            OrbState.PROCESSING -> drawProcessingArc(c, r, t)
            OrbState.PLANNING -> drawParticles(c, r, phase, front = true)
            OrbState.EXECUTING -> drawProgressRing(c, r, t, if (progress == null) null else progressAnim)
            OrbState.SPEAKING -> drawSpeechWave(c, r, t, scratch)
            OrbState.SUCCESS -> drawSuccess(c, r, e, scratch)
            OrbState.ERROR -> drawError(c, r, t)
            OrbState.WAITING_CONFIRMATION -> drawWaitingHalo(c, r, t)
            OrbState.IDLE -> Unit
        }
    }
}

private fun DrawScope.drawCore(style: OrbStyle, c: Color, r: Float, phase: Float, s: OrbScratch) {
    when (style) {
        OrbStyle.NEBULA -> {
            drawCircle(
                Brush.radialGradient(
                    listOf(lerp(c, Color.White, 0.55f), c, lerp(c, Color.Black, 0.6f)),
                    center = center + Offset(-0.35f * r, -0.4f * r),
                    radius = r * 1.55f,
                ),
                radius = r,
            )
            s.clip.reset()
            s.clip.addOval(Rect(center, r))
            clipPath(s.clip) {
                val blobColors = listOf(
                    lerp(c, Color(0xFF7FE7FF), 0.55f),
                    lerp(c, BudColors.NebulaViolet, 0.5f),
                    lerp(c, Color.White, 0.45f),
                )
                blobColors.forEachIndexed { i, bc ->
                    val a = phase * (1f + i * 0.35f) + i * 2.1f
                    val pos = center + Offset(cos(a), sin(a * 1.3f)) * (r * 0.45f)
                    drawCircle(
                        Brush.radialGradient(listOf(bc.copy(alpha = 0.55f), Color.Transparent), pos, r * 0.75f),
                        radius = r * 0.75f,
                        center = pos,
                    )
                }
            }
            drawCircle(
                Brush.radialGradient(
                    listOf(Color.White.copy(alpha = 0.5f), Color.Transparent),
                    center + Offset(-0.38f * r, -0.42f * r),
                    r * 0.45f,
                ),
                radius = r * 0.45f,
                center = center + Offset(-0.38f * r, -0.42f * r),
            )
            drawCircle(Color.White.copy(alpha = 0.18f), r, style = Stroke(1.dp.toPx()))
        }
        OrbStyle.HALO -> {
            drawCircle(
                Brush.radialGradient(listOf(lerp(c, Color.Black, 0.72f), lerp(c, Color.Black, 0.9f)), center, r),
                radius = r,
            )
            drawCircle(
                Brush.radialGradient(
                    0.55f to Color.Transparent,
                    0.9f to c.copy(alpha = 0.4f),
                    1f to Color.Transparent,
                    center = center,
                    radius = r,
                ),
                radius = r,
            )
            rotate(phase * 57.3f) {
                drawCircle(
                    Brush.sweepGradient(listOf(c, lerp(c, Color.White, 0.65f), c.copy(alpha = 0.35f), c), center),
                    radius = r * 0.93f,
                    style = Stroke(r * 0.13f),
                )
            }
        }
        OrbStyle.MINIMAL -> {
            drawCircle(
                Brush.verticalGradient(listOf(lerp(c, Color.White, 0.22f), lerp(c, Color.Black, 0.28f)), center.y - r, center.y + r),
                radius = r,
            )
        }
    }
}

/** Waiting for the user: a slow, steady halo — "your turn". */
private fun DrawScope.drawWaitingHalo(c: Color, r: Float, t: Float) {
    val pulse = 0.5f + 0.5f * sin(t * 1.8f)
    drawCircle(c.copy(alpha = 0.25f + 0.4f * pulse), radius = r * (1.16f + 0.04f * pulse), style = Stroke(2.dp.toPx()))
    drawCircle(c.copy(alpha = 0.12f + 0.15f * pulse), radius = r * (1.32f + 0.06f * pulse), style = Stroke(1.dp.toPx()))
}

private fun DrawScope.drawListeningRings(c: Color, r: Float, t: Float, animated: Boolean) {
    for (i in 0 until 3) {
        val p = if (animated) ((t * 0.55f + i / 3f) % 1f) else i / 3f + 0.1f
        drawCircle(
            c.copy(alpha = (1f - p) * 0.55f),
            radius = r * (1.05f + 0.75f * p),
            style = Stroke(2.dp.toPx() * (1f - p) + 0.6f),
        )
    }
}

private fun DrawScope.drawWaveform(r: Float, t: Float, micLevel: Float, s: OrbScratch) {
    // Follows the user's voice: a calm line in silence, tall waves when speaking.
    s.level += (micLevel - s.level) * 0.35f
    val amp = r * (0.05f + 0.3f * s.level) * (0.75f + 0.25f * sin(t * 2.3f))
    for (layer in 0..1) {
        s.wave.reset()
        val half = r * 0.78f
        val steps = 48
        for (k in 0..steps) {
            val x = -half + 2 * half * k / steps
            val env = 1f - (x / half) * (x / half)
            val shift = if (layer == 0) 0f else 1.3f
            val y = (if (layer == 0) amp else amp * 0.6f) * env * sin(x / r * 9f + t * 7f + shift)
            if (k == 0) s.wave.moveTo(center.x + x, center.y + y) else s.wave.lineTo(center.x + x, center.y + y)
        }
        drawPath(
            s.wave,
            Color.White.copy(alpha = if (layer == 0) 0.92f else 0.45f),
            style = Stroke(if (layer == 0) 2.5.dp.toPx() else 1.5.dp.toPx(), cap = StrokeCap.Round),
        )
    }
}

private fun DrawScope.drawProcessingArc(c: Color, r: Float, t: Float) {
    val rr = r * 1.13f
    rotate((t * 260f) % 360f) {
        drawArc(
            Brush.sweepGradient(
                0f to Color.Transparent,
                0.55f to c.copy(alpha = 0.6f),
                0.83f to lerp(c, Color.White, 0.7f),
                1f to Color.Transparent,
                center = center,
            ),
            startAngle = 0f,
            sweepAngle = 300f,
            useCenter = false,
            topLeft = center - Offset(rr, rr),
            size = Size(rr * 2, rr * 2),
            style = Stroke(3.dp.toPx(), cap = StrokeCap.Round),
        )
    }
}

private fun DrawScope.drawParticles(c: Color, r: Float, phase: Float, front: Boolean) {
    val tilts = floatArrayOf(0.44f, -0.61f)
    val particle = lerp(c, Color.White, 0.6f)
    for (k in 0..1) {
        val tilt = tilts[k]
        val dir = if (k == 0) 1f else -1f
        for (i in 0 until 8) {
            val a = phase * 0.9f * dir + i * TAU / 8f + k * 0.4f
            val depth = sin(a)
            if ((depth > 0f) != front) continue
            val ex = cos(a) * r * 1.38f
            val ey = depth * r * 0.42f
            val px = ex * cos(tilt) - ey * sin(tilt)
            val py = ex * sin(tilt) + ey * cos(tilt)
            val d01 = (depth + 1f) / 2f
            drawCircle(
                particle.copy(alpha = 0.3f + 0.65f * d01),
                radius = 2.2.dp.toPx() * (0.65f + 0.55f * d01),
                center = center + Offset(px, py),
            )
        }
    }
}

private fun DrawScope.drawProgressRing(c: Color, r: Float, t: Float, progress: Float?) {
    val rr = r * 1.22f
    val topLeft = center - Offset(rr, rr)
    val arcSize = Size(rr * 2, rr * 2)
    val stroke = 3.5.dp.toPx()
    drawCircle(c.copy(alpha = 0.18f), rr, style = Stroke(stroke))
    val (start, sweep) = if (progress != null) -90f to 360f * progress.coerceIn(0f, 1f)
    else ((t * 220f) % 360f) to (80f + 50f * sin(t * 2f))
    val headColor = lerp(c, Color.White, 0.4f)
    drawArc(headColor, start, sweep, false, topLeft, arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
    val end = Math.toRadians((start + sweep).toDouble())
    val head = center + Offset(cos(end).toFloat() * rr, sin(end).toFloat() * rr)
    drawCircle(
        Brush.radialGradient(listOf(Color.White.copy(alpha = 0.9f), Color.Transparent), head, 7.dp.toPx()),
        radius = 7.dp.toPx(),
        center = head,
    )
}

private fun DrawScope.drawSpeechWave(c: Color, r: Float, t: Float, s: OrbScratch) {
    val amp = 0.6f + 0.4f * sin(t * 3.3f)
    for (layer in 0..1) {
        s.wave.reset()
        val steps = 96
        for (k in 0..steps) {
            val th = TAU * k / steps
            val wobble = if (layer == 0) {
                0.06f * sin(6 * th + t * 5f) + 0.03f * sin(11 * th - t * 7f)
            } else {
                0.05f * sin(5 * th - t * 4f) + 0.025f * sin(9 * th + t * 6f)
            }
            val rad = r * (1.12f + wobble * amp + layer * 0.08f)
            val x = center.x + cos(th) * rad
            val y = center.y + sin(th) * rad
            if (k == 0) s.wave.moveTo(x, y) else s.wave.lineTo(x, y)
        }
        s.wave.close()
        drawPath(
            s.wave,
            lerp(c, Color.White, 0.45f).copy(alpha = if (layer == 0) 0.85f else 0.35f),
            style = Stroke(if (layer == 0) 2.dp.toPx() else 1.4.dp.toPx()),
        )
    }
}

private fun DrawScope.drawSuccess(c: Color, r: Float, e: Float, s: OrbScratch) {
    val burst = (e / 1.1f).coerceIn(0f, 1f)
    if (burst < 1f) {
        val eased = 1f - (1f - burst) * (1f - burst)
        drawCircle(
            c.copy(alpha = (1f - burst) * 0.6f),
            radius = r * (1f + 0.7f * eased),
            style = Stroke(2.5.dp.toPx() * (1f - burst) + 0.5f),
        )
    }
    s.check.reset()
    s.check.moveTo(center.x - 0.32f * r, center.y + 0.02f * r)
    s.check.lineTo(center.x - 0.08f * r, center.y + 0.26f * r)
    s.check.lineTo(center.x + 0.36f * r, center.y - 0.2f * r)
    val drawn = ((e - 0.1f) / 0.45f).coerceIn(0f, 1f)
    if (drawn <= 0f) return
    s.measure.setPath(s.check, false)
    s.checkPart.reset()
    s.measure.getSegment(0f, s.measure.length * drawn, s.checkPart, true)
    drawPath(s.checkPart, Color.White.copy(alpha = 0.95f), style = Stroke(r * 0.09f, cap = StrokeCap.Round))
}

private fun DrawScope.drawError(c: Color, r: Float, t: Float) {
    drawCircle(
        c.copy(alpha = 0.22f * (0.5f + 0.5f * sin(t * 2.5f))),
        radius = r * 1.16f,
        style = Stroke(2.dp.toPx()),
    )
    val w = r * 0.11f
    drawLine(
        Color.White.copy(alpha = 0.92f),
        center + Offset(0f, -0.3f * r),
        center + Offset(0f, 0.08f * r),
        strokeWidth = w,
        cap = StrokeCap.Round,
    )
    drawCircle(Color.White.copy(alpha = 0.92f), radius = r * 0.065f, center = center + Offset(0f, 0.3f * r))
}
