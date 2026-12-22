package com.nexus.launcher.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nexus.launcher.data.FavApp
import com.nexus.launcher.data.FavEntry
import com.nexus.launcher.data.FavFolder
import com.nexus.launcher.data.Folder
import com.nexus.launcher.data.LauncherApp

internal const val DOCK_SIZE = 6

@Composable
internal fun DockBar(
    entries: List<FavEntry>,
    appsByPkg: Map<String, LauncherApp>,
    folders: Map<String, Folder>,
    photos: Map<String, ImageBitmap>,
    highlightSlot: Int?,
    highlightMerge: Boolean,
    hiddenKey: String?,
    onOpenDrawer: () -> Unit,
    onEmptySlot: () -> Unit,
    onTapApp: (LauncherApp) -> Unit,
    onOpenFolder: (Folder, Rect) -> Unit,
    onMenuApp: (LauncherApp) -> Unit,
    onMenuFolder: (Folder) -> Unit,
    onDragStart: (DragPayload, Offset) -> Unit,
    onDrag: (Offset) -> Unit,
    onDragEnd: (Offset) -> Unit,
    onDragCancel: () -> Unit,
    onSlotBounds: (Int, Rect) -> Unit,
    onBounds: (Rect) -> Unit,
    modifier: Modifier = Modifier,
) {
    val badges = LocalBadges.current
    Row(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp)
            .onGloballyPositioned { onBounds(it.boundsInRoot()) }
            .liquidGlass(28.dp, 1f)
            .swipeUp(onOpenDrawer)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (index in 0 until DOCK_SIZE) {
            val entry = entries.getOrNull(index)
            val highlighted = highlightSlot == index
            Box(
                Modifier
                    .size(48.dp)
                    .onGloballyPositioned { onSlotBounds(index, it.boundsInRoot()) }
                    .then(
                        if (highlighted) {
                            val ring = if (highlightMerge) Amber else Cyan
                            Modifier.background(ring.copy(alpha = 0.16f), RoundedCornerShape(15.dp))
                                .border(2.dp, ring, RoundedCornerShape(15.dp))
                        } else Modifier,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                when (entry) {
                    null -> Box(
                        Modifier.size(44.dp).clip(RoundedCornerShape(15.dp)).background(Color.White.copy(alpha = 0.06f))
                            .clickable(onClick = onEmptySlot),
                        contentAlignment = Alignment.Center,
                    ) { Icon(Icons.Rounded.Add, null, tint = MutedText.copy(alpha = 0.55f)) }

                    is FavApp -> {
                        val app = appsByPkg[entry.packageName]
                        if (app != null) {
                            DockIcon(
                                key = entry.key,
                                dimmed = entry.key == hiddenKey,
                                onTap = { _ -> onTapApp(app) },
                                onMenu = { onMenuApp(app) },
                                onDragStart = { onDragStart(DragApp(app, DragSource.DOCK), it) },
                                onDrag = onDrag,
                                onDragEnd = onDragEnd,
                                onDragCancel = onDragCancel,
                            ) {
                                Image(
                                    app.icon,
                                    app.label,
                                    Modifier.size(43.dp)
                                        .notificationBadge(app.packageName in badges.packages, badges.style, 13.dp)
                                        .clip(RoundedCornerShape(14.dp)),
                                    contentScale = ContentScale.Fit,
                                )
                            }
                        }
                    }

                    is FavFolder -> {
                        val folder = folders[entry.id]
                        if (folder != null) {
                            DockIcon(
                                key = entry.key,
                                dimmed = entry.key == hiddenKey,
                                onTap = { rect -> onOpenFolder(folder, rect) },
                                onMenu = { onMenuFolder(folder) },
                                onDragStart = { onDragStart(DragFolder(folder, DragSource.DOCK), it) },
                                onDrag = onDrag,
                                onDragEnd = onDragEnd,
                                onDragCancel = onDragCancel,
                            ) {
                                FolderGlyph(
                                    folder.packages.mapNotNull { appsByPkg[it] },
                                    43.dp,
                                    photos[folder.id],
                                    Modifier.notificationBadge(folder.packages.any { it in badges.packages }, badges.style, 13.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DockIcon(
    key: Any,
    dimmed: Boolean,
    onTap: (Rect) -> Unit,
    onMenu: () -> Unit,
    onDragStart: (Offset) -> Unit,
    onDrag: (Offset) -> Unit,
    onDragEnd: (Offset) -> Unit,
    onDragCancel: () -> Unit,
    content: @Composable () -> Unit,
) {
    var picked by remember { mutableStateOf(false) }
    var bounds by remember { mutableStateOf(Rect.Zero) }
    Box(
        Modifier
            .size(48.dp)
            .onGloballyPositioned { bounds = it.boundsInRoot() }
            .graphicsLayer {
                val s = if (picked) 1.15f else 1f
                scaleX = s
                scaleY = s
                alpha = if (dimmed) 0.25f else 1f
            }
            .pressAndDrag(
                key = key,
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
            ),
        contentAlignment = Alignment.Center,
    ) { content() }
}
