package com.nexus.launcher.ui

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.nexus.launcher.MainActivity
import com.nexus.launcher.data.AppRepository
import com.nexus.launcher.data.CanvasPlacement
import com.nexus.launcher.data.FavApp
import com.nexus.launcher.data.FavEntry
import com.nexus.launcher.data.FavFolder
import com.nexus.launcher.data.GraphicsMode
import com.nexus.launcher.data.LauncherApp
import com.nexus.launcher.data.LauncherSettings
import com.nexus.launcher.data.LauncherStore
import com.nexus.launcher.data.UsageInfo
import com.nexus.launcher.data.WallpaperCache
import com.nexus.launcher.data.WidgetPlacement
import com.nexus.launcher.data.hasUsageAccess
import com.nexus.launcher.data.importWallpaper
import com.nexus.launcher.data.loadLauncherApps
import com.nexus.launcher.data.loadUsage
import com.nexus.launcher.data.loadWallpaperBitmap
import com.nexus.launcher.data.normalizeFavorites
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private const val REQUEST_CONFIGURE_WIDGET = 0x4E58
private const val NO_WIDGET = -1

@Composable
fun NexusLauncherApp(activity: MainActivity) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current.density
    val lifecycleOwner = LocalLifecycleOwner.current
    val store = remember { LauncherStore(activity) }

    var apps by remember { mutableStateOf(AppRepository.apps) }
    var appsLoaded by remember { mutableStateOf(AppRepository.apps.isNotEmpty()) }
    var appsDirty by remember { mutableStateOf(true) }
    var favorites by remember { mutableStateOf(store.loadFavorites()) }
    var placements by remember { mutableStateOf(store.loadPlacements()) }
    var widgets by remember { mutableStateOf(store.loadWidgets()) }
    var settings by remember { mutableStateOf(store.loadSettings()) }
    var wallpaperVersion by remember { mutableIntStateOf(store.loadWallpaperVersion()) }
    var wallpaper by remember {
        mutableStateOf(if (WallpaperCache.version == wallpaperVersion) WallpaperCache.bitmap else null)
    }
    var usage by remember { mutableStateOf<Map<String, UsageInfo>>(emptyMap()) }
    var usageAccess by remember { mutableStateOf(hasUsageAccess(activity)) }
    var usageHint by remember { mutableStateOf(false) }
    var pendingSort by remember { mutableStateOf<SortMode?>(null) }

    val camera = remember { CameraController(scope) }
    val light = remember { LightState() }
    val drag = remember { DragState() }
    val backdropLayer = rememberGraphicsLayer()
    val widgetHost = remember { NexusWidgetHost(activity, 0x4E58) }
    val widgetManager = remember { AppWidgetManager.getInstance(activity) }

    var viewport by remember { mutableStateOf(IntSize.Zero) }
    var drawerOpen by remember { mutableStateOf(false) }
    var drawerMode by remember { mutableStateOf(DrawerMode.FAVORITES) }
    var searchText by remember { mutableStateOf("") }
    var sortMode by remember { mutableStateOf(SortMode.NAME) }
    var descending by remember { mutableStateOf(false) }
    var menuTarget by remember { mutableStateOf<LauncherApp?>(null) }
    var folderMenu by remember { mutableStateOf<FavFolder?>(null) }
    var openFolderId by remember { mutableStateOf<String?>(null) }
    var folderEditor by remember { mutableStateOf<FolderEditorState?>(null) }
    var folderChooserFor by remember { mutableStateOf<String?>(null) }
    var editSheetOpen by remember { mutableStateOf(false) }
    var editAnchor by remember { mutableStateOf(Offset.Zero) }
    var settingsOpen by remember { mutableStateOf(false) }
    var widgetPickerOpen by remember { mutableStateOf(false) }
    var widgetsLoading by remember { mutableStateOf(false) }
    var widgetOptions by remember { mutableStateOf<List<WidgetOption>>(emptyList()) }
    var wallpaperSheetOpen by remember { mutableStateOf(false) }
    var appPickerOpen by remember { mutableStateOf(false) }
    var selectedWidgetId by remember { mutableStateOf<Int?>(null) }
    var pendingWidgetId by remember { mutableIntStateOf(NO_WIDGET) }
    var notice by remember { mutableStateOf<String?>(null) }
    var dockBounds by remember { mutableStateOf(Rect.Zero) }
    var trashBounds by remember { mutableStateOf(Rect.Zero) }
    val dockSlotBounds = remember { mutableStateMapOf<Int, Rect>() }

    val latestSettings by rememberUpdatedState(settings)
    val appByPackage = remember(apps) { apps.associateBy { it.packageName } }

    // ---- Apps -------------------------------------------------------------------------------------

    fun installedSet(): Set<String> = apps.mapTo(HashSet()) { it.packageName }

    fun commitFavorites(next: List<FavEntry>) {
        val cleaned = if (appsLoaded) normalizeFavorites(next, installedSet()) else next
        favorites = cleaned
        store.saveFavorites(cleaned)
    }

    fun commitPlacements(next: List<CanvasPlacement>) {
        placements = next
        store.savePlacements(next)
    }

    fun commitWidgets(next: List<WidgetPlacement>) {
        widgets = next
        store.saveWidgets(next)
    }

    fun applyInstalledApps(fresh: List<LauncherApp>) {
        // Unchanged icons are the very same objects, so nothing is recomposed when nothing changed.
        val unchanged = fresh.size == apps.size && fresh.indices.all { fresh[it] === apps[it] }
        if (!unchanged) apps = fresh
        AppRepository.apps = fresh
        appsLoaded = true
        appsDirty = false
        val installed = fresh.mapTo(HashSet()) { it.packageName }
        val known = store.loadKnownPackages()
        var next: List<FavEntry> = favorites
        if (known != null) {
            // Apps installed after the last start go to the Dock / Favorites automatically.
            val added = fresh.map { it.packageName }.filter { it !in known }
            if (added.isNotEmpty()) next = next + added.map { FavApp(it) }
        }
        // First start: Dock and Favorites stay empty, we only remember what already exists.
        store.saveKnownPackages(installed)
        val cleaned = normalizeFavorites(next, installed)
        if (cleaned != favorites) {
            favorites = cleaned
            store.saveFavorites(cleaned)
        }
        val keptPlacements = placements.filter { it.packageName in installed }
        if (keptPlacements.size != placements.size) commitPlacements(keptPlacements)
    }

    fun refreshApps() {
        scope.launch {
            val previous = apps.associateBy { it.packageName }
            val cold = apps.isEmpty()
            // The icons you see first (Dock, top of Favorites, the desktop) are loaded first.
            val priority = HashSet<String>().apply {
                favorites.take(DOCK_SIZE + 12).forEach { entry -> if (entry is FavApp) add(entry.packageName) }
                placements.forEach { add(it.packageName) }
            }
            val fresh = withContext(Dispatchers.Default) {
                loadLauncherApps(
                    activity,
                    previous,
                    priority,
                    if (cold) { partial -> scope.launch { if (!appsLoaded) apps = partial } } else null,
                )
            }
            applyInstalledApps(fresh)
        }
    }

    fun launchApp(app: LauncherApp) {
        val intent = activity.packageManager.getLaunchIntentForPackage(app.packageName)
        if (intent == null) {
            notice = "Не удалось открыть приложение"
            return
        }
        runCatching { activity.startActivity(intent) }.onFailure { notice = "Не удалось открыть приложение" }
        drawerOpen = false
        openFolderId = null
    }

    fun openAppInfo(app: LauncherApp) {
        runCatching {
            activity.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${app.packageName}")))
        }.onFailure { notice = "Не удалось открыть сведения о приложении" }
    }

    fun uninstall(app: LauncherApp) {
        runCatching {
            activity.startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:${app.packageName}")))
        }.onFailure { notice = "Удаление недоступно для этого приложения" }
    }

    fun shareApk(app: LauncherApp) {
        runCatching {
            val info = activity.packageManager.getApplicationInfo(app.packageName, 0)
            val source = File(info.publicSourceDir)
            val folder = File(activity.cacheDir, "shared_apks").apply { mkdirs() }
            val output = File(folder, "${app.packageName.replace('.', '_')}.apk")
            source.copyTo(output, overwrite = true)
            val uri = FileProvider.getUriForFile(activity, "${activity.packageName}.fileprovider", output)
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "application/vnd.android.package-archive"
                putExtra(Intent.EXTRA_STREAM, uri)
                clipData = ClipData.newUri(activity.contentResolver, app.label, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            activity.startActivity(Intent.createChooser(send, "Поделиться приложением"))
        }.onFailure {
            notice = "Не удалось подготовить APK. Некоторые приложения состоят из нескольких APK-файлов."
        }
    }

    // ---- Favorites / Dock / folders ---------------------------------------------------------------

    fun removePkg(list: List<FavEntry>, pkg: String): List<FavEntry> = list.map { entry ->
        when (entry) {
            is FavApp -> entry
            is FavFolder -> entry.copy(packages = entry.packages.filter { it != pkg })
        }
    }.filterNot { it is FavApp && it.packageName == pkg }

    fun inFavorites(pkg: String): Boolean = favorites.any {
        (it is FavApp && it.packageName == pkg) || (it is FavFolder && pkg in it.packages)
    }

    fun pinToDock(pkg: String, index: Int? = null) {
        val without = removePkg(favorites, pkg)
        val target = (index ?: if (without.size < DOCK_SIZE) without.size else DOCK_SIZE - 1).coerceIn(0, without.size)
        commitFavorites(without.toMutableList().apply { add(target, FavApp(pkg)) })
    }

    fun addToFavorites(pkg: String) {
        if (!inFavorites(pkg)) commitFavorites(favorites + FavApp(pkg))
    }

    fun removeFromFavorites(pkg: String) = commitFavorites(removePkg(favorites, pkg))

    fun moveEntry(key: String, index: Int) {
        val entry = favorites.firstOrNull { it.key == key } ?: return
        val without = favorites.filterNot { it.key == key }
        commitFavorites(without.toMutableList().apply { add(index.coerceIn(0, size), entry) })
    }

    fun createFolder(name: String, pkgs: List<String>) {
        if (pkgs.size < 2) {
            notice = "В папке должно быть минимум два приложения"
            return
        }
        val firstIndex = favorites.indexOfFirst { it is FavApp && it.packageName in pkgs }
        var base: List<FavEntry> = favorites
        for (pkg in pkgs) base = removePkg(base, pkg)
        val baseKeys = base.map { it.key }.toSet()
        val position = if (firstIndex >= 0) favorites.take(firstIndex).count { it.key in baseKeys } else base.size
        val folder = FavFolder(UUID.randomUUID().toString().take(8), name.ifBlank { "Папка" }, pkgs)
        commitFavorites(base.toMutableList().apply { add(position.coerceIn(0, size), folder) })
    }

    fun updateFolder(id: String, name: String, pkgs: List<String>) {
        val old = (favorites.firstOrNull { it is FavFolder && it.id == id } as? FavFolder)?.packages ?: emptyList()
        val removed = old.filter { it !in pkgs }
        var base: List<FavEntry> = favorites
        for (pkg in pkgs) if (pkg !in old) base = removePkg(base, pkg)
        base = base.map { entry ->
            if (entry is FavFolder && entry.id == id) entry.copy(name = name.ifBlank { "Папка" }, packages = pkgs) else entry
        }
        val folderIndex = base.indexOfFirst { it is FavFolder && it.id == id }
        commitFavorites(
            base.toMutableList().apply {
                addAll(if (folderIndex >= 0) folderIndex + 1 else size, removed.map { FavApp(it) })
            },
        )
    }

    fun addToFolder(folderId: String, pkg: String) {
        val without = removePkg(favorites, pkg)
        commitFavorites(
            without.map { entry ->
                if (entry is FavFolder && entry.id == folderId) entry.copy(packages = entry.packages + pkg) else entry
            },
        )
    }

    fun removeFromFolder(folderId: String, pkg: String) {
        val without = removePkg(favorites, pkg)
        val folderIndex = without.indexOfFirst { it is FavFolder && it.id == folderId }
        commitFavorites(
            without.toMutableList().apply { add(if (folderIndex >= 0) folderIndex + 1 else size, FavApp(pkg)) },
        )
    }

    fun dissolveFolder(id: String) {
        commitFavorites(
            favorites.flatMap { entry ->
                if (entry is FavFolder && entry.id == id) entry.packages.map { FavApp(it) } else listOf(entry)
            },
        )
    }

    // ---- Canvas -----------------------------------------------------------------------------------

    fun rootToWorld(p: Offset): Offset {
        val z = camera.zoom
        return Offset(
            (p.x - viewport.width / 2f - camera.x) / (density * z),
            (p.y - viewport.height / 2f - camera.y) / (density * z),
        )
    }

    fun viewCenterWorld(): Offset = rootToWorld(Offset(viewport.width / 2f, viewport.height / 2f))

    fun placeOnCanvasAt(pkg: String, world: Offset) {
        val size = placements.firstOrNull { it.packageName == pkg }?.sizeCells ?: ICON_CELLS
        // The moved icon goes to the end of the list, so it is drawn on top of anything it overlaps.
        commitPlacements(placements.filter { it.packageName != pkg } + CanvasPlacement(pkg, world.x, world.y, size))
    }

    fun resizeIcon(pkg: String, cells: Int) {
        val current = placements.firstOrNull { it.packageName == pkg } ?: return
        if (current.sizeCells == cells) return
        val center = Offset(current.x, current.y)
        val target = if (settings.gridSnap) snapBlock(center, cells) else center
        commitPlacements(
            placements.map { if (it.packageName == pkg) it.copy(x = target.x, y = target.y, sizeCells = cells) else it },
        )
    }

    // Where the dragged icon is drawn: slightly above the finger, so that is also where it lands.
    fun dropAnchor(p: Offset): Offset = Offset(p.x, p.y - 22.4f * density)

    fun removeFromCanvas(pkg: String) = commitPlacements(placements.filter { it.packageName != pkg })

    // Cells that are already used. Only automatic placement avoids them; icons you drop yourself may overlap.
    fun occupiedCells(ignorePkg: String?): Set<Cell> {
        val cells = HashSet<Cell>()
        placements.forEach {
            if (it.packageName != ignorePkg) cells.addAll(blockCells(blockOrigin(Offset(it.x, it.y), it.sizeCells), it.sizeCells))
        }
        widgets.forEach { cells.addAll(rectCells(it.x, it.y, it.widthDp, it.heightDp)) }
        return cells
    }

    fun freeSpotNear(center: Offset): Offset {
        if (settings.gridSnap) return nearestFreeSpot(center, ICON_CELLS, occupiedCells(null))
        val step = 96f
        for (ring in 0..14) {
            for (dx in -ring..ring) {
                for (dy in -ring..ring) {
                    if (max(abs(dx), abs(dy)) != ring) continue
                    val p = Offset(center.x + dx * step, center.y + dy * step)
                    val freeOfIcons = placements.none { abs(it.x - p.x) < 80f && abs(it.y - p.y) < 90f }
                    val freeOfWidgets = widgets.none {
                        abs(it.x - p.x) < it.widthDp / 2f + 50f && abs(it.y - p.y) < it.heightDp / 2f + 55f
                    }
                    if (freeOfIcons && freeOfWidgets) return p
                }
            }
        }
        return center
    }

    fun arrangeToGrid() {
        val taken = HashSet<Cell>()
        widgets.forEach { taken.addAll(rectCells(it.x, it.y, it.widthDp, it.heightDp)) }
        val ordered = placements.sortedWith(compareBy({ (it.y / (CELL_Y * ICON_CELLS)).roundToInt() }, { it.x }))
        val arranged = ordered.map { placement ->
            val center = nearestFreeSpot(Offset(placement.x, placement.y), placement.sizeCells, taken)
            taken.addAll(blockCells(blockOrigin(center, placement.sizeCells), placement.sizeCells))
            placement.copy(x = center.x, y = center.y)
        }
        commitPlacements(arranged)
        notice = "Ярлыки выровнены по сетке и больше не перекрываются"
    }

    fun showOverview() {
        if (placements.isEmpty() && widgets.isEmpty()) {
            camera.animateTo(0f, 0f, 1f)
            return
        }
        var minX = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var maxY = -Float.MAX_VALUE
        placements.forEach {
            minX = min(minX, it.x - 45f); maxX = max(maxX, it.x + 45f)
            minY = min(minY, it.y - 50f); maxY = max(maxY, it.y + 50f)
        }
        widgets.forEach {
            minX = min(minX, it.x - it.widthDp / 2f); maxX = max(maxX, it.x + it.widthDp / 2f)
            minY = min(minY, it.y - it.heightDp / 2f); maxY = max(maxY, it.y + it.heightDp / 2f)
        }
        val boxW = (maxX - minX) * density * 1.2f
        val boxH = (maxY - minY) * density * 1.2f
        val z = min(viewport.width / max(boxW, 1f), viewport.height / max(boxH, 1f)).coerceIn(settings.minZoom, 1f)
        val cx = (minX + maxX) / 2f
        val cy = (minY + maxY) / 2f
        camera.animateTo(-cx * density * z, -cy * density * z, z)
    }

    // ---- Widgets ----------------------------------------------------------------------------------

    fun snapWidget(id: Int) {
        if (!settings.gridSnap) return
        val current = widgets.firstOrNull { it.appWidgetId == id } ?: return
        val info = runCatching { widgetManager.getAppWidgetInfo(id) }.getOrNull()
        val limits = if (info != null) {
            widgetLimits(info, density, current.widthDp to current.heightDp)
        } else {
            listOf(current.widthDp, current.widthDp, current.heightDp, current.heightDp)
        }
        val newW = snapDim(current.widthDp, CELL_X, limits[0], limits[1])
        val newH = snapDim(current.heightDp, CELL_Y, limits[2], limits[3])
        widgets = widgets.map {
            if (it.appWidgetId == id) {
                it.copy(
                    x = snapCenterAxis(it.x, newW, CELL_X),
                    y = snapCenterAxis(it.y, newH, CELL_Y),
                    widthDp = newW,
                    heightDp = newH,
                )
            } else it
        }
    }

    fun selectWidget(id: Int?) {
        val previous = selectedWidgetId
        if (previous != null && previous != id) {
            snapWidget(previous)
            widgets.firstOrNull { it.appWidgetId == previous }?.let {
                pushWidgetOptions(widgetManager, it.appWidgetId, it.widthDp, it.heightDp)
            }
            store.saveWidgets(widgets)
        }
        selectedWidgetId = id
    }

    fun moveWidget(id: Int, dx: Float, dy: Float) {
        widgets = widgets.map { if (it.appWidgetId == id) it.copy(x = it.x + dx, y = it.y + dy) else it }
    }

    fun resizeWidget(id: Int, dw: Float, dh: Float) {
        val current = widgets.firstOrNull { it.appWidgetId == id } ?: return
        val info = widgetManager.getAppWidgetInfo(id) ?: return
        val limits = widgetLimits(info, density, current.widthDp to current.heightDp)
        val newW = (current.widthDp + dw).coerceIn(limits[0], max(limits[0], limits[1]))
        val newH = (current.heightDp + dh).coerceIn(limits[2], max(limits[2], limits[3]))
        widgets = widgets.map {
            if (it.appWidgetId == id) {
                it.copy(
                    widthDp = newW,
                    heightDp = newH,
                    x = it.x + (newW - it.widthDp) / 2f,
                    y = it.y + (newH - it.heightDp) / 2f,
                )
            } else it
        }
    }

    fun removeWidget(id: Int) {
        runCatching { widgetHost.deleteAppWidgetId(id) }
        if (selectedWidgetId == id) selectedWidgetId = null
        commitWidgets(widgets.filter { it.appWidgetId != id })
    }

    fun finishAddWidget(id: Int) {
        val info = widgetManager.getAppWidgetInfo(id)
        if (info == null) {
            runCatching { widgetHost.deleteAppWidgetId(id) }
            notice = "Не удалось добавить виджет"
            return
        }
        val (defaultW, defaultH) = widgetDefaultSize(info, density)
        var w = defaultW
        var h = defaultH
        if (settings.gridSnap) {
            val limits = widgetLimits(info, density, defaultW to defaultH)
            w = snapDim(defaultW, CELL_X, limits[0], limits[1])
            h = snapDim(defaultH, CELL_Y, limits[2], limits[3])
        }
        val center = viewCenterWorld()
        var spot = center
        search@ for (ring in 0..10) {
            for (dx in -ring..ring) {
                for (dy in -ring..ring) {
                    if (max(abs(dx), abs(dy)) != ring) continue
                    val p = Offset(center.x + dx * 60f, center.y + dy * 60f)
                    val clearOfIcons = placements.none { abs(it.x - p.x) < w / 2f + 50f && abs(it.y - p.y) < h / 2f + 55f }
                    val clearOfWidgets = widgets.none {
                        abs(it.x - p.x) < (it.widthDp + w) / 2f && abs(it.y - p.y) < (it.heightDp + h) / 2f
                    }
                    if (clearOfIcons && clearOfWidgets) {
                        spot = p
                        break@search
                    }
                }
            }
        }
        if (settings.gridSnap) {
            spot = Offset(snapCenterAxis(spot.x, w, CELL_X), snapCenterAxis(spot.y, h, CELL_Y))
        }
        commitWidgets(widgets + WidgetPlacement(id, spot.x, spot.y, w, h))
        pushWidgetOptions(widgetManager, id, w, h)
        selectedWidgetId = id
        notice = "Виджет добавлен. Перетащите его, измените размер или нажмите ✓"
    }

    fun configureOrFinish(id: Int) {
        val info = widgetManager.getAppWidgetInfo(id)
        if (info?.configure != null) {
            try {
                @Suppress("DEPRECATION")
                widgetHost.startAppWidgetConfigureActivityForResult(activity, id, 0, REQUEST_CONFIGURE_WIDGET, null)
            } catch (_: Exception) {
                finishAddWidget(id)
                pendingWidgetId = NO_WIDGET
            }
        } else {
            finishAddWidget(id)
            pendingWidgetId = NO_WIDGET
        }
    }

    val bindLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val id = pendingWidgetId
        if (id != NO_WIDGET) {
            if (result.resultCode == Activity.RESULT_OK) {
                configureOrFinish(id)
            } else {
                runCatching { widgetHost.deleteAppWidgetId(id) }
                pendingWidgetId = NO_WIDGET
            }
        }
    }

    fun addWidget(option: WidgetOption) {
        widgetPickerOpen = false
        val id = widgetHost.allocateAppWidgetId()
        pendingWidgetId = id
        val bound = try {
            widgetManager.bindAppWidgetIdIfAllowed(id, option.info.profile, option.info.provider, null)
        } catch (_: Exception) {
            false
        }
        if (bound) {
            configureOrFinish(id)
        } else {
            val intent = Intent(AppWidgetManager.ACTION_APPWIDGET_BIND).apply {
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, option.info.provider)
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, option.info.profile)
            }
            try {
                bindLauncher.launch(intent)
            } catch (_: Exception) {
                runCatching { widgetHost.deleteAppWidgetId(id) }
                pendingWidgetId = NO_WIDGET
                notice = "Не удалось добавить виджет"
            }
        }
    }

    fun openWidgetPicker() {
        editSheetOpen = false
        widgetPickerOpen = true
        widgetsLoading = true
        scope.launch {
            widgetOptions = withContext(Dispatchers.Default) { loadWidgetOptions(activity) }
            widgetsLoading = false
        }
    }

    // Refresh the app list only when something is really installed, updated or removed.
    DisposableEffect(Unit) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                appsDirty = true
                refreshApps()
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addDataScheme("package")
        }
        ContextCompat.registerReceiver(activity, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose { runCatching { activity.unregisterReceiver(receiver) } }
    }

    DisposableEffect(widgetHost) {
        runCatching { widgetHost.startListening() }
        activity.activityResultHandler = { requestCode, resultCode, data ->
            if (requestCode == REQUEST_CONFIGURE_WIDGET) {
                val id = data?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, pendingWidgetId) ?: pendingWidgetId
                if (resultCode == Activity.RESULT_OK && id != NO_WIDGET) {
                    finishAddWidget(id)
                } else if (id != NO_WIDGET) {
                    runCatching { widgetHost.deleteAppWidgetId(id) }
                }
                pendingWidgetId = NO_WIDGET
            }
        }
        onDispose {
            activity.activityResultHandler = null
            runCatching { widgetHost.stopListening() }
        }
    }

    // ---- Wallpaper ----------------------------------------------------------------------------------

    val wallpaperPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val ok = withContext(Dispatchers.IO) { importWallpaper(activity, uri, store.wallpaperFile()) }
                if (ok) {
                    wallpaperVersion += 1
                    store.saveWallpaperVersion(wallpaperVersion)
                    notice = "Обои обновлены"
                } else {
                    notice = "Не удалось загрузить картинку"
                }
            }
        }
    }

    LaunchedEffect(wallpaperVersion) {
        if (WallpaperCache.version == wallpaperVersion) {
            wallpaper = WallpaperCache.bitmap
        } else {
            val loaded = withContext(Dispatchers.IO) { loadWallpaperBitmap(store.wallpaperFile()) }
            WallpaperCache.bitmap = loaded
            WallpaperCache.version = wallpaperVersion
            wallpaper = loaded
        }
    }

    // ---- Usage statistics / sorting -----------------------------------------------------------------

    fun changeSort(option: SortMode) {
        if (option.needsUsage && !usageAccess) {
            pendingSort = option
            usageHint = true
            return
        }
        sortMode = option
        descending = option != SortMode.NAME
        pendingSort = null
        usageHint = false
    }

    fun openUsageSettings() {
        runCatching { activity.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }
            .onFailure { notice = "Не удалось открыть настройки доступа" }
    }

    LaunchedEffect(sortMode, usageAccess, drawerOpen) {
        if (drawerOpen && usageAccess && sortMode.needsUsage) {
            usage = withContext(Dispatchers.Default) { loadUsage(activity) }
        }
    }

    // ---- Lifecycle ----------------------------------------------------------------------------------

    LaunchedEffect(Unit) {
        if (settings.keepLastPosition) {
            val saved = store.loadCamera()
            camera.jumpTo(saved.x, saved.y, saved.zoom.coerceIn(settings.minZoom, settings.maxZoom))
        }
    }

    LaunchedEffect(camera) {
        snapshotFlow { camera.x to camera.y }.collect { (cx, cy) ->
            light.panX = (cx / 900f).coerceIn(-1f, 1f) * 0.5f
            light.panY = (cy / 900f).coerceIn(-1f, 1f) * 0.5f
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    if (apps.isEmpty() || appsDirty) refreshApps()
                    usageAccess = hasUsageAccess(activity)
                    if (usageAccess) {
                        pendingSort?.let {
                            sortMode = it
                            descending = true
                            pendingSort = null
                            usageHint = false
                        }
                    }
                    if (!latestSettings.keepLastPosition) camera.jumpTo(0f, 0f, 1f)
                }

                Lifecycle.Event.ON_PAUSE -> {
                    store.saveCamera(camera.x, camera.y, camera.zoom)
                    store.saveWidgets(widgets)
                }

                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(activity.homeSignal) {
        if (activity.homeSignal > 0) {
            drawerOpen = false
            menuTarget = null
            folderMenu = null
            openFolderId = null
            folderEditor = null
            folderChooserFor = null
            editSheetOpen = false
            settingsOpen = false
            widgetPickerOpen = false
            wallpaperSheetOpen = false
            appPickerOpen = false
            selectedWidgetId = null
            if (!settings.keepLastPosition) camera.animateTo(0f, 0f, 1f)
        }
    }

    // ---- Drag and drop ------------------------------------------------------------------------------

    fun dockSlotAt(p: Offset): Int? {
        if (dockBounds == Rect.Zero) return null
        val zone = Rect(dockBounds.left - 8f, dockBounds.top - 28f, dockBounds.right + 8f, dockBounds.bottom + 28f)
        if (!zone.contains(p)) return null
        var best = -1
        var bestDistance = Float.MAX_VALUE
        for ((index, rect) in dockSlotBounds) {
            val distance = abs(rect.center.x - p.x)
            if (distance < bestDistance) {
                bestDistance = distance
                best = index
            }
        }
        return if (best >= 0) best else null
    }

    fun overTrash(p: Offset): Boolean =
        trashBounds != Rect.Zero && Rect(trashBounds.left - 24f, trashBounds.top - 24f, trashBounds.right + 24f, trashBounds.bottom + 24f).contains(p)

    fun handleDrop(payload: DragPayload, p: Offset) {
        val slot = dockSlotAt(p)
        val trash = overTrash(p) && payload.canTrash()
        when (payload) {
            is DragApp -> when {
                trash -> when (payload.source) {
                    DragSource.CANVAS -> removeFromCanvas(payload.app.packageName)
                    DragSource.DOCK, DragSource.PANEL_FAVORITES -> removeFromFavorites(payload.app.packageName)
                    DragSource.PANEL_ALL -> Unit
                }

                slot != null -> {
                    if (payload.source == DragSource.CANVAS) removeFromCanvas(payload.app.packageName)
                    pinToDock(payload.app.packageName, slot)
                }

                else -> {
                    val world = rootToWorld(dropAnchor(p))
                    val cells = placements.firstOrNull { it.packageName == payload.app.packageName }?.sizeCells ?: ICON_CELLS
                    val target = if (settings.gridSnap) snapBlock(world, cells) else world
                    placeOnCanvasAt(payload.app.packageName, target)
                }
            }

            is DragFolder -> when {
                trash -> commitFavorites(favorites.filterNot { it.key == payload.folder.key })
                slot != null -> moveEntry(payload.folder.key, slot)
                else -> notice = "Папки живут только в Избранном и Dock"
            }
        }
        if (payload.fromPanel()) drawerOpen = false
    }

    fun dragStart(payload: DragPayload, p: Offset) {
        selectedWidgetId = null
        drag.payload = payload
        drag.pointer = p
    }

    fun dragMove(p: Offset) {
        drag.pointer = p
    }

    fun dragEnd(p: Offset) {
        val payload = drag.payload ?: return
        drag.payload = null
        handleDrop(payload, p)
    }

    fun dragCancel() {
        drag.payload = null
    }

    LaunchedEffect(drawerOpen) {
        if (!drawerOpen) searchText = ""
    }

    // While something is dragged near a screen edge, the canvas scrolls so it can be carried far away.
    LaunchedEffect(drag.payload != null) {
        if (drag.payload == null) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (drag.payload != null) {
            val now = withFrameNanos { it }
            val dt = ((now - last) / 1_000_000_000f).coerceIn(0f, 0.05f)
            last = now
            val p = drag.pointer
            val edge = 56f * density
            val overDock = dockSlotAt(p) != null || overTrash(p)
            if (!overDock && viewport.width > 0) {
                var vx = 0f
                var vy = 0f
                if (p.x < edge) vx = 560f * (1f - p.x / edge).coerceIn(0f, 1f)
                if (p.x > viewport.width - edge) vx = -560f * (1f - (viewport.width - p.x) / edge).coerceIn(0f, 1f)
                if (p.y < edge + 40f * density) vy = 560f * (1f - p.y / (edge + 40f * density)).coerceIn(0f, 1f)
                if (vx != 0f || vy != 0f) camera.panBy(vx * dt, vy * dt)
            }
        }
    }

    // ---- Appearance ----------------------------------------------------------------------------------

    val glassParams = remember(settings, density) {
        val mode = settings.graphicsMode
        val blurBase = when (mode) {
            GraphicsMode.MAXIMUM -> 26f
            GraphicsMode.BALANCED -> 14f
            GraphicsMode.SAVER -> 0f
        }
        GlassParams(
            opacity = settings.glassOpacity * (if (mode == GraphicsMode.SAVER) 1.15f else 1f),
            blurRadiusPx = blurBase * settings.blurIntensity * density,
            highlight = settings.highlightStrength * when (mode) {
                GraphicsMode.MAXIMUM -> 1f
                GraphicsMode.BALANCED -> 0.8f
                GraphicsMode.SAVER -> 0.45f
            },
            cornerScale = settings.cornerScale,
            animScale = settings.animationIntensity * when (mode) {
                GraphicsMode.MAXIMUM -> 1f
                GraphicsMode.BALANCED -> 0.8f
                GraphicsMode.SAVER -> 0.4f
            },
            shadows = mode != GraphicsMode.SAVER,
            dynamicLight = mode == GraphicsMode.MAXIMUM,
        )
    }
    val useBackdrop = settings.graphicsMode != GraphicsMode.SAVER &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && settings.blurIntensity > 0.02f

    val dragFromPanel = drag.payload?.fromPanel() == true
    val panelFade by animateFloatAsState(
        targetValue = if (dragFromPanel) 0f else 1f,
        animationSpec = glassSpec(glassParams.animScale, 180),
        label = "panelFade",
    )
    val highlightSlot by remember { derivedStateOf { if (drag.payload != null) dockSlotAt(drag.pointer) else null } }
    val trashActive by remember { derivedStateOf { drag.payload != null && overTrash(drag.pointer) } }
    val dockEntries = favorites.take(DOCK_SIZE)
    val dropCell = remember {
        derivedStateOf {
            val payload = drag.payload
            if (payload !is DragApp || !latestSettings.gridSnap) {
                null
            } else {
                val pointer = drag.pointer
                if (dockSlotAt(pointer) != null || overTrash(pointer)) {
                    null
                } else {
                    val cells = placements.firstOrNull { it.packageName == payload.app.packageName }?.sizeCells ?: ICON_CELLS
                    DropTarget(snapBlock(rootToWorld(dropAnchor(pointer)), cells), cells)
                }
            }
        }
    }

    val hiddenCanvasPackage = (drag.payload as? DragApp)?.takeIf { it.source == DragSource.CANVAS }?.app?.packageName
    val hiddenDockKey = when (val payload = drag.payload) {
        is DragApp -> if (payload.source == DragSource.DOCK) "a:${payload.app.packageName}" else null
        is DragFolder -> if (payload.source == DragSource.DOCK) payload.folder.key else null
        null -> null
    }

    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Cyan,
            secondary = Ice,
            background = Night,
            surface = Night,
            onPrimary = Night,
            onBackground = GlassText,
            onSurface = GlassText,
        ),
    ) {
        CompositionLocalProvider(
            LocalGlass provides glassParams,
            LocalLight provides light,
            LocalBackdrop provides (if (useBackdrop) backdropLayer else null),
        ) {
            TiltEffect(light, enabled = settings.graphicsMode == GraphicsMode.MAXIMUM)

            Box(Modifier.fillMaxSize().background(Night)) {
                // Everything that glass surfaces can "see through" lives in this box.
                Box(
                    Modifier
                        .fillMaxSize()
                        .then(
                            if (useBackdrop) {
                                Modifier.drawWithContent {
                                    backdropLayer.record { this@drawWithContent.drawContent() }
                                    drawLayer(backdropLayer)
                                }
                            } else Modifier,
                        ),
                ) {
                    CompositionLocalProvider(LocalBackdrop provides null) {
                        WallpaperLayer(wallpaper, camera, settings.parallax)
                        CanvasLayer(
                            camera = camera,
                            apps = appByPackage,
                            placements = placements,
                            widgets = widgets,
                            widgetHost = widgetHost,
                            widgetManager = widgetManager,
                            settings = settings,
                            hiddenPackage = hiddenCanvasPackage,
                            selectedWidgetId = selectedWidgetId,
                            onSelectWidget = { selectWidget(it) },
                            onWidgetMove = { id, dx, dy -> moveWidget(id, dx, dy) },
                            onWidgetResize = { id, dw, dh -> resizeWidget(id, dw, dh) },
                            onWidgetRemove = { removeWidget(it) },
                            onWidgetGestureEnd = { snapWidget(it) },
                            dropHighlight = dropCell,
                            gridVisible = drag.payload != null || selectedWidgetId != null,
                            onLaunch = { launchApp(it) },
                            onItemMenu = { menuTarget = it },
                            onItemDragStart = { app, p -> dragStart(DragApp(app, DragSource.CANVAS), p) },
                            onItemDrag = { dragMove(it) },
                            onItemDragEnd = { dragEnd(it) },
                            onItemDragCancel = { dragCancel() },
                            onBlankLongPress = { world ->
                                editAnchor = world
                                editSheetOpen = true
                            },
                            onDoubleTapBlank = { camera.animateTo(0f, 0f, 1f) },
                            onViewportChanged = { viewport = it },
                        )
                    }
                }

                DockBar(
                    entries = dockEntries,
                    appsByPkg = appByPackage,
                    highlightSlot = highlightSlot,
                    hiddenKey = hiddenDockKey,
                    onOpenDrawer = {
                        drawerOpen = true
                        drawerMode = DrawerMode.FAVORITES
                    },
                    onEmptySlot = {
                        drawerMode = DrawerMode.ALL_APPS
                        drawerOpen = true
                        notice = "Перетащите значок на Dock или зажмите его и выберите «Добавить в Избранное»"
                    },
                    onTapApp = { launchApp(it) },
                    onTapFolder = { openFolderId = it.id },
                    onMenuApp = { menuTarget = it },
                    onMenuFolder = { folderMenu = it },
                    onDragStart = { payload, p -> dragStart(payload, p) },
                    onDrag = { dragMove(it) },
                    onDragEnd = { dragEnd(it) },
                    onDragCancel = { dragCancel() },
                    onSlotBounds = { index, rect -> dockSlotBounds[index] = rect },
                    onBounds = { dockBounds = it },
                    modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 8.dp),
                )

                AppDrawer(
                    visible = drawerOpen,
                    fade = panelFade,
                    mode = drawerMode,
                    favorites = favorites,
                    appsByPkg = appByPackage,
                    allApps = apps,
                    searchText = searchText,
                    onSearchChange = { searchText = it },
                    sortMode = sortMode,
                    onSortModeChange = { changeSort(it) },
                    descending = descending,
                    onDescendingChange = { descending = it },
                    usage = usage,
                    usageAccess = usageAccess,
                    usageHint = usageHint,
                    onUsageSettings = { openUsageSettings() },
                    onDismissUsageHint = {
                        usageHint = false
                        pendingSort = null
                    },
                    onClose = { drawerOpen = false },
                    onModeChange = { drawerMode = it },
                    onLaunch = { launchApp(it) },
                    onOpenFolder = { openFolderId = it.id },
                    onAppMenu = { menuTarget = it },
                    onFolderMenu = { folderMenu = it },
                    dragPayload = drag.payload,
                    onDragStart = { payload, p -> dragStart(payload, p) },
                    onDrag = { dragMove(it) },
                    onDragEnd = { dragEnd(it) },
                    onDragCancel = { dragCancel() },
                )

                TrashZone(
                    visible = drag.payload?.canTrash() == true,
                    active = trashActive,
                    onBounds = { trashBounds = it },
                    modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 110.dp),
                )

                // ---- Modal windows: each one blocks every window below it --------------------------------

                val openFolder = favorites.firstOrNull { it is FavFolder && it.id == openFolderId } as? FavFolder
                if (openFolder != null) {
                    FolderPopup(
                        name = openFolder.name,
                        apps = openFolder.packages.mapNotNull { appByPackage[it] },
                        onDismiss = { openFolderId = null },
                        onLaunch = { launchApp(it) },
                        onMenu = { menuTarget = it },
                        onEdit = {
                            folderEditor = FolderEditorState(openFolder.id, openFolder.name, openFolder.packages.toSet())
                        },
                    )
                }

                if (editSheetOpen) {
                    EditSheet(
                        onAddApp = {
                            editSheetOpen = false
                            appPickerOpen = true
                        },
                        onAddWidget = { openWidgetPicker() },
                        onWallpaper = {
                            editSheetOpen = false
                            wallpaperSheetOpen = true
                        },
                        onSettings = {
                            editSheetOpen = false
                            settingsOpen = true
                        },
                        onOverview = {
                            editSheetOpen = false
                            showOverview()
                        },
                        onCenter = {
                            editSheetOpen = false
                            camera.animateTo(0f, 0f, 1f)
                        },
                        onArrange = {
                            editSheetOpen = false
                            arrangeToGrid()
                        },
                        onDismiss = { editSheetOpen = false },
                    )
                }

                if (appPickerOpen) {
                    AppPickerSheet(
                        title = "Добавить на рабочий стол",
                        apps = apps,
                        onPick = { app ->
                            appPickerOpen = false
                            placeOnCanvasAt(app.packageName, freeSpotNear(editAnchor))
                        },
                        onDismiss = { appPickerOpen = false },
                    )
                }

                if (widgetPickerOpen) {
                    WidgetPickerSheet(
                        options = widgetOptions,
                        loading = widgetsLoading,
                        onPick = { addWidget(it) },
                        onDismiss = { widgetPickerOpen = false },
                    )
                }

                if (wallpaperSheetOpen) {
                    WallpaperSheet(
                        hasCustom = wallpaper != null,
                        parallax = settings.parallax,
                        onParallaxChange = {
                            settings = settings.copy(parallax = it)
                            store.saveSettings(settings)
                        },
                        onPick = {
                            wallpaperSheetOpen = false
                            wallpaperPicker.launch("image/*")
                        },
                        onReset = {
                            wallpaperSheetOpen = false
                            store.wallpaperFile().delete()
                            wallpaperVersion += 1
                            store.saveWallpaperVersion(wallpaperVersion)
                        },
                        onDismiss = { wallpaperSheetOpen = false },
                    )
                }

                if (settingsOpen) {
                    SettingsSheet(
                        settings = settings,
                        usageAccess = usageAccess,
                        onSettingsChange = {
                            settings = it
                            store.saveSettings(it)
                        },
                        onOpenUsageSettings = { openUsageSettings() },
                        onResetGlass = {
                            settings = settings.copy(
                                glassOpacity = 1f,
                                blurIntensity = 1f,
                                highlightStrength = 1f,
                                cornerScale = 1f,
                                animationIntensity = 1f,
                            )
                            store.saveSettings(settings)
                        },
                        onDismiss = { settingsOpen = false },
                    )
                }

                menuTarget?.let { app ->
                    val pkg = app.packageName
                    val topIndex = favorites.indexOfFirst { it is FavApp && it.packageName == pkg }
                    val folderId = (favorites.firstOrNull { it is FavFolder && pkg in it.packages } as? FavFolder)?.id
                    AppActionsSheet(
                        state = AppMenuState(
                            app = app,
                            inFavorites = topIndex >= 0,
                            folderId = folderId,
                            onCanvas = placements.any { it.packageName == pkg },
                            dockIndex = if (topIndex in 0 until DOCK_SIZE) topIndex else -1,
                            hasFolders = favorites.any { it is FavFolder },
                            favoritesCount = favorites.size,
                            favoriteIndex = topIndex,
                            canvasSize = placements.firstOrNull { it.packageName == pkg }?.sizeCells,
                        ),
                        actions = AppMenuActions(
                            onOpen = {
                                menuTarget = null
                                launchApp(app)
                            },
                            onPlace = {
                                menuTarget = null
                                placeOnCanvasAt(pkg, freeSpotNear(viewCenterWorld()))
                                drawerOpen = false
                                notice = "Ярлык добавлен на рабочий стол"
                            },
                            onRemoveFromCanvas = {
                                menuTarget = null
                                removeFromCanvas(pkg)
                            },
                            onCanvasSize = { cells ->
                                menuTarget = null
                                resizeIcon(pkg, cells)
                            },
                            onAddFavorite = {
                                menuTarget = null
                                addToFavorites(pkg)
                                notice = "Добавлено в Избранное"
                            },
                            onRemoveFavorite = {
                                menuTarget = null
                                removeFromFavorites(pkg)
                            },
                            onPinDock = {
                                menuTarget = null
                                pinToDock(pkg)
                                notice = "Закреплено в Dock"
                            },
                            onMoveUp = {
                                menuTarget = null
                                if (topIndex > 0) moveEntry(favorites[topIndex].key, topIndex - 1)
                            },
                            onMoveDown = {
                                menuTarget = null
                                if (topIndex >= 0) moveEntry(favorites[topIndex].key, topIndex + 1)
                            },
                            onCreateFolder = {
                                menuTarget = null
                                folderEditor = FolderEditorState(null, "Новая папка", setOf(pkg))
                            },
                            onAddToFolder = {
                                menuTarget = null
                                folderChooserFor = pkg
                            },
                            onRemoveFromFolder = {
                                menuTarget = null
                                if (folderId != null) removeFromFolder(folderId, pkg)
                            },
                            onInfo = {
                                menuTarget = null
                                openAppInfo(app)
                            },
                            onUninstall = {
                                menuTarget = null
                                uninstall(app)
                            },
                            onShare = {
                                menuTarget = null
                                shareApk(app)
                            },
                        ),
                        onDismiss = { menuTarget = null },
                    )
                }

                folderMenu?.let { folder ->
                    FolderMenuSheet(
                        name = folder.name,
                        onOpen = {
                            folderMenu = null
                            openFolderId = folder.id
                        },
                        onEdit = {
                            folderMenu = null
                            folderEditor = FolderEditorState(folder.id, folder.name, folder.packages.toSet())
                        },
                        onDissolve = {
                            folderMenu = null
                            dissolveFolder(folder.id)
                        },
                        onRemove = {
                            folderMenu = null
                            commitFavorites(favorites.filterNot { it.key == folder.key })
                        },
                        onDismiss = { folderMenu = null },
                    )
                }

                folderChooserFor?.let { pkg ->
                    FolderChooserSheet(
                        folders = favorites.filterIsInstance<FavFolder>().map { it.id to it.name },
                        onPick = { id ->
                            folderChooserFor = null
                            addToFolder(id, pkg)
                        },
                        onDismiss = { folderChooserFor = null },
                    )
                }

                folderEditor?.let { editor ->
                    val currentPackages = (favorites.firstOrNull { it is FavFolder && it.id == editor.folderId } as? FavFolder)
                        ?.packages ?: emptyList()
                    val topLevel = favorites.filterIsInstance<FavApp>().map { it.packageName }
                    val candidates = (currentPackages + topLevel + editor.initiallySelected).distinct()
                        .mapNotNull { appByPackage[it] }
                    FolderEditorSheet(
                        state = editor,
                        candidates = candidates,
                        onConfirm = { name, selected ->
                            folderEditor = null
                            if (editor.folderId == null) createFolder(name, selected) else updateFolder(editor.folderId, name, selected)
                        },
                        onDismiss = { folderEditor = null },
                    )
                }

                DragGhost(drag, appByPackage)

                notice?.let { message ->
                    NoticePill(
                        message = message,
                        onDismiss = { notice = null },
                        modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 10.dp),
                    )
                }
            }
        }
    }
}
