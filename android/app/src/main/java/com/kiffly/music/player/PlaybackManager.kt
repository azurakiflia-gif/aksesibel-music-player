package com.kiffly.music.player

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.util.Log
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.SilenceSkippingAudioProcessor
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.kiffly.music.data.model.Song
import com.kiffly.music.data.remote.ApiClient
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.PlayerConstants
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.YouTubePlayer
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.listeners.AbstractYouTubePlayerListener
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.options.IFramePlayerOptions
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.views.YouTubePlayerView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * PlaybackManager powering all direct media playback in Aksesibel Music Player
 * via high-precision Float32 Media3 ExoPlayer (48kHz Sonic DSP + Equalizer + Volume Booster)
 * and persistent background-enabled YouTube player with Audio/Video mode switching.
 */
enum class PlayerSource {
    IDLE,
    LOCAL_OFFLINE,
    ONLINE_STREAM
}

enum class CacheState {
    IDLE,
    DOWNLOADING,
    READY,
    UNAVAILABLE
}

class PlaybackManager(
    private val context: Context,
    val apiClient: ApiClient,
    val queueManager: QueueManager
) {
    private val scope = CoroutineScope(Dispatchers.Main + Job())
    val audioCacheManager = YouTubeAudioCacheManager(context)
    val audioEffectsManager = AudioEffectsManager(context)
    val musicPitchProcessor = MusicPitchAudioProcessor()

    private val audioAttributes = AudioAttributes.Builder()
        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
        .setUsage(C.USAGE_MEDIA)
        .build()

    // High-clarity Float32 audio pipeline: Phase Vocoder pitch shifter first, then EQ/Booster + soft-limiter.
    // Avoids forcing 48kHz resampling or speech-grade 16-bit Sonic WSOLA artifacts on music.
    private val renderersFactory = object : DefaultRenderersFactory(context) {
        override fun buildAudioSink(
            context: Context,
            enableFloatOutput: Boolean,
            enableAudioTrackPlaybackParams: Boolean
        ): AudioSink {
            val sonic = SonicAudioProcessor()
            val silenceSkipping = SilenceSkippingAudioProcessor()
            val chain = DefaultAudioSink.DefaultAudioProcessorChain(
                arrayOf(musicPitchProcessor, audioEffectsManager.dspProcessor),
                silenceSkipping,
                sonic
            )
            return DefaultAudioSink.Builder(context)
                .setEnableFloatOutput(true)
                .setAudioProcessorChain(chain)
                .build()
        }
    }

    val exoPlayer: ExoPlayer = ExoPlayer.Builder(context, renderersFactory)
        .setAudioAttributes(audioAttributes, true)
        .setWakeMode(C.WAKE_MODE_LOCAL)
        .setHandleAudioBecomingNoisy(true)
        .build()

    // Persistent application-level YouTube player with background playback enabled
    private var persistentPlayerView: YouTubePlayerView? = null
    var activeYouTubePlayer: YouTubePlayer? = null
    private var isPlayerReady: Boolean = false
    private var pendingVideoId: String? = null
    private var pendingStartSeconds: Float = 0f

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _currentPositionMs = MutableStateFlow(0L)
    val currentPositionMs: StateFlow<Long> = _currentPositionMs.asStateFlow()

    private val _durationMs = MutableStateFlow(0L)
    val durationMs: StateFlow<Long> = _durationMs.asStateFlow()

    private val _isBuffering = MutableStateFlow(false)
    val isBuffering: StateFlow<Boolean> = _isBuffering.asStateFlow()

    private val _activeSource = MutableStateFlow(PlayerSource.IDLE)
    val activeSource: StateFlow<PlayerSource> = _activeSource.asStateFlow()

    private val _cacheState = MutableStateFlow(CacheState.IDLE)
    val cacheState: StateFlow<CacheState> = _cacheState.asStateFlow()

    private var cacheJob: Job? = null
    private var prefetchJob: Job? = null
    private var currentCachedFile: File? = null
    private var currentCachedVideoId: String? = null
    private var currentResolvedStream: YouTubeAudioCacheManager.StreamTarget? = null
    private var currentResolvedVideoId: String? = null
    private var isStreamingRemoteInExoPlayer: Boolean = false
    private var pendingHandoffSongId: String? = null
    private var shouldPlayAfterHandoff: Boolean = true
    private var lastYouTubePosElapsedMs: Long = 0L
    @Volatile
    private var userRequestedPause: Boolean = false
    @Volatile
    private var uiTransitionGraceUntilMs: Long = 0L

    fun notifyUiTransition(durationMs: Long = 1800L) {
        uiTransitionGraceUntilMs = SystemClock.elapsedRealtime() + durationMs
    }

    // Pitch Control in 0.5 semitone steps (-6.0 to +6.0 semitones)
    private val _pitchSemitones = MutableStateFlow(0.0f)
    val pitchSemitones: StateFlow<Float> = _pitchSemitones.asStateFlow()

    private val _pitchFactor = MutableStateFlow(1.0f)
    val pitchFactor: StateFlow<Float> = _pitchFactor.asStateFlow()

    // Audio-Only Mode: true hides video canvas, false shows live YouTube video
    private val _isAudioOnlyMode = MutableStateFlow(true)
    val isAudioOnlyMode: StateFlow<Boolean> = _isAudioOnlyMode.asStateFlow()

    private val _harmonicAnalysis = MutableStateFlow<SongHarmonicAnalysis?>(null)
    val harmonicAnalysis: StateFlow<SongHarmonicAnalysis?> = _harmonicAnalysis.asStateFlow()

    private val _isAnalyzingHarmony = MutableStateFlow(false)
    val isAnalyzingHarmony: StateFlow<Boolean> = _isAnalyzingHarmony.asStateFlow()

    private var harmonyJob: Job? = null
    private val harmonyCache = LinkedHashMap<String, SongHarmonicAnalysis>(16, 0.75f, true)

    private val prefs = context.getSharedPreferences("kiffly_user_settings", Context.MODE_PRIVATE)
    private val _isAutoNextEnabled = MutableStateFlow(prefs.getBoolean("pref_auto_next", true))
    val isAutoNextEnabled: StateFlow<Boolean> = _isAutoNextEnabled.asStateFlow()

    interface OnlinePlayerBridge {
        fun play()
        fun pause()
        fun seekTo(seconds: Float)
        fun loadVideo(videoId: String)
    }

    var onlineBridge: OnlinePlayerBridge? = null
    var onTrackStarted: ((Song) -> Unit)? = null
    var onQueueDepleted: (() -> Unit)? = null

    private var progressJob: Job? = null

    init {
        prefs.registerOnSharedPreferenceChangeListener { sp, key ->
            if (key == "pref_auto_next") {
                _isAutoNextEnabled.value = sp.getBoolean("pref_auto_next", true)
            }
        }

        exoPlayer.addListener(object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                audioEffectsManager.attachToAudioSession(audioSessionId)
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (_activeSource.value == PlayerSource.LOCAL_OFFLINE && pendingHandoffSongId == null) {
                    _isPlaying.value = isPlaying
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                // Handle seamless handoff from YouTubePlayerView to cached ExoPlayer
                val handoffId = pendingHandoffSongId
                if (handoffId != null) {
                    if (playbackState == Player.STATE_READY && queueManager.currentSong.value?.id == handoffId) {
                        pendingHandoffSongId = null
                        _activeSource.value = PlayerSource.LOCAL_OFFLINE
                        activeYouTubePlayer?.pause()
                        audioEffectsManager.attachToAudioSession(exoPlayer.audioSessionId)
                        musicPitchProcessor.setPitchFactor(_pitchFactor.value)
                        exoPlayer.playbackParameters = PlaybackParameters.DEFAULT
                        if (shouldPlayAfterHandoff) {
                            exoPlayer.play()
                            _isPlaying.value = true
                        } else {
                            exoPlayer.pause()
                            _isPlaying.value = false
                        }
                        _isBuffering.value = false
                        val d = exoPlayer.duration
                        if (d > 0) _durationMs.value = d
                    }
                    return
                }

                if (_activeSource.value != PlayerSource.LOCAL_OFFLINE) return
                when (playbackState) {
                    Player.STATE_BUFFERING -> {
                        _isBuffering.value = true
                    }
                    Player.STATE_READY -> {
                        _isBuffering.value = false
                        audioEffectsManager.attachToAudioSession(exoPlayer.audioSessionId)
                        val d = exoPlayer.duration
                        if (d > 0) {
                            _durationMs.value = d
                        } else {
                            queueManager.currentSong.value?.let {
                                _durationMs.value = it.durationSeconds * 1000L
                            }
                        }
                    }
                    Player.STATE_ENDED -> {
                        _isPlaying.value = false
                        if (_isAutoNextEnabled.value) {
                            playNext(isAuto = true)
                        }
                    }
                    Player.STATE_IDLE -> {
                        _isBuffering.value = false
                    }
                }
            }

            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                Log.e("PlaybackManager", "ExoPlayer playback error: ${error.message}", error)
                if (isStreamingRemoteInExoPlayer) {
                    isStreamingRemoteInExoPlayer = false
                    pendingHandoffSongId = null
                    currentResolvedStream = null
                    val song = queueManager.currentSong.value
                    if (song != null && !song.isDownloaded && !song.id.startsWith("local_")) {
                        val resumeSec = (_currentPositionMs.value / 1000f).coerceAtLeast(0f)
                        val shouldPlay = !userRequestedPause
                        exoPlayer.stop()
                        _activeSource.value = PlayerSource.ONLINE_STREAM
                        lastYouTubePosElapsedMs = SystemClock.elapsedRealtime()
                        if (isPlayerReady && activeYouTubePlayer != null) {
                            if (shouldPlay) {
                                activeYouTubePlayer?.loadVideo(song.id, resumeSec)
                            } else {
                                activeYouTubePlayer?.cueVideo(song.id, resumeSec)
                            }
                        } else {
                            pendingVideoId = song.id
                            pendingStartSeconds = resumeSec
                        }
                        return
                    }
                }
                if (pendingHandoffSongId != null) {
                    pendingHandoffSongId = null
                    return
                }
                _isBuffering.value = false
                _isPlaying.value = false
                if (_isAutoNextEnabled.value) {
                    playNext(isAuto = true)
                }
            }
        })

        startProgressTracker()
    }

    private fun needsDspHandoff(): Boolean {
        return _pitchSemitones.value != 0.0f || audioEffectsManager.isAnyEffectActive()
    }

    fun setPitchSemitones(semitones: Float) {
        val snapped = ((semitones * 2f).roundToInt() / 2f).coerceIn(-6.0f, 6.0f)
        _pitchSemitones.value = snapped
        val factor = 2.0.pow(snapped / 12.0).toFloat()
        _pitchFactor.value = factor
        applyPitchToPlayer(factor)

        if (snapped != 0.0f && _activeSource.value == PlayerSource.ONLINE_STREAM) {
            tryHandoffIfCacheReady()
        }
    }

    fun increasePitch() {
        setPitchSemitones(_pitchSemitones.value + 0.5f)
    }

    fun decreasePitch() {
        setPitchSemitones(_pitchSemitones.value - 0.5f)
    }

    fun resetPitch() {
        setPitchSemitones(0.0f)
    }

    fun onAudioEffectsChanged() {
        if (audioEffectsManager.isAnyEffectActive() && _activeSource.value == PlayerSource.ONLINE_STREAM && _isAudioOnlyMode.value) {
            tryHandoffIfCacheReady()
        }
    }

    private fun tryHandoffIfCacheReady() {
        val song = queueManager.currentSong.value ?: return
        val cached = currentCachedFile
        if (cached != null && currentCachedVideoId == song.id && cached.exists()) {
            handoffOnlineToCachedExoPlayer(song, cached)
        } else if (
            currentResolvedStream != null &&
            currentResolvedVideoId == song.id &&
            _isAudioOnlyMode.value &&
            _activeSource.value == PlayerSource.ONLINE_STREAM
        ) {
            handoffOnlineToStreamExoPlayer(song, currentResolvedStream!!)
        } else if (_cacheState.value == CacheState.IDLE || _cacheState.value == CacheState.UNAVAILABLE) {
            startBackgroundCacheForSong(song)
        }
    }

    fun applyPitchToPlayer(factor: Float) {
        try {
            musicPitchProcessor.setPitchFactor(factor)
            val current = exoPlayer.playbackParameters
            if (current.pitch != 1.0f) {
                exoPlayer.playbackParameters = PlaybackParameters(current.speed, 1.0f)
            }
        } catch (e: Exception) {
            Log.e("PlaybackManager", "Error applying pitch parameter: ${e.message}")
        }
    }

    fun setAudioOnlyMode(enabled: Boolean) {
        if (_isAudioOnlyMode.value == enabled) return
        _isAudioOnlyMode.value = enabled

        val song = queueManager.currentSong.value ?: return
        if (song.isDownloaded || song.id.startsWith("local_")) return

        if (!enabled) {
            // Switching to Video Mode: if currently playing cached ExoPlayer, hand back to YouTubePlayerView so video is visible
            if (_activeSource.value == PlayerSource.LOCAL_OFFLINE) {
                val resumeSec = (_currentPositionMs.value / 1000f).coerceAtLeast(0f)
                val shouldPlay = _isPlaying.value
                pendingHandoffSongId = null
                exoPlayer.stop()
                _activeSource.value = PlayerSource.ONLINE_STREAM
                lastYouTubePosElapsedMs = SystemClock.elapsedRealtime()
                if (isPlayerReady && activeYouTubePlayer != null) {
                    if (shouldPlay) {
                        activeYouTubePlayer?.loadVideo(song.id, resumeSec)
                    } else {
                        activeYouTubePlayer?.cueVideo(song.id, resumeSec)
                    }
                } else {
                    pendingVideoId = song.id
                    pendingStartSeconds = resumeSec
                }
            }
        } else {
            // Switching back to Audio Mode: if Pitch or EQ/Booster is active, hand off to cached ExoPlayer
            if (needsDspHandoff() && _activeSource.value == PlayerSource.ONLINE_STREAM) {
                tryHandoffIfCacheReady()
            }
        }
    }

    fun toggleAudioOnlyMode() {
        setAudioOnlyMode(!_isAudioOnlyMode.value)
    }

    fun setAutoNextEnabled(enabled: Boolean) {
        _isAutoNextEnabled.value = enabled
        prefs.edit().putBoolean("pref_auto_next", enabled).apply()
    }

    fun toggleAutoNext() {
        setAutoNextEnabled(!_isAutoNextEnabled.value)
    }

    fun updateOnlineState(
        isPlaying: Boolean,
        isBuffering: Boolean,
        currentSec: Float,
        durationSec: Float
    ) {
        _activeSource.value = PlayerSource.ONLINE_STREAM
        _isPlaying.value = isPlaying
        _isBuffering.value = isBuffering
        if (currentSec >= 0f) {
            _currentPositionMs.value = (currentSec * 1000f).toLong()
            lastYouTubePosElapsedMs = SystemClock.elapsedRealtime()
        }
        if (durationSec > 0f) {
            _durationMs.value = (durationSec * 1000f).toLong()
        }
        if (isPlaying) {
            startBackgroundService()
        }
    }

    fun getOrCreatePlayerView(ctx: Context): YouTubePlayerView {
        val existing = persistentPlayerView
        if (existing != null) {
            (existing.parent as? android.view.ViewGroup)?.removeView(existing)
            return existing
        }
        persistentPlayerView = YouTubePlayerView(ctx).apply {
                enableAutomaticInitialization = false
                enableBackgroundPlayback(true)
                val options = IFramePlayerOptions.Builder()
                    .controls(0)
                    .origin("https://${ctx.packageName}")
                    .build()

                initialize(object : AbstractYouTubePlayerListener() {
                    override fun onReady(youTubePlayer: YouTubePlayer) {
                        activeYouTubePlayer = youTubePlayer
                        isPlayerReady = true
                        pendingVideoId?.let { vid ->
                            youTubePlayer.loadVideo(vid, pendingStartSeconds)
                            pendingVideoId = null
                            pendingStartSeconds = 0f
                        }
                    }

                    override fun onStateChange(
                        youTubePlayer: YouTubePlayer,
                        state: PlayerConstants.PlayerState
                    ) {
                        if (_activeSource.value != PlayerSource.ONLINE_STREAM) return
                        when (state) {
                            PlayerConstants.PlayerState.PLAYING -> {
                                _isPlaying.value = true
                                _isBuffering.value = false
                                lastYouTubePosElapsedMs = SystemClock.elapsedRealtime()
                                startBackgroundService()
                            }
                            PlayerConstants.PlayerState.PAUSED -> {
                                if (!userRequestedPause && SystemClock.elapsedRealtime() <= uiTransitionGraceUntilMs) {
                                    // WebView video box resized/repositioned during feature/screen transition; keep music playing
                                    scope.launch {
                                        delay(120)
                                        if (!userRequestedPause && _activeSource.value == PlayerSource.ONLINE_STREAM) {
                                            youTubePlayer.play()
                                        }
                                    }
                                } else {
                                    _isPlaying.value = false
                                    _isBuffering.value = false
                                }
                            }
                            PlayerConstants.PlayerState.BUFFERING -> {
                                _isBuffering.value = true
                            }
                            PlayerConstants.PlayerState.ENDED -> {
                                if (_isAutoNextEnabled.value) {
                                    playNext(isAuto = true)
                                }
                            }
                            else -> {}
                        }
                    }

                    override fun onCurrentSecond(
                        youTubePlayer: YouTubePlayer,
                        second: Float
                    ) {
                        if (_activeSource.value == PlayerSource.ONLINE_STREAM) {
                            _currentPositionMs.value = (second * 1000f).toLong().coerceAtLeast(0L)
                            lastYouTubePosElapsedMs = SystemClock.elapsedRealtime()
                        }
                    }

                    override fun onVideoDuration(
                        youTubePlayer: YouTubePlayer,
                        duration: Float
                    ) {
                        if (_activeSource.value == PlayerSource.ONLINE_STREAM && duration > 0) {
                            _durationMs.value = (duration * 1000f).toLong()
                        }
                    }

                    override fun onError(
                        youTubePlayer: YouTubePlayer,
                        error: PlayerConstants.PlayerError
                    ) {
                        if (_activeSource.value != PlayerSource.ONLINE_STREAM) return
                        Log.e("PlaybackManager", "YouTube player error: $error")
                        _isBuffering.value = false
                        _isPlaying.value = false
                    }
                }, options)
            }
        return persistentPlayerView!!
    }

    fun playQueue(songs: List<Song>, startIndex: Int = 0) {
        if (songs.isEmpty()) return
        queueManager.setQueue(songs, startIndex)
        val song = queueManager.currentSong.value
        if (song != null) {
            play(song)
        }
    }

    fun playSong(song: Song) {
        queueManager.playSongImmediately(song)
        play(song)
    }

    private fun startBackgroundService() {
        try {
            val intent = Intent(context, KifflyMediaSessionService::class.java).apply {
                action = KifflyMediaSessionService.ACTION_START_FOREGROUND
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        } catch (e: Exception) {
            Log.e("PlaybackManager", "Error starting background playback service: ${e.message}")
        }
    }

    private fun stopBackgroundService() {
        try {
            val intent = Intent(context, KifflyMediaSessionService::class.java).apply {
                action = KifflyMediaSessionService.ACTION_STOP_FOREGROUND
            }
            context.startService(intent)
        } catch (e: Exception) {
            // ignore
        }
    }

    private fun play(song: Song) {
        userRequestedPause = false
        onTrackStarted?.invoke(song)

        cacheJob?.cancel()
        cacheJob = null
        harmonyJob?.cancel()
        harmonyJob = null
        _harmonicAnalysis.value = harmonyCache[song.id]
        _isAnalyzingHarmony.value = false
        pendingHandoffSongId = null
        currentCachedFile = null
        currentCachedVideoId = null
        currentResolvedStream = null
        currentResolvedVideoId = null
        isStreamingRemoteInExoPlayer = false
        _cacheState.value = CacheState.IDLE

        val path = song.localFilePath
        val isContentUri = !path.isNullOrBlank() && path.startsWith("content://")
        val isLocalFile = !path.isNullOrBlank() && !isContentUri && File(path).let { it.exists() && it.canRead() }
        val isLocal = song.isDownloaded && (isContentUri || isLocalFile)

        startBackgroundService()

        if (isLocal) {
            activeYouTubePlayer?.pause()
            _activeSource.value = PlayerSource.LOCAL_OFFLINE
            _cacheState.value = CacheState.READY
            val uri = if (isContentUri) Uri.parse(path) else Uri.fromFile(File(path!!))
            playUriInExoPlayer(song, uri, startPositionMs = 0L)
            startHarmonyAnalysis(song, uri)
            scheduleUpcomingPrefetch()
            return
        }

        // If already cached on disk and in Audio Mode with DSP active, play immediately via ExoPlayer
        val alreadyCached = audioCacheManager.getCachedFile(song.id)
        if (alreadyCached != null && _isAudioOnlyMode.value && needsDspHandoff()) {
            currentCachedFile = alreadyCached
            currentCachedVideoId = song.id
            _cacheState.value = CacheState.READY
            activeYouTubePlayer?.pause()
            _activeSource.value = PlayerSource.LOCAL_OFFLINE
            val cacheUri = Uri.fromFile(alreadyCached)
            playUriInExoPlayer(song, cacheUri, startPositionMs = 0L)
            startHarmonyAnalysis(song, cacheUri)
            scheduleUpcomingPrefetch()
            return
        }

        // Start native YouTube streaming immediately (ZERO buffer delay!)
        exoPlayer.stop()
        _activeSource.value = PlayerSource.ONLINE_STREAM
        _durationMs.value = if (song.durationSeconds > 0) song.durationSeconds * 1000L else 0L
        _currentPositionMs.value = 0L
        lastYouTubePosElapsedMs = SystemClock.elapsedRealtime()
        _isPlaying.value = true
        _isBuffering.value = false

        if (isPlayerReady && activeYouTubePlayer != null) {
            activeYouTubePlayer?.loadVideo(song.id, 0f)
        } else {
            pendingVideoId = song.id
            pendingStartSeconds = 0f
        }

        if (alreadyCached != null) {
            currentCachedFile = alreadyCached
            currentCachedVideoId = song.id
            _cacheState.value = CacheState.READY
            startHarmonyAnalysis(song, Uri.fromFile(alreadyCached))
            scheduleUpcomingPrefetch()
        } else {
            startBackgroundCacheForSong(song)
        }
    }

    private fun playUriInExoPlayer(song: Song, uri: Uri, startPositionMs: Long) {
        val mediaMetadata = MediaMetadata.Builder()
            .setTitle(song.title)
            .setArtist(song.artist)
            .setArtworkUri(if (song.thumbnailUrl.isNotBlank()) Uri.parse(song.thumbnailUrl) else null)
            .build()

        val mediaItem = MediaItem.Builder()
            .setUri(uri)
            .setMediaMetadata(mediaMetadata)
            .build()

        _durationMs.value = if (song.durationSeconds > 0) song.durationSeconds * 1000L else 0L
        _currentPositionMs.value = startPositionMs

        exoPlayer.stop()
        isStreamingRemoteInExoPlayer = false
        exoPlayer.setMediaItem(mediaItem)
        exoPlayer.playbackParameters = PlaybackParameters.DEFAULT
        if (startPositionMs > 0L) {
            exoPlayer.seekTo(startPositionMs)
        }
        exoPlayer.prepare()
        applyPitchToPlayer(_pitchFactor.value)
        audioEffectsManager.attachToAudioSession(exoPlayer.audioSessionId)
        exoPlayer.play()
        _isPlaying.value = true
        _isBuffering.value = false
    }

    private fun startBackgroundCacheForSong(song: Song) {
        if (song.id.startsWith("local_")) return
        _cacheState.value = CacheState.DOWNLOADING
        cacheJob?.cancel()
        cacheJob = scope.launch {
            val file = audioCacheManager.getOrDownloadCache(song.id) { resolvedTarget ->
                if (queueManager.currentSong.value?.id == song.id) {
                    scope.launch {
                        if (queueManager.currentSong.value?.id == song.id) {
                            currentResolvedStream = resolvedTarget
                            currentResolvedVideoId = song.id
                            if ((_pitchSemitones.value != 0.0f || (_isAudioOnlyMode.value && audioEffectsManager.isAnyEffectActive())) &&
                                _activeSource.value == PlayerSource.ONLINE_STREAM &&
                                pendingHandoffSongId == null
                            ) {
                                handoffOnlineToStreamExoPlayer(song, resolvedTarget)
                            }
                        }
                    }
                }
            }
            if (queueManager.currentSong.value?.id != song.id) return@launch
            if (file != null && file.exists()) {
                currentCachedFile = file
                currentCachedVideoId = song.id
                _cacheState.value = CacheState.READY
                startHarmonyAnalysis(song, Uri.fromFile(file))
                if ((_pitchSemitones.value != 0.0f || (_isAudioOnlyMode.value && audioEffectsManager.isAnyEffectActive())) &&
                    _activeSource.value == PlayerSource.ONLINE_STREAM
                ) {
                    handoffOnlineToCachedExoPlayer(song, file)
                }
                scheduleUpcomingPrefetch()
            } else {
                _cacheState.value = CacheState.UNAVAILABLE
            }
        }
    }

    private fun scheduleUpcomingPrefetch() {
        val queue = queueManager.queue.value
        val currentIdx = queueManager.currentIndex.value
        val upcomingIds = selectUpcomingPrefetchIds(queue, currentIdx, limit = 2)
        if (upcomingIds.isEmpty()) return
        prefetchJob?.cancel()
        prefetchJob = scope.launch {
            for (videoId in upcomingIds) {
                if (audioCacheManager.getCachedFile(videoId) == null) {
                    audioCacheManager.prefetchCache(videoId)
                }
            }
        }
    }

    private fun startHarmonyAnalysis(song: Song, uri: Uri) {
        val existing = harmonyCache[song.id]
        if (existing != null) {
            _harmonicAnalysis.value = existing
            _isAnalyzingHarmony.value = false
            return
        }
        harmonyJob?.cancel()
        _isAnalyzingHarmony.value = true
        harmonyJob = scope.launch {
            val result = withContext(Dispatchers.Default) {
                MusicKeyAndChordAnalyzer.analyzeFromUri(context, uri)
            }
            if (queueManager.currentSong.value?.id == song.id) {
                if (result != null) {
                    if (harmonyCache.size >= 20) {
                        val oldestKey = harmonyCache.keys.firstOrNull()
                        if (oldestKey != null) harmonyCache.remove(oldestKey)
                    }
                    harmonyCache[song.id] = result
                }
                _harmonicAnalysis.value = result
                _isAnalyzingHarmony.value = false
            }
        }
    }

    private fun handoffOnlineToCachedExoPlayer(song: Song, cacheFile: File) {
        if (pendingHandoffSongId == song.id) return
        val now = SystemClock.elapsedRealtime()
        val driftMs = if (_isPlaying.value && lastYouTubePosElapsedMs > 0L) {
            (now - lastYouTubePosElapsedMs).coerceIn(0L, 1200L)
        } else 0L
        val resumePosMs = (_currentPositionMs.value + driftMs).coerceAtLeast(0L)

        pendingHandoffSongId = song.id
        shouldPlayAfterHandoff = _isPlaying.value

        val mediaMetadata = MediaMetadata.Builder()
            .setTitle(song.title)
            .setArtist(song.artist)
            .setArtworkUri(if (song.thumbnailUrl.isNotBlank()) Uri.parse(song.thumbnailUrl) else null)
            .build()

        val mediaItem = MediaItem.Builder()
            .setUri(Uri.fromFile(cacheFile))
            .setMediaMetadata(mediaMetadata)
            .build()

        exoPlayer.stop()
        isStreamingRemoteInExoPlayer = false
        exoPlayer.setMediaItem(mediaItem)
        musicPitchProcessor.setPitchFactor(_pitchFactor.value)
        exoPlayer.playbackParameters = PlaybackParameters.DEFAULT
        exoPlayer.seekTo(resumePosMs)
        exoPlayer.prepare()
    }

    private fun handoffOnlineToStreamExoPlayer(
        song: Song,
        streamTarget: YouTubeAudioCacheManager.StreamTarget
    ) {
        if (pendingHandoffSongId == song.id) return
        val now = SystemClock.elapsedRealtime()
        val driftMs = if (_isPlaying.value && lastYouTubePosElapsedMs > 0L) {
            (now - lastYouTubePosElapsedMs).coerceIn(0L, 1200L)
        } else 0L
        val resumePosMs = (_currentPositionMs.value + driftMs).coerceAtLeast(0L)

        pendingHandoffSongId = song.id
        shouldPlayAfterHandoff = _isPlaying.value
        isStreamingRemoteInExoPlayer = true

        val mediaMetadata = MediaMetadata.Builder()
            .setTitle(song.title)
            .setArtist(song.artist)
            .setArtworkUri(if (song.thumbnailUrl.isNotBlank()) Uri.parse(song.thumbnailUrl) else null)
            .build()

        val mediaItem = MediaItem.Builder()
            .setUri(Uri.parse(streamTarget.url))
            .setMediaMetadata(mediaMetadata)
            .build()

        val httpFactory = DefaultHttpDataSource.Factory()
            .setUserAgent(streamTarget.userAgent)
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(8_000)
            .setReadTimeoutMs(12_000)
        val mediaSource = DefaultMediaSourceFactory(httpFactory).createMediaSource(mediaItem)

        exoPlayer.stop()
        exoPlayer.setMediaSource(mediaSource)
        musicPitchProcessor.setPitchFactor(_pitchFactor.value)
        exoPlayer.playbackParameters = PlaybackParameters.DEFAULT
        exoPlayer.seekTo(resumePosMs)
        exoPlayer.prepare()
    }

    fun resumeOrPlay() {
        userRequestedPause = false
        if (pendingHandoffSongId != null) {
            shouldPlayAfterHandoff = true
        }
        when (_activeSource.value) {
            PlayerSource.LOCAL_OFFLINE -> {
                startBackgroundService()
                exoPlayer.play()
                _isPlaying.value = true
            }
            PlayerSource.ONLINE_STREAM -> {
                startBackgroundService()
                activeYouTubePlayer?.play()
                _isPlaying.value = true
            }
            PlayerSource.IDLE -> {
                queueManager.currentSong.value?.let { play(it) }
            }
        }
    }

    fun explicitPause() {
        userRequestedPause = true
        if (pendingHandoffSongId != null) {
            shouldPlayAfterHandoff = false
        }
        when (_activeSource.value) {
            PlayerSource.LOCAL_OFFLINE -> {
                exoPlayer.pause()
                _isPlaying.value = false
            }
            PlayerSource.ONLINE_STREAM -> {
                activeYouTubePlayer?.pause()
                _isPlaying.value = false
            }
            PlayerSource.IDLE -> {
                _isPlaying.value = false
            }
        }
    }

    fun togglePlayPause() {
        if (_isPlaying.value) {
            explicitPause()
        } else {
            resumeOrPlay()
        }
    }

    fun playNext(isAuto: Boolean = false) {
        val nextSong = queueManager.next(isAutoCompletion = isAuto)
        if (nextSong != null) {
            play(nextSong)
        } else {
            if (_isAutoNextEnabled.value) {
                onQueueDepleted?.invoke()
            } else {
                stop()
            }
        }
    }

    fun playPrevious() {
        val currentSeconds = _currentPositionMs.value / 1000L
        val prevSong = queueManager.previous(currentSeconds)
        if (prevSong != null) {
            if (currentSeconds > 3) {
                seekTo(0)
            } else {
                play(prevSong)
            }
        }
    }

    fun seekTo(positionMs: Long) {
        val validPos = positionMs.coerceAtLeast(0L)
        _currentPositionMs.value = validPos
        if (_activeSource.value == PlayerSource.LOCAL_OFFLINE) {
            exoPlayer.seekTo(validPos)
        } else if (_activeSource.value == PlayerSource.ONLINE_STREAM) {
            val sec = validPos / 1000f
            activeYouTubePlayer?.seekTo(sec)
        }
    }

    fun fastForward(seconds: Int = 10) {
        val effectiveDur = if (_durationMs.value > 0) _durationMs.value else 3600_000L
        val newMs = (_currentPositionMs.value + (seconds * 1000L)).coerceAtMost(effectiveDur)
        seekTo(newMs)
    }

    fun fastRewind(seconds: Int = 10) {
        val newMs = (_currentPositionMs.value - (seconds * 1000L)).coerceAtLeast(0L)
        seekTo(newMs)
    }

    fun stop() {
        cacheJob?.cancel()
        cacheJob = null
        harmonyJob?.cancel()
        harmonyJob = null
        _harmonicAnalysis.value = null
        _isAnalyzingHarmony.value = false
        pendingHandoffSongId = null
        if (exoPlayer.isPlaying) {
            exoPlayer.stop()
        }
        activeYouTubePlayer?.pause()
        _isPlaying.value = false
        _isBuffering.value = false
        _currentPositionMs.value = 0L
        _activeSource.value = PlayerSource.IDLE
        _cacheState.value = CacheState.IDLE
        stopBackgroundService()
    }

    fun clearQueue() {
        queueManager.clearQueue()
        _durationMs.value = 0L
        stop()
    }

    fun removeFromQueue(index: Int) {
        val wasCurrent = queueManager.currentIndex.value == index
        queueManager.removeFromQueue(index)
        if (wasCurrent) {
            val nextSong = queueManager.currentSong.value
            if (nextSong != null) {
                play(nextSong)
            } else {
                _durationMs.value = 0L
                stop()
            }
        }
    }

    private fun startProgressTracker() {
        progressJob?.cancel()
        progressJob = scope.launch {
            while (isActive) {
                if (_activeSource.value == PlayerSource.LOCAL_OFFLINE && exoPlayer.isPlaying) {
                    _currentPositionMs.value = exoPlayer.currentPosition.coerceAtLeast(0L)
                    val d = exoPlayer.duration
                    if (d > 0) {
                        _durationMs.value = d
                    }
                }
                delay(300)
            }
        }
    }

    fun release() {
        cacheJob?.cancel()
        prefetchJob?.cancel()
        progressJob?.cancel()
        audioEffectsManager.releaseEffects()
        exoPlayer.release()
        persistentPlayerView?.release()
        persistentPlayerView = null
        activeYouTubePlayer = null
        isPlayerReady = false
    }

    companion object {
        internal fun selectUpcomingPrefetchIds(
            queue: List<Song>,
            currentIndex: Int,
            limit: Int = 2
        ): List<String> {
            if (queue.isEmpty() || limit <= 0) return emptyList()
            val start = (currentIndex + 1).coerceAtLeast(0)
            if (start >= queue.size) return emptyList()
            val ids = ArrayList<String>(limit)
            for (i in start until queue.size) {
                val s = queue[i]
                if (!s.isDownloaded && !s.id.startsWith("local_") && s.id.isNotBlank() && s.id !in ids) {
                    ids.add(s.id)
                    if (ids.size >= limit) break
                }
            }
            return ids
        }
    }
}
