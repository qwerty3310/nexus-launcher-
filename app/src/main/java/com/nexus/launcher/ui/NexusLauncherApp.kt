package com.nexus.launcher.ui

import android.app.Activity
import android.app.role.RoleManager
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
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import com.nexus.launcher.orientationFor
import com.nexus.launcher.data.AppRepository
import com.nexus.launcher.data.CanvasPlacement
import com.nexus.launcher.data.FavApp
import com.nexus.launcher.data.FavEntry
import com.nexus.launcher.data.FavFolder
import com.nexus.launcher.data.Folder
import com.nexus.launcher.data.GraphicsMode
import com.nexus.launcher.data.Layout
import com.nexus.launcher.data.LauncherApp
import com.nexus.launcher.data.LauncherSettings
import com.nexus.launcher.data.LauncherStore
import com.nexus.launcher.data.NotificationBadges
import com.nexus.launcher.data.UsageInfo
import com.nexus.launcher.data.WallpaperCache
import com.nexus.launcher.data.WidgetPlacement
import com.nexus.launcher.data.hasNotificationAccess
import com.nexus.launcher.data.hasUsageAccess
import com.nexus.launcher.data.importWallpaper
import com.nexus.launcher.data.loadLauncherApps
import com.nexus.launcher.data.loadUsage
import com.nexus.launcher.data.loadWallpaperBitmap
import com.nexus.launcher.data.addAppToFolder
import com.nexus.launcher.data.createFolder
import com.nexus.launcher.data.dissolve
import com.nexus.launcher.data.importSquarePhoto
import com.nexus.launcher.data.readBackup
import com.nexus.launcher.data.writeBackup
import com.nexus.launcher.data.leaveFolder
import com.nexus.launcher.data.mergeOnCanvas
import com.nexus.launcher.data.mergeOnFavorites
import com.nexus.launcher.data.normalized
import com.nexus.launcher.data.releaseApp
import com.nexus.launcher.data.reorderInFolder
import com.nexus.launcher.data.updateFolder
import com.nexus.launcher.data.updateFolderMeta
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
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
    var folders by remember { mutableStateOf(store.loadFolders()) }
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
    var notificationAccess by remember { mutableStateOf(hasNotificationAccess(activity)) }
    var pendingSort by remember { mutableStateOf<SortMode?>(null) }

    val camera = remember { CameraController(scope) }
    val now = rememberNow()
    val badgePackages by NotificationBadges.packages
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
    var folderMenuId by remember { mutableStateOf<String?>(null) }
    var openFolderId by remember { mutableStateOf<String?>(null) }
    var folderVisible by remember { mutableStateOf(false) }
    var folderOrigin by remember { mutableStateOf<Rect?>(null) }
    var folderCardBounds by remember { mutableStateOf(Rect.Zero) }
    var panelBounds by remember { mutableStateOf(Rect.Zero) }
    var photoFolderId by remember { mutableStateOf<String?>(null) }
    var photoVersion by remember { mutableIntStateOf(0) }
    val folderPhotos = remember { mutableStateMapOf<String, ImageBitmap>() }
    val favTileBounds = remember { mutableStateMapOf<String, Rect>() }
    val folderTileBounds = remember { mutableStateMapOf<String, Rect>() }
    var folderEditor by remember { mutableStateOf<FolderEditorState?>(null) }
    var folderChooserFor by remember { mutableStateOf<String?>(null) }
    var editSheetOpen by remember { mutableStateOf(false) }
    var editAnchor by remember { mutableStateOf(Offset.Zero) }
    var menuOpen by remember { mutableStateOf(activity.startedFromIcon) }
    var menuSection by remember { mutableStateOf(MenuSection.HOME) }
    var isDefault by remember { mutableStateOf(isDefaultLauncher(activity)) }
    var guideSeen by remember { mutableStateOf(store.isGuideSeen()) }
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
    val folderMap = remember(folders) { folders.associateBy { it.id } }

    // ---- Apps -------------------------------------------------------------------------------------

    fun installedSet(): Set<String> = apps.mapTo(HashSet()) { it.packageName }

    fun layoutNow() = Layout(favorites, placements, folders)

    /** Applies a new layout after making it consistent (see Layout.normalized) and saves what changed. */
    fun commitLayout(next: Layout) {
        val cleaned = next.normalized(if (appsLoaded) installedSet() else null)
        val removedFolders = folders.map { it.id } - cleaned.folders.map { it.id }.toSet()
        removedFolders.forEach { id ->
            store.folderPhotoFile(id).delete()
            folderPhotos.remove(id)
        }
        if (cleaned.favorites != favorites) {
            favorites = cleaned.favorites
            store.saveFavorites(cleaned.favorites)
        }
        if (cleaned.placements != placements) {
            placements = cleaned.placements
            store.savePlacements(cleaned.placements)
        }
        if (cleaned.folders != folders) {
            folders = cleaned.folders
            store.saveFolders(cleaned.folders)
        }
    }

    fun commitFavorites(next: List<FavEntry>) = commitLayout(layoutNow().copy(favorites = next))

    fun commitPlacements(next: List<CanvasPlacement>) = commitLayout(layoutNow().copy(placements = next))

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
        commitLayout(Layout(next, placements, folders))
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
        folderVisible = false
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

    // ---- Favorites / Dock ---------------------------------------------------------------------------

    fun removeTopApp(list: List<FavEntry>, pkg: String): List<FavEntry> =
        list.filterNot { it is FavApp && it.packageName == pkg }

    fun inFavorites(pkg: String): Boolean = favorites.any { it is FavApp && it.packageName == pkg }

    fun pinToDock(pkg: String, index: Int? = null) {
        val without = removeTopApp(favorites, pkg)
        val target = (index ?: if (without.size < DOCK_SIZE) without.size else DOCK_SIZE - 1).coerceIn(0, without.size)
        commitFavorites(without.toMutableList().apply { add(target, FavApp(pkg)) })
    }

    fun addToFavorites(pkg: String) {
        if (!inFavorites(pkg)) commitFavorites(favorites + FavApp(pkg))
    }

    fun removeFromFavorites(pkg: String) = commitFavorites(removeTopApp(favorites, pkg))

    fun moveEntry(key: String, index: Int) {
        val entry = favorites.firstOrNull { it.key == key } ?: return
        val without = favorites.filterNot { it.key == key }
        commitFavorites(without.toMutableList().apply { add(index.coerceIn(0, size), entry) })
    }

    fun newFolderId(): String = UUID.randomUUID().toString().take(8)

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
        val size = placements.firstOrNull { it.key == "a:$pkg" }?.sizeCells ?: ICON_CELLS
        // An app on the desktop is never also inside a folder; the moved icon goes last, so it is drawn on top.
        val base = layoutNow().leaveFolder(pkg)
        commitLayout(base.copy(placements = base.placements.filterNot { it.key == "a:$pkg" } + CanvasPlacement(pkg, world.x, world.y, size)))
    }

    fun placeFolderOnCanvasAt(folderId: String, world: Offset) {
        val size = placements.firstOrNull { it.folderId == folderId }?.sizeCells ?: ICON_CELLS
        commitPlacements(placements.filterNot { it.folderId == folderId } + CanvasPlacement("", world.x, world.y, size, folderId))
    }

    fun resizeIcon(key: String, cells: Int) {
        val current = placements.firstOrNull { it.key == key } ?: return
        if (current.sizeCells == cells) return
        val center = Offset(current.x, current.y)
        val target = if (settings.gridSnap) snapBlock(center, cells) else center
        commitPlacements(
            placements.map { if (it.key == key) it.copy(x = target.x, y = target.y, sizeCells = cells) else it },
        )
    }

    // Where the dragged icon is drawn: slightly above the finger, so that is also where it lands.
    fun dropAnchor(p: Offset): Offset = Offset(p.x, p.y - 22.4f * density)

    fun removeFromCanvas(pkg: String) = commitPlacements(placements.filterNot { it.key == "a:$pkg" })

    fun removeFolderFromCanvas(id: String) = commitPlacements(placements.filterNot { it.folderId == id })

    // Cells that are already used. Only automatic placement avoids them; icons you drop yourself may overlap.
    fun occupiedCells(ignoreKey: String?): Set<Cell> {
        val cells = HashSet<Cell>()
        placements.forEach {
            if (it.key != ignoreKey) cells.addAll(blockCells(blockOrigin(Offset(it.x, it.y), it.sizeCells), it.sizeCells))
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

    // ---- Folders ------------------------------------------------------------------------------------

    /** Desktop spots next to a folder, used when its apps are released onto the desktop. */
    fun releaseSpots(folder: CanvasPlacement, pkgs: List<String>): List<CanvasPlacement> {
        val taken = occupiedCells(null).toMutableSet()
        return pkgs.map { pkg ->
            val spot = nearestFreeSpot(Offset(folder.x, folder.y), ICON_CELLS, taken)
            taken.addAll(blockCells(blockOrigin(spot, ICON_CELLS), ICON_CELLS))
            CanvasPlacement(pkg, spot.x, spot.y, ICON_CELLS)
        }
    }

    fun createFolderFrom(state: FolderEditorState, name: String, pkgs: List<String>) {
        commitLayout(layoutNow().createFolder(newFolderId(), name.ifBlank { "Папка" }, pkgs, state.canvas, state.favoriteIndex))
    }

    fun updateFolderFrom(id: String, name: String, pkgs: List<String>) {
        val onCanvas = placements.firstOrNull { it.folderId == id }
        val removed = folders.firstOrNull { it.id == id }?.packages?.filter { it !in pkgs } ?: emptyList()
        val released = if (onCanvas != null) releaseSpots(onCanvas, removed) else emptyList()
        commitLayout(layoutNow().updateFolder(id, name.ifBlank { "Папка" }, pkgs, released))
    }

    fun addToFolder(folderId: String, pkg: String) = commitLayout(layoutNow().addAppToFolder(folderId, pkg))

    fun removeFromFolder(folderId: String, pkg: String) {
        val onCanvas = placements.firstOrNull { it.folderId == folderId }
        val canvas = if (onCanvas != null) releaseSpots(onCanvas, listOf(pkg)).firstOrNull() else null
        commitLayout(layoutNow().releaseApp(folderId, pkg, canvas))
    }

    fun dissolveFolder(id: String) {
        val folder = folders.firstOrNull { it.id == id } ?: return
        val onCanvas = placements.firstOrNull { it.folderId == id }
        val apps = if (onCanvas != null) releaseSpots(onCanvas, folder.packages) else emptyList()
        commitLayout(layoutNow().dissolve(id, apps))
    }

    fun openFolder(id: String, origin: Rect?) {
        openFolderId = id
        folderOrigin = origin
        folderVisible = true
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

    fun limitsOf(widget: WidgetPlacement): List<Float> {
        if (widget.kind.isNotEmpty()) return listOf(2 * CELL_X, 60 * CELL_X, 2 * CELL_Y, 60 * CELL_Y)
        val info = runCatching { widgetManager.getAppWidgetInfo(widget.appWidgetId) }.getOrNull()
            ?: return listOf(widget.widthDp, widget.widthDp, widget.heightDp, widget.heightDp)
        return widgetLimits(info, density, widget.widthDp to widget.heightDp)
    }

    fun snapWidget(id: Int) {
        if (!settings.gridSnap) return
        val current = widgets.firstOrNull { it.appWidgetId == id } ?: return
        val limits = limitsOf(current)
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
        val limits = limitsOf(current)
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

    fun placeNewWidget(id: Int, kind: String, w: Float, h: Float) {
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
        commitWidgets(widgets + WidgetPlacement(id, spot.x, spot.y, w, h, kind))
        if (kind.isEmpty()) pushWidgetOptions(widgetManager, id, w, h)
        selectedWidgetId = id
        notice = "Виджет добавлен. Перетащите его, измените размер или нажмите ✓"
    }

    fun addBuiltinWidget(kind: BuiltinKind) {
        widgetPickerOpen = false
        // Built-in widgets use negative ids, so they never clash with ids handed out by Android.
        val id = min(-1000, widgets.minOfOrNull { it.appWidgetId } ?: -1000) - 1
        var w = kind.width
        var h = kind.height
        if (settings.gridSnap) {
            w = snapDim(w, CELL_X, 2 * CELL_X, 60 * CELL_X)
            h = snapDim(h, CELL_Y, 2 * CELL_Y, 60 * CELL_Y)
        }
        placeNewWidget(id, kind.id, w, h)
    }

    fun openBuiltin(widget: WidgetPlacement) {
        val intent = if (widget.kind == BuiltinKind.CALENDAR.id) {
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_CALENDAR)
        } else {
            Intent(android.provider.AlarmClock.ACTION_SHOW_ALARMS)
        }
        runCatching { activity.startActivity(intent) }.onFailure { notice = "Не нашёл подходящее приложение" }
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
        placeNewWidget(id, "", w, h)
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

    fun openNotificationSettings() {
        runCatching { activity.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
            .onFailure { notice = "Не удалось открыть настройки уведомлений" }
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
                    notificationAccess = hasNotificationAccess(activity)
                    isDefault = isDefaultLauncher(activity)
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

    // The NEXUS icon opens the menu, the Home button opens the desktop.
    LaunchedEffect(activity.menuSignal) {
        if (activity.menuSignal > 0) {
            menuSection = MenuSection.HOME
            menuOpen = true
        }
    }

    LaunchedEffect(settings.allowRotation) {
        activity.requestedOrientation = orientationFor(settings.allowRotation)
    }

    val roleLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        isDefault = isDefaultLauncher(activity)
    }

    fun makeDefault() {
        try {
            val roles = activity.getSystemService(RoleManager::class.java)
            if (roles != null && roles.isRoleAvailable(RoleManager.ROLE_HOME) && !roles.isRoleHeld(RoleManager.ROLE_HOME)) {
                roleLauncher.launch(roles.createRequestRoleIntent(RoleManager.ROLE_HOME))
            } else {
                activity.startActivity(Intent(Settings.ACTION_HOME_SETTINGS))
            }
        } catch (_: Exception) {
            runCatching { activity.startActivity(Intent(Settings.ACTION_HOME_SETTINGS)) }
                .onFailure { notice = "Не удалось открыть настройки основного лаунчера" }
        }
    }

    fun openOwnAppInfo() {
        runCatching {
            activity.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${activity.packageName}")))
        }.onFailure { notice = "Не удалось открыть сведения о приложении" }
    }

    fun openUrl(url: String) {
        runCatching { activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
            .onFailure { notice = "Не нашёл приложение для открытия ссылки" }
    }

    /** After a backup was restored: read everything back from storage. */
    fun reloadFromStore() {
        favorites = store.loadFavorites()
        folders = store.loadFolders()
        placements = store.loadPlacements()
        widgets = store.loadWidgets()
        settings = store.loadSettings()
        folderPhotos.clear()
        photoVersion += 1
        wallpaperVersion += 1
        store.saveWallpaperVersion(wallpaperVersion)
        commitLayout(layoutNow())
    }

    val backupExporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri: Uri? ->
        if (uri != null) {
            store.saveWidgets(widgets)
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    try {
                        activity.contentResolver.openOutputStream(uri)?.use { writeBackup(store, it) } != null
                    } catch (_: Exception) {
                        false
                    }
                }
                notice = if (ok) "Копия сохранена" else "Не удалось сохранить копию"
            }
        }
    }

    val backupImporter = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    try {
                        activity.contentResolver.openInputStream(uri)?.use { readBackup(store, it) } ?: false
                    } catch (_: Exception) {
                        false
                    }
                }
                if (ok) {
                    reloadFromStore()
                    notice = "Копия восстановлена"
                } else {
                    notice = "Не удалось прочитать копию"
                }
            }
        }
    }

    val packageInfo = remember { runCatching { activity.packageManager.getPackageInfo(activity.packageName, 0) }.getOrNull() }
    val versionName = packageInfo?.versionName ?: "?"
    val versionCode = packageInfo?.longVersionCode ?: 0L

    fun buildReport(): String = buildString {
        fun yn(value: Boolean) = if (value) "да" else "нет"
        appendLine("NEXUS Launcher $versionName ($versionCode)")
        appendLine("Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        appendLine("Устройство: ${Build.MANUFACTURER} ${Build.MODEL}")
        appendLine("Основной лаунчер: ${yn(isDefault)}")
        appendLine("Доступ к уведомлениям: ${yn(notificationAccess)}; к статистике: ${yn(usageAccess)}")
        appendLine("Эффекты: ${settings.graphicsMode}; сетка: ${yn(settings.gridSnap)}; поворот: ${yn(settings.allowRotation)}")
        append("Приложений: ${apps.size}; папок: ${folders.size}; ярлыков на столе: ${placements.size}; виджетов: ${widgets.size}")
    }

    fun shareReport() {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "NEXUS Launcher: сообщение о проблеме")
            putExtra(Intent.EXTRA_TEXT, buildReport())
        }
        runCatching { activity.startActivity(Intent.createChooser(send, "Отправить")) }
            .onFailure { notice = "Не удалось открыть отправку" }
    }

    fun copyReport() {
        val clipboard = activity.getSystemService(android.content.ClipboardManager::class.java)
        clipboard?.setPrimaryClip(ClipData.newPlainText("NEXUS", buildReport()))
        notice = "Скопировано"
    }

    LaunchedEffect(activity.homeSignal) {
        if (activity.homeSignal > 0) {
            drawerOpen = false
            menuTarget = null
            folderMenuId = null
            folderVisible = false
            openFolderId = null
            folderEditor = null
            folderChooserFor = null
            editSheetOpen = false
            menuOpen = false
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

    fun draggedKey(payload: DragPayload): String = when (payload) {
        is DragApp -> "a:${payload.app.packageName}"
        is DragFolder -> "f:${payload.folder.id}"
    }

    /** A desktop shortcut whose centre is within one cell of the dragged one: dropping merges them. */
    fun canvasMergeTarget(world: Offset, payload: DragPayload): CanvasPlacement? {
        if (payload !is DragApp) return null
        val own = draggedKey(payload)
        return placements.filter { it.key != own }
            .minByOrNull { (it.x - world.x) * (it.x - world.x) + (it.y - world.y) * (it.y - world.y) }
            ?.takeIf { abs(it.x - world.x) <= CELL_X && abs(it.y - world.y) <= CELL_Y }
    }

    /** A Dock slot with something in it whose centre the finger is on: dropping merges into a folder. */
    fun dockMergeEntry(slot: Int, p: Offset, payload: DragPayload): FavEntry? {
        if (payload !is DragApp) return null
        val rect = dockSlotBounds[slot] ?: return null
        val entry = favorites.getOrNull(slot) ?: return null
        val c = rect.center
        val centred = abs(p.x - c.x) <= rect.width * 0.27f && abs(p.y - c.y) <= rect.height * 0.35f
        val ok = entry is FavFolder || (entry is FavApp && entry.packageName != payload.app.packageName)
        return if (centred && ok) entry else null
    }

    /** The Favorites tile under the finger while dragging inside the Favorites list. */
    fun favHoverAt(p: Offset, payload: DragPayload?): HoverTarget? {
        if (!drawerOpen || payload == null) return null
        // Tiles of the Favorites list react to drags that start in the list itself and to apps dragged out of an
        // open folder (outside the folder window).
        val selfKey: String = when (payload) {
            is DragApp -> when (payload.source) {
                DragSource.PANEL_FAVORITES -> "a:${payload.app.packageName}"
                DragSource.FOLDER -> if (folderCardBounds.contains(p)) return null else ""
                else -> return null
            }
            is DragFolder -> if (payload.source == DragSource.PANEL_FAVORITES) "f:${payload.folder.id}" else return null
        }
        for ((key, rect) in favTileBounds) {
            if (key == selfKey || !rect.contains(p)) continue
            val c = rect.center
            val centred = abs(p.x - c.x) <= rect.width * 0.26f && abs(p.y - c.y) <= rect.height * 0.26f
            val target = favorites.firstOrNull { it.key == key }
            val canMerge = payload is DragApp &&
                (target is FavFolder || (target is FavApp && target.packageName != payload.app.packageName))
            return HoverTarget(key, centred && canMerge)
        }
        return null
    }

    /** The app tile under the finger while dragging inside the open folder. */
    fun folderHoverAt(p: Offset, payload: DragPayload?): String? {
        if (payload !is DragApp || payload.source != DragSource.FOLDER || openFolderId == null) return null
        if (!folderCardBounds.contains(p)) return null
        for ((pkg, rect) in folderTileBounds) {
            if (pkg != payload.app.packageName && rect.contains(p)) return pkg
        }
        return null
    }

    /** The app leaves its folder and becomes a normal Favorites entry (before [beforeKey], or at the end). */
    fun returnToFavorites(pkg: String, beforeKey: String?) {
        val base = layoutNow().leaveFolder(pkg)
        val without = base.favorites.filterNot { it is FavApp && it.packageName == pkg }
        val found = if (beforeKey != null) without.indexOfFirst { it.key == beforeKey } else -1
        val at = if (found >= 0) found else without.size
        commitLayout(base.copy(favorites = without.toMutableList().apply { add(at, FavApp(pkg)) }))
    }

    fun handleDrop(payload: DragPayload, p: Offset) {
        val trash = overTrash(p) && payload.canTrash()

        // Inside the Favorites list: merge into a folder (centre) or reorder.
        val hover = favHoverAt(p, payload)
        if (hover != null && !trash) {
            if (hover.merge && payload is DragApp) {
                val consume = payload.source == DragSource.PANEL_FAVORITES
                commitLayout(layoutNow().mergeOnFavorites(hover.key, payload.app.packageName, newFolderId(), "Папка", consume))
            } else if (payload is DragApp && payload.source == DragSource.FOLDER) {
                returnToFavorites(payload.app.packageName, hover.key)
            } else {
                val index = favorites.indexOfFirst { it.key == hover.key }
                if (index >= 0) moveEntry(draggedKey(payload), index)
            }
            return
        }

        // An app dragged out of a folder and dropped on the Favorites panel (not on a tile) goes to the end of the list.
        if (payload is DragApp && payload.source == DragSource.FOLDER && drawerOpen && !trash &&
            panelBounds.contains(p) && !folderCardBounds.contains(p)
        ) {
            returnToFavorites(payload.app.packageName, null)
            return
        }

        // Inside the open folder: reorder, otherwise nothing happens.
        if (payload is DragApp && payload.source == DragSource.FOLDER && openFolderId != null && folderCardBounds.contains(p) && !trash) {
            val target = folderHoverAt(p, payload)
            val folderId = payload.folderId
            if (target != null && folderId != null) {
                val index = folders.firstOrNull { it.id == folderId }?.packages?.indexOf(target) ?: -1
                if (index >= 0) commitLayout(layoutNow().reorderInFolder(folderId, payload.app.packageName, index))
            }
            return
        }

        val slot = dockSlotAt(p)
        when (payload) {
            is DragApp -> {
                val pkg = payload.app.packageName
                when {
                    trash -> when (payload.source) {
                        DragSource.CANVAS -> removeFromCanvas(pkg)
                        DragSource.DOCK, DragSource.PANEL_FAVORITES -> removeFromFavorites(pkg)
                        DragSource.FOLDER -> commitLayout(layoutNow().leaveFolder(pkg))
                        DragSource.PANEL_ALL -> Unit
                    }

                    slot != null -> {
                        val mergeEntry = dockMergeEntry(slot, p, payload)
                        if (mergeEntry != null) {
                            val consume = payload.source == DragSource.DOCK || payload.source == DragSource.PANEL_FAVORITES
                            commitLayout(layoutNow().mergeOnFavorites(mergeEntry.key, pkg, newFolderId(), "Папка", consume))
                        } else {
                            var layout = layoutNow()
                            if (payload.source == DragSource.CANVAS) layout = layout.copy(placements = layout.placements.filterNot { it.key == "a:$pkg" })
                            if (payload.source == DragSource.FOLDER) layout = layout.leaveFolder(pkg)
                            commitLayout(layout)
                            pinToDock(pkg, slot)
                        }
                    }

                    else -> {
                        val world = rootToWorld(dropAnchor(p))
                        val target = canvasMergeTarget(world, payload)
                        if (target != null) {
                            commitLayout(layoutNow().mergeOnCanvas(target.key, pkg, newFolderId(), "Папка"))
                        } else {
                            val cells = placements.firstOrNull { it.key == "a:$pkg" }?.sizeCells ?: ICON_CELLS
                            placeOnCanvasAt(pkg, if (settings.gridSnap) snapBlock(world, cells) else world)
                        }
                    }
                }
            }

            is DragFolder -> {
                val id = payload.folder.id
                when {
                    trash -> when (payload.source) {
                        DragSource.CANVAS -> removeFolderFromCanvas(id)
                        DragSource.DOCK, DragSource.PANEL_FAVORITES -> commitFavorites(favorites.filterNot { it.key == "f:$id" })
                        else -> Unit
                    }

                    slot != null -> {
                        if (payload.source == DragSource.CANVAS) removeFolderFromCanvas(id)
                        val without = favorites.filterNot { it.key == "f:$id" }
                        commitFavorites(without.toMutableList().apply { add(slot.coerceIn(0, size), FavFolder(id)) })
                    }

                    else -> {
                        val world = rootToWorld(dropAnchor(p))
                        val cells = placements.firstOrNull { it.folderId == id }?.sizeCells ?: ICON_CELLS
                        placeFolderOnCanvasAt(id, if (settings.gridSnap) snapBlock(world, cells) else world)
                    }
                }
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

    val allAppsDrag by remember {
        derivedStateOf { drag.payload.let { it is DragApp && it.source == DragSource.PANEL_ALL } }
    }
    val offTile by remember {
        derivedStateOf {
            val payload = drag.payload
            val fromFavorites = (payload is DragApp && payload.source == DragSource.PANEL_FAVORITES) ||
                (payload is DragFolder && payload.source == DragSource.PANEL_FAVORITES)
            fromFavorites && favHoverAt(drag.pointer, payload) == null
        }
    }
    var offTileDwell by remember { mutableStateOf(false) }
    LaunchedEffect(offTile) {
        if (offTile) {
            delay(280)
            offTileDwell = true
        } else {
            offTileDwell = false
        }
    }
    val panelFade by animateFloatAsState(
        targetValue = if (allAppsDrag) 0f else if (offTileDwell) 0.12f else 1f,
        animationSpec = glassSpec(glassParams.animScale, 180),
        label = "panelFade",
    )
    val outsideFolder by remember {
        derivedStateOf {
            val payload = drag.payload
            payload is DragApp && payload.source == DragSource.FOLDER && !folderCardBounds.contains(drag.pointer)
        }
    }
    var outsideFolderDwell by remember { mutableStateOf(false) }
    LaunchedEffect(outsideFolder) {
        if (outsideFolder) {
            delay(150)
            outsideFolderDwell = true
        } else {
            outsideFolderDwell = false
        }
    }
    val folderFade by animateFloatAsState(
        targetValue = if (outsideFolderDwell) 0.1f else 1f,
        animationSpec = glassSpec(glassParams.animScale, 160),
        label = "folderFade",
    )
    val highlightSlot by remember { derivedStateOf { if (drag.payload != null) dockSlotAt(drag.pointer) else null } }
    val highlightMerge by remember {
        derivedStateOf {
            val slot = dockSlotAt(drag.pointer)
            val payload = drag.payload
            slot != null && payload != null && dockMergeEntry(slot, drag.pointer, payload) != null
        }
    }
    val trashActive by remember { derivedStateOf { drag.payload != null && overTrash(drag.pointer) } }
    val favHover by remember { derivedStateOf { favHoverAt(drag.pointer, drag.payload) } }
    val folderHover by remember { derivedStateOf { folderHoverAt(drag.pointer, drag.payload) } }
    val dockEntries = favorites.take(DOCK_SIZE)
    val dropCell = remember {
        derivedStateOf {
            val payload = drag.payload
            val pointer = drag.pointer
            when {
                payload == null -> null
                dockSlotAt(pointer) != null || overTrash(pointer) -> null
                favHoverAt(pointer, payload) != null -> null
                folderHoverAt(pointer, payload) != null -> null
                payload is DragApp && payload.source == DragSource.FOLDER && folderCardBounds.contains(pointer) -> null
                else -> {
                    val world = rootToWorld(dropAnchor(pointer))
                    val mergeWith = canvasMergeTarget(world, payload)
                    if (mergeWith != null) {
                        DropTarget(Offset(mergeWith.x, mergeWith.y), mergeWith.sizeCells, true)
                    } else if (!latestSettings.gridSnap) {
                        null
                    } else {
                        val cells = when (payload) {
                            is DragApp -> placements.firstOrNull { it.key == "a:${payload.app.packageName}" }?.sizeCells
                            is DragFolder -> placements.firstOrNull { it.folderId == payload.folder.id }?.sizeCells
                        } ?: ICON_CELLS
                        DropTarget(snapBlock(world, cells), cells)
                    }
                }
            }
        }
    }

    val hiddenCanvasKey = when (val payload = drag.payload) {
        is DragApp -> if (payload.source == DragSource.CANVAS) "a:${payload.app.packageName}" else null
        is DragFolder -> if (payload.source == DragSource.CANVAS) "f:${payload.folder.id}" else null
        null -> null
    }
    val hiddenDockKey = when (val payload = drag.payload) {
        is DragApp -> if (payload.source == DragSource.DOCK) "a:${payload.app.packageName}" else null
        is DragFolder -> if (payload.source == DragSource.DOCK) "f:${payload.folder.id}" else null
        null -> null
    }

    // Folder photos are decoded once and kept in memory.
    LaunchedEffect(folders.map { it.id to it.hasPhoto }, photoVersion) {
        val wanted = folders.filter { it.hasPhoto }.map { it.id }.toSet()
        folderPhotos.keys.filter { it !in wanted }.forEach { folderPhotos.remove(it) }
        for (id in wanted) {
            if (id !in folderPhotos) {
                val bitmap = withContext(Dispatchers.IO) { loadWallpaperBitmap(store.folderPhotoFile(id)) }
                if (bitmap != null) folderPhotos[id] = bitmap
            }
        }
    }

    val folderPhotoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        val id = photoFolderId
        photoFolderId = null
        if (uri != null && id != null) {
            scope.launch {
                val ok = withContext(Dispatchers.IO) { importSquarePhoto(activity, uri, store.folderPhotoFile(id)) }
                if (ok) {
                    folderPhotos.remove(id)
                    commitLayout(layoutNow().updateFolderMeta(id) { it.copy(hasPhoto = true) })
                    photoVersion += 1
                    notice = "Фотография папки обновлена"
                } else {
                    notice = "Не удалось загрузить картинку"
                }
            }
        }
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
            LocalBadges provides BadgeState(badgePackages, settings.badgeStyle),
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
                            folders = folderMap,
                            folderPhotos = folderPhotos,
                            hiddenKey = hiddenCanvasKey,
                            selectedWidgetId = selectedWidgetId,
                            onSelectWidget = { selectWidget(it) },
                            onWidgetMove = { id, dx, dy -> moveWidget(id, dx, dy) },
                            onWidgetResize = { id, dw, dh -> resizeWidget(id, dw, dh) },
                            onWidgetRemove = { removeWidget(it) },
                            onWidgetGestureEnd = { snapWidget(it) },
                            now = now,
                            onBuiltinTap = { openBuiltin(it) },
                            dropHighlight = dropCell,
                            gridVisible = drag.payload != null || selectedWidgetId != null,
                            onItemTap = { placement, rect ->
                                val folderId = placement.folderId
                                if (folderId != null) openFolder(folderId, rect) else appByPackage[placement.packageName]?.let { launchApp(it) }
                            },
                            onItemMenu = { placement ->
                                val folderId = placement.folderId
                                if (folderId != null) folderMenuId = folderId else menuTarget = appByPackage[placement.packageName]
                            },
                            onItemDragStart = { placement, p ->
                                val folder = placement.folderId?.let { folderMap[it] }
                                val app = appByPackage[placement.packageName]
                                if (folder != null) dragStart(DragFolder(folder, DragSource.CANVAS), p)
                                else if (app != null) dragStart(DragApp(app, DragSource.CANVAS), p)
                            },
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
                    folders = folderMap,
                    photos = folderPhotos,
                    highlightSlot = highlightSlot,
                    highlightMerge = highlightMerge,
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
                    onOpenFolder = { folder, rect -> openFolder(folder.id, rect) },
                    onMenuApp = { menuTarget = it },
                    onMenuFolder = { folderMenuId = it.id },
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
                    onOpenFolder = { folder, rect -> openFolder(folder.id, rect) },
                    onAppMenu = { menuTarget = it },
                    onFolderMenu = { folderMenuId = it.id },
                    folders = folderMap,
                    photos = folderPhotos,
                    hover = favHover,
                    onTileBounds = { key, rect -> if (rect == null) favTileBounds.remove(key) else favTileBounds[key] = rect },
                    onPanelBounds = { panelBounds = it },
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

                val popupFolder = openFolderId?.let { folderMap[it] }
                if (popupFolder != null) {
                    FolderPopup(
                        folder = popupFolder,
                        apps = popupFolder.packages.mapNotNull { appByPackage[it] },
                        visible = folderVisible,
                        origin = folderOrigin,
                        fade = folderFade,
                        dragPayload = drag.payload,
                        hoverPackage = folderHover,
                        onRequestClose = { folderVisible = false },
                        onClosed = { openFolderId = null },
                        onLaunch = { launchApp(it) },
                        onAppMenu = { menuTarget = it },
                        onEdit = {
                            folderEditor = FolderEditorState(popupFolder.id, popupFolder.name, popupFolder.packages.toSet())
                        },
                        onCardBounds = { folderCardBounds = it },
                        onTileBounds = { pkg, rect -> if (rect == null) folderTileBounds.remove(pkg) else folderTileBounds[pkg] = rect },
                        onDragStart = { payload, p -> dragStart(payload, p) },
                        onDrag = { dragMove(it) },
                        onDragEnd = { dragEnd(it) },
                        onDragCancel = { dragCancel() },
                    )
                } else if (openFolderId != null) {
                    // the folder disappeared (dissolved) while it was open
                    LaunchedEffect(openFolderId) { openFolderId = null }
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
                            menuSection = MenuSection.SETTINGS
                            menuOpen = true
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
                        now = now,
                        onPick = { addWidget(it) },
                        onPickBuiltin = { addBuiltinWidget(it) },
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

                menuTarget?.let { app ->
                    val pkg = app.packageName
                    val topIndex = favorites.indexOfFirst { it is FavApp && it.packageName == pkg }
                    val folderId = folders.firstOrNull { pkg in it.packages }?.id
                    AppActionsSheet(
                        state = AppMenuState(
                            app = app,
                            inFavorites = topIndex >= 0,
                            folderId = folderId,
                            onCanvas = placements.any { it.key == "a:$pkg" },
                            dockIndex = if (topIndex in 0 until DOCK_SIZE) topIndex else -1,
                            hasFolders = folders.isNotEmpty(),
                            favoritesCount = favorites.size,
                            favoriteIndex = topIndex,
                            canvasSize = placements.firstOrNull { it.key == "a:$pkg" }?.sizeCells,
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
                                resizeIcon("a:$pkg", cells)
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
                                // The folder appears where this shortcut is: on the desktop or in Favorites.
                                val onDesktop = placements.firstOrNull { it.key == "a:$pkg" }
                                folderEditor = FolderEditorState(
                                    folderId = null,
                                    initialName = "Папка",
                                    initiallySelected = setOf(pkg),
                                    canvas = onDesktop,
                                    favoriteIndex = if (onDesktop == null) (if (topIndex >= 0) topIndex else favorites.size) else null,
                                )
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

                folderMenuId?.let { id ->
                    val folder = folderMap[id]
                    if (folder != null) {
                        val onDesktop = placements.firstOrNull { it.folderId == id }
                        FolderActionsSheet(
                            state = FolderMenuState(folder, onDesktop?.sizeCells, favorites.any { it is FavFolder && it.id == id }),
                            actions = FolderMenuActions(
                                onOpen = {
                                    folderMenuId = null
                                    openFolder(id, null)
                                },
                                onEdit = {
                                    folderMenuId = null
                                    folderEditor = FolderEditorState(id, folder.name, folder.packages.toSet())
                                },
                                onCanvasSize = { cells ->
                                    folderMenuId = null
                                    resizeIcon("f:$id", cells)
                                },
                                onPaged = { paged -> commitLayout(layoutNow().updateFolderMeta(id) { it.copy(paged = paged) }) },
                                onPickPhoto = {
                                    folderMenuId = null
                                    photoFolderId = id
                                    folderPhotoPicker.launch("image/*")
                                },
                                onRemovePhoto = {
                                    folderMenuId = null
                                    store.folderPhotoFile(id).delete()
                                    folderPhotos.remove(id)
                                    commitLayout(layoutNow().updateFolderMeta(id) { it.copy(hasPhoto = false) })
                                },
                                onPlaceOnCanvas = {
                                    folderMenuId = null
                                    placeFolderOnCanvasAt(id, freeSpotNear(viewCenterWorld()))
                                    drawerOpen = false
                                    notice = "Папка добавлена на рабочий стол"
                                },
                                onRemoveFromCanvas = {
                                    folderMenuId = null
                                    removeFolderFromCanvas(id)
                                },
                                onAddToFavorites = {
                                    folderMenuId = null
                                    commitFavorites(favorites + FavFolder(id))
                                    notice = "Папка добавлена в Избранное"
                                },
                                onRemoveFromFavorites = {
                                    folderMenuId = null
                                    commitFavorites(favorites.filterNot { it is FavFolder && it.id == id })
                                },
                                onDissolve = {
                                    folderMenuId = null
                                    dissolveFolder(id)
                                },
                            ),
                            onDismiss = { folderMenuId = null },
                        )
                    }
                }

                folderChooserFor?.let { pkg ->
                    FolderChooserSheet(
                        folders = folders.map { it.id to it.name },
                        onPick = { id ->
                            folderChooserFor = null
                            addToFolder(id, pkg)
                        },
                        onDismiss = { folderChooserFor = null },
                    )
                }

                folderEditor?.let { editor ->
                    FolderEditorSheet(
                        state = editor,
                        candidates = apps,
                        onConfirm = { name, selected ->
                            folderEditor = null
                            val id = editor.folderId
                            if (id == null) createFolderFrom(editor, name, selected) else updateFolderFrom(id, name, selected)
                        },
                        onDismiss = { folderEditor = null },
                    )
                }

                AnimatedVisibility(
                    visible = menuOpen,
                    enter = fadeIn(tween(220)),
                    exit = fadeOut(tween(160)),
                ) {
                    MainMenu(
                        env = MenuEnv(
                            settings = settings,
                            onSettingsChange = {
                                settings = it
                                store.saveSettings(it)
                            },
                            isDefault = isDefault,
                            onMakeDefault = { makeDefault() },
                            notificationAccess = notificationAccess,
                            usageAccess = usageAccess,
                            onOpenNotificationSettings = { openNotificationSettings() },
                            onOpenUsageSettings = { openUsageSettings() },
                            onOpenAppInfo = { openOwnAppInfo() },
                            hasWallpaper = wallpaper != null,
                            onPickWallpaper = { wallpaperPicker.launch("image/*") },
                            onResetWallpaper = {
                                store.wallpaperFile().delete()
                                wallpaperVersion += 1
                                store.saveWallpaperVersion(wallpaperVersion)
                            },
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
                            onExportBackup = { backupExporter.launch("nexus-backup.zip") },
                            onImportBackup = { backupImporter.launch(arrayOf("application/zip", "application/octet-stream", "*/*")) },
                            onOpenDrawer = {
                                drawerMode = DrawerMode.FAVORITES
                                drawerOpen = true
                            },
                            guideSeen = guideSeen,
                            onGuideOpened = {
                                guideSeen = true
                                store.setGuideSeen(true)
                            },
                            versionName = versionName,
                            versionCode = versionCode,
                            report = if (menuOpen) buildReport() else "",
                            onShareReport = { shareReport() },
                            onCopyReport = { copyReport() },
                            onOpenUrl = { openUrl(it) },
                        ),
                        section = menuSection,
                        onSection = { menuSection = it },
                        onClose = { menuOpen = false },
                    )
                }

                DragGhost(drag, appByPackage, folderPhotos)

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

/** True when NEXUS is the phone's current default Home app. */
private fun isDefaultLauncher(context: Context): Boolean {
    val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
    val resolved = context.packageManager.resolveActivity(intent, android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)
    return resolved?.activityInfo?.packageName == context.packageName
}
