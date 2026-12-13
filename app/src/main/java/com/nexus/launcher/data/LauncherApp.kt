package com.nexus.launcher.data

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.File

/** An installed app visible to Android's normal launcher query. */
data class LauncherApp(
    val packageName: String,
    val label: String,
    val icon: ImageBitmap,
    val apkBytes: Long,
    val firstInstallTime: Long,
    val lastUpdateTime: Long,
    val isSystem: Boolean,
) 

fun loadLauncherApps(context: Context, previous: Map<String, LauncherApp> = emptyMap()): List<LauncherApp> {
    val pm = context.packageManager
    val query = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    val activities = try {
        @Suppress("DEPRECATION")
        pm.queryIntentActivities(query, 0)
    } catch (_: Exception) {
        emptyList()
    }

    return activities
        .mapNotNull { resolve ->
            val activity = resolve.activityInfo ?: return@mapNotNull null
            val packageName = activity.packageName
            try {
                val appInfo = activity.applicationInfo
                val packageInfo = pm.getPackageInfo(packageName, 0)
                val cached = previous[packageName]
                if (cached != null && cached.lastUpdateTime == packageInfo.lastUpdateTime) return@mapNotNull cached
                val icon = resolve.loadIcon(pm).toImageBitmap()
                val apkFiles = buildList {
                    appInfo.publicSourceDir?.let { add(it) }
                    appInfo.splitPublicSourceDirs?.forEach { add(it) }
                }
                val bytes = apkFiles.distinct().sumOf { path ->
                    runCatching { File(path).length() }.getOrDefault(0L)
                }
                LauncherApp(
                    packageName = packageName,
                    label = resolve.loadLabel(pm)?.toString() ?: packageName,
                    icon = icon,
                    apkBytes = bytes,
                    firstInstallTime = packageInfo.firstInstallTime,
                    lastUpdateTime = packageInfo.lastUpdateTime,
                    isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0,
                )
            } catch (_: Exception) {
                null
            }
        }
        .distinctBy { it.packageName }
        .sortedBy { it.label.lowercase() }
}

fun Drawable.toImageBitmap(maxSize: Int = 192): ImageBitmap {
    val width = intrinsicWidth.coerceIn(1, maxSize)
    val height = intrinsicHeight.coerceIn(1, maxSize)
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    setBounds(0, 0, canvas.width, canvas.height)
    draw(canvas)
    return bitmap.asImageBitmap()
}

fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "Размер неизвестен"
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1024.0) "%.1f ГБ".format(mb / 1024.0) else "%.0f МБ".format(mb)
}
