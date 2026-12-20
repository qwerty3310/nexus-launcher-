package com.nexus.launcher.data

/**
 * A folder lives in one shared registry. It can be shown on the desktop (a [CanvasPlacement] with folderId)
 * and/or in Favorites and the Dock (a [FavFolder] reference); both show the same apps.
 * An app belongs to at most one folder, and an app inside a folder is never also a separate shortcut on the desktop
 * (in Favorites and the Dock it may be both).
 */
data class Folder(
    val id: String,
    val name: String,
    val packages: List<String>,
    /** false = scrolling grid, true = pages of nine. */
    val paged: Boolean = false,
    val hasPhoto: Boolean = false,
)

data class Layout(
    val favorites: List<FavEntry>,
    val placements: List<CanvasPlacement>,
    val folders: List<Folder>,
)

fun Layout.folderOf(pkg: String): Folder? = folders.firstOrNull { pkg in it.packages }

/**
 * Brings the layout back to a consistent state: removes uninstalled apps and duplicates, keeps every app in at most
 * one folder, drops folders nobody shows, dissolves folders with one app, and keeps folder apps off the desktop.
 * [installed] = null skips the "is installed" checks (used before the app list is known).
 */
fun Layout.normalized(installed: Set<String>?): Layout {
    val shownIds = HashSet<String>()
    favorites.forEach { if (it is FavFolder) shownIds.add(it.id) }
    placements.forEach { placement -> placement.folderId?.let { shownIds.add(it) } }

    val seenInFolder = HashSet<String>()
    val liveFolders = ArrayList<Folder>()
    val dissolved = HashMap<String, String?>() // folder id -> its single remaining app (null if empty)
    for (folder in folders) {
        if (folder.id !in shownIds) continue
        val kept = folder.packages.filter { (installed == null || it in installed) && seenInFolder.add(it) }
        when {
            kept.isEmpty() -> dissolved[folder.id] = null
            kept.size == 1 -> dissolved[folder.id] = kept[0]
            else -> liveFolders.add(folder.copy(packages = kept))
        }
    }
    val liveIds = liveFolders.map { it.id }.toSet()

    val seenTop = HashSet<String>()
    val seenFolderRefs = HashSet<String>()
    val fav = ArrayList<FavEntry>()
    for (entry in favorites) {
        when (entry) {
            is FavApp -> if ((installed == null || entry.packageName in installed) && seenTop.add(entry.packageName)) fav.add(entry)
            is FavFolder -> {
                val single = dissolved[entry.id]
                when {
                    entry.id in liveIds -> if (seenFolderRefs.add(entry.id)) fav.add(entry)
                    single != null -> if (seenTop.add(single)) fav.add(FavApp(single))
                }
            }
        }
    }

    val inFolder = liveFolders.flatMap { it.packages }.toSet()
    val result = LinkedHashMap<String, CanvasPlacement>()
    for (placement in placements) {
        val folderId = placement.folderId
        val item: CanvasPlacement? = when {
            folderId != null -> {
                val single = dissolved[folderId]
                when {
                    folderId in liveIds -> placement
                    single != null -> CanvasPlacement(single, placement.x, placement.y, placement.sizeCells)
                    else -> null
                }
            }
            installed != null && placement.packageName !in installed -> null
            placement.packageName in inFolder -> null
            else -> placement
        }
        if (item != null) {
            result.remove(item.key)
            result[item.key] = item // the last one wins and is drawn on top
        }
    }
    return Layout(fav, result.values.toList(), liveFolders)
}

/** Puts the app into the folder (taking it out of any other folder and off the desktop). */
fun Layout.addAppToFolder(folderId: String, pkg: String): Layout {
    val target = folders.firstOrNull { it.id == folderId } ?: return this
    if (pkg in target.packages) return this
    return copy(
        folders = folders.map { folder ->
            when {
                folder.id == folderId -> folder.copy(packages = folder.packages + pkg)
                pkg in folder.packages -> folder.copy(packages = folder.packages.filter { it != pkg })
                else -> folder
            }
        },
        placements = placements.filterNot { it.folderId == null && it.packageName == pkg },
    )
}

fun Layout.leaveFolder(pkg: String): Layout =
    copy(folders = folders.map { if (pkg in it.packages) it.copy(packages = it.packages.filter { p -> p != pkg }) else it })

/** The dragged app was dropped exactly on a desktop shortcut: a new folder, or into an existing one. */
fun Layout.mergeOnCanvas(targetKey: String, draggedPkg: String, newId: String, name: String): Layout {
    val target = placements.firstOrNull { it.key == targetKey } ?: return this
    val targetFolder = target.folderId
    if (targetFolder != null) return addAppToFolder(targetFolder, draggedPkg)
    if (target.packageName == draggedPkg) return this
    val folder = Folder(newId, name, listOf(target.packageName, draggedPkg))
    val moved = setOf(draggedPkg, target.packageName)
    return copy(
        placements = placements.mapNotNull { placement ->
            when {
                placement.key == targetKey -> CanvasPlacement("", placement.x, placement.y, placement.sizeCells, newId)
                placement.folderId == null && placement.packageName == draggedPkg -> null
                else -> placement
            }
        },
        folders = folders.map { f -> f.copy(packages = f.packages.filter { it !in moved }) } + folder,
    )
}

/** The dragged app was dropped on a Dock slot / Favorites tile: same idea on the favorites list. */
fun Layout.mergeOnFavorites(
    targetKey: String,
    draggedPkg: String,
    newId: String,
    name: String,
    consumeDraggedFavorite: Boolean,
): Layout {
    val target = favorites.firstOrNull { it.key == targetKey } ?: return this
    var out = this
    when (target) {
        is FavFolder -> out = out.addAppToFolder(target.id, draggedPkg)
        is FavApp -> {
            if (target.packageName == draggedPkg) return this
            val folder = Folder(newId, name, listOf(target.packageName, draggedPkg))
            val moved = setOf(draggedPkg, target.packageName)
            out = out.copy(
                favorites = out.favorites.map { if (it.key == targetKey) FavFolder(newId) else it },
                folders = out.folders.map { f -> f.copy(packages = f.packages.filter { it !in moved }) } + folder,
                placements = out.placements.filterNot { it.folderId == null && it.packageName in moved },
            )
        }
    }
    if (consumeDraggedFavorite) {
        out = out.copy(favorites = out.favorites.filterNot { it is FavApp && it.packageName == draggedPkg })
    }
    return out
}

/** New folder shown on the desktop at [canvas] and/or in Favorites at [favoriteIndex]. */
fun Layout.createFolder(
    id: String,
    name: String,
    pkgs: List<String>,
    canvas: CanvasPlacement?,
    favoriteIndex: Int?,
): Layout {
    var fav = favorites
    if (favoriteIndex != null) {
        fav = fav.toMutableList().apply { add(favoriteIndex.coerceIn(0, size), FavFolder(id)) }
    }
    var placed = placements.filterNot { it.folderId == null && it.packageName in pkgs }
    if (canvas != null) placed = placed + canvas.copy(packageName = "", folderId = id)
    val others = folders.map { f -> f.copy(packages = f.packages.filter { it !in pkgs }) }
    return Layout(fav, placed, others + Folder(id, name, pkgs))
}

/**
 * Takes the app out of the folder. With [canvas] it becomes a desktop shortcut; otherwise it is put into
 * Favorites right after the folder (when the folder is shown there and the app is not already there).
 */
fun Layout.releaseApp(folderId: String, pkg: String, canvas: CanvasPlacement?): Layout {
    val folder = folders.firstOrNull { it.id == folderId } ?: return this
    if (pkg !in folder.packages) return this
    var fav = favorites
    if (canvas == null) {
        val index = fav.indexOfFirst { it is FavFolder && it.id == folderId }
        if (index >= 0 && fav.none { it is FavApp && it.packageName == pkg }) {
            fav = fav.toMutableList().apply { add(index + 1, FavApp(pkg)) }
        }
    }
    val placed = if (canvas != null) {
        placements.filterNot { it.folderId == null && it.packageName == pkg } + canvas
    } else {
        placements
    }
    return Layout(
        fav,
        placed,
        folders.map { if (it.id == folderId) it.copy(packages = it.packages.filter { p -> p != pkg }) else it },
    )
}

/** Disbands the folder: its apps appear where the folder was (Favorites and/or the given desktop spots). */
fun Layout.dissolve(folderId: String, canvasApps: List<CanvasPlacement>): Layout {
    val folder = folders.firstOrNull { it.id == folderId } ?: return this
    val fav = favorites.flatMap { entry ->
        if (entry is FavFolder && entry.id == folderId) folder.packages.map { FavApp(it) } else listOf(entry)
    }
    return Layout(
        fav,
        placements.filterNot { it.folderId == folderId } + canvasApps,
        folders.filterNot { it.id == folderId },
    )
}

fun Layout.updateFolder(id: String, name: String, pkgs: List<String>, releasedOnCanvas: List<CanvasPlacement>): Layout {
    val old = folders.firstOrNull { it.id == id } ?: return this
    var out = copy(folders = folders.map { if (it.id == id) it.copy(name = name) else it })
    for (pkg in pkgs) if (pkg !in old.packages) out = out.addAppToFolder(id, pkg)
    for (pkg in old.packages.filter { it !in pkgs }) {
        out = out.releaseApp(id, pkg, releasedOnCanvas.firstOrNull { it.packageName == pkg })
    }
    return out
}

fun Layout.reorderInFolder(folderId: String, pkg: String, toIndex: Int): Layout = copy(
    folders = folders.map { folder ->
        if (folder.id != folderId || pkg !in folder.packages) {
            folder
        } else {
            val rest = folder.packages.filter { it != pkg }
            folder.copy(packages = rest.toMutableList().apply { add(toIndex.coerceIn(0, size), pkg) })
        }
    },
)

fun Layout.updateFolderMeta(id: String, update: (Folder) -> Folder): Layout =
    copy(folders = folders.map { if (it.id == id) update(it) else it })
