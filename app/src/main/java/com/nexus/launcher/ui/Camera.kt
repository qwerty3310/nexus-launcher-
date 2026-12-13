package com.nexus.launcher.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.exp
import kotlin.math.hypot

/**
 * Camera over the infinite canvas. x and y are screen pixels, zoom is a plain factor.
 * Items are positioned by reading these states inside draw/layout lambdas, so panning never recomposes.
 */
@Stable
internal class CameraController(private val scope: CoroutineScope) {
    var x by mutableFloatStateOf(0f)
    var y by mutableFloatStateOf(0f)
    var zoom by mutableFloatStateOf(1f)
    private var job: Job? = null

    /** True while an animation or inertia is running. */
    val isMoving: Boolean get() = job?.isActive == true

    fun stop() {
        job?.cancel()
        job = null
    }

    fun jumpTo(nx: Float, ny: Float, nz: Float) {
        stop()
        x = nx
        y = ny
        zoom = nz
    }

    fun panBy(dx: Float, dy: Float) {
        x += dx
        y += dy
    }

    /** focalX/focalY are relative to the viewport centre. */
    fun transform(
        focalX: Float,
        focalY: Float,
        panX: Float,
        panY: Float,
        zoomChange: Float,
        minZoom: Float,
        maxZoom: Float,
    ) {
        val oldZoom = zoom
        val newZoom = (oldZoom * zoomChange).coerceIn(minZoom, maxZoom)
        val ratio = newZoom / oldZoom
        x = panX + focalX - (focalX - x) * ratio
        y = panY + focalY - (focalY - y) * ratio
        zoom = newZoom
    }

    fun animateTo(tx: Float, ty: Float, tz: Float, durationMs: Int = 380) {
        stop()
        val sx = x
        val sy = y
        val sz = zoom
        job = scope.launch {
            Animatable(0f).animateTo(1f, tween(durationMs, easing = FastOutSlowInEasing)) {
                x = sx + (tx - sx) * value
                y = sy + (ty - sy) * value
                zoom = sz + (tz - sz) * value
            }
        }
    }

    /** Inertia after a pan gesture. Velocity is in pixels per second. */
    fun fling(vx: Float, vy: Float) {
        stop()
        if (hypot(vx, vy) < 250f) return
        job = scope.launch {
            var velX = vx
            var velY = vy
            var last = withFrameNanos { it }
            while (isActive) {
                val now = withFrameNanos { it }
                val dt = ((now - last) / 1_000_000_000f).coerceIn(0f, 0.05f)
                last = now
                x += velX * dt
                y += velY * dt
                val decay = exp(-dt * 3.4f)
                velX *= decay
                velY *= decay
                if (hypot(velX, velY) < 40f) break
            }
        }
    }
}
