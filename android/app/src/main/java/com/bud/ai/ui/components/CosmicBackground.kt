package com.bud.ai.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.bud.ai.data.preferences.ThemePreferences
import com.bud.ai.data.preferences.WallpaperOption
import com.bud.ai.ui.theme.BudColors
import com.bud.ai.ui.theme.BudPalette
import com.bud.ai.ui.theme.BudTheme
import com.bud.ai.ui.theme.rememberAnimationClock
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

private const val MAX_STARS = 320
private const val MAX_FLARES = 6
private const val TWINKLE_GROUPS = 4
private val groupSpeed = floatArrayOf(0.9f, 1.35f, 0.7f, 1.7f)
private val groupPhase = floatArrayOf(0f, 1.7f, 3.1f, 4.6f)

private class Star(val x: Float, val y: Float, val big: Boolean, val blue: Boolean, val group: Int)
private class Flare(val x: Float, val y: Float, val size: Float, val period: Float, val phase: Float)
private class Cloud(val x: Float, val y: Float, val radius: Float, val drift: Float)
private class StarField(val stars: List<Star>, val dust: List<Offset>, val flares: List<Flare>, val clouds: List<Cloud>)

private fun generateStarField(seed: Int): StarField {
    val rnd = Random(seed)
    val stars = List(MAX_STARS) {
        Star(rnd.nextFloat(), rnd.nextFloat(), big = rnd.nextFloat() < 0.12f, blue = rnd.nextFloat() < 0.35f, group = rnd.nextInt(TWINKLE_GROUPS))
    }
    // Cosmic dust concentrates along a soft diagonal band.
    val dust = List(160) {
        val x = rnd.nextFloat()
        val spread = (rnd.nextFloat() + rnd.nextFloat() + rnd.nextFloat() - 1.5f) * 0.22f
        Offset(x, (0.2f + 0.55f * x + spread).coerceIn(0f, 1f))
    }
    val flares = List(MAX_FLARES) {
        Flare(
            x = 0.06f + rnd.nextFloat() * 0.88f,
            y = 0.04f + rnd.nextFloat() * 0.92f,
            size = 0.6f + rnd.nextFloat() * 0.4f,
            period = 7f + rnd.nextFloat() * 8f,
            phase = rnd.nextFloat() * 15f,
        )
    }
    val clouds = listOf(
        Cloud(0.18f, 0.28f, 0.55f, 0.7f),
        Cloud(0.85f, 0.62f, 0.6f, 1.1f),
        Cloud(0.45f, 0.9f, 0.5f, 0.9f),
    )
    return StarField(stars, dust, flares, clouds)
}

/**
 * BUD's cosmic background: OLED base, white and electric-blue stars that twinkle in groups,
 * cosmic dust, occasional four-point flares and a faint blue illumination.
 *
 * Everything is procedural (no wallpaper bitmaps) and drawn in a single canvas pass. The
 * animation clock is read only during drawing, so it never triggers recomposition.
 */
@Composable
fun CosmicBackground(
    modifier: Modifier = Modifier,
    prefs: ThemePreferences = BudTheme.prefs,
    palette: BudPalette = BudTheme.palette,
    animate: Boolean = prefs.animationsEnabled,
    imageMaxDimension: Int = 1440,
) {
    val field = remember { generateStarField(seed = 2024) }
    val wallpaper = prefs.wallpaper
    val intensity = if (wallpaper == WallpaperOption.SOLID) 0f else prefs.starIntensity
    // Stars twinkle slowly, so 15 fps is visually smooth and far cheaper than 60.
    val clock = rememberAnimationClock(enabled = animate && intensity > 0f, maxFps = 15)
    val image = if (wallpaper == WallpaperOption.CUSTOM) {
        rememberWallpaperImage(prefs.customWallpaperPath, imageMaxDimension).value
    } else {
        null
    }

    Box(modifier) {
        // Layer 1: everything that never moves. Its own graphics layer, recorded once per size/theme
        // change, so animation elsewhere on screen never re-draws these full-screen gradients.
        Box(
            Modifier
                .matchParentSize()
                // Offscreen = Android caches this layer as a texture and reuses it every frame,
                // instead of re-rasterising full-screen gradients (the GPU bottleneck on Mali-G52).
                .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                .drawWithCache {
                    val w = size.width
                    val h = size.height
                    val illumination = Brush.radialGradient(
                        listOf(palette.illumination.copy(alpha = palette.illuminationStrength), Color.Transparent),
                        center = Offset(w * 0.5f, h * 0.36f),
                        radius = max(w, h) * 0.62f,
                    )
                    val horizon = Brush.verticalGradient(
                        0.7f to Color.Transparent,
                        1f to palette.illumination.copy(alpha = palette.illuminationStrength * 0.45f),
                    )
                    val dust = field.dust.take((field.dust.size * intensity).roundToInt()).map { Offset(it.x * w, it.y * h) }
                    val dustPx = 1.4.dp.toPx()
                    onDrawBehind {
                        drawRect(palette.background)
                        if (image != null) {
                            drawCropped(image)
                            drawRect(palette.wallpaperScrim)
                        }
                        drawRect(illumination)
                        drawRect(horizon)
                        if (wallpaper == WallpaperOption.COSMIC_STARS || wallpaper == WallpaperOption.NEBULA_DRIFT) {
                            val nebula = wallpaper == WallpaperOption.NEBULA_DRIFT
                            field.clouds.forEachIndexed { i, c ->
                                val center = Offset(c.x * w, c.y * h)
                                val radius = c.radius * max(w, h) * (if (nebula) 0.75f else 0.55f)
                                val color = when {
                                    !nebula -> palette.dust
                                    i == 0 -> palette.accent
                                    i == 1 -> BudColors.NebulaViolet
                                    else -> palette.starBlue
                                }
                                val alpha = (if (nebula) 0.22f else 0.07f) * intensity.coerceAtLeast(0.35f) *
                                    (if (palette.isDark) 1f else 0.6f)
                                drawCircle(
                                    Brush.radialGradient(listOf(color.copy(alpha = alpha), Color.Transparent), center, radius),
                                    radius = radius,
                                    center = center,
                                )
                            }
                        }
                        if (dust.isNotEmpty()) {
                            drawPoints(dust, PointMode.Points, palette.dust.copy(alpha = 0.22f * palette.starBrightness), dustPx, StrokeCap.Round)
                        }
                    }
                },
        )

        // Layer 2: twinkling stars and flares, the only part redrawn over time.
        if (intensity > 0f) {
            Box(
                Modifier
                    .matchParentSize()
                    .graphicsLayer()
                    .drawWithCache {
                        val w = size.width
                        val h = size.height
                        val starCount = (MAX_STARS * intensity).roundToInt()
                        // Bucket stars by (group, size, colour) so each bucket is one drawPoints call.
                        val buckets = Array(TWINKLE_GROUPS * 4) { ArrayList<Offset>() }
                        field.stars.take(starCount).forEach { s ->
                            val idx = s.group * 4 + (if (s.big) 2 else 0) + (if (s.blue) 1 else 0)
                            buckets[idx].add(Offset(s.x * w, s.y * h))
                        }
                        val flares = field.flares.take(ceil(MAX_FLARES * intensity).toInt())
                        val smallPx = 1.1.dp.toPx()
                        val bigPx = 2.dp.toPx()
                        val flareUnit = sparklePath(Offset.Zero, 1f, 0.07f)
                        // Flares scale down on small canvases (thumbnails, previews).
                        val flarePx = minOf(9.dp.toPx(), minOf(w, h) * 0.03f)
                        val flareColor = if (palette.isDark) Color.White else palette.accent

                        onDrawBehind {
                            val t = clock.value
                            for (g in 0 until TWINKLE_GROUPS) {
                                val twinkle = 0.55f + 0.45f * sin(t * groupSpeed[g] + groupPhase[g])
                                for (variant in 0 until 4) {
                                    val pts = buckets[g * 4 + variant]
                                    if (pts.isEmpty()) continue
                                    val big = variant >= 2
                                    val blue = variant % 2 == 1
                                    val base = if (big) 1f else 0.7f
                                    val color = if (blue) palette.starBlue else palette.starWhite
                                    drawPoints(
                                        pts,
                                        PointMode.Points,
                                        color.copy(alpha = (color.alpha * base * twinkle * palette.starBrightness).coerceIn(0f, 1f)),
                                        if (big) bigPx else smallPx,
                                        StrokeCap.Round,
                                    )
                                }
                            }
                            flares.forEach { f ->
                                // Each flare rests as a soft star and briefly flares once per period.
                                val p = ((t + f.phase) % f.period) / f.period
                                val flash = if (!animate) 0.5f else if (p < 0.12f) sin(p / 0.12f * PI.toFloat()) else 0f
                                val strength = 0.28f + 0.72f * flash
                                val cx = f.x * w
                                val cy = f.y * h
                                val r = flarePx * f.size * (0.7f + 0.8f * flash)
                                drawCircle(
                                    Brush.radialGradient(listOf(palette.starBlue.copy(alpha = 0.35f * strength), Color.Transparent), Offset(cx, cy), r * 1.4f),
                                    radius = r * 1.4f,
                                    center = Offset(cx, cy),
                                )
                                withTransform({
                                    translate(cx, cy)
                                    scale(r, r, pivot = Offset.Zero)
                                }) {
                                    drawPath(flareUnit, flareColor.copy(alpha = strength * palette.starBrightness.coerceAtLeast(0.6f)))
                                }
                            }
                        }
                    },
            )
        }
    }
}

/** Draws [image] centre-cropped to fill the canvas. */
private fun DrawScope.drawCropped(image: ImageBitmap) {
    val iw = image.width.toFloat()
    val ih = image.height.toFloat()
    val scale = max(size.width / iw, size.height / ih)
    val srcW = (size.width / scale).roundToInt().coerceAtMost(image.width)
    val srcH = (size.height / scale).roundToInt().coerceAtMost(image.height)
    drawImage(
        image,
        srcOffset = IntOffset((image.width - srcW) / 2, (image.height - srcH) / 2),
        srcSize = IntSize(srcW, srcH),
        dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
    )
}
