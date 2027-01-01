package com.nexus.launcher.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class CanvasPlacement(
    val packageName: String,
    val x: Float,
    val y: Float,
    /** Footprint on the desktop grid: 4 = normal (4x4 cells), 2 = smallest (2x2), 6 = largest (6x6). */
    val sizeCells: Int = 4,
    /** Set for a folder shortcut; packageName is empty then. */
    val folderId: String? = null,
) {
    val key: String get() = if (folderId != null) "f:$folderId" else "a:$packageName"
}

data class WidgetPlacement(
    val appWidgetId: Int,
    val x: Float,
    val y: Float,
    val widthDp: Float = 160f,
    val heightDp: Float = 110f,
    /** Empty for a normal Android widget; otherwise the id of a built-in NEXUS widget. */
    val kind: String = "",
)

/** One entry of the user's quick-access list ("Избранное"). The first six entries are mirrored in the Dock. */
sealed interface FavEntry {
    val key: String
}

data class FavApp(val packageName: String) : FavEntry {
    override val key: String get() = "a:$packageName"
}

/** Reference to a folder of the shared folder registry (a folder can also sit on the desktop). */
data class FavFolder(val id: String) : FavEntry {
    override val key: String get() = "f:$id"
}

enum class GraphicsMode { MAXIMUM, BALANCED, SAVER }

/** How an app with a current notification is marked: orange outline, orange dot at the top right, or nothing. */
enum class BadgeStyle { OUTLINE, DOT, OFF }

data class LauncherSettings(
    val keepLastPosition: Boolean = false,
    val minZoom: Float = 0.35f,
    val maxZoom: Float = 3.0f,
    val graphicsMode: GraphicsMode = GraphicsMode.MAXIMUM,
    val glassOpacity: Float = 1.0f,
    val blurIntensity: Float = 1.0f,
    val highlightStrength: Float = 1.0f,
    val cornerScale: Float = 1.0f,
    val animationIntensity: Float = 1.0f,
    val parallax: Boolean = true,
    val gridSnap: Boolean = true,
    val showGrid: Boolean = true,
    val badgeStyle: BadgeStyle = BadgeStyle.OUTLINE,
    /** false (default): the launcher stays upright. true: it follows the phone's auto-rotate. */
    val allowRotation: Boolean = false,
)

data class SavedCamera(val x: Float, val y: Float, val zoom: Float)

class LauncherStore(private val context: Context) {
    private val prefs = context.getSharedPreferences("nexus_launcher", Context.MODE_PRIVATE)

    // ---- Favorites (Dock = first six entries) -------------------------------------------------

    fun loadFavorites(): List<FavEntry> = runCatching {
        val json = JSONArray(prefs.getString(KEY_FAVORITES, "[]"))
        val result = ArrayList<FavEntry>()
        for (i in 0 until json.length()) {
            val item = json.getJSONObject(i)
            when (item.optString("t")) {
                "app" -> result.add(FavApp(item.getString("p")))
                "folder" -> result.add(FavFolder(item.getString("id")))
            }
        }
        result as List<FavEntry>
    }.getOrDefault(emptyList())

    fun saveFavorites(entries: List<FavEntry>) {
        val json = JSONArray()
        entries.forEach { entry ->
            when (entry) {
                is FavApp -> json.put(JSONObject().put("t", "app").put("p", entry.packageName))
                is FavFolder -> json.put(JSONObject().put("t", "folder").put("id", entry.id))
            }
        }
        prefs.edit().putString(KEY_FAVORITES, json.toString()).apply()
    }

    // ---- Folder registry ----------------------------------------------------------------------------

    fun loadFolders(): List<Folder> {
        val result = ArrayList<Folder>()
        runCatching {
            val json = JSONArray(prefs.getString(KEY_FOLDERS, "[]"))
            for (i in 0 until json.length()) {
                val item = json.getJSONObject(i)
                val arr = item.getJSONArray("p")
                result.add(
                    Folder(
                        id = item.getString("id"),
                        name = item.optString("n", "Папка"),
                        packages = List(arr.length()) { index -> arr.getString(index) },
                        paged = item.optBoolean("paged", false),
                        hasPhoto = item.optBoolean("photo", false),
                    ),
                )
            }
        }
        // Folders created by the previous version lived inside the favorites list: pick them up once.
        runCatching {
            val json = JSONArray(prefs.getString(KEY_FAVORITES, "[]"))
            for (i in 0 until json.length()) {
                val item = json.getJSONObject(i)
                if (item.optString("t") == "folder" && item.has("p") && result.none { it.id == item.getString("id") }) {
                    val arr = item.getJSONArray("p")
                    result.add(Folder(item.getString("id"), item.optString("n", "Папка"), List(arr.length()) { index -> arr.getString(index) }))
                }
            }
        }
        return result
    }

    fun saveFolders(folders: List<Folder>) {
        val json = JSONArray()
        folders.forEach { folder ->
            json.put(
                JSONObject().apply {
                    put("id", folder.id)
                    put("n", folder.name)
                    put("p", JSONArray(folder.packages))
                    put("paged", folder.paged)
                    put("photo", folder.hasPhoto)
                },
            )
        }
        prefs.edit().putString(KEY_FOLDERS, json.toString()).apply()
    }

    fun folderPhotoFile(id: String): File = File(context.filesDir, "folder_$id.jpg")

    /** Packages the launcher has already seen. null means this is the very first start. */
    fun loadKnownPackages(): Set<String>? {
        val raw = prefs.getString(KEY_KNOWN, null) ?: return null
        return runCatching {
            val json = JSONArray(raw)
            HashSet<String>().apply { for (i in 0 until json.length()) add(json.getString(i)) }
        }.getOrNull()
    }

    fun saveKnownPackages(packages: Set<String>) {
        prefs.edit().putString(KEY_KNOWN, JSONArray(packages.toList()).toString()).apply()
    }

    // ---- Canvas -----------------------------------------------------------------------------------

    fun loadPlacements(): List<CanvasPlacement> = runCatching {
        val json = JSONArray(prefs.getString(KEY_PLACEMENTS, "[]"))
        List(json.length()) { index ->
            val item = json.getJSONObject(index)
            CanvasPlacement(
                packageName = item.optString("package", ""),
                x = item.getDouble("x").toFloat(),
                y = item.getDouble("y").toFloat(),
                sizeCells = item.optInt("s", 4).coerceIn(2, 6),
                folderId = item.optString("fid", "").ifEmpty { null },
            )
        }
    }.getOrDefault(emptyList())

    fun savePlacements(placements: List<CanvasPlacement>) {
        val json = JSONArray()
        placements.forEach { placement ->
            json.put(
                JSONObject().apply {
                    put("package", placement.packageName)
                    put("x", placement.x.toDouble())
                    put("y", placement.y.toDouble())
                    put("s", placement.sizeCells)
                    put("fid", placement.folderId ?: "")
                },
            )
        }
        prefs.edit().putString(KEY_PLACEMENTS, json.toString()).apply()
    }

    fun loadWidgets(): List<WidgetPlacement> = runCatching {
        val json = JSONArray(prefs.getString(KEY_WIDGETS, "[]"))
        List(json.length()) { index ->
            val item = json.getJSONObject(index)
            WidgetPlacement(
                appWidgetId = item.getInt("id"),
                x = item.getDouble("x").toFloat(),
                y = item.getDouble("y").toFloat(),
                widthDp = item.optDouble("w", 160.0).toFloat(),
                heightDp = item.optDouble("h", 110.0).toFloat(),
                kind = item.optString("k", ""),
            )
        }
    }.getOrDefault(emptyList())

    fun saveWidgets(widgets: List<WidgetPlacement>) {
        val json = JSONArray()
        widgets.forEach { widget ->
            json.put(
                JSONObject().apply {
                    put("id", widget.appWidgetId)
                    put("x", widget.x.toDouble())
                    put("y", widget.y.toDouble())
                    put("w", widget.widthDp.toDouble())
                    put("h", widget.heightDp.toDouble())
                    put("k", widget.kind)
                },
            )
        }
        prefs.edit().putString(KEY_WIDGETS, json.toString()).apply()
    }

    // ---- Settings ---------------------------------------------------------------------------------

    fun loadSettings() = LauncherSettings(
        keepLastPosition = prefs.getBoolean(KEY_KEEP_POSITION, false),
        minZoom = prefs.getFloat(KEY_MIN_ZOOM, 0.35f),
        maxZoom = prefs.getFloat(KEY_MAX_ZOOM, 3.0f),
        graphicsMode = runCatching {
            GraphicsMode.valueOf(prefs.getString(KEY_GRAPHICS, GraphicsMode.MAXIMUM.name)!!)
        }.getOrDefault(GraphicsMode.MAXIMUM),
        glassOpacity = prefs.getFloat(KEY_GLASS_OPACITY, 1f),
        blurIntensity = prefs.getFloat(KEY_BLUR, 1f),
        highlightStrength = prefs.getFloat(KEY_HIGHLIGHT, 1f),
        cornerScale = prefs.getFloat(KEY_CORNER, 1f),
        animationIntensity = prefs.getFloat(KEY_ANIM, 1f),
        parallax = prefs.getBoolean(KEY_PARALLAX, true),
        gridSnap = prefs.getBoolean(KEY_GRID_SNAP, true),
        showGrid = prefs.getBoolean(KEY_SHOW_GRID, true),
        badgeStyle = runCatching {
            BadgeStyle.valueOf(prefs.getString(KEY_BADGE, BadgeStyle.OUTLINE.name)!!)
        }.getOrDefault(BadgeStyle.OUTLINE),
        allowRotation = prefs.getBoolean(KEY_ROTATION, false),
    )

    fun saveSettings(settings: LauncherSettings) {
        prefs.edit()
            .putBoolean(KEY_KEEP_POSITION, settings.keepLastPosition)
            .putFloat(KEY_MIN_ZOOM, settings.minZoom)
            .putFloat(KEY_MAX_ZOOM, settings.maxZoom)
            .putString(KEY_GRAPHICS, settings.graphicsMode.name)
            .putFloat(KEY_GLASS_OPACITY, settings.glassOpacity)
            .putFloat(KEY_BLUR, settings.blurIntensity)
            .putFloat(KEY_HIGHLIGHT, settings.highlightStrength)
            .putFloat(KEY_CORNER, settings.cornerScale)
            .putFloat(KEY_ANIM, settings.animationIntensity)
            .putBoolean(KEY_PARALLAX, settings.parallax)
            .putBoolean(KEY_GRID_SNAP, settings.gridSnap)
            .putBoolean(KEY_SHOW_GRID, settings.showGrid)
            .putString(KEY_BADGE, settings.badgeStyle.name)
            .putBoolean(KEY_ROTATION, settings.allowRotation)
            .apply()
    }

    // ---- Camera / wallpaper -----------------------------------------------------------------------

    fun loadCamera(): SavedCamera = SavedCamera(
        prefs.getFloat(KEY_CAMERA_X, 0f),
        prefs.getFloat(KEY_CAMERA_Y, 0f),
        prefs.getFloat(KEY_CAMERA_ZOOM, 1f),
    )

    fun saveCamera(x: Float, y: Float, zoom: Float) {
        prefs.edit().putFloat(KEY_CAMERA_X, x).putFloat(KEY_CAMERA_Y, y).putFloat(KEY_CAMERA_ZOOM, zoom).apply()
    }

    fun isGuideSeen(): Boolean = prefs.getBoolean(KEY_GUIDE_SEEN, false)

    fun setGuideSeen(seen: Boolean) {
        prefs.edit().putBoolean(KEY_GUIDE_SEEN, seen).apply()
    }

    // ---- Backup -------------------------------------------------------------------------------------

    private fun settingsToJson(s: LauncherSettings) = JSONObject().apply {
        put("keepLastPosition", s.keepLastPosition)
        put("minZoom", s.minZoom.toDouble())
        put("maxZoom", s.maxZoom.toDouble())
        put("graphicsMode", s.graphicsMode.name)
        put("glassOpacity", s.glassOpacity.toDouble())
        put("blurIntensity", s.blurIntensity.toDouble())
        put("highlightStrength", s.highlightStrength.toDouble())
        put("cornerScale", s.cornerScale.toDouble())
        put("animationIntensity", s.animationIntensity.toDouble())
        put("parallax", s.parallax)
        put("gridSnap", s.gridSnap)
        put("showGrid", s.showGrid)
        put("badgeStyle", s.badgeStyle.name)
        put("allowRotation", s.allowRotation)
    }

    private fun settingsFromJson(o: JSONObject, base: LauncherSettings) = base.copy(
        keepLastPosition = o.optBoolean("keepLastPosition", base.keepLastPosition),
        minZoom = o.optDouble("minZoom", base.minZoom.toDouble()).toFloat().coerceIn(0.2f, 1f),
        maxZoom = o.optDouble("maxZoom", base.maxZoom.toDouble()).toFloat().coerceIn(1.5f, 5f),
        graphicsMode = runCatching { GraphicsMode.valueOf(o.getString("graphicsMode")) }.getOrDefault(base.graphicsMode),
        glassOpacity = o.optDouble("glassOpacity", base.glassOpacity.toDouble()).toFloat().coerceIn(0.4f, 1.6f),
        blurIntensity = o.optDouble("blurIntensity", base.blurIntensity.toDouble()).toFloat().coerceIn(0f, 1.6f),
        highlightStrength = o.optDouble("highlightStrength", base.highlightStrength.toDouble()).toFloat().coerceIn(0f, 1.8f),
        cornerScale = o.optDouble("cornerScale", base.cornerScale.toDouble()).toFloat().coerceIn(0.4f, 1.7f),
        animationIntensity = o.optDouble("animationIntensity", base.animationIntensity.toDouble()).toFloat().coerceIn(0f, 1.6f),
        parallax = o.optBoolean("parallax", base.parallax),
        gridSnap = o.optBoolean("gridSnap", base.gridSnap),
        showGrid = o.optBoolean("showGrid", base.showGrid),
        badgeStyle = runCatching { BadgeStyle.valueOf(o.getString("badgeStyle")) }.getOrDefault(base.badgeStyle),
        allowRotation = o.optBoolean("allowRotation", base.allowRotation),
    )

    /** Layout, folders, NEXUS widgets and settings as one JSON document (widgets of other apps are not included). */
    fun exportLayoutJson(): String {
        saveFolders(loadFolders())
        val builtin = JSONArray()
        val all = JSONArray(prefs.getString(KEY_WIDGETS, "[]"))
        for (i in 0 until all.length()) {
            val item = all.getJSONObject(i)
            if (item.optString("k", "").isNotEmpty()) builtin.put(item)
        }
        return JSONObject().apply {
            put("app", "nexus-launcher")
            put("version", 1)
            put("favorites", JSONArray(prefs.getString(KEY_FAVORITES, "[]")))
            put("folders", JSONArray(prefs.getString(KEY_FOLDERS, "[]")))
            put("placements", JSONArray(prefs.getString(KEY_PLACEMENTS, "[]")))
            put("widgets", builtin)
            put("settings", settingsToJson(loadSettings()))
        }.toString()
    }

    /** Replaces the layout with the one from a backup. Widgets of other apps on this phone are kept. */
    fun importLayoutJson(text: String): Boolean = try {
        val root = JSONObject(text)
        if (root.optString("app") != "nexus-launcher") {
            false
        } else {
            val favorites = root.getJSONArray("favorites")
            val folders = root.getJSONArray("folders")
            val placements = root.getJSONArray("placements")
            val widgets = JSONArray()
            val current = JSONArray(prefs.getString(KEY_WIDGETS, "[]"))
            for (i in 0 until current.length()) {
                val item = current.getJSONObject(i)
                if (item.optString("k", "").isEmpty()) widgets.put(item)
            }
            val saved = root.getJSONArray("widgets")
            for (i in 0 until saved.length()) {
                val item = saved.getJSONObject(i)
                if (item.optString("k", "").isNotEmpty()) widgets.put(item)
            }
            val settings = settingsFromJson(root.getJSONObject("settings"), loadSettings())
            prefs.edit()
                .putString(KEY_FAVORITES, favorites.toString())
                .putString(KEY_FOLDERS, folders.toString())
                .putString(KEY_PLACEMENTS, placements.toString())
                .putString(KEY_WIDGETS, widgets.toString())
                .apply()
            saveSettings(settings)
            true
        }
    } catch (_: Exception) {
        false
    }

    fun wallpaperFile(): File = File(context.filesDir, "wallpaper.jpg")

    fun loadWallpaperVersion(): Int = prefs.getInt(KEY_WALLPAPER_VERSION, 0)

    fun saveWallpaperVersion(version: Int) {
        prefs.edit().putInt(KEY_WALLPAPER_VERSION, version).apply()
    }

    companion object {
        private const val KEY_FAVORITES = "favorites_v2"
        private const val KEY_KNOWN = "known_packages"
        private const val KEY_FOLDERS = "folders_v3"
        private const val KEY_PLACEMENTS = "placements"
        private const val KEY_WIDGETS = "widgets"
        private const val KEY_KEEP_POSITION = "keep_position"
        private const val KEY_MIN_ZOOM = "min_zoom"
        private const val KEY_MAX_ZOOM = "max_zoom"
        private const val KEY_GRAPHICS = "graphics_mode"
        private const val KEY_GLASS_OPACITY = "glass_opacity"
        private const val KEY_BLUR = "blur_intensity"
        private const val KEY_HIGHLIGHT = "highlight_strength"
        private const val KEY_CORNER = "corner_scale"
        private const val KEY_ANIM = "animation_intensity"
        private const val KEY_PARALLAX = "parallax"
        private const val KEY_GRID_SNAP = "grid_snap"
        private const val KEY_SHOW_GRID = "show_grid"
        private const val KEY_BADGE = "badge_style"
        private const val KEY_ROTATION = "allow_rotation"
        private const val KEY_GUIDE_SEEN = "guide_seen"
        private const val KEY_CAMERA_X = "camera_x"
        private const val KEY_CAMERA_Y = "camera_y"
        private const val KEY_CAMERA_ZOOM = "camera_zoom"
        private const val KEY_WALLPAPER_VERSION = "wallpaper_version"
    }
}
