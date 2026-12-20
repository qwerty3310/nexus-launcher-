package com.nexus.launcher.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.nexus.launcher.data.Folder
import com.nexus.launcher.data.LauncherApp
import kotlin.math.roundToInt

internal enum class DrawerMode { FAVORITES, ALL_APPS }

internal enum class DragSource { PANEL_FAVORITES, PANEL_ALL, DOCK, CANVAS, FOLDER }

internal sealed interface DragPayload

internal data class DragApp(val app: LauncherApp, val source: DragSource, val folderId: String? = null) : DragPayload

internal data class DragFolder(val folder: Folder, val source: DragSource) : DragPayload

/** A tile under the finger while dragging inside a list: [merge] means the finger is on its centre. */
internal data class HoverTarget(val key: String, val merge: Boolean)

internal fun DragPayload.fromPanel(): Boolean = when (this) {
    is DragApp -> source == DragSource.PANEL_FAVORITES || source == DragSource.PANEL_ALL
    is DragFolder -> source == DragSource.PANEL_FAVORITES
}

/** Whether the payload can be dropped on the trash target (it never deletes an installed app). */
internal fun DragPayload.canTrash(): Boolean = when (this) {
    is DragApp -> source != DragSource.PANEL_ALL
    is DragFolder -> true
}

@Stable
internal class DragState {
    var payload by mutableStateOf<DragPayload?>(null)
    var pointer by mutableStateOf(Offset.Zero)
}

/** The icon that follows the finger while something is being dragged. */
@Composable
internal fun DragGhost(drag: DragState, appsByPkg: Map<String, LauncherApp>, photos: Map<String, ImageBitmap>) {
    val payload = drag.payload ?: return
    val ghostSize = 64.dp
    Box(
        Modifier
            .offset {
                IntOffset(
                    (drag.pointer.x - ghostSize.toPx() / 2f).roundToInt(),
                    (drag.pointer.y - ghostSize.toPx() * 0.85f).roundToInt(),
                )
            }
            .size(ghostSize)
            .graphicsLayer {
                scaleX = 1.14f
                scaleY = 1.14f
            }
            .padding(6.dp),
    ) {
        when (payload) {
            is DragApp -> Image(payload.app.icon, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            is DragFolder -> FolderGlyph(payload.folder.packages.mapNotNull { appsByPkg[it] }, 52.dp, photos[payload.folder.id])
        }
    }
}

@Composable
internal fun TrashZone(
    visible: Boolean,
    active: Boolean,
    onBounds: (Rect) -> Unit,
    modifier: Modifier = Modifier,
) {
    LaunchedEffect(visible) { if (!visible) onBounds(Rect.Zero) }
    if (!visible) return
    val scale by animateFloatAsState(if (active) 1.25f else 1f, label = "trash")
    Box(
        modifier
            .size(62.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .onGloballyPositioned { onBounds(it.boundsInRoot()) }
            .liquidGlass(22.dp, if (active) 1.5f else 1f),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Rounded.Delete, "Убрать", tint = Color(0xFFFFB8C0), modifier = Modifier.size(28.dp))
    }
}
