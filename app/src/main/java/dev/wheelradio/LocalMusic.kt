package dev.wheelradio

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.storage.StorageManager
import android.provider.MediaStore
import androidx.documentfile.provider.DocumentFile
import java.io.File

/** Finds audio files on the head unit's storage and on USB sticks. Call from a background thread. */
object LocalMusic {
    private val audioExt = setOf("mp3", "m4a", "aac", "flac", "ogg", "opus", "wav", "wma", "ape")

    /**
     * Everything Android's media scanner has indexed, on internal storage and every mounted USB volume. The file
     * paths, where the scanner gives them, go into [paths] (see [merge]).
     */
    fun scanMediaStore(context: Context, paths: MutableSet<String>? = null): List<Station> {
        val result = ArrayList<Station>()
        for (volume in MediaStore.getExternalVolumeNames(context)) {
            val source = if (volume == MediaStore.VOLUME_EXTERNAL_PRIMARY) "Device" else "USB"
            val collection = MediaStore.Audio.Media.getContentUri(volume)
            val projection = arrayOf(
                MediaStore.Audio.Media._ID,
                MediaStore.Audio.Media.TITLE,
                MediaStore.Audio.Media.ARTIST,
                MediaStore.Audio.Media.DISPLAY_NAME,
                @Suppress("DEPRECATION") MediaStore.Audio.Media.DATA,
            )
            runCatching {
                context.contentResolver.query(
                    collection, projection, null, null, MediaStore.Audio.Media.TITLE + " ASC"
                )?.use { c ->
                    val idCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                    val titleCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                    val artistCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                    val nameCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
                    @Suppress("DEPRECATION") val dataCol = c.getColumnIndex(MediaStore.Audio.Media.DATA)
                    while (c.moveToNext()) {
                        if (paths != null && dataCol >= 0) c.getString(dataCol)?.takeIf { it.isNotBlank() }?.let(paths::add)
                        val uri = ContentUris.withAppendedId(collection, c.getLong(idCol))
                        val title = c.getString(titleCol)?.takeIf { it.isNotBlank() } ?: c.getString(nameCol) ?: "?"
                        val artist = c.getString(artistCol)?.takeIf { it != "<unknown>" } ?: ""
                        result += Station(
                            id = "local:$uri", name = title, url = uri.toString(),
                            subtitle = listOf(source, artist).filter { it.isNotBlank() }.joinToString(" · "),
                            local = true,
                        )
                    }
                }
            }
        }
        return result
    }

    /** Fallback when the media scanner doesn't index the USB stick: walk a folder the user picked. */
    fun scanFolder(context: Context, tree: Uri): List<Station> {
        if (tree.scheme == "file") return scanDirectory(File(tree.path ?: return emptyList()))
        val root = DocumentFile.fromTreeUri(context, tree) ?: return emptyList()
        val result = ArrayList<Station>()
        fun walk(dir: DocumentFile, depth: Int) {
            if (depth > 6 || result.size >= 3000) return
            for (f in dir.listFiles().sortedBy { it.name?.lowercase() }) {
                if (f.isDirectory) walk(f, depth + 1)
                else {
                    val name = f.name ?: continue
                    val isAudio = f.type?.startsWith("audio/") == true ||
                        name.substringAfterLast('.', "").lowercase() in audioExt
                    if (isAudio) result += Station(
                        id = "local:${f.uri}", name = name.substringBeforeLast('.'), url = f.uri.toString(),
                        subtitle = "Folder · " + (dir.name ?: ""), local = true,
                    )
                }
            }
        }
        walk(root, 0)
        return result
    }

    /**
     * The Music tab's list: the picked folder's songs, then the media scanner's. A song in the folder that the
     * scanner also indexed (same file path) is listed once, the scanner's way, with its title and artist tags.
     * Seen on the emulator: picking an indexed folder listed every song twice.
     */
    fun merge(fromFolder: List<Station>, fromStore: List<Station>, storePaths: Set<String>): List<Station> {
        val indexed = storePaths.mapTo(HashSet()) { File(it).absolutePath }
        fun indexedFile(s: Station) = Uri.parse(s.url).takeIf { it.scheme == "file" }?.path
            ?.let { File(it).absolutePath in indexed } == true
        return (fromFolder.filterNot(::indexedFile) + fromStore).distinctBy { it.id }
    }

    fun isAudioName(name: String) = name.substringAfterLast('.', "").lowercase() in audioExt

    /**
     * A folder picked in the app's own folder browser (a `file://` URI). BYD DiLink blocks Android's document
     * picker ("Multimedia system does not support this operation"), so the app lists the folders itself.
     */
    fun scanDirectory(root: File): List<Station> {
        val result = ArrayList<Station>()
        fun walk(dir: File, depth: Int) {
            if (depth > 6 || result.size >= 3000) return
            val children = dir.listFiles() ?: return
            for (f in children.sortedBy { it.name.lowercase() }) {
                if (f.name.startsWith(".")) continue
                if (f.isDirectory) walk(f, depth + 1)
                else if (isAudioName(f.name)) result += Station(
                    id = "local:${Uri.fromFile(f)}", name = f.name.substringBeforeLast('.'), url = Uri.fromFile(f).toString(),
                    subtitle = "Folder · " + dir.name, local = true,
                )
            }
        }
        walk(root, 0)
        return result
    }

    /** A place the folder browser starts from: the head unit's own storage (empty [label]) or a USB stick / SD card. */
    data class StorageRoot(val label: String, val dir: File, val removable: Boolean)

    /** Internal storage first, then every mounted USB stick / SD card that the app can read. */
    fun storageRoots(context: Context): List<StorageRoot> {
        val roots = ArrayList<StorageRoot>()
        fun add(label: String, dir: File?, removable: Boolean) {
            if (dir == null || !dir.isDirectory || !dir.canRead()) return
            val path = runCatching { dir.canonicalPath }.getOrDefault(dir.absolutePath)
            if (roots.none { runCatching { it.dir.canonicalPath }.getOrDefault(it.dir.absolutePath) == path }) {
                roots += StorageRoot(label, dir, removable)
            }
        }
        @Suppress("DEPRECATION")
        add("", Environment.getExternalStorageDirectory(), false)
        val sm = context.getSystemService(StorageManager::class.java)
        sm?.storageVolumes?.forEach { v ->
            val dir = if (Build.VERSION.SDK_INT >= 30) v.directory
            else runCatching { v.javaClass.getMethod("getPathFile").invoke(v) as File }.getOrNull()
            add(v.getDescription(context) ?: dir?.name ?: "USB", dir, v.isRemovable)
        }
        // Volumes StorageManager doesn't report: what /storage holds, and the volumes of the app's own folders.
        File("/storage").listFiles()?.filter { it.name != "self" && it.name != "emulated" }?.sortedBy { it.name }
            ?.forEach { add("USB · ${it.name}", it, true) }
        context.getExternalFilesDirs(null).drop(1).filterNotNull().forEach { appDir ->
            val root = appDir.absolutePath.substringBefore("/Android/", "")
            if (root.isNotEmpty()) add("USB · ${File(root).name}", File(root), true)
        }
        return roots
    }

    /** The visible sub-folders of [dir], by name. */
    fun subfolders(dir: File): List<File> =
        dir.listFiles()?.filter { it.isDirectory && !it.name.startsWith(".") }?.sortedBy { it.name.lowercase() }.orEmpty()

    /** Audio files right in [dir] (not in its sub-folders). */
    fun audioFilesIn(dir: File): Int = dir.listFiles()?.count { it.isFile && isAudioName(it.name) } ?: 0
}
