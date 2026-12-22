package com.nexus.launcher.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nexus.launcher.data.FavApp
import com.nexus.launcher.data.FavEntry
import com.nexus.launcher.data.FavFolder
import com.nexus.launcher.data.Folder
import com.nexus.launcher.data.LauncherApp
import com.nexus.launcher.data.UsageInfo
import kotlinx.coroutines.launch
import java.util.Locale

internal enum class SortMode(val title: String, val needsUsage: Boolean = false) {
    NAME("По имени"),
    APK_SIZE("По размеру APK"),
    INSTALL_DATE("По дате установки"),
    UPDATE_DATE("По дате обновления"),
    LAST_USED("По последнему запуску", true),
    FREQUENCY("По частоте использования", true),
}

@Composable
internal fun AppDrawer(
    visible: Boolean,
    fade: Float,
    mode: DrawerMode,
    favorites: List<FavEntry>,
    appsByPkg: Map<String, LauncherApp>,
    allApps: List<LauncherApp>,
    searchText: String,
    onSearchChange: (String) -> Unit,
    sortMode: SortMode,
    onSortModeChange: (SortMode) -> Unit,
    descending: Boolean,
    onDescendingChange: (Boolean) -> Unit,
    usage: Map<String, UsageInfo>,
    usageAccess: Boolean,
    usageHint: Boolean,
    onUsageSettings: () -> Unit,
    onDismissUsageHint: () -> Unit,
    onClose: () -> Unit,
    onModeChange: (DrawerMode) -> Unit,
    onLaunch: (LauncherApp) -> Unit,
    onOpenFolder: (Folder, Rect) -> Unit,
    onAppMenu: (LauncherApp) -> Unit,
    onFolderMenu: (Folder) -> Unit,
    folders: Map<String, Folder>,
    photos: Map<String, ImageBitmap>,
    hover: HoverTarget?,
    onTileBounds: (String, Rect?) -> Unit,
    onPanelBounds: (Rect) -> Unit,
    dragPayload: DragPayload?,
    onDragStart: (DragPayload, Offset) -> Unit,
    onDrag: (Offset) -> Unit,
    onDragEnd: (Offset) -> Unit,
    onDragCancel: () -> Unit,
) {
    val glass = LocalGlass.current
    val badges = LocalBadges.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val progress by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = glassSpec(glass.animScale, 300),
        label = "drawer",
    )
    val pull = remember { Animatable(0f) }
    val favState = rememberLazyGridState()
    val allState = rememberLazyGridState()
    var showSortOptions by remember { mutableStateOf(false) }
    LaunchedEffect(visible) { if (visible) pull.snapTo(0f) }
    if (!visible && progress < 0.01f) return
    BackHandler(enabled = visible) { onClose() }

    val closeThreshold = with(density) { 110.dp.toPx() }
    val headerZone = with(density) { 150.dp.toPx() }
    val imeBottom = WindowInsets.ime.asPaddingValues().calculateBottomPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottomMargin = if (imeBottom > 0.dp) imeBottom + 8.dp else navBottom + 92.dp

    val favEntries = remember(favorites, appsByPkg, folders, searchText) {
        if (searchText.isBlank()) favorites else favorites.filter { entry ->
            when (entry) {
                is FavApp -> appsByPkg[entry.packageName]?.label?.contains(searchText, ignoreCase = true) == true
                is FavFolder -> {
                    val folder = folders[entry.id]
                    folder != null && (
                        folder.name.contains(searchText, ignoreCase = true) ||
                            folder.packages.any { appsByPkg[it]?.label?.contains(searchText, ignoreCase = true) == true }
                        )
                }
            }
        }
    }
    val sortedApps = remember(allApps, searchText, sortMode, descending, usage) {
        val matching = allApps.filter { it.label.contains(searchText, ignoreCase = true) }
        val sorted = when (sortMode) {
            SortMode.NAME -> matching.sortedBy { it.label.lowercase(Locale.getDefault()) }
            SortMode.APK_SIZE -> matching.sortedBy { it.apkBytes }
            SortMode.INSTALL_DATE -> matching.sortedBy { it.firstInstallTime }
            SortMode.UPDATE_DATE -> matching.sortedBy { it.lastUpdateTime }
            SortMode.LAST_USED -> matching.sortedBy { usage[it.packageName]?.lastUsed ?: 0L }
            SortMode.FREQUENCY -> matching.sortedBy { usage[it.packageName]?.launches ?: 0 }
        }
        if (descending) sorted.reversed() else sorted
    }

    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier.fillMaxSize()
                .background(Color.Black.copy(alpha = 0.34f * progress * fade))
                .pointerInput(visible) { detectTapGestures { if (visible) onClose() } },
        )
        Column(
            Modifier
                .fillMaxSize()
                .padding(start = 12.dp, end = 12.dp, top = topInset + 10.dp, bottom = bottomMargin)
                .graphicsLayer {
                    translationY = (1f - progress) * 140.dp.toPx() + pull.value
                    alpha = progress * fade
                }
                .onGloballyPositioned { onPanelBounds(it.boundsInRoot()) }
                .liquidGlass(32.dp, 1f)
                .horizontalPageSwipe(
                    onSwipeLeft = { if (mode == DrawerMode.FAVORITES) onModeChange(DrawerMode.ALL_APPS) },
                    onSwipeRight = { if (mode == DrawerMode.ALL_APPS) onModeChange(DrawerMode.FAVORITES) },
                )
                .pullDownToClose(
                    canStart = { pos ->
                        val state = if (mode == DrawerMode.FAVORITES) favState else allState
                        pos.y < headerZone || !state.canScrollBackward
                    },
                    onPull = { amount -> scope.launch { pull.snapTo(amount) } },
                    onRelease = { amount, velocity ->
                        scope.launch {
                            if (amount > closeThreshold || velocity > 1500f) onClose()
                            else pull.animateTo(0f, spring())
                        }
                    },
                )
                .padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        if (mode == DrawerMode.FAVORITES) "Избранное" else "Все приложения",
                        color = GlassText,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        PagerDot(mode == DrawerMode.FAVORITES)
                        PagerDot(mode == DrawerMode.ALL_APPS)
                    }
                }
                IconButton(onClick = { onModeChange(if (mode == DrawerMode.FAVORITES) DrawerMode.ALL_APPS else DrawerMode.FAVORITES) }) {
                    if (mode == DrawerMode.FAVORITES) Icon(Icons.Rounded.Apps, "Все приложения", tint = GlassText)
                    else Icon(Icons.Rounded.ArrowBack, "Избранное", tint = GlassText)
                }
                IconButton(onClick = onClose) { Icon(Icons.Rounded.KeyboardArrowDown, "Закрыть", tint = GlassText) }
            }
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color.Black.copy(alpha = 0.18f))
                    .padding(horizontal = 12.dp, vertical = 11.dp),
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
                    Text("Сортировка: ${sortMode.title}", color = MutedText, fontSize = 12.sp, modifier = Modifier.weight(1f))
                    TextButton(onClick = { showSortOptions = !showSortOptions }, contentPadding = PaddingValues(horizontal = 6.dp)) {
                        Icon(Icons.Rounded.Tune, null, tint = Cyan, modifier = Modifier.size(16.dp))
                        Text(" Изменить", color = Cyan, fontSize = 12.sp)
                    }
                    Text("По убыванию", color = MutedText, fontSize = 11.sp)
                    Spacer(Modifier.width(4.dp))
                    Switch(checked = descending, onCheckedChange = onDescendingChange)
                }
                if (showSortOptions) {
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color.Black.copy(alpha = 0.16f)).padding(8.dp)) {
                        SortMode.entries.forEach { option ->
                            TextButton(
                                onClick = {
                                    onSortModeChange(option)
                                    showSortOptions = false
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                val suffix = if (option.needsUsage && !usageAccess) "  (нужен доступ)" else ""
                                Text(option.title + suffix, color = if (sortMode == option) Cyan else GlassText)
                            }
                        }
                    }
                }
                if (usageHint && !usageAccess) {
                    Spacer(Modifier.height(8.dp))
                    UsageBanner(onOpenSettings = onUsageSettings, onDismiss = onDismissUsageHint)
                }
                Text(
                    text = "${sortedApps.size} приложений",
                    color = MutedText.copy(alpha = 0.72f),
                    fontSize = 10.sp,
                    modifier = Modifier.padding(start = 4.dp, top = 8.dp, bottom = 6.dp),
                )
            } else {
                Spacer(Modifier.height(10.dp))
            }
            AnimatedContent(
                targetState = mode,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                transitionSpec = {
                    val duration = (260 / glass.animScale.coerceIn(0.3f, 2f)).toInt()
                    if (targetState == DrawerMode.ALL_APPS) {
                        (slideInHorizontally(tween(duration)) { it / 3 } + fadeIn(tween(duration))) togetherWith
                            (slideOutHorizontally(tween(duration)) { -it / 3 } + fadeOut(tween(duration)))
                    } else {
                        (slideInHorizontally(tween(duration)) { -it / 3 } + fadeIn(tween(duration))) togetherWith
                            (slideOutHorizontally(tween(duration)) { it / 3 } + fadeOut(tween(duration)))
                    }
                },
                label = "drawer-pages",
            ) { targetMode ->
                if (targetMode == DrawerMode.FAVORITES) {
                    FavoritesPage(
                        entries = favEntries,
                        appsByPkg = appsByPkg,
                        state = favState,
                        dragPayload = dragPayload,
                        isEmptyList = favorites.isEmpty(),
                        onLaunch = onLaunch,
                        onOpenFolder = onOpenFolder,
                        onAppMenu = onAppMenu,
                        onFolderMenu = onFolderMenu,
                        folders = folders,
                        photos = photos,
                        hover = hover,
                        onTileBounds = onTileBounds,
                        onDragStart = onDragStart,
                        onDrag = onDrag,
                        onDragEnd = onDragEnd,
                        onDragCancel = onDragCancel,
                    )
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(4),
                        state = allState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 16.dp, top = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp),
                    ) {
                        items(sortedApps, key = { it.packageName }) { app ->
                            TileFrame(
                                key = app.packageName,
                                label = app.label,
                                dimmed = (dragPayload as? DragApp)?.app?.packageName == app.packageName,
                                hover = null,
                                onBounds = null,
                                scrolling = { allState.isScrollInProgress },
                                onTap = { _ -> onLaunch(app) },
                                onMenu = { onAppMenu(app) },
                                onDragStart = { onDragStart(DragApp(app, DragSource.PANEL_ALL), it) },
                                onDrag = onDrag,
                                onDragEnd = onDragEnd,
                                onDragCancel = onDragCancel,
                            ) {
                                Image(
                                    app.icon,
                                    app.label,
                                    Modifier.size(48.dp).notificationBadge(app.packageName in badges.packages, badges.style, 13.dp),
                                    contentScale = ContentScale.Fit,
                                )
                            }
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.Center) {
                Text(
                    if (mode == DrawerMode.FAVORITES) "Свайп справа налево — все приложения" else "Свайп слева направо — Избранное",
                    color = MutedText.copy(alpha = 0.62f),
                    fontSize = 9.sp,
                )
            }
        }
    }
}

@Composable
private fun PagerDot(active: Boolean) {
    Box(
        Modifier.size(if (active) 16.dp else 6.dp, 6.dp).clip(CircleShape)
            .background(if (active) Cyan else Color.White.copy(alpha = 0.3f)),
    )
}

@Composable
private fun UsageBanner(onOpenSettings: () -> Unit, onDismiss: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color(0x33FFB74D)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text("Нужен доступ к статистике использования", color = GlassText, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Text(
            "Android не передаёт лаунчеру данные о запусках без этого разрешения. Пока оно не выдано, сортировка по запуску и частоте недоступна: я не показываю выдуманный порядок.",
            color = MutedText,
            fontSize = 11.sp,
            lineHeight = 14.sp,
        )
        Row {
            TextButton(onClick = onOpenSettings) { Text("Открыть настройки", color = Cyan, fontSize = 12.sp) }
            TextButton(onClick = onDismiss) { Text("Позже", color = MutedText, fontSize = 12.sp) }
        }
    }
}

@Composable
private fun FavoritesPage(
    entries: List<FavEntry>,
    appsByPkg: Map<String, LauncherApp>,
    state: LazyGridState,
    dragPayload: DragPayload?,
    isEmptyList: Boolean,
    onLaunch: (LauncherApp) -> Unit,
    onOpenFolder: (Folder, Rect) -> Unit,
    onAppMenu: (LauncherApp) -> Unit,
    onFolderMenu: (Folder) -> Unit,
    folders: Map<String, Folder>,
    photos: Map<String, ImageBitmap>,
    hover: HoverTarget?,
    onTileBounds: (String, Rect?) -> Unit,
    onDragStart: (DragPayload, Offset) -> Unit,
    onDrag: (Offset) -> Unit,
    onDragEnd: (Offset) -> Unit,
    onDragCancel: () -> Unit,
) {
    val badges = LocalBadges.current
    if (entries.isEmpty()) {
        Column(
            Modifier.fillMaxSize().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                if (isEmptyList) "Здесь пока пусто" else "Ничего не найдено",
                color = GlassText,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                if (isEmptyList) {
                    "Откройте «Все приложения» (свайп справа налево), зажмите значок и выберите «Добавить в Избранное». Первые шесть приложений появятся в Dock. Новые установленные приложения добавляются сюда сами."
                } else {
                    "Попробуйте другой запрос."
                },
                color = MutedText,
                fontSize = 12.sp,
                textAlign = TextAlign.Center,
                lineHeight = 16.sp,
            )
        }
        return
    }
    LazyVerticalGrid(
        columns = GridCells.Fixed(4),
        state = state,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 16.dp, top = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        items(entries, key = { it.key }) { entry ->
            val tileHover = if (hover != null && hover.key == entry.key) hover else null
            when (entry) {
                is FavApp -> {
                    val app = appsByPkg[entry.packageName]
                    if (app != null) {
                        TileFrame(
                            key = entry.key,
                            label = app.label,
                            dimmed = (dragPayload as? DragApp)?.app?.packageName == app.packageName,
                            hover = tileHover,
                            onBounds = { rect -> onTileBounds(entry.key, rect) },
                            scrolling = { state.isScrollInProgress },
                            onTap = { _ -> onLaunch(app) },
                            onMenu = { onAppMenu(app) },
                            onDragStart = { onDragStart(DragApp(app, DragSource.PANEL_FAVORITES), it) },
                            onDrag = onDrag,
                            onDragEnd = onDragEnd,
                            onDragCancel = onDragCancel,
                        ) {
                            Image(
                                app.icon,
                                app.label,
                                Modifier.size(48.dp).notificationBadge(app.packageName in badges.packages, badges.style, 13.dp),
                                contentScale = ContentScale.Fit,
                            )
                        }
                    }
                }

                is FavFolder -> {
                    val folder = folders[entry.id]
                    if (folder != null) {
                        TileFrame(
                            key = entry.key,
                            label = folder.name,
                            dimmed = (dragPayload as? DragFolder)?.folder?.id == folder.id,
                            hover = tileHover,
                            onBounds = { rect -> onTileBounds(entry.key, rect) },
                            scrolling = { state.isScrollInProgress },
                            onTap = { rect -> onOpenFolder(folder, rect) },
                            onMenu = { onFolderMenu(folder) },
                            onDragStart = { onDragStart(DragFolder(folder, DragSource.PANEL_FAVORITES), it) },
                            onDrag = onDrag,
                            onDragEnd = onDragEnd,
                            onDragCancel = onDragCancel,
                        ) {
                            FolderGlyph(
                                folder.packages.mapNotNull { appsByPkg[it] },
                                48.dp,
                                photos[folder.id],
                                Modifier.notificationBadge(folder.packages.any { it in badges.packages }, badges.style, 14.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TileFrame(
    key: Any,
    label: String,
    dimmed: Boolean,
    hover: HoverTarget?,
    onBounds: ((Rect?) -> Unit)?,
    scrolling: () -> Boolean,
    onTap: (Rect) -> Unit,
    onMenu: () -> Unit,
    onDragStart: (Offset) -> Unit,
    onDrag: (Offset) -> Unit,
    onDragEnd: (Offset) -> Unit,
    onDragCancel: () -> Unit,
    icon: @Composable () -> Unit,
) {
    var picked by remember { mutableStateOf(false) }
    var bounds by remember { mutableStateOf(Rect.Zero) }
    if (onBounds != null) {
        DisposableEffect(key) { onDispose { onBounds(null) } }
    }
    val ring = if (hover != null && hover.merge) Amber else Cyan
    Column(
        Modifier
            .fillMaxWidth()
            .graphicsLayer {
                val s = if (picked) 1.1f else 1f
                scaleX = s
                scaleY = s
                alpha = if (dimmed) 0.3f else 1f
            }
            .clip(RoundedCornerShape(18.dp))
            .then(
                if (hover != null) {
                    Modifier.background(ring.copy(alpha = 0.16f)).border(if (hover.merge) 2.dp else 1.dp, ring, RoundedCornerShape(18.dp))
                } else Modifier,
            )
            .onGloballyPositioned {
                bounds = it.boundsInRoot()
                onBounds?.invoke(bounds)
            }
            .pressAndDrag(
                key = key,
                blocked = scrolling,
                onTap = { onTap(bounds) },
                onLongPress = { picked = true },
                onLongPressRelease = {
                    picked = false
                    onMenu()
                },
                onDragStart = {
                    picked = false
                    onDragStart(it)
                },
                onDrag = onDrag,
                onDragEnd = {
                    picked = false
                    onDragEnd(it)
                },
                onDragCancel = {
                    picked = false
                    onDragCancel()
                },
            )
            .padding(vertical = 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        icon()
        Text(label, color = GlassText, fontSize = 10.sp, maxLines = 2, textAlign = TextAlign.Center, lineHeight = 12.sp)
    }
}
