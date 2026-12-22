package com.nexus.launcher.ui

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nexus.launcher.data.BadgeStyle

/** Which apps currently have a notification, and how the launcher marks them. */
internal data class BadgeState(val packages: Set<String>, val style: BadgeStyle)

internal val LocalBadges = compositionLocalOf { BadgeState(emptySet(), BadgeStyle.OUTLINE) }

internal val BadgeOrange = Color(0xFFFF9500)

/** Orange outline around the icon, or an orange dot in its top right corner. */
internal fun Modifier.notificationBadge(active: Boolean, style: BadgeStyle, corner: Dp): Modifier {
    if (!active || style == BadgeStyle.OFF) return this
    return drawWithContent {
        drawContent()
        when (style) {
            BadgeStyle.OUTLINE -> {
                val width = 2.4.dp.toPx()
                drawRoundRect(
                    color = BadgeOrange,
                    topLeft = Offset(width / 2f, width / 2f),
                    size = Size(size.width - width, size.height - width),
                    cornerRadius = CornerRadius(corner.toPx()),
                    style = Stroke(width),
                )
            }

            BadgeStyle.DOT -> {
                val radius = (size.minDimension * 0.15f).coerceIn(4.dp.toPx(), 9.dp.toPx())
                val ring = 1.6.dp.toPx()
                val center = Offset(size.width - radius - ring, radius + ring)
                drawCircle(Color.White, radius + ring, center)
                drawCircle(BadgeOrange, radius, center)
            }

            BadgeStyle.OFF -> Unit
        }
    }
}
