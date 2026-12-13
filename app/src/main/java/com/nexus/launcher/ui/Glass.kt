package com.nexus.launcher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

internal val Night = Color(0xFF07111E)
internal val Ice = Color(0xFFBFEAFF)
internal val Cyan = Color(0xFF69CFFF)
internal val GlassText = Color(0xFFF4F9FF)
internal val MutedText = Color(0xFFB7C7D8)

internal fun Modifier.liquidGlass(
    radius: Dp = 28.dp,
    strength: Float = 1f,
): Modifier {
    val shape = RoundedCornerShape(radius)
    val alpha = strength.coerceIn(0.35f, 1.25f)
    return this
        .shadow(18.dp * alpha, shape, clip = false)
        .background(
            Brush.linearGradient(
                listOf(
                    Color.White.copy(alpha = 0.19f * alpha),
                    Color(0xFFB4E5FF).copy(alpha = 0.09f * alpha),
                    Color(0xFF182A42).copy(alpha = 0.47f * alpha),
                ),
            ),
            shape,
        )
        .border(
            width = 1.dp,
            brush = Brush.linearGradient(
                listOf(Color.White.copy(alpha = 0.62f), Color.White.copy(alpha = 0.07f), Cyan.copy(alpha = 0.26f)),
            ),
            shape = shape,
        )
}
