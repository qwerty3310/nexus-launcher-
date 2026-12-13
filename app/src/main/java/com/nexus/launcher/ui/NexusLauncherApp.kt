package com.nexus.launcher.ui

import android.app.Activity
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.nexus.launcher.MainActivity
import com.nexus.launcher.data.CanvasPlacement
import com.nexus.launcher.data.GraphicsMode
import com.nexus.launcher.data.LauncherApp
import com.nexus.launcher.data.LauncherSettings
import com.nexus.launcher.data.LauncherStore
import com.nexus.launcher.data.WidgetPlacement
import com.nexus.launcher.data.formatBytes
import com.nexus.launcher.data.loadLauncherApps
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt

private enum class DrawerMode { FAVORITES, ALL_APPS }
private enum class SortMode(val title: String) {
    NAME("По имени"), APK_SIZE("По размеру APK"), INSTALL_DATE("По дате установки"), UPDATE_DATE("По дате обновления")
}
private data class CameraState(val x: Float = 0f, val y: Float = 0f, val zoom: Float = 1f)

@Composable
fun NexusLauncherApp(activity: MainActivity) {
    val store = remember { LauncherStore(activity) }
    var apps by remember { mutableStateOf(loadLauncherApps(activity)) }
    var favorites by remember { mutableStateOf(store.loadFavorites() ?: emptyList()) }
    var placements by remember { mutableStateOf(store.loadPlacements()) }
    var widgets by remember { mutableStateOf(store.loadWidgets()) }
    var settings by remember { mutableStateOf(store.loadSettings()) }
    val widgetHost = remember { AppWidgetHost(activity, 0x4E58) }
    val widgetManager = remember { AppWidgetManager.getInstance(activity) }
    var pendingWidgetId by remember { mutableStateOf(AppWidgetManager.INVALID_APPWIDGET_ID) }

    fun saveWidget(id: Int) {
        val index = widgets.size
        val next = widgets + WidgetPlacement(
            appWidgetId = id,
            x = ((index % 2) - 0.5f) * 190f,
            y = ((index / 2) - 0.5f) * 170f,
        )
        widgets = next
        store.saveWidgets(next)
    }

    val widgetConfigLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val id = pendingWidgetId
        if (result.resultCode == Activity.RESULT_OK && id != AppWidgetManager.INVALID_APPWIDGET_ID) {
            saveWidget(id)
        } else if (id != AppWidgetManager.INVALID_APPWIDGET_ID) {
            widgetHost.deleteAppWidgetId(id)
        }
        pendingWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID
    }
    val widgetPickerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val id = result.data?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, pendingWidgetId)
            ?: pendingWidgetId
        if (result.resultCode == Activity.RESULT_OK && id != AppWidgetManager.INVALID_APPWIDGET_ID) {
            pendingWidgetId = id
            val provider = widgetManager.getAppWidgetInfo(id)
            if (provider?.configure != null) {
                val configureIntent = Intent(AppWidgetManager.ACTION_APPWIDGET_CONFIGURE).apply {
                    component = provider.configure
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                }
                widgetConfigLauncher.launch(configureIntent)
            } else {
                saveWidget(id)
                pendingWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID
            }
        } else {
            if (pendingWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) widgetHost.deleteAppWidgetId(pendingWidgetId)
            pendingWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID
        }
    }
    var camera by remember { mutableStateOf(CameraState()) }
    var drawerOpen by remember { mutableStateOf(false) }
    var drawerMode by remember { mutableStateOf(DrawerMode.FAVORITES) }
    var editSheetOpen by remember { mutableStateOf(false) }
    var settingsOpen by remember { mutableStateOf(false) }
    var selectedApp by remember { mutableStateOf<LauncherApp?>(null) }
    var searchText by remember { mutableStateOf("") }
    var sortMode by remember { mutableStateOf(SortMode.NAME) }
    var descending by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<String?>(null) }
    val latestCamera by rememberUpdatedState(camera)
    val latestSettings by rememberUpdatedState(settings)
    val latestPlacements by rememberUpdatedState(placements)
    var dockBounds by remember { mutableStateOf(Rect.Zero) }
    var trashBounds by remember { mutableStateOf(Rect.Zero) }
    var draggingApp by remember { mutableStateOf<LauncherApp?>(null) }

    fun refreshApps() {
        val fresh = loadLauncherApps(activity)
        apps = fresh
        val existing = fresh.map { it.packageName }.toSet()
        val old = store.loadFavorites()
        val next = if (old == null) {
            fresh.map { it.packageName }
        } else {
            old.filter { it in existing } + fresh.map { it.packageName }.filter { it !in old }
        }
        favorites = next.distinct()
        store.saveFavorites(favorites)
        placements = latestPlacements.filter { it.packageName in existing }
        store.savePlacements(placements)
    }

    LaunchedEffect(Unit) {
        val current = loadLauncherApps(activity)
        apps = current
        val stored = store.loadFavorites()
        val currentPackages = current.map { it.packageName }.toSet()
        favorites = if (stored == null) current.map { it.packageName } else {
            stored.filter { it in currentPackages } + current.map { it.packageName }.filter { it !in stored }
        }.distinct()
        store.saveFavorites(favorites)
        placements = store.loadPlacements().filter { it.packageName in currentPackages }
        settings = store.loadSettings()
        if (settings.keepLastPosition) {
            val pos = store.loadCamera()
            camera = CameraState(pos.first, pos.second, 1f)
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, settings.keepLastPosition) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshApps()
                if (!latestSettings.keepLastPosition) camera = CameraState()
            } else if (event == Lifecycle.Event.ON_PAUSE && latestSettings.keepLastPosition) {
                store.saveCamera(latestCamera.x, latestCamera.y)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    DisposableEffect(lifecycleOwner, widgetHost) {
        var listening = false
        fun startListeningSafely() {
            if (!listening) {
                runCatching { widgetHost.startListening() }
                listening = true
            }
        }
        fun stopListeningSafely() {
            if (listening) {
                runCatching { widgetHost.stopListening() }
                listening = false
            }
        }
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> startListeningSafely()
                Lifecycle.Event.ON_STOP -> stopListeningSafely()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        startListeningSafely()
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            stopListeningSafely()
        }
    }

    fun launch(app: LauncherApp) {
        val intent = activity.packageManager.getLaunchIntentForPackage(app.packageName)
        if (intent != null) {
            runCatching { activity.startActivity(intent) }
                .onFailure { notice = "Не удалось открыть приложение" }
        }
    }

    fun saveFavorites(next: List<String>) {
        favorites = next.distinct()
        store.saveFavorites(favorites)
    }

    fun placeOnCanvas(app: LauncherApp) {
        if (placements.none { it.packageName == app.packageName }) {
            val count = placements.size
            val x = ((count % 4) - 1.5f) * 112f
            val y = ((count / 4) - 1f) * 130f
            placements = placements + CanvasPlacement(app.packageName, x, y)
            store.savePlacements(placements)
        }
        selectedApp = null
        notice = "Ярлык добавлен на рабочий стол"
    }

    fun openAppInfo(app: LauncherApp) {
        selectedApp = null
        runCatching {
            activity.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${app.packageName}")))
        }.onFailure { notice = "Не удалось открыть сведения о приложении" }
    }

    fun uninstall(app: LauncherApp) {
        selectedApp = null
        runCatching {
            activity.startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:${app.packageName}")))
        }.onFailure { notice = "Удаление недоступно для этого приложения" }
    }

    fun shareApk(app: LauncherApp) {
        selectedApp = null
        runCatching {
            val info = activity.packageManager.getApplicationInfo(app.packageName, 0)
            val source = File(info.publicSourceDir)
            val folder = File(activity.cacheDir, "shared_apks").apply { mkdirs() }
            val output = File(folder, "${app.packageName.replace('.', '_')}.apk")
            source.copyTo(output, overwrite = true)
            val uri = androidx.core.content.FileProvider.getUriForFile(activity, "${activity.packageName}.fileprovider", output)
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "application/vnd.android.package-archive"
                putExtra(Intent.EXTRA_STREAM, uri)
                clipData = android.content.ClipData.newUri(activity.contentResolver, app.label, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            activity.startActivity(Intent.createChooser(send, "Поделиться приложением"))
        }.onFailure {
            notice = "Не удалось подготовить APK. Некоторые приложения состоят из нескольких APK-файлов."
        }
    }

    fun requestWidget() {
        val id = widgetHost.allocateAppWidgetId()
        pendingWidgetId = id
        val pickIntent = Intent(AppWidgetManager.ACTION_APPWIDGET_PICK).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
        widgetPickerLauncher.launch(pickIntent)
    }

    val appByPackage = remember(apps) { apps.associateBy { it.packageName } }
    val glassStrength = when (settings.graphicsMode) {
        GraphicsMode.MAXIMUM -> 1.0f
        GraphicsMode.BALANCED -> 0.78f
        GraphicsMode.SAVER -> 0.52f
    }
    val colorScheme = darkColorScheme(
        background = Night,
        surface = Color(0xFF101E30),
        onSurface = GlassText,
        onBackground = GlassText,
        primary = Cyan,
    )

    MaterialTheme(colorScheme = colorScheme) {
        Box(modifier = Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF07111E), Color(0xFF12243B), Color(0xFF090F1D))))) {
            InfiniteCanvas(
                apps = appByPackage,
                placements = placements,
                widgets = widgets,
                widgetHost = widgetHost,
                widgetManager = widgetManager,
                camera = camera,
                settings = settings,
                glassStrength = glassStrength,
                onCameraChange = { camera = it },
                onDoubleTapBlank = { camera = CameraState() },
                onLongPressBlank = { editSheetOpen = true },
                onLaunch = ::launch,
                onAppLongPress = { selectedApp = it },
            )

            DockBar(
                apps = favorites.take(6).mapNotNull { appByPackage[it] },
                onOpenDrawer = { drawerOpen = true; drawerMode = DrawerMode.FAVORITES },
                onLaunch = ::launch,
                onLongPress = { selectedApp = it },
                onReorder = { source, target ->
                    val from = favorites.indexOf(source.packageName)
                    val to = favorites.indexOf(target.packageName)
                    if (from >= 0 && to >= 0 && from != to) {
                        val next = favorites.toMutableList()
                        val moved = next[from]
                        next[from] = next[to]
                        next[to] = moved
                        saveFavorites(next)
                    }
                },
                onBoundsChanged = { dockBounds = it },
                glassStrength = glassStrength,
                modifier = Modifier.align(Alignment.BottomCenter)
                    .padding(bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 8.dp)
            )

            if (drawerOpen) {
                AppDrawer(
                    mode = drawerMode,
                    glassStrength = glassStrength,
                    favorites = favorites.mapNotNull { appByPackage[it] },
                    allApps = apps,
                    searchText = searchText,
                    onSearchChange = { searchText = it },
                    sortMode = sortMode,
                    onSortModeChange = { sortMode = it },
                    descending = descending,
                    onDescendingChange = { descending = it },
                    onClose = { drawerOpen = false },
                    onModeChange = { drawerMode = it },
                    onLaunch = ::launch,
                    draggedApp = draggingApp,
                    onDragStart = { app -> draggingApp = app },
                    onDragEnd = { app, position ->
                        when {
                            dockBounds != Rect.Zero && dockBounds.contains(position) ->
                                saveFavorites(listOf(app.packageName) + favorites.filterNot { it == app.packageName })
                            drawerMode == DrawerMode.FAVORITES && trashBounds != Rect.Zero && trashBounds.contains(position) ->
                                saveFavorites(favorites.filterNot { it == app.packageName })
                            else -> selectedApp = app
                        }
                        draggingApp = null
                    },
                    onTrashBoundsChanged = { trashBounds = it },
                )
            }

            if (editSheetOpen) {
                EditSheet(
                    onDismiss = { editSheetOpen = false },
                    onSettings = { editSheetOpen = false; settingsOpen = true },
                    onAddWidget = { editSheetOpen = false; requestWidget() },
                    onWallpaper = { editSheetOpen = false; notice = "Выбор обоев будет добавлен в следующем этапе" },
                )
            }

            if (settingsOpen) {
                SettingsSheet(
                    settings = settings,
                    onSettingsChange = { settings = it; store.saveSettings(it) },
                    onDismiss = { settingsOpen = false },
                )
            }

            selectedApp?.let { app ->
                AppActionsSheet(
                    app = app,
                    isFavorite = app.packageName in favorites,
                    onDismiss = { selectedApp = null },
                    onInfo = { openAppInfo(app) },
                    onUninstall = { uninstall(app) },
                    onShare = { shareApk(app) },
                    onPlace = { placeOnCanvas(app) },
                    onRemoveFavorite = {
                        saveFavorites(favorites.filterNot { it == app.packageName })
                        selectedApp = null
                    },
                    onPinDock = {
                        saveFavorites(listOf(app.packageName) + favorites.filterNot { it == app.packageName })
                        selectedApp = null
                    },
                )
            }

            notice?.let { message ->
                NoticePill(message = message, onDismiss = { notice = null }, modifier = Modifier.align(Alignment.TopCenter).padding(top = 52.dp))
            }
        }
    }
}

@Composable
private fun InfiniteCanvas(
    apps: Map<String, LauncherApp>,
    placements: List<CanvasPlacement>,
    widgets: List<WidgetPlacement>,
    widgetHost: AppWidgetHost,
    widgetManager: AppWidgetManager,
    camera: CameraState,
    settings: LauncherSettings,
    glassStrength: Float,
    onCameraChange: (CameraState) -> Unit,
    onDoubleTapBlank: () -> Unit,
    onLongPressBlank: () -> Unit,
    onLaunch: (LauncherApp) -> Unit,
    onAppLongPress: (LauncherApp) -> Unit,
) {
    val currentCamera by rememberUpdatedState(camera)
    BoxWithConstraints(
        Modifier.fillMaxSize()
            .pointerInput(settings.minZoom, settings.maxZoom) {
                detectTransformGestures { centroid, pan, zoomChange, _ ->
                    val old = currentCamera
                    val oldZoom = old.zoom
                    val newZoom = (oldZoom * zoomChange).coerceIn(settings.minZoom, settings.maxZoom)
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val focal = centroid - center
                    val ratio = newZoom / oldZoom
                    onCameraChange(
                        CameraState(
                            x = pan.x + focal.x - (focal.x - old.x) * ratio,
                            y = pan.y + focal.y - (focal.y - old.y) * ratio,
                            zoom = newZoom,
                        ),
                    )
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onDoubleTap = { onDoubleTapBlank() },
                    onLongPress = { onLongPressBlank() },
                )
            },
    ) {
        val density = LocalDensity.current
        val viewportWidthPx = with(density) { maxWidth.toPx() }
        val viewportHeightPx = with(density) { maxHeight.toPx() }
        val centerX = viewportWidthPx / 2f
        val centerY = viewportHeightPx / 2f

        Canvas(Modifier.fillMaxSize()) {
            val step = (58.dp.toPx() * camera.zoom).coerceAtLeast(28.dp.toPx())
            val dotRadius = (1.1.dp.toPx() * camera.zoom).coerceIn(0.6.dp.toPx(), 1.5.dp.toPx())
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
            drawCircle(Cyan.copy(alpha = 0.035f), radius = size.minDimension * 0.33f, center = Offset(centerX, centerY))
        }

        Column(
            modifier = Modifier.align(Alignment.TopStart).padding(start = 24.dp, top = 72.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text("NEXUS", color = Color.White.copy(alpha = 0.88f), fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 3.sp)
            Text("INFINITE SPACE", color = MutedText.copy(alpha = 0.70f), fontSize = 9.sp, letterSpacing = 2.sp)
        }

        widgets.forEach { widget ->
            val info = remember(widget.appWidgetId) { runCatching { widgetManager.getAppWidgetInfo(widget.appWidgetId) }.getOrNull() }
            if (info != null) {
                val widthDp = info.minWidth.coerceAtLeast(150).dp
                val heightDp = info.minHeight.coerceAtLeast(100).dp
                val widthPx = with(density) { widthDp.toPx() } * camera.zoom
                val heightPx = with(density) { heightDp.toPx() } * camera.zoom
                val px = centerX + camera.x + with(density) { widget.x.dp.toPx() * camera.zoom }
                val py = centerY + camera.y + with(density) { widget.y.dp.toPx() * camera.zoom }
                if (px + widthPx / 2f >= 0f && px - widthPx / 2f <= viewportWidthPx &&
                    py + heightPx / 2f >= 0f && py - heightPx / 2f <= viewportHeightPx
                ) Box(
                    modifier = Modifier
                        .offset { IntOffset((px - with(density) { widthDp.toPx() / 2f }).roundToInt(), (py - with(density) { heightDp.toPx() / 2f }).roundToInt()) }
                        .size(widthDp, heightDp)
                        .graphicsLayer {
                            scaleX = camera.zoom
                            scaleY = camera.zoom
                            transformOrigin = TransformOrigin.Center
                        }
                        .liquidGlass(16.dp, glassStrength)
                        .padding(5.dp),
                ) {
                    AndroidView(
                        factory = { context -> widgetHost.createView(context, widget.appWidgetId, info) },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }

        placements.forEach { placement ->
            val app = apps[placement.packageName] ?: return@forEach
            val px = centerX + camera.x + with(density) { placement.x.dp.toPx() * camera.zoom }
            val py = centerY + camera.y + with(density) { placement.y.dp.toPx() * camera.zoom }
            val iconRadius = with(density) { 64.dp.toPx() } * camera.zoom
            if (px + iconRadius >= 0f && px - iconRadius <= viewportWidthPx &&
                py + iconRadius >= 0f && py - iconRadius <= viewportHeightPx
            ) CanvasAppIcon(
                app = app,
                zoom = camera.zoom,
                glassStrength = glassStrength,
                modifier = Modifier.offset { IntOffset((px - 39.dp.toPx() * camera.zoom).roundToInt(), (py - 44.dp.toPx() * camera.zoom).roundToInt()) },
                onClick = { onLaunch(app) },
                onLongPress = { onAppLongPress(app) },
            )
        }

        Column(
            modifier = Modifier.align(Alignment.TopEnd).padding(top = 62.dp, end = 22.dp),
            horizontalAlignment = Alignment.End,
        ) {
            Text("${(camera.zoom * 100).roundToInt()}%", color = MutedText, fontSize = 11.sp)
            Text("Сведите два пальца для обзора", color = MutedText.copy(alpha = 0.65f), fontSize = 9.sp)
        }
    }
}

@Composable
private fun CanvasAppIcon(
    app: LauncherApp,
    zoom: Float,
    glassStrength: Float,
    modifier: Modifier,
    onClick: () -> Unit,
    onLongPress: () -> Unit,
) {
    Column(
        modifier = modifier.width((78 * zoom).coerceIn(54f, 112f).dp)
            .combinedClickable(onClick = onClick, onLongClick = onLongPress),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size((52 * zoom).coerceIn(38f, 72f).dp).liquidGlass(17.dp, glassStrength).padding(6.dp), contentAlignment = Alignment.Center) {
            Image(app.icon, null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        }
        Text(app.label, color = GlassText, fontSize = (10 * zoom).coerceIn(8f, 12f).sp, maxLines = 1, textAlign = TextAlign.Center)
    }
}

@Composable
private fun DockBar(
    apps: List<LauncherApp>,
    onOpenDrawer: () -> Unit,
    onLaunch: (LauncherApp) -> Unit,
    onLongPress: (LauncherApp) -> Unit,
    onReorder: (LauncherApp, LauncherApp) -> Unit,
    onBoundsChanged: (Rect) -> Unit,
    glassStrength: Float,
    modifier: Modifier = Modifier,
) {
    var verticalDelta by remember { mutableFloatStateOf(0f) }
    var dockCells by remember { mutableStateOf<Map<String, Rect>>(emptyMap()) }
    val currentDockCells by rememberUpdatedState(dockCells)
    Row(
        modifier = modifier.fillMaxWidth().padding(horizontal = 18.dp).onGloballyPositioned { onBoundsChanged(it.boundsInRoot()) }
            .liquidGlass(28.dp, glassStrength)
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onVerticalDrag = { _, amount -> verticalDelta += amount },
                    onDragEnd = { if (verticalDelta < -55f) onOpenDrawer(); verticalDelta = 0f },
                    onDragCancel = { verticalDelta = 0f },
                )
            }
            .padding(horizontal = 10.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        (0 until 6).forEach { index ->
            val app = apps.getOrNull(index)
            if (app == null) {
                Box(Modifier.size(44.dp).clip(RoundedCornerShape(15.dp)).background(Color.White.copy(alpha = 0.06f)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Add, null, tint = MutedText.copy(alpha = 0.55f))
                }
            } else {
                var cellOrigin by remember(app.packageName) { mutableStateOf(Offset.Zero) }
                val currentCellOrigin by rememberUpdatedState(cellOrigin)
                Box(
                    Modifier.size(44.dp)
                        .onGloballyPositioned {
                            cellOrigin = it.positionInRoot()
                            dockCells = dockCells + (app.packageName to it.boundsInRoot())
                        }
                        .clickable { onLaunch(app) }
                        .pointerInput(app.packageName) {
                            var releasePosition = Offset.Zero
                            detectDragGesturesAfterLongPress(
                                onDragStart = { releasePosition = currentCellOrigin + it },
                                onDrag = { change, _ ->
                                    releasePosition = currentCellOrigin + change.position
                                    change.consume()
                                },
                                onDragEnd = {
                                    val targetPackage = currentDockCells.entries.firstOrNull { it.value.contains(releasePosition) }?.key
                                    val target = apps.firstOrNull { it.packageName == targetPackage }
                                    if (target != null && target.packageName != app.packageName) onReorder(app, target)
                                    else onLongPress(app)
                                },
                                onDragCancel = { onLongPress(app) },
                            )
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Image(app.icon, app.label, modifier = Modifier.size(43.dp).clip(RoundedCornerShape(14.dp)), contentScale = ContentScale.Fit)
                }
            }
        }
    }
}

@Composable
private fun AppDrawer(
    mode: DrawerMode,
    glassStrength: Float,
    favorites: List<LauncherApp>,
    allApps: List<LauncherApp>,
    searchText: String,
    onSearchChange: (String) -> Unit,
    sortMode: SortMode,
    onSortModeChange: (SortMode) -> Unit,
    descending: Boolean,
    onDescendingChange: (Boolean) -> Unit,
    onClose: () -> Unit,
    onModeChange: (DrawerMode) -> Unit,
    onLaunch: (LauncherApp) -> Unit,
    draggedApp: LauncherApp?,
    onDragStart: (LauncherApp) -> Unit,
    onDragEnd: (LauncherApp, Offset) -> Unit,
    onTrashBoundsChanged: (Rect) -> Unit,
) {
    var horizontalDelta by remember { mutableFloatStateOf(0f) }
    var showSortOptions by remember { mutableStateOf(false) }
    val filtered = remember(mode, favorites, allApps, searchText, sortMode, descending) {
        val source = if (mode == DrawerMode.FAVORITES) favorites else allApps
        val matching = source.filter { it.label.contains(searchText, ignoreCase = true) }
        if (mode == DrawerMode.FAVORITES) {
            matching
        } else {
            val sorted = when (sortMode) {
                SortMode.NAME -> matching.sortedBy { it.label.lowercase(Locale.getDefault()) }
                SortMode.APK_SIZE -> matching.sortedBy { it.apkBytes }
                SortMode.INSTALL_DATE -> matching.sortedBy { it.firstInstallTime }
                SortMode.UPDATE_DATE -> matching.sortedBy { it.lastUpdateTime }
            }
            if (descending) sorted.reversed() else sorted
        }
    }

    Box(
        Modifier.fillMaxSize().padding(start = 12.dp, end = 12.dp, top = 42.dp, bottom = 98.dp),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            modifier = Modifier.fillMaxSize().liquidGlass(32.dp, glassStrength).padding(horizontal = 14.dp, vertical = 12.dp)
                .pointerInput(mode) {
                    detectHorizontalDragGestures(
                        onHorizontalDrag = { _, amount -> horizontalDelta += amount },
                        onDragEnd = {
                            if (horizontalDelta > 70f) onModeChange(DrawerMode.ALL_APPS)
                            if (horizontalDelta < -70f) onModeChange(DrawerMode.FAVORITES)
                            horizontalDelta = 0f
                        },
                    )
                },
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (mode == DrawerMode.ALL_APPS) {
                    Text("Все приложения", color = GlassText, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = { onModeChange(DrawerMode.FAVORITES) }) {
                        Icon(Icons.Rounded.ArrowBack, "Назад", tint = GlassText)
                    }
                } else {
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = onClose) { Icon(Icons.Rounded.KeyboardArrowDown, "Закрыть", tint = GlassText) }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color.Black.copy(alpha = 0.18f)).padding(horizontal = 12.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Search, null, tint = MutedText)
                Spacer(Modifier.width(8.dp))
                BasicTextField(
                    value = searchText,
                    onValueChange = onSearchChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = GlassText),
                    modifier = Modifier.weight(1f),
                    decorationBox = { inner ->
                        Box {
                            if (searchText.isEmpty()) Text("Поиск приложений", color = MutedText.copy(alpha = 0.8f), fontSize = 14.sp)
                            inner()
                        }
                    },
                )
            }
            if (mode == DrawerMode.ALL_APPS) {
                Spacer(Modifier.height(9.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Сортировка: ${sortMode.title}", color = MutedText, fontSize = 12.sp)
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { showSortOptions = !showSortOptions }, contentPadding = PaddingValues(horizontal = 6.dp)) {
                        Icon(Icons.Rounded.Tune, null, tint = Cyan, modifier = Modifier.size(16.dp))
                        Text("Изменить", color = Cyan, fontSize = 12.sp)
                    }
                    Text("По убыванию", color = MutedText, fontSize = 11.sp)
                    Switch(checked = descending, onCheckedChange = onDescendingChange)
                }
                if (showSortOptions) {
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color.Black.copy(alpha = 0.16f)).padding(8.dp)) {
                        SortMode.entries.forEach { option ->
                            TextButton(onClick = { onSortModeChange(option); showSortOptions = false }, modifier = Modifier.fillMaxWidth()) {
                                Text(option.title, color = if (sortMode == option) Cyan else GlassText)
                            }
                        }
                    }
                }
            } else {
                Spacer(Modifier.height(8.dp))
            }
            if (mode == DrawerMode.ALL_APPS) {
                Text(
                    text = "${filtered.size} приложений",
                    color = MutedText.copy(alpha = 0.72f), fontSize = 10.sp,
                    modifier = Modifier.padding(start = 4.dp, bottom = 8.dp),
                )
            } else {
                Spacer(Modifier.height(2.dp))
            }
            AnimatedContent(
                targetState = mode,
                modifier = Modifier.weight(1f),
                transitionSpec = { (fadeIn() + scaleIn(initialScale = 0.985f)) togetherWith (fadeOut() + scaleOut(targetScale = 0.985f)) },
                label = "drawer-content-replacement",
            ) { targetMode ->
                val targetSource = if (targetMode == DrawerMode.FAVORITES) favorites else allApps
                val targetFiltered = remember(targetMode, favorites, allApps, searchText, sortMode, descending) {
                    val matching = targetSource.filter { it.label.contains(searchText, ignoreCase = true) }
                    if (targetMode == DrawerMode.FAVORITES) {
                        matching
                    } else {
                        val sorted = when (sortMode) {
                            SortMode.NAME -> matching.sortedBy { it.label.lowercase(Locale.getDefault()) }
                            SortMode.APK_SIZE -> matching.sortedBy { it.apkBytes }
                            SortMode.INSTALL_DATE -> matching.sortedBy { it.firstInstallTime }
                            SortMode.UPDATE_DATE -> matching.sortedBy { it.lastUpdateTime }
                        }
                        if (descending) sorted.reversed() else sorted
                    }
                }
                LazyVerticalGrid(
                    columns = GridCells.Fixed(4),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 16.dp, top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    items(targetFiltered, key = { it.packageName }) { app ->
                        AppGridTile(
                            app = app,
                            onClick = { onLaunch(app) },
                            onDragStart = { onDragStart(app) },
                            onDragEnd = { position -> onDragEnd(app, position) },
                        )
                    }
                }
            }
            if (mode == DrawerMode.FAVORITES) {
                Row(Modifier.fillMaxWidth().padding(top = 2.dp), horizontalArrangement = Arrangement.Center) {
                    Text("Свайп вправо — все приложения", color = MutedText.copy(alpha = 0.62f), fontSize = 9.sp)
                }
            }
        }
        if (draggedApp != null && mode == DrawerMode.FAVORITES) {
            Box(
                Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = 16.dp)
                    .size(54.dp).onGloballyPositioned { onTrashBoundsChanged(it.boundsInRoot()) }
                    .liquidGlass(18.dp, 1f),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Delete, "Убрать из Избранного", tint = Color(0xFFFFB8C0), modifier = Modifier.size(25.dp))
            }
        }
    }
    LaunchedEffect(draggedApp, mode) {
        if (draggedApp == null || mode != DrawerMode.FAVORITES) onTrashBoundsChanged(Rect.Zero)
    }
}

@Composable
private fun AppGridTile(
    app: LauncherApp,
    onClick: () -> Unit,
    onDragStart: () -> Unit,
    onDragEnd: (Offset) -> Unit,
) {
    var tileOrigin by remember { mutableStateOf(Offset.Zero) }
    val currentTileOrigin by rememberUpdatedState(tileOrigin)
    var releasePosition by remember { mutableStateOf(Offset.Zero) }
    Column(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
            .onGloballyPositioned { tileOrigin = it.positionInRoot() }
            .clickable(onClick = onClick)
            .pointerInput(app.packageName) {
                detectDragGesturesAfterLongPress(
                    onDragStart = { local ->
                        releasePosition = currentTileOrigin + local
                        onDragStart()
                    },
                    onDrag = { change, _ ->
                        releasePosition = currentTileOrigin + change.position
                        change.consume()
                    },
                    onDragEnd = { onDragEnd(releasePosition) },
                    onDragCancel = { onDragEnd(Offset.Unspecified) },
                )
            }
            .padding(vertical = 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Image(app.icon, app.label, modifier = Modifier.size(48.dp), contentScale = ContentScale.Fit)
        Text(app.label, color = GlassText, fontSize = 10.sp, maxLines = 2, textAlign = TextAlign.Center, lineHeight = 12.sp)
    }
}

@Composable
private fun EditSheet(onDismiss: () -> Unit, onSettings: () -> Unit, onAddWidget: () -> Unit, onWallpaper: () -> Unit) {
    BottomGlassSheet(title = "Настроить пространство", onDismiss = onDismiss) {
        SheetAction(Icons.Rounded.Add, "Добавить виджет", "Настоящие виджеты Android", onAddWidget)
        SheetAction(Icons.Rounded.Home, "Изменить обои", "Фон и глубина пространства", onWallpaper)
        SheetAction(Icons.Rounded.Tune, "Настройки рабочего стола", "Масштаб, камера и эффекты", onSettings)
    }
}

@Composable
private fun SettingsSheet(settings: LauncherSettings, onSettingsChange: (LauncherSettings) -> Unit, onDismiss: () -> Unit) {
    BottomGlassSheet(title = "Настройки NEXUS", onDismiss = onDismiss) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Запоминать положение камеры", color = GlassText, fontWeight = FontWeight.Medium)
                Text("Иначе при возвращении домой камера будет в центре", color = MutedText, fontSize = 11.sp)
            }
            Switch(settings.keepLastPosition, { onSettingsChange(settings.copy(keepLastPosition = it)) })
        }
        HorizontalDivider(color = Color.White.copy(alpha = 0.12f))
        Text("Минимальный масштаб: ${(settings.minZoom * 100).roundToInt()}%", color = GlassText, fontSize = 13.sp)
        Slider(settings.minZoom, { value -> onSettingsChange(settings.copy(minZoom = value.coerceAtMost(settings.maxZoom - 0.1f))) }, valueRange = 0.2f..1f)
        Text("Максимальный масштаб: ${(settings.maxZoom * 100).roundToInt()}%", color = GlassText, fontSize = 13.sp)
        Slider(settings.maxZoom, { value -> onSettingsChange(settings.copy(maxZoom = value.coerceAtLeast(settings.minZoom + 0.1f))) }, valueRange = 1.5f..5f)
        HorizontalDivider(color = Color.White.copy(alpha = 0.12f))
        Text("Качество эффектов", color = GlassText, fontWeight = FontWeight.Medium)
        GraphicsMode.entries.forEach { mode ->
            val title = when (mode) {
                GraphicsMode.MAXIMUM -> "Максимальный"
                GraphicsMode.BALANCED -> "Сбалансированный"
                GraphicsMode.SAVER -> "Энергосбережение"
            }
            Row(Modifier.fillMaxWidth().combinedClickable(onClick = { onSettingsChange(settings.copy(graphicsMode = mode)) }).padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(title, color = GlassText, modifier = Modifier.weight(1f))
                if (settings.graphicsMode == mode) Text("✓", color = Cyan, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun AppActionsSheet(
    app: LauncherApp,
    isFavorite: Boolean,
    onDismiss: () -> Unit,
    onInfo: () -> Unit,
    onUninstall: () -> Unit,
    onShare: () -> Unit,
    onPlace: () -> Unit,
    onRemoveFavorite: () -> Unit,
    onPinDock: () -> Unit,
) {
    BottomGlassSheet(title = app.label, onDismiss = onDismiss) {
        SheetAction(Icons.Rounded.Home, "Разместить на рабочем столе", "Добавить ярлык на бесконечный холст", onPlace)
        SheetAction(Icons.Rounded.Add, "Закрепить в Dock", "Переместить в число первых шести ярлыков", onPinDock)
        if (isFavorite) SheetAction(Icons.Rounded.Delete, "Убрать из Избранного", "Приложение останется установленным", onRemoveFavorite)
        HorizontalDivider(color = Color.White.copy(alpha = 0.12f))
        SheetAction(Icons.Rounded.Info, "О приложении", "Открыть системные сведения Android", onInfo)
        SheetAction(Icons.Rounded.Delete, "Удалить", "Удалить приложение с устройства", onUninstall)
        SheetAction(Icons.Rounded.Share, "Поделиться APK", "Передать установочный файл", onShare)
    }
}

@Composable
private fun BottomGlassSheet(title: String, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.24f)), contentAlignment = Alignment.BottomCenter) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 12.dp)
                .liquidGlass(30.dp, 1f).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, color = GlassText, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                IconButton(onClick = onDismiss) { Icon(Icons.Rounded.KeyboardArrowDown, "Закрыть", tint = GlassText) }
            }
            content()
            Spacer(Modifier.height(6.dp))
        }
    }
}

@Composable
private fun SheetAction(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).combinedClickable(onClick = onClick).padding(vertical = 8.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = Cyan, modifier = Modifier.size(23.dp))
        Spacer(Modifier.width(13.dp))
        Column {
            Text(title, color = GlassText, fontWeight = FontWeight.Medium, fontSize = 14.sp)
            Text(subtitle, color = MutedText, fontSize = 10.sp)
        }
    }
}

@Composable
private fun NoticePill(message: String, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.liquidGlass(22.dp, 0.95f).padding(horizontal = 15.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(message, color = GlassText, fontSize = 12.sp)
        Spacer(Modifier.width(8.dp))
        IconButton(onClick = onDismiss, modifier = Modifier.size(20.dp)) {
            Icon(Icons.Rounded.KeyboardArrowDown, null, tint = MutedText, modifier = Modifier.size(17.dp))
        }
    }
}
