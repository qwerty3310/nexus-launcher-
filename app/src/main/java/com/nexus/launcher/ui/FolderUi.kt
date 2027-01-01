package com.nexus.launcher.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nexus.launcher.data.Folder
import com.nexus.launcher.data.LauncherApp
import kotlin.math.max

/**
 * Folder icon: the shape of a normal shortcut with the first nine apps shrunk into a 3x3 grid
 * (they cannot be used from here), or the folder's own photo.
 */
@Composable
internal fun FolderGlyph(apps: List<LauncherApp>, size: Dp, photo: ImageBitmap? = null, modifier: Modifier = Modifier) {
    val corner = RoundedCornerShape(size * 0.3f)
    Box(
        modifier
            .size(size)
            .clip(corner)
            .background(Brush.linearGradient(listOf(Color.White.copy(alpha = 0.26f), Color(0xFF8FB8DB).copy(alpha = 0.16f))))
            .border(1.dp, Color.White.copy(alpha = 0.28f), corner),
        contentAlignment = Alignment.Center,
    ) {
        if (photo != null) {
            Image(photo, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            val mini = size * 0.255f
            val gap = size * 0.045f
            Column(verticalArrangement = Arrangement.spacedBy(gap)) {
                for (row in 0 until 3) {
                    Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                        for (col in 0 until 3) {
                            val app = apps.getOrNull(row * 3 + col)
                            Box(Modifier.size(mini)) {
                                if (app != null) Image(app.icon, null, Modifier.size(mini), contentScale = ContentScale.Fit)
                            }
                        }
                    }
                }
            }
        }
    }
}


/**
 * The open folder: a glass card with a 3x3 grid. More than nine apps either scroll or form pages.
 * It grows out of the folder icon ([origin]) and has no close button: tap the empty space or pinch in.
 */
@Composable
internal fun FolderPopup(
    folder: Folder,
    apps: List<LauncherApp>,
    visible: Boolean,
    origin: Rect?,
    fade: Float,
    dragPayload: DragPayload?,
    hoverPackage: String?,
    onRequestClose: () -> Unit,
    onClosed: () -> Unit,
    onLaunch: (LauncherApp) -> Unit,
    onAppMenu: (LauncherApp) -> Unit,
    onEdit: () -> Unit,
    onCardBounds: (Rect) -> Unit,
    onTileBounds: (String, Rect?) -> Unit,
    onDragStart: (DragPayload, Offset) -> Unit,
    onDrag: (Offset) -> Unit,
    onDragEnd: (Offset) -> Unit,
    onDragCancel: () -> Unit,
) {
    val glass = LocalGlass.current
    // The grid shrinks a little on short screens (for example when the phone is turned sideways).
    val tileHeight = ((LocalConfiguration.current.screenHeightDp - 170f) / 3.2f).coerceIn(62f, 94f).dp
    val gridHeight = tileHeight * 3 + 16.dp
    var entered by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { entered = true }
    val progress by animateFloatAsState(
        targetValue = if (visible && entered) 1f else 0f,
        animationSpec = if (glass.animScale <= 0.05f) snap<Float>() else spring<Float>(dampingRatio = 0.86f, stiffness = 320f),
        label = "folder",
    )
    LaunchedEffect(visible, progress) { if (!visible && progress < 0.02f) onClosed() }
    BackHandler(enabled = visible) { onRequestClose() }

    var screen by remember { mutableStateOf(IntSize.Zero) }
    var cardSize by remember { mutableStateOf(IntSize.Zero) }
    val gridState = rememberLazyGridState()
    val pages = remember(apps) { apps.chunked(9) }
    val pagerState = rememberPagerState(pageCount = { max(1, pages.size) })

    Box(Modifier.fillMaxSize().onSizeChanged { screen = it }.pinchToClose(onRequestClose)) {
        Box(
            Modifier.fillMaxSize()
                .background(Color.Black.copy(alpha = 0.30f * progress * fade))
                .pointerInput(visible) { detectTapGestures { if (visible) onRequestClose() } },
        )
        Column(
            Modifier
                .align(Alignment.Center)
                .fillMaxWidth()
                .padding(horizontal = 26.dp)
                .onSizeChanged { cardSize = it }
                .graphicsLayer {
                    val o = origin
                    val cardWidth = max(cardSize.width, 1)
                    val startScale = if (o != null) (o.width / cardWidth).coerceIn(0.08f, 1f) else 0.86f
                    val s = startScale + (1f - startScale) * progress
                    scaleX = s
                    scaleY = s
                    translationX = if (o != null) (o.center.x - screen.width / 2f) * (1f - progress) else 0f
                    translationY = if (o != null) (o.center.y - screen.height / 2f) * (1f - progress) else 0f
                    alpha = (progress * 1.6f).coerceIn(0f, 1f) * fade
                }
                .onGloballyPositioned { onCardBounds(it.boundsInRoot()) }
                .liquidGlass(34.dp, 1f, blurScale = 0.35f)
                .blockTouches()
                .padding(18.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    folder.name,
                    color = GlassText,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onEdit) { Icon(Icons.Rounded.Edit, "Изменить папку", tint = GlassText) }
            }
            Spacer(Modifier.height(6.dp))
            if (!folder.paged) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    state = gridState,
                    modifier = Modifier.fillMaxWidth().height(gridHeight),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(apps, key = { it.packageName }) { app ->
                        FolderTile(
                            app = app,
                            folderId = folder.id,
                            tileHeight = tileHeight,
                            dimmed = (dragPayload as? DragApp)?.let { it.source == DragSource.FOLDER && it.app.packageName == app.packageName } == true,
                            hovered = hoverPackage == app.packageName,
                            scrolling = { gridState.isScrollInProgress },
                            onLaunch = onLaunch,
                            onMenu = onAppMenu,
                            onTileBounds = onTileBounds,
                            onDragStart = onDragStart,
                            onDrag = onDrag,
                            onDragEnd = onDragEnd,
                            onDragCancel = onDragCancel,
                        )
                    }
                }
            } else {
                HorizontalPager(state = pagerState, modifier = Modifier.fillMaxWidth().height(gridHeight)) { page ->
                    val pageApps = pages.getOrNull(page) ?: emptyList()
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (row in 0 until 3) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                for (col in 0 until 3) {
                                    val app = pageApps.getOrNull(row * 3 + col)
                                    Box(Modifier.weight(1f)) {
                                        if (app != null) {
                                            FolderTile(
                                                app = app,
                                                folderId = folder.id,
                                                tileHeight = tileHeight,
                                                dimmed = (dragPayload as? DragApp)?.let { it.source == DragSource.FOLDER && it.app.packageName == app.packageName } == true,
                                                hovered = hoverPackage == app.packageName,
                                                scrolling = { pagerState.isScrollInProgress },
                                                onLaunch = onLaunch,
                                                onMenu = onAppMenu,
                                                onTileBounds = onTileBounds,
                                                onDragStart = onDragStart,
                                                onDrag = onDrag,
                                                onDragEnd = onDragEnd,
                                                onDragCancel = onDragCancel,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                if (pages.size > 1) {
                    Row(
                        Modifier.fillMaxWidth().padding(top = 10.dp),
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        for (index in pages.indices) {
                            val active = index == pagerState.currentPage
                            Box(
                                Modifier.padding(horizontal = 3.dp)
                                    .size(if (active) 16.dp else 6.dp, 6.dp)
                                    .clip(CircleShape)
                                    .background(if (active) Cyan else Color.White.copy(alpha = 0.3f)),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FolderTile(
    app: LauncherApp,
    folderId: String,
    tileHeight: Dp,
    dimmed: Boolean,
    hovered: Boolean,
    scrolling: () -> Boolean,
    onLaunch: (LauncherApp) -> Unit,
    onMenu: (LauncherApp) -> Unit,
    onTileBounds: (String, Rect?) -> Unit,
    onDragStart: (DragPayload, Offset) -> Unit,
    onDrag: (Offset) -> Unit,
    onDragEnd: (Offset) -> Unit,
    onDragCancel: () -> Unit,
) {
    var picked by remember { mutableStateOf(false) }
    val badges = LocalBadges.current
    DisposableEffect(app.packageName) { onDispose { onTileBounds(app.packageName, null) } }
    Column(
        Modifier
            .fillMaxWidth()
            .height(tileHeight)
            .graphicsLayer {
                val s = if (picked) 1.08f else 1f
                scaleX = s
                scaleY = s
                alpha = if (dimmed) 0.3f else 1f
            }
            .clip(RoundedCornerShape(18.dp))
            .then(
                if (hovered) {
                    Modifier.background(Cyan.copy(alpha = 0.18f)).border(1.5.dp, Cyan, RoundedCornerShape(18.dp))
                } else Modifier,
            )
            .onGloballyPositioned { onTileBounds(app.packageName, it.boundsInRoot()) }
            .pressAndDrag(
                key = app.packageName,
                blocked = scrolling,
                onTap = { onLaunch(app) },
                onLongPress = { picked = true },
                onLongPressRelease = {
                    picked = false
                    onMenu(app)
                },
                onDragStart = {
                    picked = false
                    onDragStart(DragApp(app, DragSource.FOLDER, folderId), it)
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
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Image(
            app.icon,
            app.label,
            Modifier.size((tileHeight.value * 0.57f).coerceAtMost(54f).dp)
                .notificationBadge(app.packageName in badges.packages, badges.style, 15.dp),
            contentScale = ContentScale.Fit,
        )
        Text(app.label, color = GlassText, fontSize = 11.sp, maxLines = 2, textAlign = TextAlign.Center, lineHeight = 13.sp)
    }
}
