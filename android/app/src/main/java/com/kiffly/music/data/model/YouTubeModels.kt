package com.kiffly.music.data.model

data class YouTubePlaylist(
    val id: String,
    val title: String,
    val videoCountText: String = "",
    val videoCount: Int = 0,
    val thumbnailUrl: String = "",
    val privacyStatus: String = "PRIVATE", // PUBLIC, UNLISTED, PRIVATE
    val author: String = "",
    val isEditable: Boolean = true,
    val isSystemPlaylist: Boolean = false
)

data class YouTubePlaylistSong(
    val song: Song,
    val setVideoId: String? = null
)

data class YouTubeFeedPage(
    val songs: List<Song>,
    val nextContinuationToken: String? = null,
    val apiKey: String? = null,
    val clientVersion: String = "2.20241201.00.00",
    val isPersonalized: Boolean = false,
    val isMusicOnly: Boolean = false,
    val feedSource: String = "youtube_home" // "youtube_music", "youtube_music_chip", "youtube_home", "seed"
)

data class YouTubePlaylistDetailPage(
    val playlistId: String,
    val title: String,
    val description: String = "",
    val author: String = "",
    val privacyStatus: String = "PRIVATE",
    val isEditable: Boolean = true,
    val items: List<YouTubePlaylistSong>,
    val nextContinuationToken: String? = null,
    val apiKey: String? = null,
    val clientVersion: String = "2.20241201.00.00"
)

data class YouTubeAccountProfile(
    val name: String,
    val handle: String = "",
    val email: String = "",
    val avatarUrl: String = "",
    val apiKey: String = "",
    val clientVersion: String = "",
    val visitorData: String = "",
    val authUser: String = "0",
    val delegatedSessionId: String = ""
)

data class YouTubeAuthState(
    val isLoggedIn: Boolean = false,
    val accountName: String = "",
    val accountHandle: String = "",
    val accountEmail: String = "",
    val avatarUrl: String = "",
    val hasValidCookie: Boolean = false,
    val lastSyncedAt: Long = 0L
)
