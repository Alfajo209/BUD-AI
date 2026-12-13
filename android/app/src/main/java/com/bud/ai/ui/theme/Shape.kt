package com.bud.ai.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

val BudShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

object BudShape {
    val Pill = RoundedCornerShape(50)
    val Panel = RoundedCornerShape(22.dp)
    val Card = RoundedCornerShape(18.dp)
    val UserBubble = RoundedCornerShape(20.dp, 20.dp, 6.dp, 20.dp)
    val BudBubble = RoundedCornerShape(20.dp, 20.dp, 20.dp, 6.dp)
}
