package com.nexus.launcher.ui

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.os.Bundle
import android.os.Process
import android.os.UserManager
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.ViewConfiguration
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.nexus.launcher.data.WidgetPlacement
import com.nexus.launcher.data.toImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.roundToInt

/** Host that creates our own view class, so a long press on any part of a widget can select it for editing. */
internal class NexusWidgetHost(context: Context, hostId: Int) : AppWidgetHost(context, hostId) {
    override fun onCreateView(
        context: Context,
        appWidgetId: Int,
        appWidget: AppWidgetProviderInfo?,
    ): AppWidgetHostView = NexusWidgetHostView(context)
}

internal class NexusWidgetHostView(context: Context) : AppWidgetHostView(context) {
    var onLongPress: (() -> Unit)? = null
    private var downX = 0f
    private var downY = 0f
    private var fired = false
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val longPressRunnable = Runnable {
        fired = true
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        onLongPress?.invoke()
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                fired = false
                downX = ev.x
                downY = ev.y
                postDelayed(longPressRunnable, ViewConfiguration.getLongPressTimeout().toLong())
            }
            MotionEvent.ACTION_MOVE -> {
                if (abs(ev.x - downX) > slop || abs(ev.y - downY) > slop) removeCallbacks(longPressRunnable)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> removeCallbacks(longPressRunnable)
        }
        return fired
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> removeCallbacks(longPressRunnable)
            MotionEvent.ACTION_MOVE -> {
                if (abs(event.x - downX) > slop || abs(event.y - downY) > slop) removeCallbacks(longPressRunnable)
            }
        }
        super.onTouchEvent(event)
        return true
    }
}

internal data class WidgetOption(
    val info: AppWidgetProviderInfo,
    val label: String,
    val appLabel: String,
    val packageName: String,
    val sizeText: String,
)

/** Every widget provider on the device, from every profile (personal, work, clone). */
internal fun loadWidgetOptions(context: Context): List<WidgetOption> {
    val pm = context.packageManager
    val manager = AppWidgetManager.getInstance(context)
    val userManager = context.getSystemService(Context.USER_SERVICE) as? UserManager
    val profiles = userManager?.userProfiles?.takeIf { it.isNotEmpty() } ?: listOf(Process.myUserHandle())
    val density = context.resources.displayMetrics.density
    val infos = ArrayList<AppWidgetProviderInfo>()
    for (profile in profiles) {
        try {
            infos.addAll(manager.getInstalledProvidersForProfile(profile))
        } catch (_: Exception) {
        }
    }
    if (infos.isEmpty()) {
        try {
            infos.addAll(manager.installedProviders)
        } catch (_: Exception) {
        }
    }
    return infos.mapNotNull { info ->
        try {
            val pkg = info.provider.packageName
            val label = info.loadLabel(pm)?.toString()?.takeIf { it.isNotBlank() } ?: info.provider.shortClassName
            val appLabel = try {
                @Suppress("DEPRECATION")
                pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
            } catch (_: Exception) {
                pkg
            }
            val wDp = (info.minWidth / density).roundToInt()
            val hDp = (info.minHeight / density).roundToInt()
            WidgetOption(info, label, appLabel, pkg, "$wDp × $hDp dp")
        } catch (_: Exception) {
            null
        }
    }.sortedWith(compareBy({ it.appLabel.lowercase() }, { it.label.lowercase() }))
}

/** Default size (in dp) for a freshly added widget. */
internal fun widgetDefaultSize(info: AppWidgetProviderInfo, density: Float): Pair<Float, Float> {
    val w = (info.minWidth / density).coerceAtLeast(120f)
    val h = (info.minHeight / density).coerceAtLeast(80f)
    return w to h
}

/** Allowed size range (in dp): minW, maxW, minH, maxH. A fixed-size widget returns equal limits. */
internal fun widgetLimits(info: AppWidgetProviderInfo, density: Float, current: Pair<Float, Float>): List<Float> {
    val canH = (info.resizeMode and AppWidgetProviderInfo.RESIZE_HORIZONTAL) != 0
    val canV = (info.resizeMode and AppWidgetProviderInfo.RESIZE_VERTICAL) != 0
    val minW = if (info.minResizeWidth > 0) info.minResizeWidth / density else info.minWidth / density
    val minH = if (info.minResizeHeight > 0) info.minResizeHeight / density else info.minHeight / density
    val maxW = 900f
    val maxH = 900f
    return listOf(
        if (canH) minW.coerceAtLeast(60f) else current.first,
        if (canH) maxW else current.first,
        if (canV) minH.coerceAtLeast(40f) else current.second,
        if (canV) maxH else current.second,
    )
}

internal fun pushWidgetOptions(manager: AppWidgetManager, id: Int, widthDp: Float, heightDp: Float) {
    try {
        val w = widthDp.roundToInt()
        val h = heightDp.roundToInt()
        val options = Bundle().apply {
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, w)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, w)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, h)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, h)
        }
        manager.updateAppWidgetOptions(id, options)
    } catch (_: Exception) {
    }
}

/** A real Android widget living on the infinite canvas. */
@Composable
internal fun WidgetItem(
    placement: WidgetPlacement,
    info: AppWidgetProviderInfo,
    host: AppWidgetHost,
    camera: CameraController,
    viewport: IntSize,
    selected: Boolean,
    onLongPress: () -> Unit,
    onMove: (Float, Float) -> Unit,
    onResize: (Float, Float) -> Unit,
    onGestureEnd: () -> Unit,
    onRemove: () -> Unit,
    onDone: () -> Unit,
) {
    val density = LocalDensity.current.density
    val longPress by rememberUpdatedState(onLongPress)
    Box(
        Modifier
            .size(placement.widthDp.dp, placement.heightDp.dp)
            .graphicsLayer {
                val z = camera.zoom
                scaleX = z
                scaleY = z
                transformOrigin = TransformOrigin.Center
                translationX = viewport.width / 2f + camera.x + placement.x * density * z -
                    placement.widthDp * density / 2f
                translationY = viewport.height / 2f + camera.y + placement.y * density * z -
                    placement.heightDp * density / 2f
            }
    ) {
        AndroidView(
            factory = { ctx ->
                host.createView(ctx, placement.appWidgetId, info).also { view ->
                    (view as? NexusWidgetHostView)?.onLongPress = { longPress() }
                }
            },
            modifier = Modifier.fillMaxSize(),
        )
        if (selected) {
            WidgetEditOverlay(
                zoom = camera.zoom,
                onMove = onMove,
                onResize = onResize,
                onGestureEnd = onGestureEnd,
                onRemove = onRemove,
                onDone = onDone,
            )
        }
    }
}

@Composable
internal fun WidgetEditOverlay(
    zoom: Float,
    onMove: (Float, Float) -> Unit,
    onResize: (Float, Float) -> Unit,
    onGestureEnd: () -> Unit,
    onRemove: () -> Unit,
    onDone: () -> Unit,
) {
    val density = LocalDensity.current.density
    val inverse = (1f / zoom).coerceIn(0.7f, 2.4f)
    val shape = RoundedCornerShape(12.dp)
    Box(
        Modifier
            .fillMaxSize()
            .clip(shape)
            .background(Color.Black.copy(alpha = 0.22f))
            .border(2.dp, Cyan, shape)
            .pointerInput(Unit) {
                detectDragGestures(onDragEnd = { onGestureEnd() }, onDragCancel = { onGestureEnd() }) { change, drag ->
                    change.consume()
                    onMove(drag.x / density, drag.y / density)
                }
            },
    ) {
        Box(
            Modifier
                .align(Alignment.TopStart)
                .padding(6.dp)
                .graphicsLayer {
                    scaleX = inverse
                    scaleY = inverse
                    transformOrigin = TransformOrigin(0f, 0f)
                }
                .size(30.dp)
                .clip(CircleShape)
                .background(Color(0xFFFF5A6E))
                .clickable(onClick = onRemove),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.Close, "Удалить виджет", tint = Color.White, modifier = Modifier.size(18.dp))
        }
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .padding(6.dp)
                .graphicsLayer {
                    scaleX = inverse
                    scaleY = inverse
                    transformOrigin = TransformOrigin(1f, 0f)
                }
                .size(30.dp)
                .clip(CircleShape)
                .background(Cyan)
                .clickable(onClick = onDone),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.Check, "Готово", tint = Night, modifier = Modifier.size(18.dp))
        }
        Box(
            Modifier
                .align(Alignment.BottomEnd)
                .padding(6.dp)
                .graphicsLayer {
                    scaleX = inverse
                    scaleY = inverse
                    transformOrigin = TransformOrigin(1f, 1f)
                }
                .size(34.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.92f))
                .border(2.dp, Cyan, CircleShape)
                .pointerInput(Unit) {
                    detectDragGestures(onDragEnd = { onGestureEnd() }, onDragCancel = { onGestureEnd() }) { change, drag ->
                        change.consume()
                        onResize(drag.x / density, drag.y / density)
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Text("⤡", color = Night, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
internal fun WidgetPickerSheet(
    options: List<WidgetOption>,
    loading: Boolean,
    now: java.time.ZonedDateTime,
    newYearPreview: Boolean,
    onPick: (WidgetOption) -> Unit,
    onPickBuiltin: (BuiltinKind) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val groups = remember(options, query) {
        options
            .filter { query.isBlank() || it.label.contains(query, true) || it.appLabel.contains(query, true) }
            .groupBy { it.packageName }
            .values
            .toList()
    }
    BottomGlassSheet(title = "Виджеты (${options.size})", onDismiss = onDismiss, scroll = false, fullHeight = true) {
        Row(
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color.Black.copy(alpha = 0.18f))
                .padding(horizontal = 12.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.Search, null, tint = MutedText)
            Spacer(Modifier.width(8.dp))
            BasicTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = GlassText),
                modifier = Modifier.weight(1f),
                decorationBox = { inner ->
                    Box {
                        if (query.isEmpty()) Text("Поиск виджетов", color = MutedText.copy(alpha = 0.8f), fontSize = 14.sp)
                        inner()
                    }
                },
            )
        }
        Spacer(Modifier.height(8.dp))
        if (loading) {
            Text("Загружаю список виджетов…", color = MutedText, fontSize = 13.sp, modifier = Modifier.padding(8.dp))
        } else if (groups.isEmpty()) {
            Text("Виджеты не найдены", color = MutedText, fontSize = 13.sp, modifier = Modifier.padding(8.dp))
        }
        val builtins = BuiltinKind.entries.filter {
            query.isBlank() || it.title.contains(query, ignoreCase = true) || "nexus".contains(query, ignoreCase = true)
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (builtins.isNotEmpty()) {
                item(key = "nexus-widgets") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Виджеты NEXUS", color = GlassText, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(builtins, key = { it.id }) { kind ->
                                BuiltinCard(kind, now, newYearPreview) { onPickBuiltin(kind) }
                            }
                        }
                    }
                }
            }
            items(groups, key = { it.first().packageName }) { group ->
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "${group.first().appLabel}  ·  ${group.size}",
                        color = GlassText,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(group, key = { it.info.provider.flattenToString() + it.info.profile.hashCode() }) { option ->
                            WidgetCard(option, onClick = { onPick(option) })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WidgetCard(option: WidgetOption, onClick: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val dpi = context.resources.displayMetrics.densityDpi
    val preview by produceState<ImageBitmap?>(null, option) {
        value = withContext(Dispatchers.Default) {
            try {
                val drawable = option.info.loadPreviewImage(context, dpi) ?: option.info.loadIcon(context, dpi)
                drawable?.toImageBitmap(420)
            } catch (_: Exception) {
                null
            }
        }
    }
    Column(
        Modifier.width(150.dp).clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.07f))
            .clickable(onClick = onClick).padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            Modifier.fillMaxWidth().height(86.dp).clip(RoundedCornerShape(12.dp)).background(Color.Black.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) {
            val bitmap = preview
            if (bitmap != null) {
                Image(bitmap, option.label, Modifier.fillMaxSize().padding(4.dp), contentScale = ContentScale.Fit)
            } else {
                Icon(Icons.Rounded.Widgets, null, tint = MutedText, modifier = Modifier.size(28.dp))
            }
        }
        Text(
            option.label,
            color = GlassText,
            fontSize = 11.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            fontWeight = FontWeight.Medium,
        )
        Text(option.sizeText, color = MutedText, fontSize = 9.sp)
    }
}
