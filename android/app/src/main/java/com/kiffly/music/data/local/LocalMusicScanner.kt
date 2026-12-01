package com.kiffly.music.data.local

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.storage.StorageManager
import android.provider.MediaStore
import android.util.Log
import com.kiffly.music.data.model.Song
import java.io.File

enum class FolderCategory(val id: String, val title: String, val description: String) {
    SD_CARD("sdcard", "Kartu Memori (SD Card)", "Folder lagu dan audio dari kartu memori eksternal"),
    MUSIC("music", "Koleksi Musik", "Folder lagu, album, dan musik favorit"),
    DOWNLOADS("downloads", "Hasil Unduhan", "Folder unduhan file audio dari internet"),
    RECORDINGS("recordings", "Rekaman & Media", "Folder rekaman suara, audio WhatsApp, dan media"),
    OTHER("other", "Folder Audio Lainnya", "Folder berisi file audio lainnya")
}

data class LocalFolder(
    val path: String,
    val name: String,
    val category: FolderCategory,
    val songs: List<Song>
)

object LocalMusicScanner {

    private const val MIN_SONG_FILE_BYTES = 512L * 1024L // Skip small ringtones/notifications (< 512 KB)
    private const val MIN_FOLDER_BYTES = 800L * 1024L // Only include folders with song-sized content (>= 800 KB)
    private const val MIN_SHORT_DURATION_MS = 25_000L // Skip short system tones/notifications (< 25s)

    private val AUDIO_EXTENSIONS = setOf(
        "mp3", "m4a", "aac", "wav", "ogg", "flac", "opus", "wma", "3gp"
    )

    private val SKIP_DIR_NAMES = setOf(
        "android", "dcim", "pictures", "movies", "documents", "lost.dir",
        "alarms", "alarm", "notifications", "notification", "ringtones", "ringtone",
        "podcasts", "cache", "thumbnails", ".thumbnails", "system", "ui",
        "sounds", "whatsapp voice notes", "whatsapp audio", "telegram audio"
    )

    private val EXCLUDED_PATH_KEYWORDS = listOf(
        "/alarms", "/alarm", "/notifications", "/notification",
        "/ringtones", "/ringtone", "/system/", "/product/", "/vendor/",
        "/miui/ringtone", "/whatsapp voice notes", "/.thumbnails",
        "/cache", "/lost.dir", "/android/data", "/android/obb",
        "/ui/", "/media/audio/notifications", "/media/audio/ringtones", "/media/audio/alarms"
    )

    private val TARGET_MUSIC_SUBDIRS = listOf(
        "Music", "Musik", "Lagu", "Download", "Downloads", "Audio", "Recordings", "MP3"
    )

    private fun isExcludedAudioPath(path: String?): Boolean {
        if (path.isNullOrBlank()) return false
        val lower = path.lowercase()
        if (lower.contains("/.")) return true
        return EXCLUDED_PATH_KEYWORDS.any { lower.contains(it) }
    }

    private fun isAudioFileName(name: String?): Boolean {
        if (name.isNullOrBlank()) return false
        val dotIdx = name.lastIndexOf('.')
        if (dotIdx < 0 || dotIdx == name.length - 1) return false
        return name.substring(dotIdx + 1).lowercase() in AUDIO_EXTENSIONS
    }

    private fun isRemovableSdCardPath(path: String, primaryRootPath: String?): Boolean {
        val normalized = path.lowercase()
        if (normalized.startsWith("/storage/emulated")) return false
        if (!primaryRootPath.isNullOrBlank() && normalized.startsWith(primaryRootPath.lowercase())) return false
        return normalized.startsWith("/storage/") ||
            normalized.startsWith("/mnt/") ||
            normalized.startsWith("sdcard:")
    }

    fun classifyFolder(path: String, folderName: String, primaryRootPath: String? = null): FolderCategory {
        if (isRemovableSdCardPath(path, primaryRootPath)) {
            return FolderCategory.SD_CARD
        }

        val fullPathLower = "$path/$folderName".lowercase()
        val nameLower = folderName.lowercase()

        return when {
            fullPathLower.contains("/download") || fullPathLower.contains("/unduhan") ||
                nameLower.contains("download") || nameLower.contains("unduhan") ||
                nameLower.contains("kfl") || nameLower.contains("kiffly") -> FolderCategory.DOWNLOADS

            fullPathLower.contains("/recording") || fullPathLower.contains("/rekam") ||
                fullPathLower.contains("/voice") || fullPathLower.contains("/whatsapp") ||
                fullPathLower.contains("/telegram") || fullPathLower.contains("/media/") ||
                nameLower.contains("record") || nameLower.contains("rekam") ||
                nameLower.contains("voice") || nameLower.contains("whatsapp") ||
                nameLower.contains("telegram") || nameLower.contains("podcast") -> FolderCategory.RECORDINGS

            fullPathLower.contains("/music") || fullPathLower.contains("/lagu") ||
                fullPathLower.contains("/song") || fullPathLower.contains("/album") ||
                nameLower.contains("music") || nameLower.contains("lagu") ||
                nameLower.contains("pop") || nameLower.contains("dangdut") ||
                nameLower.contains("rock") || nameLower.contains("karaoke") -> FolderCategory.MUSIC

            else -> FolderCategory.MUSIC
        }
    }

    @Suppress("DEPRECATION")
    fun scanFoldersWithMp3(context: Context): List<LocalFolder> {
        val folderMap = mutableMapOf<String, MutableList<Song>>()
        val folderTotalBytes = mutableMapOf<String, Long>()
        val seenFileKeys = mutableSetOf<String>()
        val primaryRootPath = runCatching { Environment.getExternalStorageDirectory()?.absolutePath }.getOrNull()

        // 1. Fast SQLite MediaStore query covering BOTH internal storage and mounted SD cards,
        // filtering out small ringtone/notification/alarm files
        queryMediaStoreFast(
            context = context,
            uri = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            folderMap = folderMap,
            folderTotalBytes = folderTotalBytes,
            seenFileKeys = seenFileKeys,
            primaryRootPath = primaryRootPath
        )

        // 2. Fast targeted filesystem scan (no deep crawl into system/ringtones/notifications/small files)
        try {
            scanTargetedDirectories(
                context = context,
                primaryRootPath = primaryRootPath,
                folderMap = folderMap,
                folderTotalBytes = folderTotalBytes,
                seenFileKeys = seenFileKeys
            )
        } catch (e: Exception) {
            Log.e("LocalMusicScanner", "Targeted scan error: ${e.message}")
        }

        // Return only folders containing song-sized audio files (>= 800 KB total or multiple songs)
        return folderMap.filter { (path, songs) ->
            songs.isNotEmpty() && !isExcludedAudioPath(path) && (folderTotalBytes[path] ?: 0L) >= MIN_FOLDER_BYTES
        }.map { (path, songs) ->
            val rawName = if (path.startsWith("sdcard:")) {
                path.removePrefix("sdcard:").substringAfterLast('/').ifBlank { "Kartu Memori" }
            } else {
                path.substringAfterLast('/').ifBlank {
                    if (isRemovableSdCardPath(path, primaryRootPath)) "Kartu Memori" else "Penyimpanan Internal"
                }
            }
            LocalFolder(
                path = path,
                name = rawName,
                category = classifyFolder(path, rawName, primaryRootPath),
                songs = songs.sortedBy { it.title.lowercase() }
            )
        }.sortedBy { it.name.lowercase() }
    }

    @Suppress("DEPRECATION")
    private fun queryMediaStoreFast(
        context: Context,
        uri: Uri,
        folderMap: MutableMap<String, MutableList<Song>>,
        folderTotalBytes: MutableMap<String, Long>,
        seenFileKeys: MutableSet<String>,
        primaryRootPath: String?
    ) {
        try {
            val projectionList = mutableListOf(
                MediaStore.Audio.Media._ID,
                MediaStore.Audio.Media.TITLE,
                MediaStore.Audio.Media.ARTIST,
                MediaStore.Audio.Media.DATA,
                MediaStore.Audio.Media.DISPLAY_NAME,
                MediaStore.Audio.Media.DURATION,
                MediaStore.Audio.Media.SIZE
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                projectionList.add(MediaStore.Audio.Media.RELATIVE_PATH)
                projectionList.add(MediaStore.Audio.Media.VOLUME_NAME)
            }

            val baseFilter = "${MediaStore.Audio.Media.SIZE} >= $MIN_SONG_FILE_BYTES AND " +
                "${MediaStore.Audio.Media.IS_RINGTONE} = 0 AND " +
                "${MediaStore.Audio.Media.IS_NOTIFICATION} = 0 AND " +
                "${MediaStore.Audio.Media.IS_ALARM} = 0"

            val selection = when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.R ->
                    "$baseFilter AND ${MediaStore.Audio.Media.IS_PENDING} = 0 AND ${MediaStore.Audio.Media.IS_TRASHED} = 0"
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q ->
                    "$baseFilter AND ${MediaStore.Audio.Media.IS_PENDING} = 0"
                else -> baseFilter
            }

            val sortOrder = "${MediaStore.Audio.Media.TITLE} ASC"

            context.contentResolver.query(uri, projectionList.toTypedArray(), selection, null, sortOrder)?.use { cursor ->
                val idCol = cursor.getColumnIndex(MediaStore.Audio.Media._ID)
                val titleCol = cursor.getColumnIndex(MediaStore.Audio.Media.TITLE)
                val artistCol = cursor.getColumnIndex(MediaStore.Audio.Media.ARTIST)
                val dataCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATA)
                val displayNameCol = cursor.getColumnIndex(MediaStore.Audio.Media.DISPLAY_NAME)
                val durCol = cursor.getColumnIndex(MediaStore.Audio.Media.DURATION)
                val sizeCol = cursor.getColumnIndex(MediaStore.Audio.Media.SIZE)
                val relPathCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.Audio.Media.RELATIVE_PATH)
                } else -1
                val volNameCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.Audio.Media.VOLUME_NAME)
                } else -1

                while (cursor.moveToNext()) {
                    val mediaId = if (idCol >= 0) cursor.getLong(idCol) else -1L
                    if (mediaId < 0L) continue

                    val sizeBytes = if (sizeCol >= 0) cursor.getLong(sizeCol) else 0L
                    if (sizeBytes < MIN_SONG_FILE_BYTES) continue

                    val durationMs = if (durCol >= 0) cursor.getLong(durCol) else 0L
                    if (durationMs in 1L until MIN_SHORT_DURATION_MS && sizeBytes < 1_024_000L) continue

                    val filePath = if (dataCol >= 0) cursor.getString(dataCol) else null
                    val displayName = if (displayNameCol >= 0) cursor.getString(displayNameCol) else null
                    val fileName = displayName?.takeIf { it.isNotBlank() }
                        ?: filePath?.substringAfterLast('/')
                        ?: continue

                    if (!isAudioFileName(fileName)) continue

                    val relPath = if (relPathCol >= 0) cursor.getString(relPathCol) else null
                    val rowVolName = if (volNameCol >= 0) cursor.getString(volNameCol) else null
                    val isExternalSdVolume = (!rowVolName.isNullOrBlank() && rowVolName != "external_primary") ||
                        (!filePath.isNullOrBlank() && isRemovableSdCardPath(filePath, primaryRootPath))

                    val parentPath = when {
                        !filePath.isNullOrBlank() && filePath.contains('/') -> filePath.substringBeforeLast('/')
                        !relPath.isNullOrBlank() -> {
                            val cleanRel = relPath.trimEnd('/')
                            if (isExternalSdVolume) "/storage/${rowVolName ?: "sdcard"}/$cleanRel"
                            else "/storage/emulated/0/$cleanRel"
                        }
                        isExternalSdVolume -> "sdcard:${rowVolName ?: "external"}"
                        else -> "/storage/emulated/0/Music"
                    }

                    if (isExcludedAudioPath(parentPath) || isExcludedAudioPath(filePath)) continue

                    // Deduplicate using pure string key (zero File syscalls)
                    val dedupKey = (filePath ?: "$parentPath/$fileName").lowercase()
                    if (!seenFileKeys.add(dedupKey)) continue

                    // Use MediaStore content:// URI for SD card (avoids Android 11+ FUSE File.exists restrictions),
                    // or direct path on primary storage if available
                    val contentUri = ContentUris.withAppendedId(uri, mediaId).toString()
                    val playablePath = if (isExternalSdVolume || filePath.isNullOrBlank()) contentUri else filePath

                    val fallbackTitle = fileName.substringBeforeLast('.')
                    val rawTitle = if (titleCol >= 0) cursor.getString(titleCol) else null
                    val title = rawTitle?.takeIf { it.isNotBlank() } ?: fallbackTitle
                    val rawArtist = if (artistCol >= 0) cursor.getString(artistCol) else null
                    val artist = rawArtist?.takeIf {
                        it.isNotBlank() && !it.contains("unknown", ignoreCase = true)
                    } ?: "Musik Lokal"
                    val durSec = if (durationMs > 0) durationMs / 1000L else 0L

                    folderTotalBytes[parentPath] = (folderTotalBytes[parentPath] ?: 0L) + sizeBytes
                    folderMap.getOrPut(parentPath) { mutableListOf() }.add(
                        Song(
                            id = "local_audio_${dedupKey.hashCode()}",
                            title = title,
                            artist = artist,
                            thumbnailUrl = "",
                            duration = formatDuration(durSec),
                            durationSeconds = durSec,
                            isDownloaded = true,
                            localFilePath = playablePath
                        )
                    )
                }
            }
        } catch (e: Exception) {
            Log.e("LocalMusicScanner", "MediaStore query error: ${e.message}")
        }
    }

    @Suppress("DEPRECATION")
    private fun scanTargetedDirectories(
        context: Context,
        primaryRootPath: String?,
        folderMap: MutableMap<String, MutableList<Song>>,
        folderTotalBytes: MutableMap<String, Long>,
        seenFileKeys: MutableSet<String>
    ) {
        val sdCardRoots = linkedMapOf<String, File>()
        val primaryTargetDirs = linkedMapOf<String, File>()

        // Primary internal storage: ONLY scan known music/download folders (maxDepth = 2)
        val primaryRoot = primaryRootPath?.let { File(it) }
        if (primaryRoot != null && primaryRoot.exists()) {
            for (sub in TARGET_MUSIC_SUBDIRS) {
                val dir = File(primaryRoot, sub)
                if (dir.exists() && dir.isDirectory) {
                    primaryTargetDirs[dir.absolutePath] = dir
                }
            }
        }

        // Discover removable SD card roots
        runCatching {
            context.getExternalFilesDirs(null).forEach { appDir ->
                val volumeRoot = appDir?.parentFile?.parentFile?.parentFile?.parentFile
                if (volumeRoot != null && volumeRoot.exists() && isRemovableSdCardPath(volumeRoot.absolutePath, primaryRootPath)) {
                    sdCardRoots[volumeRoot.absolutePath] = volumeRoot
                }
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching {
                val sm = context.getSystemService(Context.STORAGE_SERVICE) as? StorageManager
                sm?.storageVolumes?.forEach { volume ->
                    val dir = volume.directory
                    if (dir != null && dir.exists() && isRemovableSdCardPath(dir.absolutePath, primaryRootPath)) {
                        sdCardRoots[dir.absolutePath] = dir
                    }
                }
            }
        }
        runCatching {
            File("/storage").listFiles()?.forEach { child ->
                if (child.isDirectory && child.name != "emulated" && child.name != "self") {
                    sdCardRoots[child.absolutePath] = child
                }
            }
        }

        for (dir in primaryTargetDirs.values) {
            scanDirFast(dir, folderMap, folderTotalBytes, seenFileKeys, maxDepth = 2)
        }
        for (sdRoot in sdCardRoots.values) {
            scanDirFast(sdRoot, folderMap, folderTotalBytes, seenFileKeys, maxDepth = 2)
        }
    }

    private fun scanDirFast(
        dir: File,
        folderMap: MutableMap<String, MutableList<Song>>,
        folderTotalBytes: MutableMap<String, Long>,
        seenFileKeys: MutableSet<String>,
        maxDepth: Int
    ) {
        if (maxDepth <= 0 || !dir.isDirectory || isExcludedAudioPath(dir.absolutePath)) return
        val files = dir.listFiles() ?: return

        for (f in files) {
            if (f.isDirectory) {
                val nameLower = f.name.lowercase()
                if (!nameLower.startsWith(".") && nameLower !in SKIP_DIR_NAMES && !isExcludedAudioPath(f.absolutePath)) {
                    scanDirFast(f, folderMap, folderTotalBytes, seenFileKeys, maxDepth - 1)
                }
            } else if (f.isFile && isAudioFileName(f.name)) {
                val fileSize = f.length()
                if (fileSize < MIN_SONG_FILE_BYTES) continue

                val dedupKey = f.absolutePath.lowercase()
                if (!seenFileKeys.add(dedupKey)) continue

                val parentPath = dir.absolutePath
                folderTotalBytes[parentPath] = (folderTotalBytes[parentPath] ?: 0L) + fileSize
                folderMap.getOrPut(parentPath) { mutableListOf() }.add(
                    Song(
                        id = "local_audio_${dedupKey.hashCode()}",
                        title = f.nameWithoutExtension,
                        artist = "Musik Lokal",
                        thumbnailUrl = "",
                        duration = "00:00",
                        durationSeconds = 0L,
                        isDownloaded = true,
                        localFilePath = f.absolutePath
                    )
                )
            }
        }
    }

    private fun formatDuration(seconds: Long): String {
        if (seconds <= 0) return "00:00"
        val m = seconds / 60
        val s = seconds % 60
        return String.format("%02d:%02d", m, s)
    }
}
