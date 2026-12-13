package com.bud.ai.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.bud.ai.ui.theme.BudColors
import com.bud.ai.ui.theme.BudTheme
import com.bud.ai.ui.theme.WordmarkStyle

const val BUD_TAGLINE = "Your phone. Your intelligence. Your control."

// Sweep order starts at 3 o'clock, clockwise: right = yellow, bottom = green, left = blue, top = red.
private val LogoSweep = listOf(BudColors.LogoYellow, BudColors.LogoGreen, BudColors.LogoBlue, BudColors.LogoRed, BudColors.LogoYellow)

/**
 * Builds BUD's four-point concave sparkle into [path].
 * [concavity] controls how deeply each side curves inwards (smaller = thinner points).
 */
@Suppress("DEPRECATION")
fun sparklePath(center: Offset, radius: Float, concavity: Float = 0.12f, path: Path = Path()): Path {
    val (cx, cy) = center
    val c = radius * concavity
    path.reset()
    path.moveTo(cx, cy - radius)
    path.quadraticBezierTo(cx + c, cy - c, cx + radius, cy)
    path.quadraticBezierTo(cx + c, cy + c, cx, cy + radius)
    path.quadraticBezierTo(cx - c, cy + c, cx - radius, cy)
    path.quadraticBezierTo(cx - c, cy - c, cx, cy - radius)
    path.close()
    return path
}

/** BUD's sparkle mark with its red–yellow–green–blue gradient. */
@Composable
fun BudLogo(modifier: Modifier = Modifier, size: Dp = 32.dp, glow: Boolean = true) {
    Canvas(modifier.size(size).semantics { contentDescription = "BUD AI logo" }) {
        val r = this.size.minDimension / 2f
        if (glow) {
            drawCircle(
                Brush.radialGradient(listOf(BudColors.LogoBlue.copy(alpha = 0.35f), Color.Transparent), center, r),
                radius = r,
            )
        }
        val starR = r * 0.94f
        drawPath(
            sparklePath(center, starR, 0.11f),
            Brush.sweepGradient(LogoSweep, center),
        )
        drawCircle(
            Brush.radialGradient(listOf(Color.White.copy(alpha = 0.7f), Color.Transparent), center, r * 0.22f),
            radius = r * 0.22f,
        )
    }
}

/** "BUD AI" wordmark. */
@Composable
fun BudWordmark(modifier: Modifier = Modifier, style: TextStyle = WordmarkStyle) {
    val palette = BudTheme.palette
    Row(modifier.semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
        Text("BUD", style = style, color = palette.textPrimary)
        Spacer(Modifier.width(6.dp))
        Text("AI", style = style, color = palette.accentText)
    }
}

/** Logo + wordmark, optionally with the official tagline. */
@Composable
fun BudBrand(
    modifier: Modifier = Modifier,
    logoSize: Dp = 30.dp,
    showTagline: Boolean = false,
    style: TextStyle = WordmarkStyle,
) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        BudLogo(size = logoSize)
        Spacer(Modifier.width(10.dp))
        Column(verticalArrangement = Arrangement.Center) {
            BudWordmark(style = style)
            if (showTagline) {
                Text(BUD_TAGLINE, style = MaterialTheme.typography.labelSmall, color = BudTheme.palette.textMuted)
            }
        }
    }
}
