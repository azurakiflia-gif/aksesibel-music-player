package com.kiffly.music

import android.app.Application
import com.kiffly.music.data.local.KifflyDatabase
import com.kiffly.music.data.remote.ApiClient
import com.kiffly.music.data.remote.YouTubeAccountService
import com.kiffly.music.data.remote.YouTubeAuthManager
import com.kiffly.music.data.repository.DownloadRepository
import com.kiffly.music.data.repository.MusicRepository
import com.kiffly.music.player.PlaybackManager
import com.kiffly.music.player.QueueManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class KifflyMusicApp : Application() {

    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    lateinit var database: KifflyDatabase
        private set

    lateinit var apiClient: ApiClient
        private set

    lateinit var youtubeAuthManager: YouTubeAuthManager
        private set

    lateinit var youtubeAccountService: YouTubeAccountService
        private set

    lateinit var musicRepository: MusicRepository
        private set

    lateinit var downloadRepository: DownloadRepository
        private set

    lateinit var queueManager: QueueManager
        private set

    lateinit var playbackManager: PlaybackManager
        private set

    override fun onCreate() {
        super.onCreate()

        database = KifflyDatabase.getInstance(this)
        apiClient = ApiClient(this)
        youtubeAuthManager = YouTubeAuthManager(this)
        youtubeAccountService = YouTubeAccountService(youtubeAuthManager)
        musicRepository = MusicRepository(apiClient, database, youtubeAuthManager, youtubeAccountService)
        downloadRepository = DownloadRepository(this, apiClient, database)
        queueManager = QueueManager()
        playbackManager = PlaybackManager(this, apiClient, queueManager)

        // Automatically record playback history
        playbackManager.onTrackStarted = { song ->
            applicationScope.launch {
                musicRepository.recordHistory(song)
            }
        }
    }
}
