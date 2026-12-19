package com.nexus.launcher.data

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.File
import java.io.FileOutputStream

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

/**
 * Process-wide copy of the app list. When Android destroys and recreates the launcher screen but keeps the
 * process alive, the decoded icons are still here and nothing has to be loaded again.
 */
object AppRepository {
    @Volatile
    var apps: List<LauncherApp> = emptyList()
}

private const val ICON_SIZE = 256
private const val ICON_CACHE_VERSION = 2

/**
 * Loads all launchable apps. Icons come from (in this order): the in-memory list of the previous load, the PNG cache
 * on disk, and only then from PackageManager, which is slow for adaptive icons.
 *
 * [priority] packages (Dock, Favorites, apps on the desktop) are loaded first, and [onProgress] is called
 * with partial results while a cold load is still running, so the first screen fills in quickly.
 */
fun loadLauncherApps(
    context: Context,
    previous: Map<String, LauncherApp> = emptyMap(),
    priority: Set<String> = emptySet(),
    onProgress: ((List<LauncherApp>) -> Unit)? = null,
): List<LauncherApp> {
    val pm = context.packageManager
    val query = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    val activities = try {
        @Suppress("DEPRECATION")
        pm.queryIntentActivities(query, 0)
    } catch (_: Exception) {
        emptyList()
    }
    val iconDir = File(context.cacheDir, "icons").apply { mkdirs() }
    val usedFiles = HashSet<String>()

    val ordered = activities
        .filter { it.activityInfo != null }
        .distinctBy { it.activityInfo.packageName }
        .sortedByDescending { it.activityInfo.packageName in priority }

    val result = ArrayList<LauncherApp>(ordered.size)
    var published = 0
    for (resolve in ordered) {
        val activity = resolve.activityInfo
        val packageName = activity.packageName
        val app = try {
            val appInfo = activity.applicationInfo
            val packageInfo = pm.getPackageInfo(packageName, 0)
            val fileName = "${packageName}_${packageInfo.lastUpdateTime}_v$ICON_CACHE_VERSION.png"
            usedFiles.add(fileName)
            val cached = previous[packageName]
            if (cached != null && cached.lastUpdateTime == packageInfo.lastUpdateTime) {
                cached
            } else {
                val file = File(iconDir, fileName)
                val icon = readIcon(file) ?: resolve.loadIcon(pm).toImageBitmap(ICON_SIZE).also { writeIcon(file, it) }
                val apkFiles = buildList {
                    appInfo.publicSourceDir?.let { add(it) }
                    appInfo.splitPublicSourceDirs?.forEach { add(it) }
                }
                val bytes = apkFiles.distinct().sumOf { path -> runCatching { File(path).length() }.getOrDefault(0L) }
                LauncherApp(
                    packageName = packageName,
                    label = resolve.loadLabel(pm)?.toString() ?: packageName,
                    icon = icon,
                    apkBytes = bytes,
                    firstInstallTime = packageInfo.firstInstallTime,
                    lastUpdateTime = packageInfo.lastUpdateTime,
                    isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0,
                )
            }
        } catch (_: Exception) {
            null
        }
        if (app != null) {
            result.add(app)
            if (onProgress != null && result.size - published >= 10) {
                published = result.size
                onProgress(result.toList().sortedBy { it.label.lowercase() })
            }
        }
    }

    // Forget icons of removed or updated apps.
    iconDir.listFiles()?.forEach { if (it.name !in usedFiles) it.delete() }
    return result.sortedBy { it.label.lowercase() }
}

private fun readIcon(file: File): ImageBitmap? {
    if (!file.exists()) return null
    return try {
        BitmapFactory.decodeFile(file.absolutePath)?.asImageBitmap()
    } catch (_: Exception) {
        null
    }
}

private fun writeIcon(file: File, icon: ImageBitmap) {
    try {
        val temp = File(file.parentFile, file.name + ".tmp")
        FileOutputStream(temp).use { out -> icon.asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, out) }
        if (!temp.renameTo(file)) temp.delete()
    } catch (_: Exception) {
    }
}

fun Drawable.toImageBitmap(maxSize: Int = ICON_SIZE): ImageBitmap {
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
