package com.nexus.launcher.ui

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nexus.launcher.data.CanvasPlacement
import com.nexus.launcher.data.LauncherApp
import com.nexus.launcher.data.LauncherSettings
import com.nexus.launcher.data.WidgetPlacement
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.tanh

internal fun canvasIconBox(zoom: Float) = (52f * zoom).coerceIn(28f, 72f)
internal fun canvasCellWidth(zoom: Float) = (78f * zoom).coerceIn(38f, 112f)
internal fun canvasLabelSize(zoom: Float) = (10f * zoom).coerceIn(6.5f, 12f)
internal fun canvasCellHeight(zoom: Float) = canvasIconBox(zoom) + 4f + canvasLabelSize(zoom) * 1.3f

private sealed interface CanvasHit {
    class Icon(val app: LauncherApp) : CanvasHit
    object Widget : CanvasHit
    object None : CanvasHit
}

/** Wallpaper (or the default aurora) drawn larger than the screen and shifted slower than the content. */
@Composable
internal fun WallpaperLayer(
    bitmap: ImageBitmap?,
    camera: CameraController,
    parallax: Boolean,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val overscan = if (parallax) 1.18f else 1.0f
        val maxShiftX = w * (overscan - 1f) / 2f
        val maxShiftY = h * (overscan - 1f) / 2f
        // tanh keeps the shift smooth and bounded however far the camera travels
        val shiftX = if (parallax && maxShiftX > 1f) maxShiftX * tanh(camera.x * 0.10f / maxShiftX) else 0f
        val shiftY = if (parallax && maxShiftY > 1f) maxShiftY * tanh(camera.y * 0.10f / maxShiftY) else 0f
        if (bitmap != null) {
            val scale = maxOf(w / bitmap.width, h / bitmap.height) * overscan
            val dw = bitmap.width * scale
            val dh = bitmap.height * scale
            drawImage(
                image = bitmap,
                dstOffset = IntOffset(((w - dw) / 2f + shiftX).roundToInt(), ((h - dh) / 2f + shiftY).roundToInt()),
                dstSize = IntSize(dw.roundToInt(), dh.roundToInt()),
            )
            drawRect(Color.Black.copy(alpha = 0.20f))
        } else {
            drawRect(Brush.linearGradient(listOf(Color(0xFF07111E), Color(0xFF12243B), Color(0xFF090F1D))))
            val blobs = listOf(
                Triple(Offset(w * 0.22f + shiftX * 1.6f, h * 0.28f + shiftY * 1.6f), w * 0.62f, Cyan.copy(alpha = 0.20f)),
                Triple(Offset(w * 0.84f + shiftX * 1.2f, h * 0.58f + shiftY * 1.2f), w * 0.55f, Color(0xFF7C6CFF).copy(alpha = 0.17f)),
                Triple(Offset(w * 0.40f + shiftX * 2.0f, h * 0.90f + shiftY * 2.0f), w * 0.70f, Color(0xFF2DD4BF).copy(alpha = 0.13f)),
            )
            blobs.forEach { (center, radius, color) ->
                drawCircle(
                    brush = Brush.radialGradient(listOf(color, Color.Transparent), center = center, radius = radius),
                    radius = radius,
                    center = center,
                )
            }
        }
    }
}

@Composable
internal fun CanvasLayer(
    camera: CameraController,
    apps: Map<String, LauncherApp>,
    placements: List<CanvasPlacement>,
    widgets: List<WidgetPlacement>,
    widgetHost: AppWidgetHost,
    widgetManager: AppWidgetManager,
    settings: LauncherSettings,
    hiddenPackage: String?,
    selectedWidgetId: Int?,
    onSelectWidget: (Int?) -> Unit,
    onWidgetMove: (Int, Float, Float) -> Unit,
    onWidgetResize: (Int, Float, Float) -> Unit,
    onWidgetRemove: (Int) -> Unit,
    onWidgetGestureEnd: (Int) -> Unit,
    dropHighlight: State<Offset?>,
    onLaunch: (LauncherApp) -> Unit,
    onItemMenu: (LauncherApp) -> Unit,
    onItemDragStart: (LauncherApp, Offset) -> Unit,
    onItemDrag: (Offset) -> Unit,
    onItemDragEnd: (Offset) -> Unit,
    onItemDragCancel: () -> Unit,
    onBlankLongPress: (Offset) -> Unit,
    onDoubleTapBlank: () -> Unit,
    onViewportChanged: (IntSize) -> Unit,
    modifier: Modifier = Modifier,
) {
    val dens = LocalDensity.current.density
    val haptic = LocalHapticFeedback.current
    var viewport by remember { mutableStateOf(IntSize.Zero) }
    var coords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var pickedPackage by remember { mutableStateOf<String?>(null) }

    val curApps by rememberUpdatedState(apps)
    val curPlacements by rememberUpdatedState(placements)
    val curWidgets by rememberUpdatedState(widgets)
    val curSettings by rememberUpdatedState(settings)
    val curSelected by rememberUpdatedState(selectedWidgetId)
    val cbSelect by rememberUpdatedState(onSelectWidget)
    val cbLaunch by rememberUpdatedState(onLaunch)
    val cbMenu by rememberUpdatedState(onItemMenu)
    val cbDragStart by rememberUpdatedState(onItemDragStart)
    val cbDrag by rememberUpdatedState(onItemDrag)
    val cbDragEnd by rememberUpdatedState(onItemDragEnd)
    val cbDragCancel by rememberUpdatedState(onItemDragCancel)
    val cbBlankLong by rememberUpdatedState(onBlankLongPress)
    val cbDoubleTap by rememberUpdatedState(onDoubleTapBlank)

    Box(
        modifier
            .fillMaxSize()
            .onSizeChanged {
                viewport = it
                onViewportChanged(it)
            }
            .onGloballyPositioned { coords = it }
            .pointerInput(Unit) {
                var lastTapTime = 0L
                var lastTapPos = Offset.Zero

                fun screenToWorld(p: Offset): Offset {
                    val z = camera.zoom
                    return Offset(
                        (p.x - viewport.width / 2f - camera.x) / (dens * z),
                        (p.y - viewport.height / 2f - camera.y) / (dens * z),
                    )
                }

                fun rootOf(p: Offset): Offset {
                    val c = coords
                    return if (c != null && c.isAttached) c.localToRoot(p) else p
                }

                fun hitTest(pos: Offset): CanvasHit {
                    val z = camera.zoom
                    val cx = viewport.width / 2f + camera.x
                    val cy = viewport.height / 2f + camera.y
                    val cellW = canvasCellWidth(z) * dens
                    val cellH = canvasCellHeight(z) * dens
                    for (pl in curPlacements.asReversed()) {
                        val app = curApps[pl.packageName] ?: continue
                        val sx = cx + pl.x * dens * z
                        val sy = cy + pl.y * dens * z
                        if (abs(pos.x - sx) <= cellW / 2f && abs(pos.y - sy) <= cellH / 2f) return CanvasHit.Icon(app)
                    }
                    for (w in curWidgets.asReversed()) {
                        val sx = cx + w.x * dens * z
                        val sy = cy + w.y * dens * z
                        if (abs(pos.x - sx) <= w.widthDp * dens * z / 2f && abs(pos.y - sy) <= w.heightDp * dens * z / 2f) {
                            return CanvasHit.Widget
                        }
                    }
                    return CanvasHit.None
                }

                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    // A touch that stops a moving canvas must not launch, pick up or open anything.
                    val wasMoving = camera.isMoving
                    camera.stop()
                    val slop = viewConfiguration.touchSlop
                    val longTimeout = viewConfiguration.longPressTimeoutMillis
                    val hit = hitTest(down.position)
                    val tracker = VelocityTracker()
                    tracker.addPosition(down.uptimeMillis, down.position)
                    // 0 undecided, 1 pan, 2 pinch, 3 icon picked (long press), 4 icon dragging,
                    // 5 long press on blank space done, 6 finger is on a widget (the widget owns the touch)
                    var phase = if (hit is CanvasHit.Widget) 6 else 0
                    var activeId = down.id
                    var lastPos = down.position
                    var finished = false

                    while (!finished) {
                        val event: PointerEvent? = if (phase == 0 && !wasMoving) {
                            val remaining = longTimeout - (SystemClock.uptimeMillis() - down.uptimeMillis)
                            withTimeoutOrNull(remaining.coerceAtLeast(1L)) { awaitPointerEvent() }
                        } else {
                            awaitPointerEvent()
                        }

                        if (event == null) {
                            // The finger stayed still for the whole long-press time.
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            if (hit is CanvasHit.Icon) {
                                phase = 3
                                pickedPackage = hit.app.packageName
                            } else {
                                phase = 5
                                cbBlankLong(screenToWorld(down.position))
                            }
                            continue
                        }

                        val pressed = event.changes.filter { it.pressed }
                        if (pressed.size >= 2) {
                            if (event.changes.none { it.isConsumed }) {
                                if (phase == 3) pickedPackage = null
                                if (phase == 4) {
                                    pickedPackage = null
                                    cbDragCancel()
                                }
                                phase = 2
                                val zoomChange = event.calculateZoom()
                                val pan = event.calculatePan()
                                val centroid = event.calculateCentroid(useCurrent = true)
                                if (zoomChange != 1f || pan != Offset.Zero) {
                                    camera.transform(
                                        focalX = centroid.x - viewport.width / 2f,
                                        focalY = centroid.y - viewport.height / 2f,
                                        panX = pan.x,
                                        panY = pan.y,
                                        zoomChange = zoomChange,
                                        minZoom = curSettings.minZoom,
                                        maxZoom = curSettings.maxZoom,
                                    )
                                }
                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                            }
                            continue
                        }

                        val allUp = pressed.isEmpty()
                        val change = pressed.firstOrNull()
                            ?: event.changes.firstOrNull { it.id == activeId }
                            ?: event.changes.first()
                        if (!allUp && change.id != activeId) activeId = change.id

                        when (phase) {
                            0 -> {
                                if (allUp) {
                                    change.consume()
                                    if (curSelected != null) cbSelect(null)
                                    if (wasMoving) {
                                        // it only stopped the movement
                                    } else if (hit is CanvasHit.Icon) {
                                        cbLaunch(hit.app)
                                    } else {
                                        val upTime = change.uptimeMillis
                                        if (upTime - lastTapTime < 300L && (change.position - lastTapPos).getDistance() < 90f) {
                                            lastTapTime = 0L
                                            cbDoubleTap()
                                        } else {
                                            lastTapTime = upTime
                                            lastTapPos = change.position
                                        }
                                    }
                                    finished = true
                                } else if ((change.position - down.position).getDistance() > slop) {
                                    phase = 1
                                    val total = change.position - down.position
                                    camera.panBy(total.x, total.y)
                                    lastPos = change.position
                                    tracker.addPosition(change.uptimeMillis, change.position)
                                    change.consume()
                                    if (curSelected != null) cbSelect(null)
                                }
                            }

                            1 -> {
                                val delta = change.position - lastPos
                                camera.panBy(delta.x, delta.y)
                                lastPos = change.position
                                tracker.addPosition(change.uptimeMillis, change.position)
                                change.consume()
                                if (allUp) {
                                    val velocity = tracker.calculateVelocity()
                                    camera.fling(velocity.x, velocity.y)
                                    finished = true
                                }
                            }

                            2 -> {
                                if (allUp) {
                                    finished = true
                                } else {
                                    phase = 1
                                    lastPos = change.position
                                    tracker.resetTracking()
                                    tracker.addPosition(change.uptimeMillis, change.position)
                                }
                            }

                            3 -> {
                                change.consume()
                                val icon = hit as CanvasHit.Icon
                                if (allUp) {
                                    pickedPackage = null
                                    cbMenu(icon.app)
                                    finished = true
                                } else if ((change.position - down.position).getDistance() > slop) {
                                    phase = 4
                                    cbDragStart(icon.app, rootOf(change.position))
                                }
                            }

                            4 -> {
                                change.consume()
                                val pos = rootOf(change.position)
                                if (allUp) {
                                    pickedPackage = null
                                    cbDragEnd(pos)
                                    finished = true
                                } else {
                                    cbDrag(pos)
                                }
                            }

                            5 -> {
                                change.consume()
                                if (allUp) finished = true
                            }

                            else -> {
                                if (allUp) finished = true
                            }
                        }
                    }
                    pickedPackage = null
                }
            },
    ) {
        // Grid (cell borders at half steps, so icons sit in the middle of a cell) or the decorative dots.
        Canvas(Modifier.fillMaxSize()) {
            val z = camera.zoom
            if (settings.showGrid) {
                val stepX = GRID_X * dens * z
                val stepY = GRID_Y * dens * z
                if (stepX >= 20.dp.toPx() && stepY >= 20.dp.toPx()) {
                    val cx = size.width / 2f + camera.x
                    val cy = size.height / 2f + camera.y
                    val firstX = (((cx - stepX / 2f) % stepX) + stepX) % stepX
                    val firstY = (((cy - stepY / 2f) % stepY) + stepY) % stepY
                    val lineColor = Color.White.copy(alpha = 0.07f)
                    val lineWidth = 1.dp.toPx()
                    var x = firstX
                    while (x <= size.width) {
                        drawLine(lineColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = lineWidth)
                        x += stepX
                    }
                    var y = firstY
                    while (y <= size.height) {
                        drawLine(lineColor, Offset(0f, y), Offset(size.width, y), strokeWidth = lineWidth)
                        y += stepY
                    }
                    val dotColor = Color.White.copy(alpha = 0.20f)
                    val dotRadius = 1.6.dp.toPx()
                    var gx = firstX
                    while (gx <= size.width) {
                        var gy = firstY
                        while (gy <= size.height) {
                            drawCircle(dotColor, radius = dotRadius, center = Offset(gx, gy))
                            gy += stepY
                        }
                        gx += stepX
                    }
                }
            } else {
                val step = (58.dp.toPx() * z).coerceAtLeast(28.dp.toPx())
                val dotRadius = (1.1.dp.toPx() * z).coerceIn(0.6.dp.toPx(), 1.5.dp.toPx())
                val startX = ((camera.x + size.width / 2f) % step + step) % step
                val startY = ((camera.y + size.height / 2f) % step + step) % step
                var x = startX
                while (x < size.width) {
                    var y = startY
                    while (y < size.height) {
                        drawCircle(Color.White.copy(alpha = 0.12f), radius = dotRadius, center = Offset(x, y))
                        y += step
                    }
                    x += step
                }
            }
            val target = dropHighlight.value
            if (target != null) {
                val cellW = GRID_X * dens * z
                val cellH = GRID_Y * dens * z
                val left = size.width / 2f + camera.x + target.x * dens * z - cellW / 2f + 4.dp.toPx()
                val top = size.height / 2f + camera.y + target.y * dens * z - cellH / 2f + 4.dp.toPx()
                val boxSize = Size(cellW - 8.dp.toPx(), cellH - 8.dp.toPx())
                drawRoundRect(Cyan.copy(alpha = 0.14f), Offset(left, top), boxSize, CornerRadius(16.dp.toPx()))
                drawRoundRect(Cyan.copy(alpha = 0.70f), Offset(left, top), boxSize, CornerRadius(16.dp.toPx()), style = Stroke(2.dp.toPx()))
            }
        }

        Column(
            modifier = Modifier.align(Alignment.TopStart).padding(start = 24.dp, top = 72.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text("NEXUS", color = Color.White.copy(alpha = 0.88f), fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 3.sp)
            Text("INFINITE SPACE", color = MutedText.copy(alpha = 0.70f), fontSize = 9.sp, letterSpacing = 2.sp)
        }

        widgets.forEach { widget ->
            key(widget.appWidgetId) {
                val info = remember(widget.appWidgetId) {
                    runCatching { widgetManager.getAppWidgetInfo(widget.appWidgetId) }.getOrNull()
                }
                if (info != null) {
                    WidgetItem(
                        placement = widget,
                        info = info,
                        host = widgetHost,
                        camera = camera,
                        viewport = viewport,
                        selected = selectedWidgetId == widget.appWidgetId,
                        onLongPress = { onSelectWidget(widget.appWidgetId) },
                        onMove = { dx, dy -> onWidgetMove(widget.appWidgetId, dx, dy) },
                        onResize = { dw, dh -> onWidgetResize(widget.appWidgetId, dw, dh) },
                        onGestureEnd = { onWidgetGestureEnd(widget.appWidgetId) },
                        onRemove = { onWidgetRemove(widget.appWidgetId) },
                        onDone = { onSelectWidget(null) },
                    )
                }
            }
        }

        placements.forEach { placement ->
            val app = apps[placement.packageName]
            if (app != null) {
                key(placement.packageName) {
                    val zoom = camera.zoom
                    val cellW = canvasCellWidth(zoom)
                    val cellH = canvasCellHeight(zoom)
                    Box(
                        Modifier.graphicsLayer {
                            val z = camera.zoom
                            translationX = viewport.width / 2f + camera.x + placement.x * dens * z - cellW * dens / 2f
                            translationY = viewport.height / 2f + camera.y + placement.y * dens * z - cellH * dens / 2f
                            alpha = if (app.packageName == hiddenPackage) 0f else 1f
                        },
                    ) {
                        CanvasAppIcon(app, zoom, picked = app.packageName == pickedPackage)
                    }
                }
            }
        }

        if (placements.isEmpty() && widgets.isEmpty()) {
            Column(
                Modifier.align(Alignment.Center).padding(horizontal = 44.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Рабочее пространство пусто", color = GlassText.copy(alpha = 0.85f), fontSize = 15.sp, fontWeight = FontWeight.Medium)
                Text(
                    "Потяните Dock вверх, чтобы открыть приложения. Зажмите пустое место, чтобы добавить виджеты, ярлыки и обои.",
                    color = MutedText.copy(alpha = 0.75f),
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center,
                    lineHeight = 16.sp,
                )
            }
        }

        ZoomLabel(camera, Modifier.align(Alignment.TopEnd).padding(top = 62.dp, end = 22.dp))
    }
}

@Composable
private fun ZoomLabel(camera: CameraController, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.End) {
        Text("${(camera.zoom * 100).roundToInt()}%", color = MutedText, fontSize = 11.sp)
        Text("Сведите два пальца для обзора", color = MutedText.copy(alpha = 0.65f), fontSize = 9.sp)
    }
}

@Composable
private fun CanvasAppIcon(app: LauncherApp, zoom: Float, picked: Boolean) {
    Column(
        Modifier
            .width(canvasCellWidth(zoom).dp)
            .graphicsLayer {
                val s = if (picked) 1.14f else 1f
                scaleX = s
                scaleY = s
            },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(canvasIconBox(zoom).dp).liquidGlass(17.dp, 1f).padding((canvasIconBox(zoom) * 0.115f).dp),
            contentAlignment = Alignment.Center,
        ) {
            Image(app.icon, null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        }
        Spacer(Modifier.height(4.dp))
        Text(
            app.label,
            color = GlassText,
            fontSize = canvasLabelSize(zoom).sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}
