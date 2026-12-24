package com.kiffly.music.data.repository

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import com.kiffly.music.data.local.KifflyDatabase
import com.kiffly.music.data.local.entities.DownloadedSongEntity
import com.kiffly.music.data.model.DownloadTaskInfo
import com.kiffly.music.data.model.Song
import com.kiffly.music.data.remote.ApiClient
import com.kiffly.music.player.AiSeparatorManager
import com.kiffly.music.player.YouTubeAudioCacheManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class DownloadRepository(
    private val context: Context,
    val apiClient: ApiClient,
    private val database: KifflyDatabase
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val songDao = database.songDao()
    private val directDownloader = YouTubeAudioCacheManager(context) { apiClient.baseUrl }
    val aiSeparatorManager = AiSeparatorManager(context, apiClient)
    private val runningJobs = ConcurrentHashMap<String, Job>()

    private val _tasks = MutableStateFlow<List<DownloadTaskInfo>>(emptyList())
    val tasks: StateFlow<List<DownloadTaskInfo>> = _tasks.asStateFlow()

    suspend fun startDownload(
        song: Song,
        mediaType: String, // "audio" or "video"
        quality: String,
        format: String = if (mediaType == "video") "mp4" else "m4a"
    ): Result<String> {
        return withContext(Dispatchers.IO) {
            try {
                if (song.id.startsWith("local_") || song.isDownloaded) {
                    return@withContext Result.failure(Exception("Lagu ini sudah tersimpan di perangkat"))
                }

                val normalizedFormat = format.lowercase().ifBlank { if (mediaType == "video") "mp4" else "m4a" }
                val taskId = UUID.randomUUID().toString().take(8)
                val newTask = DownloadTaskInfo(
                    taskId = taskId,
                    videoId = song.id,
                    title = song.title,
                    artist = song.artist,
                    thumbnailUrl = song.thumbnailUrl,
                    mediaType = mediaType,
                    quality = "${normalizedFormat.uppercase()} • $quality",
                    status = "DOWNLOADING",
                    percent = 0f,
                    downloadedFormatted = "0.0 MB",
                    totalFormatted = "",
                    speedFormatted = "Menghubungkan...",
                    etaFormatted = "--:--"
                )
                _tasks.value = listOf(newTask) + _tasks.value

                val job = scope.launch {
                    executeDirectDownload(taskId, song, mediaType, normalizedFormat, quality)
                }
                runningJobs[taskId] = job

                Result.success(taskId)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }

    private suspend fun executeDirectDownload(
        taskId: String,
        song: Song,
        mediaType: String,
        format: String,
        quality: String
    ) {
        try {
            val safeTitle = song.title
                .replace(Regex("[\\\\/*?:\"<>|]"), "")
                .trim()
                .ifBlank { song.id }
                .take(80)

            val isVideo = mediaType == "video"
            val ext = when {
                isVideo -> "mp4"
                format == "mp3" -> "mp3"
                else -> "m4a"
            }
            val dir = if (isVideo) {
                context.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: context.filesDir
            } else {
                context.getExternalFilesDir(Environment.DIRECTORY_MUSIC) ?: context.filesDir
            }
            if (!dir.exists()) dir.mkdirs()

            val targetFile = File(dir, "${safeTitle}_${song.id}.$ext")

            val success = if (isVideo) {
                val targetHeight = Regex("(\\d+)").find(quality)?.value?.toIntOrNull() ?: 720
                directDownloader.downloadDirectVideoMp4(
                    videoId = song.id,
                    targetHeight = targetHeight,
                    outputFile = targetFile,
                    onStatus = { newStatus ->
                        updateTask(taskId) {
                            it.copy(
                                status = newStatus,
                                speedFormatted = if (newStatus == "CONVERTING") "Menggabungkan audio & video..." else it.speedFormatted
                            )
                        }
                    },
                    onProgress = { dl, total, speed ->
                        updateProgress(taskId, dl, total, speed)
                    }
                )
            } else if (ext == "mp3") {
                val targetBitrate = Regex("(\\d+)").find(quality)?.value?.toIntOrNull() ?: 192
                directDownloader.downloadDirectAudioMp3(
                    videoId = song.id,
                    targetBitrateKbps = targetBitrate,
                    outputMp3File = targetFile,
                    onStatus = { newStatus ->
                        updateTask(taskId) {
                            it.copy(
                                status = newStatus,
                                speedFormatted = if (newStatus == "CONVERTING") "Mengonversi ke MP3 $targetBitrate kbps..." else it.speedFormatted
                            )
                        }
                    },
                    onProgress = { dl, total, speed ->
                        val scaledPct = if (total > 0L) ((dl * 80f) / total).coerceIn(0f, 80f) else 0f
                        updateTask(taskId) {
                            it.copy(
                                status = "DOWNLOADING",
                                percent = scaledPct,
                                downloadedFormatted = formatBytes(dl),
                                totalFormatted = if (total > 0L) formatBytes(total) else "",
                                speedFormatted = formatSpeed(speed)
                            )
                        }
                    },
                    onConvertProgress = { convPct ->
                        val totalPct = (80f + (convPct * 0.19f)).coerceIn(80f, 99f)
                        updateTask(taskId) {
                            it.copy(
                                status = "CONVERTING",
                                percent = totalPct,
                                speedFormatted = "Mengonversi ke MP3 $targetBitrate kbps (${convPct.toInt()}%)"
                            )
                        }
                    }
                )
            } else {
                val preferDataSaver = quality.contains("48") || quality.contains("Hemat", ignoreCase = true)
                directDownloader.downloadDirectAudio(
                    videoId = song.id,
                    preferDataSaver = preferDataSaver,
                    outputFile = targetFile,
                    onProgress = { dl, total, speed ->
                        updateProgress(taskId, dl, total, speed)
                    }
                )
            }

            if (success && targetFile.exists() && targetFile.length() > 8_192L) {
                val fileSize = targetFile.length()
                val sizeFormatted = formatBytes(fileSize)

                // Also publish a copy into public Music/Movies folder on Android 10+ so it appears in File Manager
                exportToPublicMediaStore(targetFile, safeTitle, song.artist, isVideo, ext)

                val entityId = if (isVideo) "${song.id}_video" else "${song.id}_$ext"
                val entity = DownloadedSongEntity(
                    id = entityId,
                    title = song.title,
                    artist = song.artist,
                    duration = song.duration,
                    durationSeconds = song.durationSeconds,
                    thumbnailUrl = song.thumbnailUrl,
                    localFilePath = targetFile.absolutePath,
                    isVideo = isVideo,
                    fileSize = fileSize,
                    fileSizeFormatted = sizeFormatted,
                    dateDownloaded = System.currentTimeMillis()
                )
                songDao.insertSong(entity)

                updateTask(taskId) {
                    it.copy(
                        status = "COMPLETED",
                        percent = 100f,
                        downloadedFormatted = sizeFormatted,
                        totalFormatted = sizeFormatted,
                        speedFormatted = "Selesai (${ext.uppercase()})",
                        etaFormatted = "00:00",
                        localSavedPath = targetFile.absolutePath
                    )
                }
            } else {
                updateTask(taskId) {
                    it.copy(
                        status = "FAILED",
                        errorMessage = "Gagal mengunduh berkas dari YouTube. Coba ulangi beberapa saat lagi."
                    )
                }
            }
        } catch (e: CancellationException) {
            updateTask(taskId) {
                it.copy(status = "CANCELLED", errorMessage = "Dibatalkan oleh pengguna")
            }
        } catch (e: Exception) {
            Log.e("DownloadRepo", "Download error for ${song.id}: ${e.message}", e)
            updateTask(taskId) {
                it.copy(
                    status = "FAILED",
                    errorMessage = e.localizedMessage ?: "Gagal mengunduh media"
                )
            }
        } finally {
            runningJobs.remove(taskId)
        }
    }

    private fun updateProgress(taskId: String, downloaded: Long, total: Long, speedBps: Long) {
        val pct = if (total > 0L) ((downloaded * 100f) / total).coerceIn(0f, 99f) else 0f
        val etaSec = if (total > downloaded && speedBps > 0L) ((total - downloaded) / speedBps) else 0L
        updateTask(taskId) {
            it.copy(
                status = "DOWNLOADING",
                percent = pct,
                downloadedFormatted = formatBytes(downloaded),
                totalFormatted = if (total > 0L) formatBytes(total) else "",
                speedFormatted = formatSpeed(speedBps),
                etaFormatted = if (etaSec > 0L) formatEta(etaSec) else "--:--"
            )
        }
    }

    private fun exportToPublicMediaStore(sourceFile: File, title: String, artist: String, isVideo: Boolean, ext: String) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        try {
            val resolver = context.contentResolver
            val mime = when {
                isVideo -> "video/mp4"
                ext == "mp3" -> "audio/mpeg"
                else -> "audio/mp4"
            }
            val collection = if (isVideo) {
                MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            } else {
                MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            }
            val relPath = if (isVideo) {
                "${Environment.DIRECTORY_MOVIES}/Aksesibel Music Player"
            } else {
                "${Environment.DIRECTORY_MUSIC}/Aksesibel Music Player"
            }
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, sourceFile.name)
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, relPath)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
                if (!isVideo) {
                    put(MediaStore.Audio.Media.TITLE, title)
                    put(MediaStore.Audio.Media.ARTIST, artist)
                    put(MediaStore.Audio.Media.IS_MUSIC, 1)
                }
            }
            val itemUri = resolver.insert(collection, values) ?: return
            resolver.openOutputStream(itemUri)?.use { out ->
                sourceFile.inputStream().use { input ->
                    input.copyTo(out)
                }
            }
            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            resolver.update(itemUri, values, null, null)
        } catch (e: Exception) {
            Log.w("DownloadRepo", "Public MediaStore export skipped: ${e.message}")
        }
    }

    suspend fun savePreparedAudioFile(
        sourceFile: File,
        title: String,
        artist: String,
        duration: String,
        durationSeconds: Long,
        thumbnailUrl: String,
        uniqueId: String
    ): Result<File> = withContext(Dispatchers.IO) {
        try {
            if (!sourceFile.exists() || sourceFile.length() <= 1024L) {
                return@withContext Result.failure(Exception("File hasil pemisahan tidak valid"))
            }
            val safeTitle = title
                .replace(Regex("[\\\\/*?:\"<>|]"), "")
                .trim()
                .ifBlank { uniqueId }
                .take(80)
            val ext = sourceFile.extension.lowercase().ifBlank { "mp3" }
            val dir = context.getExternalFilesDir(Environment.DIRECTORY_MUSIC) ?: context.filesDir
            if (!dir.exists()) dir.mkdirs()

            val targetFile = File(dir, "${safeTitle}_${uniqueId}.$ext")
            sourceFile.copyTo(targetFile, overwrite = true)
            exportToPublicMediaStore(targetFile, safeTitle, artist, isVideo = false, ext = ext)

            val fileSize = targetFile.length()
            val entity = DownloadedSongEntity(
                id = uniqueId,
                title = title,
                artist = artist,
                duration = duration,
                durationSeconds = durationSeconds,
                thumbnailUrl = thumbnailUrl,
                localFilePath = targetFile.absolutePath,
                isVideo = false,
                fileSize = fileSize,
                fileSizeFormatted = formatBytes(fileSize),
                dateDownloaded = System.currentTimeMillis()
            )
            songDao.insertSong(entity)
            Result.success(targetFile)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun cancelTask(taskId: String) {
        withContext(Dispatchers.IO) {
            runningJobs.remove(taskId)?.cancel()
            updateTask(taskId) {
                it.copy(status = "CANCELLED", errorMessage = "Dibatalkan oleh pengguna")
            }
        }
    }

    private fun updateTask(taskId: String, transform: (DownloadTaskInfo) -> DownloadTaskInfo) {
        _tasks.value = _tasks.value.map {
            if (it.taskId == taskId) transform(it) else it
        }
    }

    private fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 MB"
        val mb = bytes / (1024.0 * 1024.0)
        return String.format(Locale.US, "%.1f MB", mb)
    }

    private fun formatSpeed(bps: Long): String {
        if (bps <= 0L) return ""
        val kbps = bps / 1024.0
        return if (kbps >= 1024.0) {
            String.format(Locale.US, "%.1f MB/s", kbps / 1024.0)
        } else {
            String.format(Locale.US, "%.0f KB/s", kbps)
        }
    }

    private fun formatEta(seconds: Long): String {
        val m = seconds / 60
        val s = seconds % 60
        return String.format(Locale.US, "%02d:%02d", m, s)
    }
}
