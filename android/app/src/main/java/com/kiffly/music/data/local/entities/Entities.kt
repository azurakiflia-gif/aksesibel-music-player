package com.kiffly.music.data.local.entities

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.kiffly.music.data.model.Song

@Entity(tableName = "downloaded_songs")
data class DownloadedSongEntity(
    @PrimaryKey
    val id: String, // video ID or unique file ID
    val title: String,
    val artist: String,
    val duration: String,
    val durationSeconds: Long = 0,
    val thumbnailUrl: String = "",
    val localFilePath: String,
    val isVideo: Boolean = false,
    val fileSize: Long = 0,
    val fileSizeFormatted: String = "",
    val dateDownloaded: Long = System.currentTimeMillis()
) {
    fun toSong(): Song {
        return Song(
            id = id,
            title = title,
            artist = artist,
            duration = duration,
            durationSeconds = durationSeconds,
            thumbnailUrl = thumbnailUrl,
            localFilePath = localFilePath,
            isDownloaded = true,
            isVideo = isVideo,
            fileSize = fileSize,
            fileSizeFormatted = fileSizeFormatted,
            dateAdded = dateDownloaded
        )
    }
}

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val name: String,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "playlist_songs",
    primaryKeys = ["playlistId", "songId"]
)
data class PlaylistSongCrossRef(
    val playlistId: Long,
    val songId: String,
    val songTitle: String,
    val songArtist: String,
    val songDuration: String,
    val songThumbnail: String,
    val localFilePath: String? = null,
    val isDownloaded: Boolean = false,
    val addedAt: Long = System.currentTimeMillis()
) {
    fun toSong(): Song {
        return Song(
            id = songId,
            title = songTitle,
            artist = songArtist,
            duration = songDuration,
            thumbnailUrl = songThumbnail,
            localFilePath = localFilePath,
            isDownloaded = isDownloaded,
            dateAdded = addedAt
        )
    }
}

@Entity(tableName = "playback_history")
data class HistoryEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val songId: String,
    val title: String,
    val artist: String,
    val duration: String,
    val thumbnailUrl: String,
    val localFilePath: String? = null,
    val isDownloaded: Boolean = false,
    val playedAt: Long = System.currentTimeMillis()
) {
    fun toSong(): Song {
        return Song(
            id = songId,
            title = title,
            artist = artist,
            duration = duration,
            thumbnailUrl = thumbnailUrl,
            localFilePath = localFilePath,
            isDownloaded = isDownloaded,
            dateAdded = playedAt
        )
    }
}
