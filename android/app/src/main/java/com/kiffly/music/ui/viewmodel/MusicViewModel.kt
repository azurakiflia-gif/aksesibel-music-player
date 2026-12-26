package com.kiffly.music.ui.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.kiffly.music.data.local.FolderCategory
import com.kiffly.music.data.local.LocalFolder
import com.kiffly.music.data.local.LocalMusicScanner
import com.kiffly.music.data.local.dao.PlaylistWithCount
import com.kiffly.music.data.local.entities.PlaylistEntity
import com.kiffly.music.data.model.RepeatMode
import com.kiffly.music.data.model.Song
import com.kiffly.music.data.model.YouTubeAuthState
import com.kiffly.music.data.model.YouTubePlaylist
import com.kiffly.music.data.model.YouTubePlaylistSong
import com.kiffly.music.data.remote.dto.StemResultDto
import com.kiffly.music.data.remote.dto.VideoDataDto
import com.kiffly.music.data.repository.DownloadRepository
import com.kiffly.music.data.repository.MusicRepository
import com.kiffly.music.player.AiSeparationUiState
import com.kiffly.music.player.CacheState
import com.kiffly.music.player.EqBandState
import com.kiffly.music.player.EqPresetOption
import com.kiffly.music.player.MvsepModelOption
import com.kiffly.music.player.PlaybackManager
import com.kiffly.music.player.PlayerSource
import com.kiffly.music.player.QueueManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.stateIn
import com.google.gson.JsonArray
import com.google.gson.JsonParser
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class MusicViewModel(
    val musicRepository: MusicRepository,
    val downloadRepository: DownloadRepository,
    val playbackManager: PlaybackManager,
    val queueManager: QueueManager,
    private val context: Context? = null
) : ViewModel() {

    // Search State
    private val searchPrefs = context?.getSharedPreferences("kiffly_search_history", Context.MODE_PRIVATE)

    private val _isSearchBoxVisible = MutableStateFlow(false)
    val isSearchBoxVisible: StateFlow<Boolean> = _isSearchBoxVisible.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _lastSearchedQuery = MutableStateFlow("")
    val lastSearchedQuery: StateFlow<String> = _lastSearchedQuery.asStateFlow()

    private val _searchHistory = MutableStateFlow<List<String>>(loadSearchHistory())
    val searchHistory: StateFlow<List<String>> = _searchHistory.asStateFlow()

    private val _searchResults = MutableStateFlow<List<Song>>(emptyList())
    val searchResults: StateFlow<List<Song>> = _searchResults.asStateFlow()

    private val _isSearching = MutableStateFlow(false)
    val isSearching: StateFlow<Boolean> = _isSearching.asStateFlow()

    private val _searchError = MutableStateFlow<String?>(null)
    val searchError: StateFlow<String?> = _searchError.asStateFlow()

    // YouTube Account Auth State
    private val fallbackAuthState = MutableStateFlow(YouTubeAuthState())
    val youtubeAuthState: StateFlow<YouTubeAuthState> =
        musicRepository.youtubeAuthState ?: fallbackAuthState.asStateFlow()

    // Recommendations
    private val _recommendations = MutableStateFlow<List<Song>>(emptyList())
    val recommendations: StateFlow<List<Song>> = _recommendations.asStateFlow()

    private val _isPersonalizedRecommendations = MutableStateFlow(false)
    val isPersonalizedRecommendations: StateFlow<Boolean> = _isPersonalizedRecommendations.asStateFlow()

    private val _isMusicOnlyFeed = MutableStateFlow(true)
    val isMusicOnlyFeed: StateFlow<Boolean> = _isMusicOnlyFeed.asStateFlow()

    private val _isLoadingRecommendations = MutableStateFlow(false)
    val isLoadingRecommendations: StateFlow<Boolean> = _isLoadingRecommendations.asStateFlow()

    private val _isLoadingMoreRecommendations = MutableStateFlow(false)
    val isLoadingMoreRecommendations: StateFlow<Boolean> = _isLoadingMoreRecommendations.asStateFlow()

    private var recsContinuationToken: String? = null
    private var recsApiKey: String? = null
    private var recsClientVersion: String = "2.20241201.00.00"
    private var recsFeedSource: String = "seed"
    private val seenRecommendationIds = LinkedHashSet<String>()

    // Playlist Tab State (0 = Lokal, 1 = YouTube)
    private val _playlistSelectedTab = MutableStateFlow(0)
    val playlistSelectedTab: StateFlow<Int> = _playlistSelectedTab.asStateFlow()

    fun setPlaylistSelectedTab(tabIndex: Int) {
        _playlistSelectedTab.value = tabIndex.coerceIn(0, 1)
    }

    // YouTube Playlists State
    private val _youtubePlaylists = MutableStateFlow<List<YouTubePlaylist>>(emptyList())
    val youtubePlaylists: StateFlow<List<YouTubePlaylist>> = _youtubePlaylists.asStateFlow()

    private val _isLoadingYouTubePlaylists = MutableStateFlow(false)
    val isLoadingYouTubePlaylists: StateFlow<Boolean> = _isLoadingYouTubePlaylists.asStateFlow()

    private val _youtubePlaylistsError = MutableStateFlow<String?>(null)
    val youtubePlaylistsError: StateFlow<String?> = _youtubePlaylistsError.asStateFlow()

    // YouTube Playlist Detail State
    private val _ytDetailId = MutableStateFlow("")
    val ytDetailId: StateFlow<String> = _ytDetailId.asStateFlow()

    private val _ytDetailTitle = MutableStateFlow("")
    val ytDetailTitle: StateFlow<String> = _ytDetailTitle.asStateFlow()

    private val _ytDetailAuthor = MutableStateFlow("")
    val ytDetailAuthor: StateFlow<String> = _ytDetailAuthor.asStateFlow()

    private val _ytDetailPrivacy = MutableStateFlow("PRIVATE")
    val ytDetailPrivacy: StateFlow<String> = _ytDetailPrivacy.asStateFlow()

    private val _ytDetailEditable = MutableStateFlow(true)
    val ytDetailEditable: StateFlow<Boolean> = _ytDetailEditable.asStateFlow()

    private val _ytDetailItems = MutableStateFlow<List<YouTubePlaylistSong>>(emptyList())
    val ytDetailItems: StateFlow<List<YouTubePlaylistSong>> = _ytDetailItems.asStateFlow()

    private val _isLoadingYtDetail = MutableStateFlow(false)
    val isLoadingYtDetail: StateFlow<Boolean> = _isLoadingYtDetail.asStateFlow()

    private val _isLoadingMoreYtDetail = MutableStateFlow(false)
    val isLoadingMoreYtDetail: StateFlow<Boolean> = _isLoadingMoreYtDetail.asStateFlow()

    private val _hasMoreYtDetail = MutableStateFlow(false)
    val hasMoreYtDetail: StateFlow<Boolean> = _hasMoreYtDetail.asStateFlow()

    private val _ytDetailError = MutableStateFlow<String?>(null)
    val ytDetailError: StateFlow<String?> = _ytDetailError.asStateFlow()

    private var ytDetailContinuationToken: String? = null
    private var ytDetailApiKey: String? = null
    private var ytDetailClientVersion: String = "2.20241201.00.00"
    private var ytDetailJob: Job? = null
    private var ytDetailMoreJob: Job? = null

    // Channel View State
    private val _channelTitle = MutableStateFlow("")
    val channelTitle: StateFlow<String> = _channelTitle.asStateFlow()

    private val _channelSongs = MutableStateFlow<List<Song>>(emptyList())
    val channelSongs: StateFlow<List<Song>> = _channelSongs.asStateFlow()

    private val _isLoadingChannel = MutableStateFlow(false)
    val isLoadingChannel: StateFlow<Boolean> = _isLoadingChannel.asStateFlow()

    private val _isLoadingMoreChannel = MutableStateFlow(false)
    val isLoadingMoreChannel: StateFlow<Boolean> = _isLoadingMoreChannel.asStateFlow()

    private val _hasMoreChannelSongs = MutableStateFlow(false)
    val hasMoreChannelSongs: StateFlow<Boolean> = _hasMoreChannelSongs.asStateFlow()

    private val _channelError = MutableStateFlow<String?>(null)
    val channelError: StateFlow<String?> = _channelError.asStateFlow()

    // Download Dialog State
    private val _selectedSongForDownload = MutableStateFlow<Song?>(null)
    val selectedSongForDownload: StateFlow<Song?> = _selectedSongForDownload.asStateFlow()

    private val _videoInfo = MutableStateFlow<VideoDataDto?>(null)
    val videoInfo: StateFlow<VideoDataDto?> = _videoInfo.asStateFlow()

    private val _isLoadingVideoInfo = MutableStateFlow(false)
    val isLoadingVideoInfo: StateFlow<Boolean> = _isLoadingVideoInfo.asStateFlow()

    // Add To Playlist State
    private val _selectedSongForPlaylist = MutableStateFlow<Song?>(null)
    val selectedSongForPlaylist: StateFlow<Song?> = _selectedSongForPlaylist.asStateFlow()

    fun openAddToPlaylistDialog(song: Song) {
        _selectedSongForPlaylist.value = song
    }

    fun closeAddToPlaylistDialog() {
        _selectedSongForPlaylist.value = null
    }

    // Local Music Player State (Folder based, MP3 only)
    private val _localFolders = MutableStateFlow<List<LocalFolder>>(emptyList())
    val localFolders: StateFlow<List<LocalFolder>> = _localFolders.asStateFlow()

    private val _selectedCategory = MutableStateFlow<FolderCategory?>(null)
    val selectedCategory: StateFlow<FolderCategory?> = _selectedCategory.asStateFlow()

    private val _selectedFolder = MutableStateFlow<LocalFolder?>(null)
    val selectedFolder: StateFlow<LocalFolder?> = _selectedFolder.asStateFlow()

    private val _isLoadingLocalMusic = MutableStateFlow(false)
    val isLoadingLocalMusic: StateFlow<Boolean> = _isLoadingLocalMusic.asStateFlow()

    // Playlists & History
    val playlists: StateFlow<List<PlaylistEntity>> = musicRepository.getPlaylists()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val playlistsWithCount: StateFlow<List<PlaylistWithCount>> = musicRepository.getPlaylistsWithCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val history: StateFlow<List<Song>> = musicRepository.getHistory()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val downloadedSongs: StateFlow<List<Song>> = musicRepository.getDownloadedSongs()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Player State forwarded from PlaybackManager & QueueManager
    val currentSong: StateFlow<Song?> = queueManager.currentSong
    val isPlaying: StateFlow<Boolean> = playbackManager.isPlaying
    val currentPositionMs: StateFlow<Long> = playbackManager.currentPositionMs
    val durationMs: StateFlow<Long> = playbackManager.durationMs
    val isBuffering: StateFlow<Boolean> = playbackManager.isBuffering
    val activeSource: StateFlow<PlayerSource> = playbackManager.activeSource
    val cacheState: StateFlow<CacheState> = playbackManager.cacheState
    val isShuffle: StateFlow<Boolean> = queueManager.isShuffle
    val repeatMode: StateFlow<RepeatMode> = queueManager.repeatMode
    val currentQueue: StateFlow<List<Song>> = queueManager.queue
    val isAudioOnlyMode: StateFlow<Boolean> = playbackManager.isAudioOnlyMode
    val isAutoNextEnabled: StateFlow<Boolean> = playbackManager.isAutoNextEnabled
    val pitchSemitones: StateFlow<Float> = playbackManager.pitchSemitones
    val pitchFactor: StateFlow<Float> = playbackManager.pitchFactor
    val harmonicAnalysis: StateFlow<com.kiffly.music.player.SongHarmonicAnalysis?> = playbackManager.harmonicAnalysis
    val isAnalyzingHarmony: StateFlow<Boolean> = playbackManager.isAnalyzingHarmony

    // AI Vocal & Stem Separation (Demucs / MDX-Net)
    data class StemDownloadProgress(
        val stemId: String,
        val label: String,
        val action: String,
        val percent: Int,
        val downloadedBytes: Long,
        val totalBytes: Long
    )

    private val _aiSeparationState = MutableStateFlow<AiSeparationUiState>(AiSeparationUiState.Idle)
    val aiSeparationState: StateFlow<AiSeparationUiState> = _aiSeparationState.asStateFlow()

    private val _stemDownloadProgress = MutableStateFlow<StemDownloadProgress?>(null)
    val stemDownloadProgress: StateFlow<StemDownloadProgress?> = _stemDownloadProgress.asStateFlow()

    private var aiSeparationJob: Job? = null

    fun getMvsepToken(): String = downloadRepository.apiClient.mvsepApiToken

    fun setMvsepToken(token: String) {
        downloadRepository.apiClient.mvsepApiToken = token
    }

    fun startMvsepSeparation(song: Song, model: MvsepModelOption, outputFormatCode: String = "0") {
        aiSeparationJob?.cancel()
        _aiSeparationState.value = AiSeparationUiState.Running(
            step = "Menyiapkan unggahan ke MVSEP...",
            progress = 5f,
            engineUsed = "MVSEP • ${model.name}"
        )
        aiSeparationJob = viewModelScope.launch {
            val result = downloadRepository.aiSeparatorManager.separateWithMvsep(
                song = song,
                model = model,
                outputFormatCode = outputFormatCode
            ) { step, progress, engineUsed ->
                _aiSeparationState.value = AiSeparationUiState.Running(
                    step = step,
                    progress = progress,
                    engineUsed = engineUsed
                )
            }
            result.onSuccess { job ->
                _aiSeparationState.value = AiSeparationUiState.Completed(baseSong = song, job = job)
            }.onFailure { err ->
                _aiSeparationState.value = AiSeparationUiState.Error(
                    err.message ?: "Gagal memisahkan audio di MVSEP"
                )
            }
        }
    }

    fun cancelAiSeparation() {
        aiSeparationJob?.cancel()
        viewModelScope.launch(Dispatchers.IO) {
            downloadRepository.aiSeparatorManager.cancelActiveMvsep()
        }
        _aiSeparationState.value = AiSeparationUiState.Idle
    }

    fun resetAiSeparation() {
        if (_aiSeparationState.value !is AiSeparationUiState.Running) {
            _aiSeparationState.value = AiSeparationUiState.Idle
        }
    }

    fun playSeparatedStem(
        stem: StemResultDto,
        baseSong: Song,
        jobId: String,
        onResult: (Boolean, String) -> Unit
    ) {
        viewModelScope.launch {
            _stemDownloadProgress.value = StemDownloadProgress(
                stemId = stem.id,
                label = stem.label,
                action = "Menyiapkan pratinjau",
                percent = if (stem.sizeBytes > 0L) 0 else -1,
                downloadedBytes = 0L,
                totalBytes = stem.sizeBytes
            )
            try {
                val res = downloadRepository.aiSeparatorManager.downloadStemToCache(jobId, stem) { pct, dl, total ->
                    _stemDownloadProgress.value = StemDownloadProgress(
                        stemId = stem.id,
                        label = stem.label,
                        action = "Mengunduh pratinjau",
                        percent = pct,
                        downloadedBytes = dl,
                        totalBytes = total
                    )
                }
                res.onSuccess { file ->
                    val stemSong = Song(
                        id = "stem_${jobId}_${stem.id}",
                        title = "${baseSong.title} (${stem.label})",
                        artist = baseSong.artist,
                        thumbnailUrl = baseSong.thumbnailUrl,
                        duration = baseSong.duration,
                        durationSeconds = baseSong.durationSeconds,
                        isDownloaded = true,
                        localFilePath = file.absolutePath
                    )
                    playbackManager.playSong(stemSong)
                    onResult(true, "Memutar ${stem.label}")
                }.onFailure { err ->
                    onResult(false, err.message ?: "Gagal memutar stem")
                }
            } finally {
                _stemDownloadProgress.value = null
            }
        }
    }

    fun saveSeparatedStem(
        stem: StemResultDto,
        baseSong: Song,
        jobId: String,
        onResult: (Boolean, String) -> Unit
    ) {
        viewModelScope.launch {
            _stemDownloadProgress.value = StemDownloadProgress(
                stemId = stem.id,
                label = stem.label,
                action = "Mengunduh",
                percent = if (stem.sizeBytes > 0L) 0 else -1,
                downloadedBytes = 0L,
                totalBytes = stem.sizeBytes
            )
            try {
                val dl = downloadRepository.aiSeparatorManager.downloadStemToCache(jobId, stem) { pct, dlBytes, total ->
                    _stemDownloadProgress.value = StemDownloadProgress(
                        stemId = stem.id,
                        label = stem.label,
                        action = "Mengunduh",
                        percent = pct,
                        downloadedBytes = dlBytes,
                        totalBytes = total
                    )
                }
                val cached = dl.getOrElse {
                    onResult(false, it.message ?: "Gagal mengunduh stem")
                    return@launch
                }
                _stemDownloadProgress.value = StemDownloadProgress(
                    stemId = stem.id,
                    label = stem.label,
                    action = "Menyimpan ke perangkat",
                    percent = 100,
                    downloadedBytes = cached.length(),
                    totalBytes = cached.length()
                )
                val saved = downloadRepository.savePreparedAudioFile(
                    sourceFile = cached,
                    title = "${baseSong.title} (${stem.label})",
                    artist = baseSong.artist,
                    duration = baseSong.duration,
                    durationSeconds = baseSong.durationSeconds,
                    thumbnailUrl = baseSong.thumbnailUrl,
                    uniqueId = "stem_${jobId}_${stem.id}"
                )
                saved.onSuccess {
                    onResult(true, "${stem.label} tersimpan ke Unduhan")
                }.onFailure { err ->
                    onResult(false, err.message ?: "Gagal menyimpan file")
                }
            } finally {
                _stemDownloadProgress.value = null
            }
        }
    }

    // Equalizer & Volume Booster States
    val isEqEnabled: StateFlow<Boolean> = playbackManager.audioEffectsManager.isEqEnabled
    val selectedEqPreset: StateFlow<String> = playbackManager.audioEffectsManager.selectedPreset
    val eqBands: StateFlow<List<EqBandState>> = playbackManager.audioEffectsManager.bands
    val boosterPercent: StateFlow<Int> = playbackManager.audioEffectsManager.boosterPercent
    val eqPresets: List<EqPresetOption> = playbackManager.audioEffectsManager.presets

    // Video player overlay coordinates inside NowPlayingScreen when Video Mode is active
    data class VideoOverlayBounds(val xPx: Int, val yPx: Int, val widthPx: Int, val heightPx: Int)
    private val _videoOverlayBounds = MutableStateFlow<VideoOverlayBounds?>(null)
    val videoOverlayBounds: StateFlow<VideoOverlayBounds?> = _videoOverlayBounds.asStateFlow()

    fun updateVideoOverlayBounds(xPx: Int, yPx: Int, widthPx: Int, heightPx: Int) {
        _videoOverlayBounds.value = VideoOverlayBounds(xPx, yPx, widthPx, heightPx)
    }

    fun clearVideoOverlayBounds() {
        _videoOverlayBounds.value = null
    }

    private var searchJob: Job? = null

    init {
        loadRecommendations()
        if (youtubeAuthState.value.isLoggedIn) {
            loadYouTubePlaylists()
        }
        playbackManager.onQueueDepleted = {
            autoReplenishQueue()
        }

        // React to YouTube login / logout immediately
        viewModelScope.launch {
            var lastLoggedIn = youtubeAuthState.value.isLoggedIn
            youtubeAuthState.drop(1).collect { state ->
                if (state.isLoggedIn != lastLoggedIn) {
                    lastLoggedIn = state.isLoggedIn
                    loadRecommendations(forceNextSeed = false)
                    if (state.isLoggedIn) {
                        loadYouTubePlaylists(forceRefresh = true)
                    } else {
                        _youtubePlaylists.value = emptyList()
                        _youtubePlaylistsError.value = null
                        _ytDetailItems.value = emptyList()
                        _ytDetailId.value = ""
                        _isPersonalizedRecommendations.value = false
                    }
                }
            }
        }

        // React to YouTube "Rekomendasi Musik Saja" toggle changes immediately
        musicRepository.musicOnlyRecommendations?.let { prefFlow ->
            viewModelScope.launch {
                prefFlow.drop(1).collect {
                    if (youtubeAuthState.value.isLoggedIn) {
                        loadRecommendations(forceNextSeed = false)
                    }
                }
            }
        }

        // Automatic periodic recommendation refresh (every 8 minutes)
        viewModelScope.launch {
            while (isActive) {
                delay(8 * 60 * 1000L)
                refreshRecommendations(silent = true)
            }
        }
    }

    private fun autoReplenishQueue() {
        viewModelScope.launch {
            val recs = musicRepository.getRecommendations(forceNextSeed = true).getOrNull() ?: _recommendations.value
            if (!recs.isNullOrEmpty()) {
                val currentQueueList = queueManager.queue.value
                val newSongs = recs.filter { rec -> currentQueueList.none { it.id == rec.id } }
                val toAdd = if (newSongs.isNotEmpty()) newSongs else recs.shuffled()
                toAdd.take(15).forEach { queueManager.addToQueue(it) }
                playbackManager.playNext(isAuto = true)
            }
        }
    }

    fun openSearchBox() {
        _isSearchBoxVisible.value = true
    }

    fun closeSearchBox() {
        _isSearchBoxVisible.value = false
        clearSearchResults()
    }

    fun onSearchQueryChanged(newQuery: String) {
        _searchQuery.value = newQuery
        searchJob?.cancel()
        val trimmed = newQuery.trim()
        if (trimmed.length >= 2) {
            searchJob = viewModelScope.launch {
                delay(850) // allow complete typing before searching & auto-clearing box
                performSearch(trimmed)
            }
        }
    }

    fun submitSearch() {
        val trimmed = _searchQuery.value.trim()
        if (trimmed.isNotEmpty()) {
            searchJob?.cancel()
            performSearch(trimmed)
        }
    }

    fun searchImmediately(query: String) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return
        searchJob?.cancel()
        _isSearchBoxVisible.value = true
        _searchQuery.value = trimmed
        performSearch(trimmed)
    }

    fun clearSearchResults() {
        searchJob?.cancel()
        _searchQuery.value = ""
        _lastSearchedQuery.value = ""
        _searchResults.value = emptyList()
        _searchError.value = null
    }

    fun performSearch(query: String) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            _isSearching.value = true
            _searchError.value = null
            _lastSearchedQuery.value = trimmed
            val result = musicRepository.search(trimmed)
            result.onSuccess { list ->
                _searchResults.value = list
                _isSearching.value = false
                if (list.isNotEmpty()) {
                    recordSearchHistory(trimmed)
                }
                // Automatically wipe edit box text once music results are found
                if (list.isNotEmpty() && _searchQuery.value.trim().equals(trimmed, ignoreCase = true)) {
                    _searchQuery.value = ""
                }
            }.onFailure { err ->
                _searchResults.value = emptyList()
                _searchError.value = err.message ?: "Tidak ada lagu yang ditemukan"
                _isSearching.value = false
            }
        }
    }

    private fun loadSearchHistory(): List<String> {
        return deserializeSearchHistory(searchPrefs?.getString(PREF_KEY_SEARCH_HISTORY, null))
    }

    private fun saveSearchHistory(items: List<String>) {
        searchPrefs?.edit()?.putString(PREF_KEY_SEARCH_HISTORY, serializeSearchHistory(items))?.apply()
    }

    private fun recordSearchHistory(query: String) {
        val updated = updateSearchHistoryList(_searchHistory.value, query)
        if (updated != _searchHistory.value) {
            _searchHistory.value = updated
            saveSearchHistory(updated)
        }
    }

    fun removeSearchHistoryItem(query: String) {
        val updated = removeSearchHistoryEntry(_searchHistory.value, query)
        if (updated != _searchHistory.value) {
            _searchHistory.value = updated
            saveSearchHistory(updated)
        }
    }

    fun clearSearchHistory() {
        if (_searchHistory.value.isNotEmpty()) {
            _searchHistory.value = emptyList()
            searchPrefs?.edit()?.remove(PREF_KEY_SEARCH_HISTORY)?.apply()
        }
    }

    private fun recordSeenRecommendations(songs: List<Song>) {
        songs.forEach { song ->
            seenRecommendationIds.remove(song.id)
            seenRecommendationIds.add(song.id)
        }
        while (seenRecommendationIds.size > 160) {
            val first = seenRecommendationIds.firstOrNull() ?: break
            seenRecommendationIds.remove(first)
        }
    }

    fun loadRecommendations(forceNextSeed: Boolean = false) {
        viewModelScope.launch {
            _isLoadingRecommendations.value = true
            val result = musicRepository.getRecommendationsPage(forceNextSeed = forceNextSeed)
            result.onSuccess { page ->
                if (!forceNextSeed) {
                    seenRecommendationIds.clear()
                }
                _recommendations.value = page.songs
                _isPersonalizedRecommendations.value = page.isPersonalized
                _isMusicOnlyFeed.value = page.isMusicOnly
                recsContinuationToken = page.nextContinuationToken
                recsApiKey = page.apiKey
                recsClientVersion = page.clientVersion
                recsFeedSource = page.feedSource
                recordSeenRecommendations(page.songs)
                _isLoadingRecommendations.value = false
            }.onFailure {
                _isLoadingRecommendations.value = false
            }
        }
    }

    fun refreshRecommendations(silent: Boolean = false) {
        if (_isLoadingRecommendations.value && !silent) return
        viewModelScope.launch {
            if (!silent) _isLoadingRecommendations.value = true

            val previousSongs = _recommendations.value
            val previousIds = previousSongs.mapTo(HashSet()) { it.id }
            recordSeenRecommendations(previousSongs)

            val token = recsContinuationToken
            val key = recsApiKey
            var chosenPage: com.kiffly.music.data.model.YouTubeFeedPage? = null

            // 1. Try next personalized continuation page so logged-in users get genuinely new songs
            if (_isPersonalizedRecommendations.value && !token.isNullOrBlank() && !key.isNullOrBlank()) {
                val nextPage = musicRepository.getPersonalizedRecommendationsNextPage(
                    continuationToken = token,
                    apiKey = key,
                    clientVersion = recsClientVersion,
                    feedSource = recsFeedSource
                ).getOrNull()
                if (nextPage != null && nextPage.songs.isNotEmpty()) {
                    recsContinuationToken = if (nextPage.nextContinuationToken == token) null else nextPage.nextContinuationToken
                    if (!nextPage.apiKey.isNullOrBlank()) recsApiKey = nextPage.apiKey
                    recsClientVersion = nextPage.clientVersion
                    recsFeedSource = nextPage.feedSource
                    val hasFresh = nextPage.songs.any { it.id !in seenRecommendationIds || it.id !in previousIds }
                    if (hasFresh) {
                        chosenPage = nextPage
                    }
                } else {
                    recsContinuationToken = null
                }
            }

            // 2. Fallback: re-fetch home/music page (or next seed when signed out)
            if (chosenPage == null) {
                val primaryPage = musicRepository.getRecommendationsPage(forceNextSeed = true).getOrNull()
                if (primaryPage != null && primaryPage.songs.isNotEmpty()) {
                    val hasFresh = primaryPage.songs.any { it.id !in previousIds }
                    if (hasFresh) {
                        chosenPage = primaryPage
                    } else {
                        // 3. YouTube returned identical cached home songs -> fetch a fresh rotating music seed
                        val seedPage = musicRepository.fetchSeedRecommendations(forceNextSeed = true).getOrNull()
                        chosenPage = if (seedPage != null && seedPage.songs.any { it.id !in previousIds }) {
                            seedPage
                        } else {
                            primaryPage
                        }
                    }
                }
            }

            if (chosenPage != null) {
                val refreshed = selectRefreshedRecommendations(
                    previousSongs = previousSongs,
                    incomingSongs = chosenPage.songs,
                    seenIds = seenRecommendationIds
                )
                _recommendations.value = refreshed
                _isPersonalizedRecommendations.value = chosenPage.isPersonalized
                _isMusicOnlyFeed.value = chosenPage.isMusicOnly
                if (chosenPage.feedSource != "seed" && chosenPage.nextContinuationToken != token) {
                    recsContinuationToken = chosenPage.nextContinuationToken
                    if (!chosenPage.apiKey.isNullOrBlank()) recsApiKey = chosenPage.apiKey
                    recsClientVersion = chosenPage.clientVersion
                    recsFeedSource = chosenPage.feedSource
                }
                recordSeenRecommendations(refreshed)
            }
            _isLoadingRecommendations.value = false
        }
    }

    fun loadMoreRecommendations() {
        if (_isLoadingMoreRecommendations.value || _isLoadingRecommendations.value) return
        viewModelScope.launch {
            _isLoadingMoreRecommendations.value = true
            val token = recsContinuationToken
            val key = recsApiKey
            val result = if (_isPersonalizedRecommendations.value && !token.isNullOrBlank() && !key.isNullOrBlank()) {
                musicRepository.getPersonalizedRecommendationsNextPage(
                    continuationToken = token,
                    apiKey = key,
                    clientVersion = recsClientVersion,
                    feedSource = recsFeedSource
                )
            } else {
                musicRepository.getRecommendationsPage(forceNextSeed = true)
            }
            result.onSuccess { page ->
                recsContinuationToken = if (page.nextContinuationToken == token) null else page.nextContinuationToken
                if (!page.apiKey.isNullOrBlank()) recsApiKey = page.apiKey
                recsFeedSource = page.feedSource
                val newList = page.songs
                val currentList = _recommendations.value
                val existingIds = currentList.mapTo(HashSet()) { it.id }
                val freshUnique = newList.filter { it.id !in existingIds }
                _recommendations.value = if (freshUnique.isNotEmpty()) {
                    (currentList + freshUnique).takeLast(140)
                } else if (!_isPersonalizedRecommendations.value) {
                    newList.shuffled()
                } else {
                    currentList
                }
            }
            _isLoadingMoreRecommendations.value = false
        }
    }

    // YouTube Playlist Actions
    fun loadYouTubePlaylists(forceRefresh: Boolean = false) {
        if (!youtubeAuthState.value.isLoggedIn) {
            _youtubePlaylists.value = emptyList()
            _youtubePlaylistsError.value = null
            return
        }
        if (!forceRefresh && _youtubePlaylists.value.isNotEmpty()) return
        if (_isLoadingYouTubePlaylists.value) return
        _isLoadingYouTubePlaylists.value = true
        _youtubePlaylistsError.value = null

        viewModelScope.launch {
            val result = musicRepository.getYouTubePlaylists()
            result.onSuccess { list ->
                _youtubePlaylists.value = list
                _youtubePlaylistsError.value = null
            }.onFailure { err ->
                _youtubePlaylistsError.value = err.message ?: "Gagal memuat playlist YouTube."
            }
            _isLoadingYouTubePlaylists.value = false
        }
    }

    fun openYouTubePlaylist(playlistId: String, playlistTitle: String) {
        ytDetailJob?.cancel()
        ytDetailMoreJob?.cancel()
        ytDetailContinuationToken = null
        ytDetailApiKey = null

        val known = _youtubePlaylists.value.find { it.id == playlistId }
        _ytDetailId.value = playlistId
        _ytDetailTitle.value = known?.title ?: playlistTitle
        _ytDetailAuthor.value = known?.author.orEmpty()
        _ytDetailPrivacy.value = known?.privacyStatus ?: "PRIVATE"
        _ytDetailEditable.value = known?.isEditable ?: !(playlistId == "WL" || playlistId == "LL")
        _ytDetailItems.value = emptyList()
        _ytDetailError.value = null
        _hasMoreYtDetail.value = false
        _isLoadingYtDetail.value = true
        _isLoadingMoreYtDetail.value = false

        ytDetailJob = viewModelScope.launch {
            val res = musicRepository.getYouTubePlaylistDetail(playlistId, playlistTitle)
            res.onSuccess { page ->
                _ytDetailTitle.value = page.title.ifBlank { playlistTitle }
                _ytDetailAuthor.value = page.author
                _ytDetailPrivacy.value = page.privacyStatus
                _ytDetailEditable.value = page.isEditable
                _ytDetailItems.value = page.items
                ytDetailContinuationToken = page.nextContinuationToken
                ytDetailApiKey = page.apiKey
                ytDetailClientVersion = page.clientVersion
                _hasMoreYtDetail.value = !page.nextContinuationToken.isNullOrBlank() && !page.apiKey.isNullOrBlank()
                _ytDetailError.value = null
            }.onFailure { err ->
                _ytDetailError.value = err.message ?: "Gagal memuat isi playlist YouTube."
            }
            _isLoadingYtDetail.value = false
        }
    }

    fun refreshCurrentYouTubePlaylist() {
        val id = _ytDetailId.value
        if (id.isBlank()) return
        openYouTubePlaylist(id, _ytDetailTitle.value)
    }

    fun loadMoreYouTubePlaylistItems() {
        val token = ytDetailContinuationToken
        val key = ytDetailApiKey
        val id = _ytDetailId.value
        if (id.isBlank() || _isLoadingYtDetail.value || _isLoadingMoreYtDetail.value ||
            token.isNullOrBlank() || key.isNullOrBlank()
        ) {
            return
        }
        ytDetailMoreJob = viewModelScope.launch {
            _isLoadingMoreYtDetail.value = true
            val res = musicRepository.getYouTubePlaylistDetailNextPage(
                playlistId = id,
                continuationToken = token,
                apiKey = key,
                clientVersion = ytDetailClientVersion
            )
            res.onSuccess { page ->
                val existingKeys = _ytDetailItems.value.mapTo(HashSet()) { it.setVideoId ?: it.song.id }
                val fresh = page.items.filter { (it.setVideoId ?: it.song.id) !in existingKeys }
                if (fresh.isNotEmpty()) {
                    _ytDetailItems.value = _ytDetailItems.value + fresh
                }
                val nextToken = if (page.nextContinuationToken == token || page.items.isEmpty()) {
                    null
                } else {
                    page.nextContinuationToken
                }
                ytDetailContinuationToken = nextToken
                _hasMoreYtDetail.value = !nextToken.isNullOrBlank()
            }
            _isLoadingMoreYtDetail.value = false
        }
    }

    fun createYouTubePlaylist(
        title: String,
        privacyStatus: String = "PRIVATE",
        initialVideoId: String? = null,
        onResult: (Boolean, String) -> Unit
    ) {
        viewModelScope.launch {
            val videoIds = if (!initialVideoId.isNullOrBlank() && !initialVideoId.startsWith("local_")) {
                listOf(initialVideoId)
            } else {
                emptyList()
            }
            val res = musicRepository.createYouTubePlaylist(
                title = title,
                privacyStatus = privacyStatus,
                videoIds = videoIds
            )
            res.onSuccess {
                loadYouTubePlaylists(forceRefresh = true)
                val msg = if (videoIds.isNotEmpty()) {
                    "Playlist YouTube \"$title\" dibuat & lagu ditambahkan"
                } else {
                    "Playlist YouTube \"$title\" berhasil dibuat"
                }
                onResult(true, msg)
            }.onFailure { err ->
                onResult(false, err.message ?: "Gagal membuat playlist YouTube")
            }
        }
    }

    fun deleteYouTubePlaylist(
        playlistId: String,
        playlistTitle: String,
        onResult: (Boolean, String) -> Unit
    ) {
        viewModelScope.launch {
            val res = musicRepository.deleteYouTubePlaylist(playlistId)
            res.onSuccess {
                _youtubePlaylists.value = _youtubePlaylists.value.filterNot { it.id == playlistId }
                if (_ytDetailId.value == playlistId) {
                    _ytDetailItems.value = emptyList()
                    _ytDetailId.value = ""
                }
                onResult(true, "Playlist \"$playlistTitle\" dihapus dari YouTube")
            }.onFailure { err ->
                onResult(false, err.message ?: "Gagal menghapus playlist YouTube")
            }
        }
    }

    fun renameYouTubePlaylist(
        playlistId: String,
        newTitle: String,
        privacyStatus: String? = null,
        onResult: (Boolean, String) -> Unit
    ) {
        viewModelScope.launch {
            val res = musicRepository.renameYouTubePlaylist(playlistId, newTitle, privacyStatus)
            res.onSuccess {
                val updatedPrivacy = privacyStatus ?: _ytDetailPrivacy.value
                _youtubePlaylists.value = _youtubePlaylists.value.map { pl ->
                    if (pl.id == playlistId) {
                        pl.copy(
                            title = newTitle.trim(),
                            privacyStatus = privacyStatus ?: pl.privacyStatus
                        )
                    } else pl
                }
                if (_ytDetailId.value == playlistId) {
                    _ytDetailTitle.value = newTitle.trim()
                    _ytDetailPrivacy.value = updatedPrivacy
                }
                onResult(true, "Playlist berhasil diperbarui")
            }.onFailure { err ->
                onResult(false, err.message ?: "Gagal memperbarui playlist YouTube")
            }
        }
    }

    fun addSongToYouTubePlaylist(
        playlistId: String,
        playlistTitle: String,
        song: Song,
        onResult: (Boolean, String) -> Unit
    ) {
        viewModelScope.launch {
            val res = musicRepository.addVideoToYouTubePlaylist(playlistId, song.id)
            res.onSuccess {
                onResult(true, "\"${song.title}\" ditambahkan ke playlist YouTube \"$playlistTitle\"")
            }.onFailure { err ->
                onResult(false, err.message ?: "Gagal menambahkan lagu ke playlist YouTube")
            }
        }
    }

    fun removeVideoFromYouTubePlaylist(
        playlistId: String,
        item: YouTubePlaylistSong,
        onResult: (Boolean, String) -> Unit
    ) {
        viewModelScope.launch {
            val res = musicRepository.removeVideoFromYouTubePlaylist(
                playlistId = playlistId,
                videoId = item.song.id,
                setVideoId = item.setVideoId
            )
            res.onSuccess {
                _ytDetailItems.value = _ytDetailItems.value.filterNot {
                    if (item.setVideoId != null) it.setVideoId == item.setVideoId
                    else it.song.id == item.song.id
                }
                onResult(true, "\"${item.song.title}\" dihapus dari playlist YouTube")
            }.onFailure { err ->
                onResult(false, err.message ?: "Gagal menghapus video dari playlist YouTube")
            }
        }
    }

    fun importYouTubePlaylistToLocal(
        title: String,
        songs: List<Song>,
        onResult: (Boolean, String) -> Unit
    ) {
        if (songs.isEmpty()) {
            onResult(false, "Playlist kosong, tidak ada lagu untuk disimpan.")
            return
        }
        viewModelScope.launch {
            try {
                musicRepository.createPlaylistAndAddSongs(title.trim().ifBlank { "Playlist YouTube" }, songs)
                onResult(true, "${songs.size} lagu disimpan ke playlist lokal \"$title\"")
            } catch (e: Exception) {
                onResult(false, e.message ?: "Gagal menyimpan ke playlist lokal")
            }
        }
    }

    private data class ChannelPaginationContext(
        val channelName: String,
        val channelId: String,
        val channelUrl: String,
        val nextContinuationToken: String?,
        val apiKey: String?,
        val clientVersion: String,
        val isSearchFallback: Boolean
    )

    private var channelJob: Job? = null
    private var loadMoreChannelJob: Job? = null
    private var channelPagination: ChannelPaginationContext? = null

    fun openChannel(song: Song) {
        channelJob?.cancel()
        loadMoreChannelJob?.cancel()
        channelPagination = null
        _channelTitle.value = song.artist.ifBlank { "Channel YouTube" }
        _channelSongs.value = emptyList()
        _channelError.value = null
        _isLoadingChannel.value = true
        _isLoadingMoreChannel.value = false
        _hasMoreChannelSongs.value = false

        channelJob = viewModelScope.launch {
            val result = musicRepository.getChannelPage(song)
            result.onSuccess { page ->
                if (page.resolvedChannelTitle.isNotBlank()) {
                    _channelTitle.value = page.resolvedChannelTitle
                }
                _channelSongs.value = page.songs
                val canLoadMore = !page.nextContinuationToken.isNullOrBlank() && !page.apiKey.isNullOrBlank()
                channelPagination = ChannelPaginationContext(
                    channelName = page.resolvedChannelTitle.ifBlank { _channelTitle.value },
                    channelId = page.resolvedChannelId.ifBlank { song.channelId },
                    channelUrl = page.resolvedChannelUrl.ifBlank { song.channelUrl },
                    nextContinuationToken = page.nextContinuationToken,
                    apiKey = page.apiKey,
                    clientVersion = page.clientVersion,
                    isSearchFallback = page.isSearchFallback
                )
                _hasMoreChannelSongs.value = canLoadMore
                _isLoadingChannel.value = false
            }.onFailure { err ->
                _channelError.value = err.message ?: "Gagal memuat lagu channel"
                _isLoadingChannel.value = false
            }
        }
    }

    fun loadMoreChannelSongs() {
        val ctx = channelPagination ?: return
        val token = ctx.nextContinuationToken
        val key = ctx.apiKey
        if (_isLoadingChannel.value || _isLoadingMoreChannel.value ||
            token.isNullOrBlank() || key.isNullOrBlank()
        ) {
            return
        }

        loadMoreChannelJob = viewModelScope.launch {
            _isLoadingMoreChannel.value = true
            try {
                var currentToken: String? = token
                var appended = false
                var attempts = 0

                while (!currentToken.isNullOrBlank() && !appended && attempts < 2) {
                    attempts++
                    val nextPage = musicRepository.getChannelNextPage(
                        continuationToken = currentToken,
                        apiKey = key,
                        clientVersion = ctx.clientVersion,
                        channelName = ctx.channelName,
                        channelId = ctx.channelId,
                        channelUrl = ctx.channelUrl,
                        isSearchFallback = ctx.isSearchFallback
                    ).getOrNull()

                    if (nextPage == null) {
                        currentToken = null
                        break
                    }

                    val existingIds = _channelSongs.value.mapTo(HashSet()) { it.id }
                    val uniqueNew = nextPage.songs.filter { it.id !in existingIds }
                    if (uniqueNew.isNotEmpty()) {
                        _channelSongs.value = _channelSongs.value + uniqueNew
                        appended = true
                    }

                    currentToken = if (nextPage.nextContinuationToken == currentToken) {
                        null
                    } else {
                        nextPage.nextContinuationToken
                    }

                    if (nextPage.songs.isEmpty()) {
                        currentToken = null
                        break
                    }
                }

                channelPagination = ctx.copy(nextContinuationToken = currentToken)
                _hasMoreChannelSongs.value = !currentToken.isNullOrBlank()
            } finally {
                _isLoadingMoreChannel.value = false
            }
        }
    }

    companion object {
        private const val PREF_KEY_SEARCH_HISTORY = "queries"
        internal const val MAX_SEARCH_HISTORY_ITEMS = 15

        internal fun updateSearchHistoryList(
            current: List<String>,
            rawQuery: String,
            maxItems: Int = MAX_SEARCH_HISTORY_ITEMS
        ): List<String> {
            val trimmed = rawQuery.trim()
            if (trimmed.isBlank()) return current
            val filtered = current.filterNot { it.equals(trimmed, ignoreCase = true) }
            return (listOf(trimmed) + filtered).take(maxItems.coerceAtLeast(1))
        }

        internal fun removeSearchHistoryEntry(
            current: List<String>,
            query: String
        ): List<String> {
            val trimmed = query.trim()
            if (trimmed.isBlank()) return current
            return current.filterNot { it.equals(trimmed, ignoreCase = true) }
        }

        internal fun serializeSearchHistory(history: List<String>): String {
            val arr = JsonArray()
            history.forEach { arr.add(it) }
            return arr.toString()
        }

        internal fun deserializeSearchHistory(raw: String?): List<String> {
            if (raw.isNullOrBlank()) return emptyList()
            return try {
                val parsed = JsonParser().parse(raw)
                if (!parsed.isJsonArray) return emptyList()
                val arr = parsed.asJsonArray
                val result = ArrayList<String>(arr.size())
                for (el in arr) {
                    if (!el.isJsonPrimitive) continue
                    val item = el.asString.trim()
                    if (item.isNotBlank() && result.none { it.equals(item, ignoreCase = true) }) {
                        result.add(item)
                    }
                    if (result.size >= MAX_SEARCH_HISTORY_ITEMS) break
                }
                result
            } catch (_: Exception) {
                emptyList()
            }
        }

        internal fun selectRefreshedRecommendations(
            previousSongs: List<Song>,
            incomingSongs: List<Song>,
            seenIds: Set<String>,
            shuffle: (List<Song>) -> List<Song> = { it.shuffled() }
        ): List<Song> {
            val unique = incomingSongs.distinctBy { it.id }
            if (unique.isEmpty()) return previousSongs

            val previousIds = previousSongs.mapTo(HashSet()) { it.id }
            val unseen = unique.filter { it.id !in seenIds }
            val notPrevious = unique.filter { it.id !in previousIds }

            val picked = when {
                unseen.size >= 6 -> shuffle(unseen)
                unseen.isNotEmpty() -> {
                    val unseenIds = unseen.mapTo(HashSet()) { it.id }
                    val fill = notPrevious.filter { it.id !in unseenIds }
                    shuffle(unseen) + shuffle(fill)
                }
                notPrevious.isNotEmpty() -> shuffle(notPrevious)
                else -> shuffle(unique)
            }

            return if (picked.size > 1 && picked.map { it.id } == previousSongs.map { it.id }) {
                picked.drop(1) + picked.take(1)
            } else {
                picked
            }
        }

        internal fun buildRecommendationQueue(
            selectedSong: Song,
            recommendations: List<Song>,
            limit: Int = 30
        ): List<Song> {
            val seen = HashSet<String>()
            seen.add(selectedSong.id)
            val result = ArrayList<Song>(minOf(recommendations.size, limit) + 1)
            result.add(selectedSong)
            for (rec in recommendations) {
                if (result.size >= limit + 1) break
                if (seen.add(rec.id)) {
                    result.add(rec)
                }
            }
            return result
        }
    }

    /**
     * Plays a single selected song (e.g. from search results) and replaces the upcoming queue
     * with Home / YouTube Music recommendations (following the "Rekomendasi Musik Saja" toggle
     * and signed-in YouTube account) instead of continuing through search results.
     */
    fun playSongWithRecommendations(song: Song) {
        val currentRecs = _recommendations.value
        val initialQueue = buildRecommendationQueue(song, currentRecs)
        playbackManager.playQueue(initialQueue, 0)

        if (currentRecs.isEmpty()) {
            viewModelScope.launch {
                val page = musicRepository.getRecommendationsPage(forceNextSeed = false).getOrNull()
                if (page != null && page.songs.isNotEmpty()) {
                    _recommendations.value = page.songs
                    _isPersonalizedRecommendations.value = page.isPersonalized
                    _isMusicOnlyFeed.value = page.isMusicOnly
                    recsContinuationToken = page.nextContinuationToken
                    recsApiKey = page.apiKey
                    recsClientVersion = page.clientVersion
                    recsFeedSource = page.feedSource

                    if (queueManager.currentSong.value?.id == song.id) {
                        val existingIds = queueManager.queue.value.mapTo(HashSet()) { it.id }
                        page.songs.filter { it.id !in existingIds }
                            .take(30)
                            .forEach { queueManager.addToQueue(it) }
                    }
                }
            }
        }
    }

    fun playSong(song: Song) {
        playbackManager.playSong(song)
        viewModelScope.launch {
            val recs = _recommendations.value
            if (recs.isNotEmpty()) {
                val currentQueueList = queueManager.queue.value
                val newSongs = recs.filter { rec -> currentQueueList.none { it.id == rec.id } }
                val toAdd = if (newSongs.isNotEmpty()) newSongs else recs.shuffled()
                toAdd.take(15).forEach { queueManager.addToQueue(it) }
            }
        }
    }

    fun playQueue(songs: List<Song>, startIndex: Int = 0) {
        playbackManager.playQueue(songs, startIndex)
    }

    fun togglePlayPause() {
        playbackManager.togglePlayPause()
    }

    fun next(isAuto: Boolean = false) {
        playbackManager.playNext(isAuto = isAuto)
    }

    fun previous() {
        playbackManager.playPrevious()
    }

    fun clearQueue() {
        playbackManager.clearQueue()
    }

    fun removeFromQueue(index: Int) {
        playbackManager.removeFromQueue(index)
    }

    fun seekTo(positionMs: Long) {
        playbackManager.seekTo(positionMs)
    }

    fun fastForward(seconds: Int = 10) {
        playbackManager.fastForward(seconds)
    }

    fun fastRewind(seconds: Int = 10) {
        playbackManager.fastRewind(seconds)
    }

    fun toggleShuffle() {
        queueManager.toggleShuffle()
    }

    fun toggleRepeat() {
        queueManager.toggleRepeat()
    }

    fun setAudioOnlyMode(enabled: Boolean) {
        playbackManager.setAudioOnlyMode(enabled)
    }

    fun toggleAudioOnlyMode() {
        playbackManager.toggleAudioOnlyMode()
    }

    fun setAutoNextEnabled(enabled: Boolean) {
        playbackManager.setAutoNextEnabled(enabled)
    }

    fun toggleAutoNext() {
        playbackManager.toggleAutoNext()
    }

    // Pitch control actions (0.5 semitone steps)
    fun setPitchSemitones(semitones: Float) {
        playbackManager.setPitchSemitones(semitones)
    }

    fun increasePitch() {
        playbackManager.increasePitch()
    }

    fun decreasePitch() {
        playbackManager.decreasePitch()
    }

    fun resetPitch() {
        playbackManager.resetPitch()
    }

    // Equalizer & Volume Booster actions
    fun setEqEnabled(enabled: Boolean) {
        playbackManager.audioEffectsManager.setEqEnabled(enabled)
        playbackManager.onAudioEffectsChanged()
    }

    fun selectEqPreset(presetName: String) {
        playbackManager.audioEffectsManager.selectPreset(presetName)
        playbackManager.onAudioEffectsChanged()
    }

    fun adjustEqBand(bandIndex: Int, deltaDb: Int) {
        playbackManager.audioEffectsManager.adjustBand(bandIndex, deltaDb)
        playbackManager.onAudioEffectsChanged()
    }

    fun setEqBandLevel(bandIndex: Int, levelDb: Int) {
        playbackManager.audioEffectsManager.setBandLevel(bandIndex, levelDb)
        playbackManager.onAudioEffectsChanged()
    }

    fun getLiveOutputMeterLevels(): Pair<Float, Float> {
        val dsp = playbackManager.audioEffectsManager.dspProcessor
        val lastNs = dsp.lastAudioMeterUpdateNs
        if (lastNs == 0L) return 0f to 0f
        val ageMs = (System.nanoTime() - lastNs) / 1_000_000L
        return if (ageMs > 350L || !isPlaying.value) {
            0f to 0f
        } else {
            dsp.currentOutputLevel to dsp.peakOutputLevel
        }
    }

    fun increaseBooster() {
        playbackManager.audioEffectsManager.increaseBooster()
        playbackManager.onAudioEffectsChanged()
    }

    fun decreaseBooster() {
        playbackManager.audioEffectsManager.decreaseBooster()
        playbackManager.onAudioEffectsChanged()
    }

    fun setBoosterPercent(percent: Int) {
        playbackManager.audioEffectsManager.setBoosterPercent(percent)
        playbackManager.onAudioEffectsChanged()
    }

    fun resetEqAndBooster() {
        playbackManager.audioEffectsManager.resetAll()
    }

    // Local Music Player actions
    fun loadLocalMusic(context: Context, forceRefresh: Boolean = false) {
        if (!forceRefresh && _localFolders.value.isNotEmpty()) return
        if (_isLoadingLocalMusic.value) return
        _isLoadingLocalMusic.value = true
        viewModelScope.launch(Dispatchers.IO) {
            val folders = LocalMusicScanner.scanFoldersWithMp3(context)
            _localFolders.value = folders
            _isLoadingLocalMusic.value = false
        }
    }

    fun selectCategory(category: FolderCategory?) {
        _selectedCategory.value = category
        _selectedFolder.value = null
    }

    fun selectLocalFolder(folder: LocalFolder?) {
        _selectedFolder.value = folder
    }

    fun playLocalFolder(folder: LocalFolder, startIndex: Int = 0) {
        if (folder.songs.isEmpty()) return
        playbackManager.playQueue(folder.songs, startIndex)
    }

    // Download Modal preparation (instant, on-device)
    fun openDownloadDialog(song: Song) {
        _selectedSongForDownload.value = song
        _videoInfo.value = null
        _isLoadingVideoInfo.value = false
    }

    fun closeDownloadDialog() {
        _selectedSongForDownload.value = null
        _videoInfo.value = null
    }

    fun triggerDownload(song: Song, mediaType: String, quality: String) {
        viewModelScope.launch {
            downloadRepository.startDownload(song, mediaType, quality)
            closeDownloadDialog()
        }
    }

    // Playlist actions
    fun createPlaylist(name: String) {
        viewModelScope.launch {
            musicRepository.createPlaylist(name)
        }
    }

    fun deletePlaylist(playlist: PlaylistEntity) {
        viewModelScope.launch {
            musicRepository.deletePlaylist(playlist)
        }
    }

    fun deletePlaylist(playlist: PlaylistWithCount) {
        viewModelScope.launch {
            musicRepository.deletePlaylistById(playlist.id, playlist.name, playlist.createdAt)
        }
    }

    fun addSongToPlaylist(playlistId: Long, song: Song) {
        viewModelScope.launch {
            musicRepository.addSongToPlaylist(playlistId, song)
        }
    }

    fun addFolderToPlaylist(playlistId: Long, folder: LocalFolder) {
        viewModelScope.launch {
            musicRepository.addSongsToPlaylist(playlistId, folder.songs)
        }
    }

    fun createPlaylistAndAddFolder(playlistName: String, folder: LocalFolder) {
        viewModelScope.launch {
            musicRepository.createPlaylistAndAddSongs(playlistName, folder.songs)
        }
    }

    fun createPlaylistAndAddSong(playlistName: String, song: Song) {
        viewModelScope.launch {
            musicRepository.createPlaylistAndAddSongs(playlistName, listOf(song))
        }
    }

    fun removeSongFromPlaylist(playlistId: Long, songId: String) {
        viewModelScope.launch {
            musicRepository.removeSongFromPlaylist(playlistId, songId)
        }
    }

    fun clearHistory() {
        viewModelScope.launch {
            musicRepository.clearHistory()
        }
    }
}

class MusicViewModelFactory(
    private val musicRepository: MusicRepository,
    private val downloadRepository: DownloadRepository,
    private val playbackManager: PlaybackManager,
    private val queueManager: QueueManager,
    private val context: Context? = null
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        return MusicViewModel(
            musicRepository,
            downloadRepository,
            playbackManager,
            queueManager,
            context
        ) as T
    }
}
