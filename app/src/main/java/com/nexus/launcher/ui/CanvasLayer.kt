package com.nexus.launcher.ui

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.os.SystemClock
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.ui.geometry.Rect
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
import com.nexus.launcher.data.Folder
import com.nexus.launcher.data.LauncherApp
import com.nexus.launcher.data.LauncherSettings
import com.nexus.launcher.data.WidgetPlacement
import java.time.ZonedDateTime
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.tanh

/**
 * Visual scale of a shortcut: camera zoom (limited, so bitmaps stay sharp) times its footprint on the grid.
 * 4x4 cells = 1.0 (the normal size), 3x3 = 0.75, 2x2 = 0.5.
 */
internal fun iconScale(zoom: Float, sizeCells: Int): Float =
    zoom.coerceIn(0.2f, 1.4f) * (sizeCells / ICON_CELLS.toFloat())

internal fun canvasIconBox(v: Float) = 52f * v
internal fun canvasCellWidth(v: Float) = 78f * v
internal fun canvasLabelSize(v: Float) = 10f * v
internal fun canvasLabelVisible(v: Float) = canvasLabelSize(v) >= 6f
internal fun canvasCellHeight(v: Float) =
    canvasIconBox(v) + if (canvasLabelVisible(v)) 4f * v + canvasLabelSize(v) * 1.3f else 0f

private sealed interface CanvasHit {
    class Item(val placement: CanvasPlacement, val app: LauncherApp?, val folder: Folder?) : CanvasHit
    object Widget : CanvasHit
    class Builtin(val widget: WidgetPlacement) : CanvasHit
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
    folders: Map<String, Folder>,
    folderPhotos: Map<String, ImageBitmap>,
    hiddenKey: String?,
    selectedWidgetId: Int?,
    onSelectWidget: (Int?) -> Unit,
    onWidgetMove: (Int, Float, Float) -> Unit,
    onWidgetResize: (Int, Float, Float) -> Unit,
    onWidgetRemove: (Int) -> Unit,
    onWidgetGestureEnd: (Int) -> Unit,
    now: ZonedDateTime,
    newYearPreview: Boolean,
    onBuiltinTap: (WidgetPlacement) -> Unit,
    dropHighlight: State<DropTarget?>,
    gridVisible: Boolean,
    onItemTap: (CanvasPlacement, Rect) -> Unit,
    onItemMenu: (CanvasPlacement) -> Unit,
    onItemDragStart: (CanvasPlacement, Offset) -> Unit,
    onFolderPinchOpen: (CanvasPlacement, Rect) -> Unit,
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
    var pickedKey by remember { mutableStateOf<String?>(null) }

    val curApps by rememberUpdatedState(apps)
    val curPlacements by rememberUpdatedState(placements)
    val curWidgets by rememberUpdatedState(widgets)
    val curSettings by rememberUpdatedState(settings)
    val curSelected by rememberUpdatedState(selectedWidgetId)
    val cbSelect by rememberUpdatedState(onSelectWidget)
    val cbTap by rememberUpdatedState(onItemTap)
    val cbBuiltinTap by rememberUpdatedState(onBuiltinTap)
    val curFolders by rememberUpdatedState(folders)
    val cbPinchOpen by rememberUpdatedState(onFolderPinchOpen)
    val cbMenu by rememberUpdatedState(onItemMenu)
    val cbDragStart by rememberUpdatedState(onItemDragStart)
    val cbDrag by rememberUpdatedState(onItemDrag)
    val cbDragEnd by rememberUpdatedState(onItemDragEnd)
    val cbDragCancel by rememberUpdatedState(onItemDragCancel)
    val cbBlankLong by rememberUpdatedState(onBlankLongPress)
    val cbDoubleTap by rememberUpdatedState(onDoubleTapBlank)

    // The grid is only shown while something is being moved (dragging an icon, editing a widget).
    val gridOn = settings.showGrid && (gridVisible || pickedKey != null)
    val gridAlpha by animateFloatAsState(if (gridOn) 1f else 0f, tween(160), label = "grid")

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

                // Root-space rectangle of the icon square of an item (used as the start of the folder-opening animation).
                fun itemRect(pl: CanvasPlacement): Rect {
                    val z = camera.zoom
                    val v = iconScale(z, pl.sizeCells)
                    val half = canvasIconBox(v) * dens / 2f
                    val cx = viewport.width / 2f + camera.x + pl.x * dens * z
                    val cy = viewport.height / 2f + camera.y + pl.y * dens * z -
                        (canvasCellHeight(v) - canvasIconBox(v)) * dens / 2f
                    return Rect(rootOf(Offset(cx - half, cy - half)), Size(half * 2f, half * 2f))
                }

                fun hitTest(pos: Offset): CanvasHit {
                    val z = camera.zoom
                    val cx = viewport.width / 2f + camera.x
                    val cy = viewport.height / 2f + camera.y
                    for (pl in curPlacements.asReversed()) {
                        val folder = pl.folderId?.let { curFolders[it] }
                        val app = if (pl.folderId == null) curApps[pl.packageName] else null
                        if (folder == null && app == null) continue
                        val v = iconScale(z, pl.sizeCells)
                        val cellW = max(canvasCellWidth(v) * dens, 36f * dens)
                        val cellH = max(canvasCellHeight(v) * dens, 36f * dens)
                        val sx = cx + pl.x * dens * z
                        val sy = cy + pl.y * dens * z
                        if (abs(pos.x - sx) <= cellW / 2f && abs(pos.y - sy) <= cellH / 2f) return CanvasHit.Item(pl, app, folder)
                    }
                    for (w in curWidgets.asReversed()) {
                        val sx = cx + w.x * dens * z
                        val sy = cy + w.y * dens * z
                        if (abs(pos.x - sx) <= w.widthDp * dens * z / 2f && abs(pos.y - sy) <= w.heightDp * dens * z / 2f) {
                            return if (w.kind.isNotEmpty()) CanvasHit.Builtin(w) else CanvasHit.Widget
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
                    var pinchOpened = false
                    var pinchItem: CanvasHit.Item? = null
                    var pinchStartX = 0f
                    var pinchStartY = 0f
                    var pinchStartZoom = 1f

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
                            if (hit is CanvasHit.Item) {
                                phase = 3
                                pickedKey = hit.placement.key
                            } else if (hit is CanvasHit.Builtin) {
                                phase = 5
                                cbSelect(hit.widget.appWidgetId)
                            } else {
                                phase = 5
                                cbBlankLong(screenToWorld(down.position))
                            }
                            continue
                        }

                        val pressed = event.changes.filter { it.pressed }
                        if (pressed.size >= 2) {
                            if (pinchOpened) {
                                // The folder is opening: swallow the rest of this pinch.
                                event.changes.forEach { it.consume() }
                                continue
                            }
                            if (event.changes.none { it.isConsumed }) {
                                if (phase != 2) {
                                    pinchStartX = camera.x
                                    pinchStartY = camera.y
                                    pinchStartZoom = camera.zoom
                                    val under = hitTest(event.calculateCentroid(useCurrent = true))
                                    pinchItem = if (under is CanvasHit.Item && under.folder != null) under else null
                                }
                                if (phase == 3) pickedKey = null
                                if (phase == 4) {
                                    pickedKey = null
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
                                // Zooming into a folder opens it.
                                val folderHit = pinchItem
                                if (folderHit != null) {
                                    val z = camera.zoom
                                    val blockPx = folderHit.placement.sizeCells * CELL_X * dens * z
                                    if (blockPx >= viewport.width * 0.45f || z / pinchStartZoom >= 1.6f || z >= curSettings.maxZoom * 0.98f) {
                                        pinchOpened = true
                                        cbPinchOpen(folderHit.placement, itemRect(folderHit.placement))
                                        camera.animateTo(pinchStartX, pinchStartY, pinchStartZoom, 380)
                                    }
                                }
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
                                if (event.changes.any { it.isConsumed }) {
                                    // something on top (the widget editing frame) handles this touch
                                    phase = 6
                                } else if (allUp) {
                                    change.consume()
                                    if (curSelected != null) cbSelect(null)
                                    if (wasMoving) {
                                        // it only stopped the movement
                                    } else if (hit is CanvasHit.Item) {
                                        cbTap(hit.placement, itemRect(hit.placement))
                                    } else if (hit is CanvasHit.Builtin) {
                                        cbBuiltinTap(hit.widget)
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
                                val item = hit as CanvasHit.Item
                                if (allUp) {
                                    pickedKey = null
                                    cbMenu(item.placement)
                                    finished = true
                                } else if ((change.position - down.position).getDistance() > slop) {
                                    phase = 4
                                    cbDragStart(item.placement, rootOf(change.position))
                                }
                            }

                            4 -> {
                                change.consume()
                                val pos = rootOf(change.position)
                                if (allUp) {
                                    pickedKey = null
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
                    pickedKey = null
                }
            },
    ) {
        // Fine grid: visible only while something is being moved. Decorative dots otherwise.
        Canvas(Modifier.fillMaxSize()) {
            val z = camera.zoom
            val gridA = gridAlpha
            val dotsA = 1f - gridA
            if (dotsA > 0.02f) {
                val step = (58.dp.toPx() * z).coerceAtLeast(28.dp.toPx())
                val dotRadius = (1.1.dp.toPx() * z).coerceIn(0.6.dp.toPx(), 1.5.dp.toPx())
                val startX = ((camera.x + size.width / 2f) % step + step) % step
                val startY = ((camera.y + size.height / 2f) % step + step) % step
                var x = startX
                while (x < size.width) {
                    var y = startY
                    while (y < size.height) {
                        drawCircle(Color.White.copy(alpha = 0.12f * dotsA), radius = dotRadius, center = Offset(x, y))
                        y += step
                    }
                    x += step
                }
            }
            if (gridA > 0.02f) {
                val unitX = CELL_X * dens * z
                val unitY = CELL_Y * dens * z
                val minor = unitX >= 8.dp.toPx() && unitY >= 8.dp.toPx()
                val originX = size.width / 2f + camera.x
                val originY = size.height / 2f + camera.y
                val iMin = floor(-originX / unitX).toInt() - 1
                val iMax = ceil((size.width - originX) / unitX).toInt() + 1
                val jMin = floor(-originY / unitY).toInt() - 1
                val jMax = ceil((size.height - originY) / unitY).toInt() + 1
                val minorColor = Color.White.copy(alpha = 0.055f * gridA)
                val majorColor = Color.White.copy(alpha = 0.14f * gridA)
                // Every 4th line (the borders of a normal 4x4-cell shortcut) is drawn stronger.
                for (i in iMin..iMax) {
                    val major = ((i - 2) % 4 + 4) % 4 == 0
                    if (!major && !minor) continue
                    val sx = originX + i * unitX
                    drawLine(
                        if (major) majorColor else minorColor,
                        Offset(sx, 0f),
                        Offset(sx, size.height),
                        strokeWidth = if (major) 1.3.dp.toPx() else 0.8.dp.toPx(),
                    )
                }
                for (j in jMin..jMax) {
                    val major = ((j - 2) % 4 + 4) % 4 == 0
                    if (!major && !minor) continue
                    val sy = originY + j * unitY
                    drawLine(
                        if (major) majorColor else minorColor,
                        Offset(0f, sy),
                        Offset(size.width, sy),
                        strokeWidth = if (major) 1.3.dp.toPx() else 0.8.dp.toPx(),
                    )
                }
                val dotColor = Color.White.copy(alpha = 0.24f * gridA)
                for (i in iMin..iMax) {
                    if (((i - 2) % 4 + 4) % 4 != 0) continue
                    for (j in jMin..jMax) {
                        if (((j - 2) % 4 + 4) % 4 != 0) continue
                        drawCircle(dotColor, 1.8.dp.toPx(), Offset(originX + i * unitX, originY + j * unitY))
                    }
                }
            }
            val target = dropHighlight.value
            if (target != null) {
                val blockW = target.cells * CELL_X * dens * z
                val blockH = target.cells * CELL_Y * dens * z
                val left = size.width / 2f + camera.x + target.center.x * dens * z - blockW / 2f + 2.dp.toPx()
                val top = size.height / 2f + camera.y + target.center.y * dens * z - blockH / 2f + 2.dp.toPx()
                val boxSize = Size(blockW - 4.dp.toPx(), blockH - 4.dp.toPx())
                val corner = CornerRadius(10.dp.toPx())
                val ring = if (target.merge) Amber else Cyan
                drawRoundRect(ring.copy(alpha = if (target.merge) 0.22f else 0.16f), Offset(left, top), boxSize, corner)
                drawRoundRect(ring.copy(alpha = 0.85f), Offset(left, top), boxSize, corner, style = Stroke(if (target.merge) 3.dp.toPx() else 2.dp.toPx()))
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

        widgets.forEach { widget ->
            if (widget.kind.isNotEmpty()) {
                key(widget.appWidgetId) {
                    val builtin = BuiltinKind.of(widget.kind)
                    if (builtin != null) {
                        BuiltinWidgetItem(
                            placement = widget,
                            kind = builtin,
                            camera = camera,
                            viewport = viewport,
                            selected = selectedWidgetId == widget.appWidgetId,
                            now = now,
                            newYearPreview = newYearPreview,
                            onMove = { dx, dy -> onWidgetMove(widget.appWidgetId, dx, dy) },
                            onResize = { dw, dh -> onWidgetResize(widget.appWidgetId, dw, dh) },
                            onGestureEnd = { onWidgetGestureEnd(widget.appWidgetId) },
                            onRemove = { onWidgetRemove(widget.appWidgetId) },
                            onDone = { onSelectWidget(null) },
                        )
                    }
                }
            }
        }

        placements.forEach { placement ->
            key(placement.key) {
                val folder = placement.folderId?.let { folders[it] }
                val app = if (placement.folderId == null) apps[placement.packageName] else null
                if (folder != null || app != null) {
                    val v = iconScale(camera.zoom, placement.sizeCells)
                    val cellW = canvasCellWidth(v)
                    val cellH = canvasCellHeight(v)
                    Box(
                        Modifier.graphicsLayer {
                            val z = camera.zoom
                            translationX = viewport.width / 2f + camera.x + placement.x * dens * z - cellW * dens / 2f
                            translationY = viewport.height / 2f + camera.y + placement.y * dens * z - cellH * dens / 2f
                            alpha = if (placement.key == hiddenKey) 0f else 1f
                        },
                    ) {
                        if (folder != null) {
                            CanvasFolderIcon(
                                folder,
                                folder.packages.mapNotNull { apps[it] },
                                folderPhotos[folder.id],
                                v,
                                picked = placement.key == pickedKey,
                            )
                        } else if (app != null) {
                            CanvasAppIcon(app, v, picked = placement.key == pickedKey)
                        }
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
private fun CanvasAppIcon(app: LauncherApp, v: Float, picked: Boolean) {
    val box = canvasIconBox(v)
    Column(
        Modifier
            .width(canvasCellWidth(v).dp)
            .graphicsLayer {
                val s = if (picked) 1.14f else 1f
                scaleX = s
                scaleY = s
            },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // No glass tile behind the icon: the icon itself fills the space the tile used to take.
        Box(Modifier.size(box.dp), contentAlignment = Alignment.Center) {
            Image(app.icon, null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        }
        if (canvasLabelVisible(v)) {
            Spacer(Modifier.height((4f * v).dp))
            Text(
                app.label,
                color = GlassText,
                fontSize = canvasLabelSize(v).sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun CanvasFolderIcon(folder: Folder, apps: List<LauncherApp>, photo: ImageBitmap?, v: Float, picked: Boolean) {
    val box = canvasIconBox(v)
    Column(
        Modifier
            .width(canvasCellWidth(v).dp)
            .graphicsLayer {
                val s = if (picked) 1.14f else 1f
                scaleX = s
                scaleY = s
            },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        FolderGlyph(apps, box.dp, photo)
        if (canvasLabelVisible(v)) {
            Spacer(Modifier.height((4f * v).dp))
            Text(
                folder.name,
                color = GlassText,
                fontSize = canvasLabelSize(v).sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        }
    }
}
