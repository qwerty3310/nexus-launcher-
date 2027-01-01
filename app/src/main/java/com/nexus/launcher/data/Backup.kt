package com.nexus.launcher.data

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

private const val MAX_ENTRY_BYTES = 24 * 1024 * 1024
private val FOLDER_PHOTO_NAME = Regex("folder_[A-Za-z0-9-]{1,36}\\.jpg")

/** Writes layout.json, the wallpaper and the folder photos into one zip file. */
fun writeBackup(store: LauncherStore, out: OutputStream) {
    ZipOutputStream(out).use { zip ->
        zip.putNextEntry(ZipEntry("layout.json"))
        zip.write(store.exportLayoutJson().toByteArray(Charsets.UTF_8))
        zip.closeEntry()
        val wallpaper = store.wallpaperFile()
        if (wallpaper.exists()) {
            zip.putNextEntry(ZipEntry("wallpaper.jpg"))
            wallpaper.inputStream().use { it.copyTo(zip) }
            zip.closeEntry()
        }
        store.loadFolders().filter { it.hasPhoto }.forEach { folder ->
            val photo = store.folderPhotoFile(folder.id)
            if (photo.exists()) {
                zip.putNextEntry(ZipEntry("folder_${folder.id}.jpg"))
                photo.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
    }
}

private fun readLimited(zip: ZipInputStream): ByteArray? {
    val buffer = ByteArray(16 * 1024)
    val out = ByteArrayOutputStream()
    while (true) {
        val read = zip.read(buffer)
        if (read < 0) break
        out.write(buffer, 0, read)
        if (out.size() > MAX_ENTRY_BYTES) return null
    }
    return out.toByteArray()
}

/** Restores a backup written by [writeBackup]. Only the known file names are accepted. Returns true on success. */
fun readBackup(store: LauncherStore, input: InputStream): Boolean {
    var layout: String? = null
    var wallpaper: ByteArray? = null
    val photos = HashMap<String, ByteArray>()
    try {
        ZipInputStream(input).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                val name = entry.name
                when {
                    name == "layout.json" -> layout = readLimited(zip)?.toString(Charsets.UTF_8)
                    name == "wallpaper.jpg" -> wallpaper = readLimited(zip)
                    FOLDER_PHOTO_NAME.matches(name) -> readLimited(zip)?.let { photos[name] = it }
                }
                entry = zip.nextEntry
            }
        }
    } catch (_: Exception) {
        return false
    }
    val text = layout ?: return false
    if (!store.importLayoutJson(text)) return false
    try {
        wallpaper?.let { store.wallpaperFile().writeBytes(it) }
        photos.forEach { (name, bytes) -> java.io.File(store.wallpaperFile().parentFile, name).writeBytes(bytes) }
    } catch (_: Exception) {
        return false
    }
    return true
}
