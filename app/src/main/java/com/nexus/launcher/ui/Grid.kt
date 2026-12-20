package com.nexus.launcher.ui

import androidx.compose.ui.geometry.Offset
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Fine desktop grid, sizes in world dp. A normal shortcut covers 4x4 cells (96 x 104 dp),
 * the smallest one covers 2x2 cells. Widgets use the same cells.
 */
internal const val CELL_X = 24f
internal const val CELL_Y = 26f
internal const val ICON_CELLS = 4
internal const val MIN_ICON_CELLS = 2
internal const val MAX_ICON_CELLS = 6

internal typealias Cell = Pair<Int, Int>

/** Where a dragged shortcut would land: centre of its block in world dp and the block size in cells. */
internal data class DropTarget(val center: Offset, val cells: Int, val merge: Boolean = false)

/** Top-left cell of the n x n block whose centre is closest to [center]. */
internal fun blockOrigin(center: Offset, n: Int): Cell =
    ((center.x - n * CELL_X / 2f) / CELL_X).roundToInt() to ((center.y - n * CELL_Y / 2f) / CELL_Y).roundToInt()

internal fun blockCenter(origin: Cell, n: Int): Offset =
    Offset(origin.first * CELL_X + n * CELL_X / 2f, origin.second * CELL_Y + n * CELL_Y / 2f)

internal fun blockCells(origin: Cell, n: Int): Set<Cell> {
    val cells = HashSet<Cell>()
    for (dx in 0 until n) for (dy in 0 until n) cells.add((origin.first + dx) to (origin.second + dy))
    return cells
}

/** Cells covered by a rectangle given by its centre and size in world dp. */
internal fun rectCells(x: Float, y: Float, w: Float, h: Float): Set<Cell> {
    val x0 = floor((x - w / 2f) / CELL_X + 0.01f).toInt()
    val x1 = ceil((x + w / 2f) / CELL_X - 0.01f).toInt() - 1
    val y0 = floor((y - h / 2f) / CELL_Y + 0.01f).toInt()
    val y1 = ceil((y + h / 2f) / CELL_Y - 0.01f).toInt() - 1
    val cells = HashSet<Cell>()
    for (cx in x0..max(x0, x1)) for (cy in y0..max(y0, y1)) cells.add(cx to cy)
    return cells
}

/** Centre of the n x n block that sits exactly on the grid, closest to [center]. Overlaps are allowed. */
internal fun snapBlock(center: Offset, n: Int): Offset = blockCenter(blockOrigin(center, n), n)

/** Centre of the free n x n block closest to [target]. */
internal fun nearestFreeSpot(target: Offset, n: Int, taken: Set<Cell>): Offset {
    val start = blockOrigin(target, n)

    fun isFree(origin: Cell): Boolean {
        for (dx in 0 until n) for (dy in 0 until n) {
            if (((origin.first + dx) to (origin.second + dy)) in taken) return false
        }
        return true
    }

    if (isFree(start)) return blockCenter(start, n)
    var best: Cell? = null
    var bestDistance = Float.MAX_VALUE
    for (ring in 1..60) {
        for (dx in -ring..ring) {
            for (dy in -ring..ring) {
                if (max(abs(dx), abs(dy)) != ring) continue
                val candidate = (start.first + dx) to (start.second + dy)
                if (!isFree(candidate)) continue
                val c = blockCenter(candidate, n)
                val distance = (c.x - target.x) * (c.x - target.x) + (c.y - target.y) * (c.y - target.y)
                if (distance < bestDistance) {
                    bestDistance = distance
                    best = candidate
                }
            }
        }
        if (best != null) break
    }
    return blockCenter(best ?: start, n)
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
    return (left / step).roundToInt() * step + size / 2f
}
