package com.nexus.launcher.ui

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

internal val Night = Color(0xFF07111E)
internal val Ice = Color(0xFFBFEAFF)
internal val Cyan = Color(0xFF69CFFF)
internal val Amber = Color(0xFFFFC857)
internal val GlassText = Color(0xFFF4F9FF)
internal val MutedText = Color(0xFFB7C7D8)

/** Everything the glass surfaces need, derived from the user's settings and the graphics mode. */
@Immutable
internal data class GlassParams(
    val opacity: Float = 1f,
    val blurRadiusPx: Float = 0f,
    val highlight: Float = 1f,
    val cornerScale: Float = 1f,
    val animScale: Float = 1f,
    val shadows: Boolean = true,
    val dynamicLight: Boolean = true,
)

/** Direction of the "light": device tilt plus a small drift from camera movement. */
@Stable
internal class LightState {
    var tiltX by mutableFloatStateOf(0f)
    var tiltY by mutableFloatStateOf(0f)
    var panX by mutableFloatStateOf(0f)
    var panY by mutableFloatStateOf(0f)
    val x: Float get() = (tiltX + panX).coerceIn(-1.5f, 1.5f)
    val y: Float get() = (tiltY + panY).coerceIn(-1.5f, 1.5f)
}

internal val LocalGlass = compositionLocalOf { GlassParams() }
internal val LocalBackdrop = compositionLocalOf<GraphicsLayer?> { null }
internal val LocalLight = compositionLocalOf { LightState() }

internal fun <T> glassSpec(scale: Float, baseMs: Int = 260): AnimationSpec<T> =
    if (scale <= 0.05f) snap() else tween((baseMs / scale.coerceIn(0.3f, 2f)).toInt())

/**
 * Liquid-glass surface: blurred copy of whatever is behind it (when a backdrop is available),
 * a tint, a moving specular sheen and a bright edge.
 */
@Composable
internal fun Modifier.liquidGlass(
    radius: Dp = 28.dp,
    strength: Float = 1f,
    blur: Boolean = true,
    blurScale: Float = 1f,
): Modifier {
    val p = LocalGlass.current
    val backdrop = LocalBackdrop.current
    val light = LocalLight.current
    val shape = RoundedCornerShape(radius * p.cornerScale)
    val blurPx = p.blurRadiusPx * blurScale
    val useBlur = blur && backdrop != null && blurPx > 0.5f && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val blurLayer = if (useBlur) rememberGraphicsLayer() else null
    val blurEffect = remember(blurPx) { BlurEffect(blurPx, blurPx, TileMode.Clamp) }
    var origin by remember { mutableStateOf(Offset.Zero) }
    val a = (p.opacity * strength).coerceIn(0.2f, 1.7f)
    val hi = p.highlight
    val dynamic = p.dynamicLight

    return this
        .then(if (useBlur) Modifier.onGloballyPositioned { origin = it.positionInRoot() } else Modifier)
        .then(if (p.shadows) Modifier.shadow(16.dp * a.coerceAtMost(1.2f), shape, clip = false) else Modifier)
        .drawBehind {
            val w = size.width
            val h = size.height
            if (w <= 1f || h <= 1f) return@drawBehind
            val cr = CornerRadius(radius.toPx() * p.cornerScale)

            if (blurLayer != null && backdrop != null) {
                val pad = blurPx * 2f
                blurLayer.renderEffect = blurEffect
                blurLayer.record(
                    size = IntSize(
                        (w + pad * 2f).toInt().coerceAtLeast(1),
                        (h + pad * 2f).toInt().coerceAtLeast(1),
                    ),
                ) {
                    translate(left = pad - origin.x, top = pad - origin.y) { drawLayer(backdrop) }
                }
                val clip = Path().apply { addRoundRect(RoundRect(0f, 0f, w, h, cr)) }
                clipPath(clip) { translate(left = -pad, top = -pad) { drawLayer(blurLayer) } }
            }

            // Body tint
            drawRoundRect(
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.19f * a),
                        Color(0xFFB4E5FF).copy(alpha = 0.09f * a),
                        Color(0xFF182A42).copy(alpha = 0.47f * a),
                    ),
                    start = Offset.Zero,
                    end = Offset(w, h),
                ),
                cornerRadius = cr,
            )

            val lx = if (dynamic) light.x else 0f
            val ly = if (dynamic) light.y else 0f

            if (hi > 0.01f) {
                // Diagonal sheen that slides when the phone is tilted or the camera moves.
                drawRoundRect(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0f),
                            Color.White.copy(alpha = (0.17f * hi).coerceAtMost(0.5f)),
                            Color.White.copy(alpha = 0f),
                        ),
                        start = Offset(w * (0.0f + lx * 0.30f), h * (0.0f + ly * 0.15f)),
                        end = Offset(w * (0.62f + lx * 0.30f), h * (1.0f + ly * 0.15f)),
                    ),
                    cornerRadius = cr,
                )
                // Soft bright rim on the top edge.
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        0f to Color.White.copy(alpha = (0.20f * hi).coerceAtMost(0.5f)),
                        0.2f to Color.White.copy(alpha = 0.02f * hi),
                        1f to Color.Transparent,
                        startY = 0f,
                        endY = h,
                    ),
                    cornerRadius = cr,
                )
            }

            val stroke = 1.dp.toPx()
            drawRoundRect(
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color.White.copy(alpha = (0.62f * (0.6f + 0.4f * hi)).coerceAtMost(0.9f)),
                        Color.White.copy(alpha = 0.07f),
                        Cyan.copy(alpha = 0.26f),
                    ),
                    start = Offset(w * (0.1f - lx * 0.2f), 0f),
                    end = Offset(w * (0.9f - lx * 0.2f), h),
                ),
                topLeft = Offset(stroke / 2f, stroke / 2f),
                size = Size(w - stroke, h - stroke),
                cornerRadius = cr,
                style = Stroke(width = stroke),
            )
        }
}

/** Reads the accelerometer and nudges the light direction (only in the maximum graphics mode). */
@Composable
internal fun TiltEffect(light: LightState, enabled: Boolean) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(enabled, lifecycleOwner) {
        val manager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val sensor = manager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val tx = (-event.values[0] / 9.81f).coerceIn(-1f, 1f)
                val ty = (event.values[1] / 9.81f).coerceIn(-1f, 1f)
                // Dead zone: while the phone is steady nothing changes, so nothing is redrawn.
                if (kotlin.math.abs(tx - light.tiltX) > 0.04f) light.tiltX += (tx - light.tiltX) * 0.18f
                if (kotlin.math.abs(ty - light.tiltY) > 0.04f) light.tiltY += (ty - light.tiltY) * 0.18f
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        var registered = false
        fun register() {
            if (!registered && enabled && manager != null && sensor != null) {
                manager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
                registered = true
            }
        }
        fun unregister() {
            if (registered) {
                manager?.unregisterListener(listener)
                registered = false
            }
        }
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> register()
                Lifecycle.Event.ON_PAUSE -> unregister()
                else -> Unit
            }
        }
        if (!enabled) {
            light.tiltX = 0f
            light.tiltY = 0f
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        register()
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            unregister()
        }
    }
}
