package com.nexus.launcher.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class CanvasPlacement(
    val packageName: String,
    val x: Float,
    val y: Float,
)

data class WidgetPlacement(
    val appWidgetId: Int,
    val x: Float,
    val y: Float,
)

data class LauncherSettings(
    val keepLastPosition: Boolean = false,
    val minZoom: Float = 0.35f,
    val maxZoom: Float = 3.0f,
    val graphicsMode: GraphicsMode = GraphicsMode.MAXIMUM,
)

enum class GraphicsMode { MAXIMUM, BALANCED, SAVER }

class LauncherStore(context: Context) {
    private val prefs = context.getSharedPreferences("nexus_launcher", Context.MODE_PRIVATE)

    fun loadFavorites(): List<String>? {
        val raw = prefs.getString(KEY_FAVORITES, null) ?: return null
        return runCatching {
            val json = JSONArray(raw)
            List(json.length()) { index -> json.getString(index) }
        }.getOrDefault(emptyList())
    }

    fun saveFavorites(packages: List<String>) {
        prefs.edit().putString(KEY_FAVORITES, JSONArray(packages).toString()).apply()
    }

    fun loadPlacements(): List<CanvasPlacement> = runCatching {
        val json = JSONArray(prefs.getString(KEY_PLACEMENTS, "[]"))
        List(json.length()) { index ->
            val item = json.getJSONObject(index)
            CanvasPlacement(
                packageName = item.getString("package"),
                x = item.getDouble("x").toFloat(),
                y = item.getDouble("y").toFloat(),
            )
        }
    }.getOrDefault(emptyList())

    fun savePlacements(placements: List<CanvasPlacement>) {
        val json = JSONArray()
        placements.forEach { placement ->
            json.put(JSONObject().apply {
                put("package", placement.packageName)
                put("x", placement.x.toDouble())
                put("y", placement.y.toDouble())
            })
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
            )
        }
    }.getOrDefault(emptyList())

    fun saveWidgets(widgets: List<WidgetPlacement>) {
        val json = JSONArray()
        widgets.forEach { widget ->
            json.put(JSONObject().apply {
                put("id", widget.appWidgetId)
                put("x", widget.x.toDouble())
                put("y", widget.y.toDouble())
            })
        }
        prefs.edit().putString(KEY_WIDGETS, json.toString()).apply()
    }

    fun loadSettings() = LauncherSettings(
        keepLastPosition = prefs.getBoolean(KEY_KEEP_POSITION, false),
        minZoom = prefs.getFloat(KEY_MIN_ZOOM, 0.35f),
        maxZoom = prefs.getFloat(KEY_MAX_ZOOM, 3.0f),
        graphicsMode = runCatching {
            GraphicsMode.valueOf(prefs.getString(KEY_GRAPHICS, GraphicsMode.MAXIMUM.name)!!)
        }.getOrDefault(GraphicsMode.MAXIMUM),
    )

    fun saveSettings(settings: LauncherSettings) {
        prefs.edit()
            .putBoolean(KEY_KEEP_POSITION, settings.keepLastPosition)
            .putFloat(KEY_MIN_ZOOM, settings.minZoom)
            .putFloat(KEY_MAX_ZOOM, settings.maxZoom)
            .putString(KEY_GRAPHICS, settings.graphicsMode.name)
            .apply()
    }

    fun loadCamera(): Pair<Float, Float> = prefs.getFloat(KEY_CAMERA_X, 0f) to prefs.getFloat(KEY_CAMERA_Y, 0f)
    fun saveCamera(x: Float, y: Float) {
        prefs.edit().putFloat(KEY_CAMERA_X, x).putFloat(KEY_CAMERA_Y, y).apply()
    }

    companion object {
        private const val KEY_FAVORITES = "favorites"
        private const val KEY_PLACEMENTS = "placements"
        private const val KEY_WIDGETS = "widgets"
        private const val KEY_KEEP_POSITION = "keep_position"
        private const val KEY_MIN_ZOOM = "min_zoom"
        private const val KEY_MAX_ZOOM = "max_zoom"
        private const val KEY_GRAPHICS = "graphics_mode"
        private const val KEY_CAMERA_X = "camera_x"
        private const val KEY_CAMERA_Y = "camera_y"
    }
}
