package com.nexus.launcher.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nexus.launcher.data.BadgeStyle
import com.nexus.launcher.data.CanvasPlacement
import com.nexus.launcher.data.Folder
import com.nexus.launcher.data.GraphicsMode
import com.nexus.launcher.data.LauncherApp
import com.nexus.launcher.data.LauncherSettings
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/**
 * Full-screen modal layer. The scrim swallows every touch, so nothing underneath (canvas, Dock, panels)
 * can be used while a window is open.
 */
@Composable
internal fun ModalLayer(
    visible: Boolean = true,
    onDismiss: () -> Unit,
    dim: Float = 0.32f,
    content: @Composable BoxScope.(Float) -> Unit,
) {
    val glass = LocalGlass.current
    var entered by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { entered = true }
    val progress by animateFloatAsState(
        targetValue = if (visible && entered) 1f else 0f,
        animationSpec = glassSpec(glass.animScale, 240),
        label = "modal",
    )
    if (visible || progress > 0.01f) {
        BackHandler(enabled = visible) { onDismiss() }
        Box(Modifier.fillMaxSize()) {
            Box(
                Modifier.fillMaxSize()
                    .background(Color.Black.copy(alpha = dim * progress))
                    .pointerInput(visible) { detectTapGestures { if (visible) onDismiss() } },
            )
            content(progress)
        }
    }
}

@Composable
internal fun BottomGlassSheet(
    title: String,
    onDismiss: () -> Unit,
    scroll: Boolean = true,
    fullHeight: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val maxHeight = LocalConfiguration.current.screenHeightDp.dp * 0.86f
    ModalLayer(onDismiss = onDismiss) { progress ->
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(12.dp)
                .graphicsLayer {
                    translationY = (1f - progress) * 90.dp.toPx()
                    alpha = progress
                }
                .liquidGlass(30.dp, 1f)
                .blockTouches()
                .then(if (fullHeight) Modifier.height(maxHeight) else Modifier.heightIn(max = maxHeight))
                .padding(18.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, color = GlassText, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                IconButton(onClick = onDismiss) { Icon(Icons.Rounded.KeyboardArrowDown, "Закрыть", tint = GlassText) }
            }
            if (scroll) {
                Column(
                    Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) { content() }
            } else {
                Column(Modifier.weight(1f, fill = true)) { content() }
            }
        }
    }
}

@Composable
internal fun SheetAction(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit, danger: Boolean = false) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick).padding(vertical = 8.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = if (danger) Color(0xFFFFB8C0) else Cyan, modifier = Modifier.size(23.dp))
        Spacer(Modifier.width(13.dp))
        Column {
            Text(title, color = GlassText, fontWeight = FontWeight.Medium, fontSize = 14.sp)
            if (subtitle.isNotEmpty()) Text(subtitle, color = MutedText, fontSize = 10.sp)
        }
    }
}

@Composable
internal fun EditSheet(
    onAddApp: () -> Unit,
    onAddWidget: () -> Unit,
    onWallpaper: () -> Unit,
    onSettings: () -> Unit,
    onOverview: () -> Unit,
    onCenter: () -> Unit,
    onArrange: () -> Unit,
    onDismiss: () -> Unit,
) {
    BottomGlassSheet(title = "Настроить пространство", onDismiss = onDismiss) {
        SheetAction(Icons.Rounded.Add, "Добавить приложение", "Разместить ярлык в этом месте", onAddApp)
        SheetAction(Icons.Rounded.Widgets, "Добавить виджет", "Все виджеты, доступные на телефоне", onAddWidget)
        SheetAction(Icons.Rounded.Wallpaper, "Изменить обои", "Своя картинка и параллакс", onWallpaper)
        SheetAction(Icons.Rounded.Apps, "Показать всё пространство", "Уменьшить масштаб, чтобы увидеть все ярлыки", onOverview)
        SheetAction(Icons.Rounded.Home, "Вернуть камеру в центр", "Масштаб 100%, центр пространства", onCenter)
        SheetAction(Icons.Rounded.Edit, "Выровнять ярлыки по сетке", "Аккуратно расставить значки на столе", onArrange)
        SheetAction(Icons.Rounded.Tune, "Настройки рабочего стола", "Масштаб, камера, эффекты и стекло", onSettings)
    }
}

internal data class AppMenuState(
    val app: LauncherApp,
    val inFavorites: Boolean,
    val folderId: String?,
    val onCanvas: Boolean,
    val dockIndex: Int,
    val hasFolders: Boolean,
    val favoritesCount: Int,
    val favoriteIndex: Int,
    val canvasSize: Int?,
)

internal class AppMenuActions(
    val onOpen: () -> Unit,
    val onPlace: () -> Unit,
    val onRemoveFromCanvas: () -> Unit,
    val onCanvasSize: (Int) -> Unit,
    val onAddFavorite: () -> Unit,
    val onRemoveFavorite: () -> Unit,
    val onPinDock: () -> Unit,
    val onMoveUp: () -> Unit,
    val onMoveDown: () -> Unit,
    val onCreateFolder: () -> Unit,
    val onAddToFolder: () -> Unit,
    val onRemoveFromFolder: () -> Unit,
    val onInfo: () -> Unit,
    val onUninstall: () -> Unit,
    val onShare: () -> Unit,
)

@Composable
internal fun AppActionsSheet(state: AppMenuState, actions: AppMenuActions, onDismiss: () -> Unit) {
    BottomGlassSheet(title = state.app.label, onDismiss = onDismiss) {
        SheetAction(Icons.Rounded.Home, "Открыть", "", actions.onOpen)
        if (state.onCanvas) {
            SheetAction(Icons.Rounded.Delete, "Убрать с рабочего стола", "Приложение останется установленным", actions.onRemoveFromCanvas)
        } else {
            SheetAction(Icons.Rounded.Home, "Разместить на рабочем столе", "Добавить ярлык на бесконечный холст", actions.onPlace)
        }
        if (state.canvasSize != null) SizeChips(state.canvasSize, actions.onCanvasSize)
        HorizontalDivider(color = Color.White.copy(alpha = 0.12f))
        if (!state.inFavorites) {
            SheetAction(Icons.Rounded.Add, "Добавить в Избранное", "Новые ярлыки появятся в конце списка", actions.onAddFavorite)
        } else {
            SheetAction(Icons.Rounded.Delete, "Убрать из Избранного", "Приложение останется установленным", actions.onRemoveFavorite)
            SheetAction(Icons.Rounded.Add, "Закрепить в Dock", "Поставить в нижнюю панель", actions.onPinDock)
            if (state.favoriteIndex > 0) SheetAction(Icons.Rounded.KeyboardArrowDown, "Переместить выше", "Ближе к началу списка", actions.onMoveUp)
            if (state.favoriteIndex in 0 until state.favoritesCount - 1) {
                SheetAction(Icons.Rounded.KeyboardArrowDown, "Переместить ниже", "Ближе к концу списка", actions.onMoveDown)
            }
        }
        if (state.folderId == null) {
            SheetAction(Icons.Rounded.Folder, "Создать папку…", "Собрать несколько приложений вместе", actions.onCreateFolder)
            if (state.hasFolders) SheetAction(Icons.Rounded.Folder, "Добавить в папку…", "Выбрать существующую папку", actions.onAddToFolder)
        } else {
            SheetAction(Icons.Rounded.Folder, "Убрать из папки", "Ярлык вернётся туда, где была папка", actions.onRemoveFromFolder)
        }
        HorizontalDivider(color = Color.White.copy(alpha = 0.12f))
        SheetAction(Icons.Rounded.Info, "О приложении", "Открыть системные сведения Android", actions.onInfo)
        SheetAction(Icons.Rounded.Delete, "Удалить", "Удалить приложение с устройства", actions.onUninstall, danger = true)
        SheetAction(Icons.Rounded.Share, "Поделиться APK", "Передать установочный файл", actions.onShare)
    }
}

@Composable
private fun SizeChips(current: Int, onSelect: (Int) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Размер ярлыка на столе", color = GlassText, fontWeight = FontWeight.Medium, fontSize = 14.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            (MIN_ICON_CELLS..MAX_ICON_CELLS).forEach { n ->
                val selected = n == current
                Box(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (selected) Cyan else Color.White.copy(alpha = 0.10f))
                        .clickable { onSelect(n) }
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("$n×$n", color = if (selected) Night else GlassText, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                }
            }
        }
        Text("Обычный размер: 4×4 ячейки сетки, от 2×2 до 6×6", color = MutedText, fontSize = 10.sp)
    }
}

internal data class FolderMenuState(
    val folder: Folder,
    /** Non-null when the folder is on the desktop: its size in cells. */
    val canvasSize: Int?,
    val inFavorites: Boolean,
)

internal class FolderMenuActions(
    val onOpen: () -> Unit,
    val onEdit: () -> Unit,
    val onCanvasSize: (Int) -> Unit,
    val onPaged: (Boolean) -> Unit,
    val onPickPhoto: () -> Unit,
    val onRemovePhoto: () -> Unit,
    val onPlaceOnCanvas: () -> Unit,
    val onRemoveFromCanvas: () -> Unit,
    val onAddToFavorites: () -> Unit,
    val onRemoveFromFavorites: () -> Unit,
    val onDissolve: () -> Unit,
)

@Composable
private fun ModeChips(paged: Boolean, onSelect: (Boolean) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Если в папке больше девяти приложений", color = GlassText, fontWeight = FontWeight.Medium, fontSize = 14.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(false to "Прокрутка", true to "Страницы").forEach { (value, title) ->
                val selected = value == paged
                Box(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (selected) Cyan else Color.White.copy(alpha = 0.10f))
                        .clickable { onSelect(value) }
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(title, color = if (selected) Night else GlassText, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                }
            }
        }
    }
}

@Composable
internal fun FolderActionsSheet(state: FolderMenuState, actions: FolderMenuActions, onDismiss: () -> Unit) {
    BottomGlassSheet(title = state.folder.name, onDismiss = onDismiss) {
        SheetAction(Icons.Rounded.Folder, "Открыть папку", "", actions.onOpen)
        SheetAction(Icons.Rounded.Edit, "Название и состав", "Переименовать, добавить и убрать приложения", actions.onEdit)
        if (state.canvasSize != null) SizeChips(state.canvasSize, actions.onCanvasSize)
        ModeChips(state.folder.paged, actions.onPaged)
        SheetAction(Icons.Rounded.Wallpaper, "Своя фотография", "Показывать фото вместо значков приложений", actions.onPickPhoto)
        if (state.folder.hasPhoto) {
            SheetAction(Icons.Rounded.Delete, "Убрать фотографию", "Вернуть сетку из девяти значков", actions.onRemovePhoto)
        }
        HorizontalDivider(color = Color.White.copy(alpha = 0.12f))
        if (state.canvasSize != null) {
            SheetAction(Icons.Rounded.Delete, "Убрать с рабочего стола", "Папка и её приложения останутся", actions.onRemoveFromCanvas)
        } else {
            SheetAction(Icons.Rounded.Home, "Разместить на рабочем столе", "Добавить папку на бесконечный холст", actions.onPlaceOnCanvas)
        }
        if (state.inFavorites) {
            SheetAction(Icons.Rounded.Delete, "Убрать из Избранного", "Папка и её приложения останутся", actions.onRemoveFromFavorites)
        } else {
            SheetAction(Icons.Rounded.Add, "Добавить в Избранное", "Папку можно будет закрепить в Dock", actions.onAddToFavorites)
        }
        SheetAction(Icons.Rounded.Apps, "Расформировать", "Приложения станут отдельными ярлыками", actions.onDissolve, danger = true)
    }
}

internal data class FolderEditorState(
    val folderId: String?,
    val initialName: String,
    val initiallySelected: Set<String>,
    /** For a new folder: where it appears on the desktop and/or in Favorites. */
    val canvas: CanvasPlacement? = null,
    val favoriteIndex: Int? = null,
)

@Composable
internal fun FolderEditorSheet(
    state: FolderEditorState,
    candidates: List<LauncherApp>,
    onConfirm: (String, List<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf(state.initialName) }
    var selected by remember { mutableStateOf(state.initiallySelected) }
    var query by remember { mutableStateOf("") }
    val filtered = remember(candidates, query) { candidates.filter { it.label.contains(query, ignoreCase = true) } }
    BottomGlassSheet(
        title = if (state.folderId == null) "Новая папка" else "Изменить папку",
        onDismiss = onDismiss,
        scroll = false,
        fullHeight = true,
    ) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.Black.copy(alpha = 0.18f)).padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicTextField(
                value = name,
                onValueChange = { name = it.take(24) },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = GlassText),
                modifier = Modifier.weight(1f),
                decorationBox = { inner ->
                    Box {
                        if (name.isEmpty()) Text("Название папки", color = MutedText.copy(alpha = 0.8f), fontSize = 14.sp)
                        inner()
                    }
                },
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.Black.copy(alpha = 0.18f)).padding(horizontal = 12.dp, vertical = 10.dp),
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
                        if (query.isEmpty()) Text("Поиск приложений", color = MutedText.copy(alpha = 0.8f), fontSize = 14.sp)
                        inner()
                    }
                },
            )
        }
        Text(
            "Выбрано: ${selected.size}. Нужно минимум два приложения. Приложение из другой папки или со стола переедет сюда.",
            color = MutedText,
            fontSize = 11.sp,
            modifier = Modifier.padding(vertical = 6.dp),
        )
        LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
            items(filtered, key = { it.packageName }) { app ->
                val checked = app.packageName in selected
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable {
                        selected = if (checked) selected - app.packageName else selected + app.packageName
                    }.padding(horizontal = 4.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Image(app.icon, null, Modifier.size(34.dp), contentScale = ContentScale.Fit)
                    Spacer(Modifier.width(12.dp))
                    Text(app.label, color = GlassText, fontSize = 14.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Checkbox(checked = checked, onCheckedChange = {
                        selected = if (checked) selected - app.packageName else selected + app.packageName
                    })
                }
            }
        }
        Button(
            onClick = { onConfirm(name, candidates.map { it.packageName }.filter { it in selected }) },
            enabled = selected.size >= 2,
            colors = ButtonDefaults.buttonColors(containerColor = Cyan, contentColor = Night),
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        ) { Text(if (state.folderId == null) "Создать папку" else "Сохранить") }
    }
}

@Composable
internal fun FolderChooserSheet(
    folders: List<Pair<String, String>>,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    BottomGlassSheet(title = "Добавить в папку", onDismiss = onDismiss) {
        folders.forEach { (id, name) -> SheetAction(Icons.Rounded.Folder, name, "", { onPick(id) }) }
    }
}

@Composable
internal fun AppPickerSheet(
    title: String,
    apps: List<LauncherApp>,
    onPick: (LauncherApp) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(apps, query) { apps.filter { it.label.contains(query, ignoreCase = true) } }
    BottomGlassSheet(title = title, onDismiss = onDismiss, scroll = false, fullHeight = true) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color.Black.copy(alpha = 0.18f)).padding(horizontal = 12.dp, vertical = 11.dp),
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
                        if (query.isEmpty()) Text("Поиск приложений", color = MutedText.copy(alpha = 0.8f), fontSize = 14.sp)
                        inner()
                    }
                },
            )
        }
        Spacer(Modifier.height(8.dp))
        LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
            items(filtered, key = { it.packageName }) { app ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { onPick(app) }.padding(horizontal = 6.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Image(app.icon, null, Modifier.size(38.dp), contentScale = ContentScale.Fit)
                    Spacer(Modifier.width(14.dp))
                    Text(app.label, color = GlassText, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
internal fun WallpaperSheet(
    hasCustom: Boolean,
    parallax: Boolean,
    onParallaxChange: (Boolean) -> Unit,
    onPick: () -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
) {
    BottomGlassSheet(title = "Обои", onDismiss = onDismiss) {
        SheetAction(Icons.Rounded.Wallpaper, "Выбрать из галереи", "Картинка будет немного сдвигаться вслед за камерой", onPick)
        if (hasCustom) SheetAction(Icons.Rounded.Delete, "Вернуть стандартный фон", "Тёмный градиент NEXUS", onReset)
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Параллакс обоев", color = GlassText, fontWeight = FontWeight.Medium, fontSize = 14.sp)
                Text("Фон двигается медленнее ярлыков и создаёт глубину", color = MutedText, fontSize = 10.sp)
            }
            Switch(checked = parallax, onCheckedChange = onParallaxChange)
        }
    }
}

@Composable
internal fun SettingsSheet(
    settings: LauncherSettings,
    usageAccess: Boolean,
    notificationAccess: Boolean,
    onOpenNotificationSettings: () -> Unit,
    onSettingsChange: (LauncherSettings) -> Unit,
    onOpenUsageSettings: () -> Unit,
    onResetGlass: () -> Unit,
    onDismiss: () -> Unit,
) {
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
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Привязка к сетке", color = GlassText, fontWeight = FontWeight.Medium)
                Text("Ярлыки (от 2×2 до 6×6 ячеек) и виджеты встают в ячейки мелкой сетки", color = MutedText, fontSize = 11.sp)
            }
            Switch(settings.gridSnap, { onSettingsChange(settings.copy(gridSnap = it)) })
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Показывать сетку при перемещении", color = GlassText, fontWeight = FontWeight.Medium)
                Text("Разметка появляется, пока вы двигаете ярлык или виджет", color = MutedText, fontSize = 11.sp)
            }
            Switch(settings.showGrid, { onSettingsChange(settings.copy(showGrid = it)) })
        }
        HorizontalDivider(color = Color.White.copy(alpha = 0.12f))
        Text("Качество эффектов", color = GlassText, fontWeight = FontWeight.Medium)
        GraphicsMode.entries.forEach { mode ->
            val title = when (mode) {
                GraphicsMode.MAXIMUM -> "Максимальный: размытие, блики, наклон телефона"
                GraphicsMode.BALANCED -> "Сбалансированный: лёгкое размытие"
                GraphicsMode.SAVER -> "Энергосбережение: без размытия и анимаций"
            }
            Row(
                Modifier.fillMaxWidth().clickable { onSettingsChange(settings.copy(graphicsMode = mode)) }.padding(vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(title, color = GlassText, modifier = Modifier.weight(1f), fontSize = 13.sp)
                if (settings.graphicsMode == mode) Text("✓", color = Cyan, fontWeight = FontWeight.Bold)
            }
        }
        HorizontalDivider(color = Color.White.copy(alpha = 0.12f))
        Text("Liquid Glass", color = GlassText, fontWeight = FontWeight.Medium)
        SettingSlider("Прозрачность стекла", settings.glassOpacity, 0.4f..1.6f) { onSettingsChange(settings.copy(glassOpacity = it)) }
        SettingSlider("Сила размытия", settings.blurIntensity, 0f..1.6f) { onSettingsChange(settings.copy(blurIntensity = it)) }
        SettingSlider("Блики", settings.highlightStrength, 0f..1.8f) { onSettingsChange(settings.copy(highlightStrength = it)) }
        SettingSlider("Скругление углов", settings.cornerScale, 0.4f..1.7f) { onSettingsChange(settings.copy(cornerScale = it)) }
        SettingSlider("Интенсивность анимаций", settings.animationIntensity, 0f..1.6f) { onSettingsChange(settings.copy(animationIntensity = it)) }
        TextButton(onClick = onResetGlass) { Text("Сбросить настройки стекла", color = Cyan) }
        HorizontalDivider(color = Color.White.copy(alpha = 0.12f))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Параллакс обоев", color = GlassText, fontWeight = FontWeight.Medium)
                Text("Фон двигается медленнее ярлыков", color = MutedText, fontSize = 11.sp)
            }
            Switch(settings.parallax, { onSettingsChange(settings.copy(parallax = it)) })
        }
        HorizontalDivider(color = Color.White.copy(alpha = 0.12f))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Статистика использования", color = GlassText, fontWeight = FontWeight.Medium)
                Text(
                    if (usageAccess) "Доступ выдан: доступна сортировка по запуску и частоте"
                    else "Нужен для сортировки по последнему запуску и частоте. Без доступа эти режимы недоступны.",
                    color = MutedText,
                    fontSize = 11.sp,
                )
            }
            if (!usageAccess) TextButton(onClick = onOpenUsageSettings) { Text("Открыть", color = Cyan) }
        }
        HorizontalDivider(color = Color.White.copy(alpha = 0.12f))
        Text("Уведомления на ярлыках", color = GlassText, fontWeight = FontWeight.Medium)
        Text(
            "Оранжевый знак появляется у приложений, от которых сейчас есть уведомление. Лаунчер узнаёт только название приложения, текст уведомлений он не читает.",
            color = MutedText,
            fontSize = 11.sp,
        )
        ChipRow(listOf("Обводка", "Точка", "Выкл"), settings.badgeStyle.ordinal) {
            onSettingsChange(settings.copy(badgeStyle = BadgeStyle.entries[it]))
        }
        if (settings.badgeStyle != BadgeStyle.OFF) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (notificationAccess) "Доступ к уведомлениям выдан" else "Нужен доступ к уведомлениям, иначе знаки не появятся",
                    color = MutedText,
                    fontSize = 11.sp,
                    modifier = Modifier.weight(1f),
                )
                if (!notificationAccess) TextButton(onClick = onOpenNotificationSettings) { Text("Открыть", color = Cyan) }
            }
        }
    }
}

@Composable
private fun SettingSlider(title: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    Column {
        Text("$title: ${(value * 100).roundToInt()}%", color = GlassText, fontSize = 13.sp)
        Slider(value.coerceIn(range.start, range.endInclusive), onChange, valueRange = range)
    }
}

@Composable
internal fun NoticePill(message: String, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    LaunchedEffect(message) {
        delay(3200)
        onDismiss()
    }
    Row(modifier.liquidGlass(22.dp, 0.95f).padding(horizontal = 15.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(message, color = GlassText, fontSize = 12.sp)
        Spacer(Modifier.width(8.dp))
        IconButton(onClick = onDismiss, modifier = Modifier.size(20.dp)) {
            Icon(Icons.Rounded.Close, null, tint = MutedText, modifier = Modifier.size(15.dp))
        }
    }
}

@Composable
private fun ChipRow(options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEachIndexed { index, title ->
            val on = index == selected
            Box(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (on) Cyan else Color.White.copy(alpha = 0.10f))
                    .clickable { onSelect(index) }
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(title, color = if (on) Night else GlassText, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            }
        }
    }
}
