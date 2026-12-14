package com.nexus.launcher.ui

import androidx.compose.ui.geometry.Offset
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt

/** Size of one desktop grid cell in world dp. Icons sit in the centre of a cell, cell borders are at half steps. */
internal const val GRID_X = 96f
internal const val GRID_Y = 104f

internal fun cellOf(world: Offset): Pair<Int, Int> =
    (world.x / GRID_X).roundToInt() to (world.y / GRID_Y).roundToInt()

internal fun cellCenter(cell: Pair<Int, Int>): Offset = Offset(cell.first * GRID_X, cell.second * GRID_Y)

/** All cells a rectangle (centre x/y, width, height in world dp) touches. */
internal fun widgetCells(x: Float, y: Float, w: Float, h: Float): Set<Pair<Int, Int>> {
    val x0 = floor((x - w / 2f) / GRID_X + 0.5f + 0.01f).toInt()
    val x1 = ceil((x + w / 2f) / GRID_X + 0.5f - 0.01f).toInt() - 1
    val y0 = floor((y - h / 2f) / GRID_Y + 0.5f + 0.01f).toInt()
    val y1 = ceil((y + h / 2f) / GRID_Y + 0.5f - 0.01f).toInt() - 1
    val cells = HashSet<Pair<Int, Int>>()
    for (cx in x0..max(x0, x1)) for (cy in y0..max(y0, y1)) cells.add(cx to cy)
    return cells
}

/** The free cell closest to the given world point. */
internal fun nearestFreeCell(target: Offset, taken: Set<Pair<Int, Int>>): Pair<Int, Int> {
    val start = cellOf(target)
    if (start !in taken) return start
    for (ring in 1..80) {
        var best: Pair<Int, Int>? = null
        var bestDistance = Float.MAX_VALUE
        for (dx in -ring..ring) {
            for (dy in -ring..ring) {
                if (max(abs(dx), abs(dy)) != ring) continue
                val candidate = (start.first + dx) to (start.second + dy)
                if (candidate in taken) continue
                val c = cellCenter(candidate)
                val distance = (c.x - target.x) * (c.x - target.x) + (c.y - target.y) * (c.y - target.y)
                if (distance < bestDistance) {
                    bestDistance = distance
                    best = candidate
                }
            }
        }
        if (best != null) return best
    }
    return start
}

/** Size snapped to whole cells inside [lo, hi]; fixed-size widgets (lo == hi) are left alone. */
internal fun snapDim(value: Float, step: Float, lo: Float, hi: Float): Float {
    if (hi <= lo + 0.5f) return value
    val minCells = ceil(lo / step).toInt().coerceAtLeast(1)
    val maxCells = floor(hi / step).toInt()
    var cells = (value / step).roundToInt().coerceAtLeast(1)
    cells = if (maxCells >= minCells) cells.coerceIn(minCells, maxCells) else minCells
    return cells * step
}

/** Moves a centre coordinate so that the near edge of an item of the given size lies on a grid line. */
internal fun snapCenterAxis(center: Float, size: Float, step: Float): Float {
    val left = center - size / 2f
    val snappedLeft = (((left / step) + 0.5f).roundToInt() - 0.5f) * step
    return snappedLeft + size / 2f
}
