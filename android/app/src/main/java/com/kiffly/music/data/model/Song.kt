package com.kiffly.music.data.model

data class Song(
    val id: String,
    val title: String,
    val artist: String,
    val duration: String,
    val durationSeconds: Long = 0,
    val thumbnailUrl: String = "",
    val localFilePath: String? = null,
    val isDownloaded: Boolean = false,
    val isVideo: Boolean = false,
    val fileSize: Long = 0,
    val fileSizeFormatted: String = "",
    val dateAdded: Long = System.currentTimeMillis(),
    val channelId: String = "",
    val channelUrl: String = ""
)

data class DownloadTaskInfo(
    val taskId: String,
    val videoId: String,
    val title: String,
    val artist: String,
    val thumbnailUrl: String,
    val mediaType: String, // "audio" or "video"
    val quality: String,
    val status: String,    // "QUEUED", "DOWNLOADING", "CONVERTING", "COMPLETED", "FAILED", "CANCELLED"
    val percent: Float,
    val downloadedFormatted: String,
    val totalFormatted: String,
    val speedFormatted: String,
    val etaFormatted: String,
    val errorMessage: String? = null,
    val localSavedPath: String? = null
)

data class Playlist(
    val id: Long = 0,
    val name: String,
    val createdAt: Long = System.currentTimeMillis(),
    val trackCount: Int = 0
)

enum class RepeatMode {
    OFF,
    ALL,
    ONE
}
