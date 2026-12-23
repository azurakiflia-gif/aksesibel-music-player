package com.kiffly.music.data.repository

import com.kiffly.music.data.local.KifflyDatabase
import com.kiffly.music.data.local.dao.PlaylistWithCount
import com.kiffly.music.data.local.entities.DownloadedSongEntity
import com.kiffly.music.data.local.entities.HistoryEntity
import com.kiffly.music.data.local.entities.PlaylistEntity
import com.kiffly.music.data.local.entities.PlaylistSongCrossRef
import com.kiffly.music.data.model.Song
import com.kiffly.music.data.model.YouTubeAuthState
import com.kiffly.music.data.model.YouTubeFeedPage
import com.kiffly.music.data.model.YouTubePlaylist
import com.kiffly.music.data.model.YouTubePlaylistDetailPage
import com.kiffly.music.data.remote.ApiClient
import com.kiffly.music.data.remote.ChannelPageResult
import com.kiffly.music.data.remote.DirectYouTubeSearcher
import com.kiffly.music.data.remote.YouTubeAccountService
import com.kiffly.music.data.remote.YouTubeAuthManager
import com.kiffly.music.data.remote.dto.VideoDataDto
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import java.io.File

class MusicRepository(
    private val apiClient: ApiClient,
    private val database: KifflyDatabase,
    val youtubeAuthManager: YouTubeAuthManager? = null,
    val youtubeAccountService: YouTubeAccountService? = null
) {
    private val songDao = database.songDao()
    private val playlistDao = database.playlistDao()
    private val historyDao = database.historyDao()

    val youtubeAuthState: StateFlow<YouTubeAuthState>?
        get() = youtubeAuthManager?.authState

    val musicOnlyRecommendations: StateFlow<Boolean>?
        get() = youtubeAuthManager?.musicOnlyRecommendations

    fun isYouTubeLoggedIn(): Boolean = youtubeAuthManager?.isLoggedIn() == true

    fun isMusicOnlyRecommendationsEnabled(): Boolean =
        youtubeAuthManager?.isMusicOnlyRecommendationsEnabled() ?: true

    // Direct High-Speed YouTube Search (Instant loading, pure YouTube native)
    suspend fun search(query: String): Result<List<Song>> {
        val directResults = DirectYouTubeSearcher.search(query)
        if (directResults.isNotEmpty()) {
            return Result.success(directResults)
        }

        // Optional fallback to backend
        try {
            val response = apiClient.api.searchTracks(query)
            if (response.success && response.results.isNotEmpty()) {
                val songs = response.results.map { it.toSong() }
                return Result.success(songs)
            }
        } catch (e: Exception) {
            // ignore
        }

        return Result.failure(Exception("Tidak ada lagu yang ditemukan untuk '$query'"))
    }

    private val recommendationSeeds = listOf(
        "lagu indonesia terpopuler hits terbaru",
        "top music hits indonesia viral terkini",
        "lagu pop indonesia terbaru pilihan terbaik",
        "musik santai akustik indonesia trending",
        "top chart musik indonesia viral",
        "lagu galau romantis indonesia hits",
        "lagu hits barat viral terbaru",
        "lagu pop terpopuler minggu ini",
        "musik karaoke indonesia populer",
        "lagu koplo dangdut terbaru hits",
        "indonesian indie folk acoustic chill",
        "top viral tiktok songs indonesia",
        "best ballads love songs acoustic",
        "lagu nostalgia indonesia terbaik",
        "lofi chill beats study relax music",
        "musik religi sholawat merdu terbaru"
    )
    private var seedIndex = 0

    // Personalized YouTube recommendations when logged in; instant music seed fallback otherwise
    suspend fun getRecommendationsPage(
        forceNextSeed: Boolean = false,
        musicOnly: Boolean = isMusicOnlyRecommendationsEnabled()
    ): Result<YouTubeFeedPage> {
        val ytService = youtubeAccountService
        if (isYouTubeLoggedIn() && ytService != null) {
            val personalized = if (musicOnly) {
                ytService.fetchMusicRecommendations()
            } else {
                ytService.fetchHomeRecommendations()
            }
            val page = personalized.getOrNull()
            if (page != null && page.songs.isNotEmpty()) {
                return Result.success(page)
            }
        }

        return fetchSeedRecommendations(forceNextSeed = forceNextSeed)
    }

    suspend fun fetchSeedRecommendations(forceNextSeed: Boolean = true): Result<YouTubeFeedPage> {
        if (forceNextSeed) {
            seedIndex = (seedIndex + 1) % recommendationSeeds.size
        }
        val currentSeed = recommendationSeeds[seedIndex % recommendationSeeds.size]

        val directRecs = DirectYouTubeSearcher.search(currentSeed)
        if (directRecs.isNotEmpty()) {
            return Result.success(
                YouTubeFeedPage(
                    songs = directRecs,
                    isPersonalized = false,
                    isMusicOnly = true,
                    feedSource = "seed"
                )
            )
        }

        val fallback = DirectYouTubeSearcher.search("lagu indonesia terpopuler hits terbaru")
        if (fallback.isNotEmpty()) {
            return Result.success(
                YouTubeFeedPage(
                    songs = fallback,
                    isPersonalized = false,
                    isMusicOnly = true,
                    feedSource = "seed"
                )
            )
        }

        return Result.failure(Exception("Gagal memuat rekomendasi musik"))
    }

    suspend fun getPersonalizedRecommendationsNextPage(
        continuationToken: String,
        apiKey: String,
        clientVersion: String,
        feedSource: String = "youtube_home"
    ): Result<YouTubeFeedPage> {
        val ytService = youtubeAccountService
            ?: return Result.failure(Exception("Layanan akun YouTube belum siap."))
        return ytService.fetchHomeRecommendationsNextPage(
            continuationToken = continuationToken,
            apiKey = apiKey,
            clientVersion = clientVersion,
            feedSource = feedSource
        )
    }

    suspend fun getRecommendations(forceNextSeed: Boolean = false): Result<List<Song>> {
        return getRecommendationsPage(forceNextSeed = forceNextSeed).map { it.songs }
    }

    // YouTube Account Playlist Management
    suspend fun getYouTubePlaylists(): Result<List<YouTubePlaylist>> {
        val ytService = youtubeAccountService
            ?: return Result.failure(Exception("Layanan akun YouTube belum tersedia."))
        return ytService.fetchUserPlaylists()
    }

    suspend fun getYouTubePlaylistDetail(
        playlistId: String,
        fallbackTitle: String
    ): Result<YouTubePlaylistDetailPage> {
        val ytService = youtubeAccountService
            ?: return Result.failure(Exception("Layanan akun YouTube belum tersedia."))
        return ytService.fetchPlaylistDetail(playlistId, fallbackTitle)
    }

    suspend fun getYouTubePlaylistDetailNextPage(
        playlistId: String,
        continuationToken: String,
        apiKey: String,
        clientVersion: String
    ): Result<YouTubePlaylistDetailPage> {
        val ytService = youtubeAccountService
            ?: return Result.failure(Exception("Layanan akun YouTube belum tersedia."))
        return ytService.fetchPlaylistDetailNextPage(playlistId, continuationToken, apiKey, clientVersion)
    }

    suspend fun createYouTubePlaylist(
        title: String,
        privacyStatus: String = "PRIVATE",
        description: String = "",
        videoIds: List<String> = emptyList()
    ): Result<String> {
        val ytService = youtubeAccountService
            ?: return Result.failure(Exception("Layanan akun YouTube belum tersedia."))
        return ytService.createPlaylist(title, privacyStatus, description, videoIds)
    }

    suspend fun deleteYouTubePlaylist(playlistId: String): Result<Unit> {
        val ytService = youtubeAccountService
            ?: return Result.failure(Exception("Layanan akun YouTube belum tersedia."))
        return ytService.deletePlaylist(playlistId)
    }

    suspend fun renameYouTubePlaylist(
        playlistId: String,
        newTitle: String,
        privacyStatus: String? = null
    ): Result<Unit> {
        val ytService = youtubeAccountService
            ?: return Result.failure(Exception("Layanan akun YouTube belum tersedia."))
        return ytService.renamePlaylist(playlistId, newTitle, privacyStatus)
    }

    suspend fun addVideoToYouTubePlaylist(playlistId: String, videoId: String): Result<Unit> {
        val ytService = youtubeAccountService
            ?: return Result.failure(Exception("Layanan akun YouTube belum tersedia."))
        return ytService.addVideoToPlaylist(playlistId, videoId)
    }

    suspend fun removeVideoFromYouTubePlaylist(
        playlistId: String,
        videoId: String,
        setVideoId: String? = null
    ): Result<Unit> {
        val ytService = youtubeAccountService
            ?: return Result.failure(Exception("Layanan akun YouTube belum tersedia."))
        return ytService.removeVideoFromPlaylist(playlistId, videoId, setVideoId)
    }

    suspend fun getChannelPage(song: Song): Result<ChannelPageResult> {
        val page = DirectYouTubeSearcher.fetchChannelPage(
            channelName = song.artist,
            channelId = song.channelId,
            channelUrl = song.channelUrl,
            sourceVideoId = song.id
        )
        return if (page.songs.isNotEmpty()) {
            Result.success(page)
        } else {
            Result.failure(Exception("Tidak dapat memuat daftar musik dari channel ${song.artist}"))
        }
    }

    suspend fun getChannelNextPage(
        continuationToken: String,
        apiKey: String,
        clientVersion: String,
        channelName: String,
        channelId: String,
        channelUrl: String,
        isSearchFallback: Boolean
    ): Result<ChannelPageResult> {
        val page = DirectYouTubeSearcher.fetchChannelNextPage(
            continuationToken = continuationToken,
            apiKey = apiKey,
            clientVersion = clientVersion,
            channelName = channelName,
            channelId = channelId,
            channelUrl = channelUrl,
            isSearchFallback = isSearchFallback
        )
        return Result.success(page)
    }

    // Video Info & format options with instant responsive fallback
    suspend fun getVideoInfo(videoId: String): Result<VideoDataDto> {
        val defaultInfo = createDefaultVideoInfo(videoId)
        return try {
            val response = apiClient.api.getVideoInfo(videoId)
            if (response.success) {
                Result.success(response.data)
            } else {
                Result.success(defaultInfo)
            }
        } catch (e: Exception) {
            Result.success(defaultInfo)
        }
    }

    private fun createDefaultVideoInfo(videoId: String): VideoDataDto {
        return VideoDataDto(
            id = videoId,
            title = "YouTube Media",
            artist = "YouTube",
            thumbnailUrl = "https://i.ytimg.com/vi/$videoId/hqdefault.jpg",
            duration = "03:30",
            durationSeconds = 210,
            viewCount = 0,
            audio = com.kiffly.music.data.remote.dto.AudioFormatDto(
                format = "mp3",
                quality = "320 kbps",
                approxSize = "~5.0 MB",
                approxSizeBytes = 5242880L
            ),
            videoResolutions = listOf("360p", "480p", "720p", "1080p")
        )
    }

    // Downloaded songs (Offline)
    fun getDownloadedSongs(): Flow<List<Song>> {
        return songDao.getAllDownloadedSongs().map { list ->
            list.map { it.toSong() }
        }
    }

    suspend fun deleteDownloadedSong(song: Song) {
        song.localFilePath?.let { path ->
            val file = File(path)
            if (file.exists()) {
                file.delete()
            }
        }
        songDao.deleteById(song.id)
    }

    suspend fun renameDownloadedSong(id: String, newTitle: String) {
        songDao.updateTitle(id, newTitle)
    }

    // Playlists
    fun getPlaylists(): Flow<List<PlaylistEntity>> {
        return playlistDao.getAllPlaylists()
    }

    fun getPlaylistsWithCount(): Flow<List<PlaylistWithCount>> {
        return playlistDao.getAllPlaylistsWithCount()
    }

    suspend fun createPlaylist(name: String): Long {
        return playlistDao.createPlaylist(PlaylistEntity(name = name))
    }

    suspend fun deletePlaylist(playlist: PlaylistEntity) {
        playlistDao.clearPlaylistSongs(playlist.id)
        playlistDao.deletePlaylist(playlist)
    }

    suspend fun deletePlaylistById(playlistId: Long, name: String, createdAt: Long) {
        playlistDao.clearPlaylistSongs(playlistId)
        playlistDao.deletePlaylist(PlaylistEntity(id = playlistId, name = name, createdAt = createdAt))
    }

    suspend fun addSongToPlaylist(playlistId: Long, song: Song) {
        val crossRef = PlaylistSongCrossRef(
            playlistId = playlistId,
            songId = song.id,
            songTitle = song.title,
            songArtist = song.artist,
            songDuration = song.duration,
            songThumbnail = song.thumbnailUrl,
            localFilePath = song.localFilePath,
            isDownloaded = song.isDownloaded
        )
        playlistDao.addSongToPlaylist(crossRef)
    }

    suspend fun addSongsToPlaylist(playlistId: Long, songs: List<Song>) {
        if (songs.isEmpty()) return
        val baseTime = System.currentTimeMillis()
        val refs = songs.mapIndexed { index, song ->
            PlaylistSongCrossRef(
                playlistId = playlistId,
                songId = song.id,
                songTitle = song.title,
                songArtist = song.artist,
                songDuration = song.duration,
                songThumbnail = song.thumbnailUrl,
                localFilePath = song.localFilePath,
                isDownloaded = song.isDownloaded,
                addedAt = baseTime + index
            )
        }
        playlistDao.addSongsToPlaylist(refs)
    }

    suspend fun createPlaylistAndAddSongs(name: String, songs: List<Song>): Long {
        val playlistId = playlistDao.createPlaylist(PlaylistEntity(name = name))
        addSongsToPlaylist(playlistId, songs)
        return playlistId
    }

    suspend fun removeSongFromPlaylist(playlistId: Long, songId: String) {
        playlistDao.removeSongFromPlaylist(playlistId, songId)
    }

    fun getSongsForPlaylist(playlistId: Long): Flow<List<Song>> {
        return playlistDao.getSongsForPlaylist(playlistId).map { list ->
            list.map { it.toSong() }
        }
    }

    // History
    fun getHistory(): Flow<List<Song>> {
        return historyDao.getAllHistory().map { list ->
            list.map { it.toSong() }
        }
    }

    suspend fun recordHistory(song: Song) {
        historyDao.insertHistory(
            HistoryEntity(
                songId = song.id,
                title = song.title,
                artist = song.artist,
                duration = song.duration,
                thumbnailUrl = song.thumbnailUrl,
                localFilePath = song.localFilePath,
                isDownloaded = song.isDownloaded
            )
        )
    }

    suspend fun clearHistory() {
        historyDao.clearHistory()
    }
}
