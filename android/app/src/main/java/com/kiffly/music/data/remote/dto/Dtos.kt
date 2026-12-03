package com.kiffly.music.data.remote.dto

import com.google.gson.annotations.SerializedName
import com.kiffly.music.data.model.Song

data class SearchResponseDto(
    val success: Boolean,
    val query: String?,
    val count: Int,
    val results: List<TrackDto>
)

data class TrackDto(
    val id: String,
    val title: String,
    val artist: String,
    val thumbnailUrl: String,
    val duration: String,
    val durationSeconds: Long = 0,
    val publishedAt: String? = null
) {
    fun toSong(): Song {
        return Song(
            id = id,
            title = title,
            artist = artist,
            duration = duration,
            durationSeconds = durationSeconds,
            thumbnailUrl = thumbnailUrl,
            isDownloaded = false
        )
    }
}

data class VideoInfoResponseDto(
    val success: Boolean,
    val data: VideoDataDto
)

data class VideoDataDto(
    val id: String,
    val title: String,
    val artist: String,
    val thumbnailUrl: String,
    val duration: String,
    val durationSeconds: Long,
    val viewCount: Long,
    val audio: AudioFormatDto?,
    val videoResolutions: List<String>
)

data class AudioFormatDto(
    val format: String,
    val quality: String,
    val approxSize: String,
    val approxSizeBytes: Long
)

data class DownloadRequestDto(
    val videoId: String,
    val mediaType: String,
    val quality: String,
    val title: String,
    val artist: String,
    val thumbnailUrl: String
)

data class DownloadResponseDto(
    val success: Boolean,
    val taskId: String,
    val status: String,
    val task: TaskDto?
)

data class TaskListResponseDto(
    val success: Boolean,
    val tasks: List<TaskDto>
)

data class TaskStatusResponseDto(
    val success: Boolean,
    val task: TaskDto
)

data class TaskDto(
    val taskId: String,
    val videoId: String,
    val mediaType: String,
    val quality: String,
    val title: String,
    val artist: String,
    val thumbnailUrl: String,
    val status: String,
    val percent: Float,
    val downloadedFormatted: String?,
    val totalFormatted: String?,
    val speedFormatted: String?,
    val etaFormatted: String?,
    val errorMessage: String?,
    val result: TaskResultDto?,
    val createdAt: Double
)

data class TaskResultDto(
    val filename: String,
    val filepath: String,
    val filesize: Long,
    val filesizeFormatted: String,
    val mediaType: String,
    val format: String,
    val title: String,
    val artist: String,
    val duration: String,
    val durationSeconds: Long,
    val thumbnailUrl: String
)

data class HealthResponseDto(
    val status: String,
    val download_dir: String?,
    val youtube_api_configured: Boolean
)

data class CancelResponseDto(
    val success: Boolean,
    val message: String? = null
)

data class StreamInfoResponseDto(
    val success: Boolean,
    val data: StreamDataDto
)

data class StreamDataDto(
    val id: String,
    val title: String,
    val artist: String,
    val thumbnailUrl: String,
    val duration: String,
    val durationSeconds: Long,
    val streamUrl: String?
)

data class SeparationEnginesResponseDto(
    val success: Boolean,
    val engines: SeparationEnginesDto
)

data class SeparationEnginesDto(
    val mdx: Boolean = false,
    val demucs: Boolean = false,
    val ffmpeg: Boolean = false,
    val device: String = "cpu",
    val recommendedEngine: String = "none",
    val ready: Boolean = false
)

data class SeparationStartResponseDto(
    val success: Boolean,
    val jobId: String,
    val status: String,
    val engineUsed: String = "",
    val job: SeparationJobDto? = null
)

data class SeparationStatusResponseDto(
    val success: Boolean,
    val job: SeparationJobDto
)

data class SeparationJobDto(
    val jobId: String,
    val title: String,
    val engineRequested: String = "auto",
    val engineUsed: String = "",
    val mode: String = "2stems",
    val status: String,
    val progress: Float = 0f,
    val step: String = "",
    val error: String? = null,
    val stems: List<StemResultDto> = emptyList()
)

data class StemResultDto(
    val id: String,
    val label: String,
    val filename: String,
    val sizeBytes: Long = 0L,
    val url: String
)

