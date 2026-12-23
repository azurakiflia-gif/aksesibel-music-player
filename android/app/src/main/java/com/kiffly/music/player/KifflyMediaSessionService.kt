package com.kiffly.music.player

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.view.KeyEvent
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaNotification
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.MediaStyleNotificationHelper
import com.google.common.collect.ImmutableList
import com.kiffly.music.KifflyMusicApp
import com.kiffly.music.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.CopyOnWriteArraySet
import kotlin.math.max

class KifflyMediaSessionService : MediaSessionService() {

    private var mediaSession: MediaSession? = null
    private var forwardingPlayer: SessionForwardingPlayer? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var artworkLoadJob: Job? = null
    private var cachedArtworkUrl: String? = null
    private var cachedArtworkBitmap: Bitmap? = null
    private var cachedArtworkBytes: ByteArray? = null

    companion object {
        const val CHANNEL_ID = "kiffly_music_playback"
        const val CHANNEL_NAME = "Pemutaran Latar Belakang Aksesibel Music Player"
        const val NOTIFICATION_ID = 2001

        const val ACTION_START_FOREGROUND = "com.kiffly.music.START_FOREGROUND"
        const val ACTION_STOP_FOREGROUND = "com.kiffly.music.STOP_FOREGROUND"
        const val ACTION_UPDATE_NOTIFICATION = "com.kiffly.music.UPDATE_NOTIFICATION"
        const val ACTION_PLAY_PAUSE = "com.kiffly.music.ACTION_PLAY_PAUSE"
        const val ACTION_PREV = "com.kiffly.music.ACTION_PREV"
        const val ACTION_NEXT = "com.kiffly.music.ACTION_NEXT"

        private const val REQUEST_CODE_OPEN = 100
        private const val REQUEST_CODE_PREV = 101
        private const val REQUEST_CODE_PLAY_PAUSE = 102
        private const val REQUEST_CODE_NEXT = 103
        private const val REQUEST_CODE_STOP = 104
    }

    /**
     * Bridges Media3 MediaSession (Notification bar, Dynamic Bar / Dynamic Island / Now Bar,
     * Lockscreen, Bluetooth AVRCP) uniformly to [PlaybackManager] & [QueueManager] across
     * both local/cached ExoPlayer playback and online YouTube playback.
     */
    private class SessionForwardingPlayer(
        private val playbackManager: PlaybackManager,
        private val queueManager: QueueManager,
        private val artworkBytesProvider: (String) -> ByteArray?
    ) : ForwardingPlayer(playbackManager.exoPlayer) {

        private val sessionListeners = CopyOnWriteArraySet<Player.Listener>()
        private var lastSongId: String? = null
        private var lastDurationMs: Long = -1L

        private val advertisedCommands: Player.Commands = Player.Commands.Builder()
            .addAll(
                Player.COMMAND_PLAY_PAUSE,
                Player.COMMAND_STOP,
                Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM,
                Player.COMMAND_SEEK_TO_PREVIOUS,
                Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
                Player.COMMAND_SEEK_TO_NEXT,
                Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
                Player.COMMAND_GET_CURRENT_MEDIA_ITEM,
                Player.COMMAND_GET_TIMELINE,
                Player.COMMAND_GET_METADATA
            )
            .build()

        fun notifySessionStateChanged() {
            val playing = isPlaying
            val state = playbackState
            val meta = mediaMetadata
            val currentItem = currentMediaItem
            val songId = queueManager.currentSong.value?.id
            val durMs = playbackManager.durationMs.value
            val songChanged = songId != lastSongId
            val durationChanged = durMs != lastDurationMs
            lastSongId = songId
            lastDurationMs = durMs

            val timeline = currentTimeline
            sessionListeners.forEach { listener ->
                listener.onAvailableCommandsChanged(advertisedCommands)
                if (songChanged || durationChanged) {
                    listener.onTimelineChanged(timeline, Player.TIMELINE_CHANGE_REASON_SOURCE_UPDATE)
                }
                if (songChanged) {
                    listener.onMediaItemTransition(
                        currentItem,
                        Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED
                    )
                }
                listener.onMediaMetadataChanged(meta)
                listener.onPlaybackStateChanged(state)
                listener.onIsPlayingChanged(playing)
            }
        }

        fun notifySeekCompleted(oldPositionMs: Long, newPositionMs: Long) {
            val item = currentMediaItem
            val oldPos = Player.PositionInfo(
                /* windowUid = */ item?.mediaId,
                /* mediaItemIndex = */ 0,
                /* mediaItem = */ item,
                /* periodUid = */ item?.mediaId,
                /* periodIndex = */ 0,
                /* positionMs = */ oldPositionMs.coerceAtLeast(0L),
                /* contentPositionMs = */ oldPositionMs.coerceAtLeast(0L),
                /* adGroupIndex = */ C.INDEX_UNSET,
                /* adIndexInAdGroup = */ C.INDEX_UNSET
            )
            val newPos = Player.PositionInfo(
                /* windowUid = */ item?.mediaId,
                /* mediaItemIndex = */ 0,
                /* mediaItem = */ item,
                /* periodUid = */ item?.mediaId,
                /* periodIndex = */ 0,
                /* positionMs = */ newPositionMs.coerceAtLeast(0L),
                /* contentPositionMs = */ newPositionMs.coerceAtLeast(0L),
                /* adGroupIndex = */ C.INDEX_UNSET,
                /* adIndexInAdGroup = */ C.INDEX_UNSET
            )
            sessionListeners.forEach { listener ->
                listener.onPositionDiscontinuity(oldPos, newPos, Player.DISCONTINUITY_REASON_SEEK)
            }
        }

        override fun addListener(listener: Player.Listener) {
            sessionListeners.add(listener)
            super.addListener(listener)
        }

        override fun removeListener(listener: Player.Listener) {
            sessionListeners.remove(listener)
            super.removeListener(listener)
        }

        override fun getAvailableCommands(): Player.Commands = advertisedCommands

        override fun isCommandAvailable(command: Int): Boolean {
            return advertisedCommands.contains(command) || super.isCommandAvailable(command)
        }

        override fun isPlaying(): Boolean = playbackManager.isPlaying.value

        override fun getPlayWhenReady(): Boolean = playbackManager.isPlaying.value

        override fun setPlayWhenReady(playWhenReady: Boolean) {
            if (playWhenReady) {
                playbackManager.resumeOrPlay()
            } else {
                playbackManager.explicitPause()
            }
        }

        override fun play() {
            playbackManager.resumeOrPlay()
        }

        override fun pause() {
            playbackManager.explicitPause()
        }

        override fun stop() {
            playbackManager.stop()
        }

        override fun getPlaybackState(): Int {
            if (queueManager.currentSong.value == null) return Player.STATE_IDLE
            return if (playbackManager.isBuffering.value) Player.STATE_BUFFERING else Player.STATE_READY
        }

        override fun hasNext(): Boolean = queueManager.currentSong.value != null

        @Deprecated("Deprecated in Java")
        override fun hasNextWindow(): Boolean = queueManager.currentSong.value != null

        override fun hasNextMediaItem(): Boolean = queueManager.currentSong.value != null

        override fun seekToNext() {
            playbackManager.playNext(isAuto = false)
        }

        @Deprecated("Deprecated in Java")
        override fun seekToNextWindow() {
            playbackManager.playNext(isAuto = false)
        }

        override fun seekToNextMediaItem() {
            playbackManager.playNext(isAuto = false)
        }

        override fun hasPrevious(): Boolean = queueManager.currentSong.value != null

        @Deprecated("Deprecated in Java")
        override fun hasPreviousWindow(): Boolean = queueManager.currentSong.value != null

        override fun hasPreviousMediaItem(): Boolean = queueManager.currentSong.value != null

        override fun seekToPrevious() {
            playbackManager.playPrevious()
        }

        @Deprecated("Deprecated in Java")
        override fun seekToPreviousWindow() {
            playbackManager.playPrevious()
        }

        override fun seekToPreviousMediaItem() {
            playbackManager.playPrevious()
        }

        override fun seekTo(positionMs: Long) {
            val oldPos = currentPosition
            val targetPos = positionMs.coerceAtLeast(0L)
            playbackManager.seekTo(targetPos)
            notifySeekCompleted(oldPos, targetPos)
        }

        override fun seekTo(mediaItemIndex: Int, positionMs: Long) {
            seekTo(positionMs)
        }

        override fun isCurrentMediaItemSeekable(): Boolean {
            return queueManager.currentSong.value != null && playbackManager.durationMs.value > 0L
        }

        override fun getCurrentPosition(): Long = playbackManager.currentPositionMs.value

        override fun getContentPosition(): Long = playbackManager.currentPositionMs.value

        override fun getDuration(): Long {
            val dur = playbackManager.durationMs.value
            return if (dur > 0L) dur else C.TIME_UNSET
        }

        override fun getCurrentMediaItemIndex(): Int = 0

        @Deprecated("Deprecated in Java")
        override fun getCurrentWindowIndex(): Int = 0

        override fun getCurrentPeriodIndex(): Int = 0

        override fun getCurrentTimeline(): Timeline {
            val song = queueManager.currentSong.value ?: return Timeline.EMPTY
            val item = currentMediaItem ?: return Timeline.EMPTY
            val durMs = playbackManager.durationMs.value
            val durUs = if (durMs > 0L) durMs * 1000L else C.TIME_UNSET
            return object : Timeline() {
                override fun getWindowCount(): Int = 1

                override fun getWindow(
                    windowIndex: Int,
                    window: Window,
                    defaultPositionProjectionUs: Long
                ): Window {
                    return window.set(
                        /* uid = */ song.id,
                        /* mediaItem = */ item,
                        /* manifest = */ null,
                        /* presentationStartTimeMs = */ C.TIME_UNSET,
                        /* windowStartTimeMs = */ C.TIME_UNSET,
                        /* elapsedRealtimeEpochOffsetMs = */ C.TIME_UNSET,
                        /* isSeekable = */ durUs != C.TIME_UNSET,
                        /* isDynamic = */ false,
                        /* liveConfiguration = */ null,
                        /* defaultPositionUs = */ 0L,
                        /* durationUs = */ durUs,
                        /* firstPeriodIndex = */ 0,
                        /* lastPeriodIndex = */ 0,
                        /* positionInFirstPeriodUs = */ 0L
                    )
                }

                override fun getPeriodCount(): Int = 1

                override fun getPeriod(periodIndex: Int, period: Period, setIds: Boolean): Period {
                    return period.set(
                        /* id = */ if (setIds) song.id else null,
                        /* uid = */ if (setIds) song.id else null,
                        /* windowIndex = */ 0,
                        /* durationUs = */ durUs,
                        /* positionInWindowUs = */ 0L
                    )
                }

                override fun getIndexOfPeriod(uid: Any): Int = if (uid == song.id) 0 else C.INDEX_UNSET

                override fun getUidOfPeriod(periodIndex: Int): Any = song.id
            }
        }

        override fun getMediaMetadata(): MediaMetadata {
            val song = queueManager.currentSong.value ?: return super.getMediaMetadata()
            val builder = MediaMetadata.Builder()
                .setTitle(song.title)
                .setArtist(song.artist)
                .setAlbumTitle("Aksesibel Music Player")
            val artBytes = artworkBytesProvider(song.thumbnailUrl)
            if (artBytes != null && artBytes.isNotEmpty()) {
                builder.setArtworkData(artBytes, MediaMetadata.PICTURE_TYPE_FRONT_COVER)
            } else if (song.thumbnailUrl.isNotBlank()) {
                builder.setArtworkUri(Uri.parse(song.thumbnailUrl))
            }
            return builder.build()
        }

        override fun getCurrentMediaItem(): MediaItem? {
            val song = queueManager.currentSong.value ?: return super.getCurrentMediaItem()
            return MediaItem.Builder()
                .setMediaId(song.id)
                .setMediaMetadata(mediaMetadata)
                .build()
        }

        override fun getMediaItemCount(): Int {
            return if (queueManager.currentSong.value != null) 1 else 0
        }
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()

        // Use our unified MediaStyle notification so Media3 never posts a duplicate notification ID
        setMediaNotificationProvider(object : MediaNotification.Provider {
            override fun createNotification(
                mediaSession: MediaSession,
                customLayout: ImmutableList<CommandButton>,
                actionFactory: MediaNotification.ActionFactory,
                onNotificationChangedCallback: MediaNotification.Provider.Callback
            ): MediaNotification {
                return MediaNotification(NOTIFICATION_ID, buildNotification())
            }

            override fun handleCustomCommand(
                session: MediaSession,
                action: String,
                extras: Bundle
            ): Boolean = false
        })

        val powerManager = getSystemService(Context.POWER_SERVICE) as? PowerManager
        wakeLock = powerManager?.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "KifflyMusic::PlaybackWakeLock"
        )
        wakeLock?.setReferenceCounted(false)

        val app = application as? KifflyMusicApp
        val playbackManager = app?.playbackManager
        val queueManager = app?.queueManager

        if (playbackManager != null && queueManager != null) {
            val player = SessionForwardingPlayer(
                playbackManager = playbackManager,
                queueManager = queueManager,
                artworkBytesProvider = { url ->
                    if (url.isNotBlank() && url == cachedArtworkUrl) cachedArtworkBytes else null
                }
            )
            forwardingPlayer = player

            val sessionActivity = createOpenAppPendingIntent()
            val callback = object : MediaSession.Callback {
                override fun onMediaButtonEvent(
                    session: MediaSession,
                    controllerInfo: MediaSession.ControllerInfo,
                    intent: Intent
                ): Boolean {
                    val keyEvent: KeyEvent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableExtra(Intent.EXTRA_KEY_EVENT, KeyEvent::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra(Intent.EXTRA_KEY_EVENT)
                    }

                    if (keyEvent != null && keyEvent.action == KeyEvent.ACTION_DOWN && keyEvent.repeatCount == 0) {
                        when (keyEvent.keyCode) {
                            KeyEvent.KEYCODE_MEDIA_NEXT -> {
                                playbackManager.playNext(isAuto = false)
                                return true
                            }
                            KeyEvent.KEYCODE_MEDIA_PREVIOUS -> {
                                playbackManager.playPrevious()
                                return true
                            }
                            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
                            KeyEvent.KEYCODE_HEADSETHOOK -> {
                                playbackManager.togglePlayPause()
                                return true
                            }
                            KeyEvent.KEYCODE_MEDIA_PLAY -> {
                                playbackManager.resumeOrPlay()
                                return true
                            }
                            KeyEvent.KEYCODE_MEDIA_PAUSE -> {
                                playbackManager.explicitPause()
                                return true
                            }
                        }
                    }
                    return super.onMediaButtonEvent(session, controllerInfo, intent)
                }
            }

            val session = MediaSession.Builder(this, player)
                .setSessionActivity(sessionActivity)
                .setCallback(callback)
                .build()
            mediaSession = session
            addSession(session)

            // Keep MediaSession, Dynamic Bar / Lockscreen, Bluetooth AVRCP, and notification synced
            serviceScope.launch {
                combine(
                    queueManager.currentSong,
                    playbackManager.isPlaying,
                    playbackManager.isBuffering,
                    playbackManager.activeSource,
                    playbackManager.durationMs
                ) { song, _, _, _, _ -> song }
                    .collect { song ->
                        if (song != null) {
                            maybeLoadArtwork(song.thumbnailUrl)
                        }
                        player.notifySessionStateChanged()
                        updateNotificationSafe(startForeground = playbackManager.isPlaying.value)
                    }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val app = application as? KifflyMusicApp
        val playbackManager = app?.playbackManager

        when (intent?.action) {
            ACTION_STOP_FOREGROUND -> {
                playbackManager?.explicitPause()
                releaseWakeLock()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_PREV -> {
                playbackManager?.playPrevious()
                acquireWakeLock()
                updateNotificationSafe(startForeground = true)
            }
            ACTION_PLAY_PAUSE -> {
                playbackManager?.togglePlayPause()
                val playing = playbackManager?.isPlaying?.value == true
                if (playing) acquireWakeLock() else releaseWakeLock()
                forwardingPlayer?.notifySessionStateChanged()
                updateNotificationSafe(startForeground = playing)
            }
            ACTION_NEXT -> {
                playbackManager?.playNext(isAuto = false)
                acquireWakeLock()
                updateNotificationSafe(startForeground = true)
            }
            else -> {
                acquireWakeLock()
                startForegroundSafely()
            }
        }
        return super.onStartCommand(intent, flags, startId)
    }

    override fun onUpdateNotification(session: MediaSession, startInForegroundRequired: Boolean) {
        updateNotificationSafe(startForeground = startInForegroundRequired)
    }

    private fun updateNotificationSafe(startForeground: Boolean) {
        val app = application as? KifflyMusicApp
        val hasSong = app?.queueManager?.currentSong?.value != null
        if (!hasSong) return
        if (startForeground) {
            startForegroundSafely()
        } else {
            try {
                val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                nm?.notify(NOTIFICATION_ID, buildNotification())
            } catch (_: Exception) {
            }
        }
    }

    private fun startForegroundSafely() {
        try {
            val fgType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            } else {
                0
            }
            ServiceCompat.startForeground(this, NOTIFICATION_ID, buildNotification(), fgType)
        } catch (_: Exception) {
        }
    }

    private fun createOpenAppPendingIntent(): PendingIntent {
        val intent = Intent(this, MainActivity::class.java).apply {
            action = Intent.ACTION_MAIN
            addCategory(Intent.CATEGORY_LAUNCHER)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            this,
            REQUEST_CODE_OPEN,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    private fun createServiceActionPendingIntent(action: String, requestCode: Int): PendingIntent {
        val intent = Intent(this, KifflyMediaSessionService::class.java).apply {
            this.action = action
        }
        return PendingIntent.getService(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    private fun maybeLoadArtwork(thumbnailUrl: String) {
        if (thumbnailUrl.isBlank() || !thumbnailUrl.startsWith("http")) return
        if (thumbnailUrl == cachedArtworkUrl && cachedArtworkBitmap != null) return

        cachedArtworkUrl = thumbnailUrl
        cachedArtworkBitmap = null
        cachedArtworkBytes = null

        artworkLoadJob?.cancel()
        artworkLoadJob = serviceScope.launch {
            val result = withContext(Dispatchers.IO) { fetchScaledArtwork(thumbnailUrl) }
            if (result != null && thumbnailUrl == cachedArtworkUrl) {
                cachedArtworkBitmap = result.first
                cachedArtworkBytes = result.second
                forwardingPlayer?.notifySessionStateChanged()
                val playing = (application as? KifflyMusicApp)?.playbackManager?.isPlaying?.value == true
                updateNotificationSafe(startForeground = playing)
            }
        }
    }

    private fun fetchScaledArtwork(urlString: String): Pair<Bitmap, ByteArray>? {
        return try {
            val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
                connectTimeout = 5000
                readTimeout = 5000
                instanceFollowRedirects = true
            }
            val rawBytes = conn.inputStream.use { it.readBytes() }
            conn.disconnect()

            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, boundsOpts)
            val maxDim = max(boundsOpts.outWidth, boundsOpts.outHeight)
            var sampleSize = 1
            while (maxDim / sampleSize > 512) {
                sampleSize *= 2
            }

            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val bitmap = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, decodeOpts)
                ?: return null

            val thumbSize = 256
            val scaledForIpc = if (bitmap.width > thumbSize || bitmap.height > thumbSize) {
                Bitmap.createScaledBitmap(bitmap, thumbSize, thumbSize, true)
            } else {
                bitmap
            }
            val baos = ByteArrayOutputStream()
            scaledForIpc.compress(Bitmap.CompressFormat.JPEG, 80, baos)
            bitmap to baos.toByteArray()
        } catch (_: Exception) {
            null
        }
    }

    private fun acquireWakeLock() {
        try {
            if (wakeLock?.isHeld == false) {
                wakeLock?.acquire(4 * 60 * 60 * 1000L)
            }
        } catch (_: Exception) {
        }
    }

    private fun releaseWakeLock() {
        try {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
            }
        } catch (_: Exception) {
        }
    }

    private fun buildNotification(): Notification {
        val app = application as? KifflyMusicApp
        val song = app?.queueManager?.currentSong?.value
        val isPlaying = app?.playbackManager?.isPlaying?.value == true

        val openAppIntent = createOpenAppPendingIntent()
        val prevIntent = createServiceActionPendingIntent(ACTION_PREV, REQUEST_CODE_PREV)
        val playPauseIntent = createServiceActionPendingIntent(ACTION_PLAY_PAUSE, REQUEST_CODE_PLAY_PAUSE)
        val nextIntent = createServiceActionPendingIntent(ACTION_NEXT, REQUEST_CODE_NEXT)
        val stopIntent = createServiceActionPendingIntent(ACTION_STOP_FOREGROUND, REQUEST_CODE_STOP)

        val title = song?.title ?: "Aksesibel Music Player"
        val artist = song?.artist ?: "Sedang memutar musik di latar belakang"

        val playPauseIcon = if (isPlaying) {
            android.R.drawable.ic_media_pause
        } else {
            android.R.drawable.ic_media_play
        }
        val playPauseLabel = if (isPlaying) "Jeda" else "Putar"

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(title)
            .setContentText(artist)
            .setSubText("Aksesibel Music Player")
            .setSmallIcon(playPauseIcon)
            .setContentIntent(openAppIntent)
            .setDeleteIntent(stopIntent)
            .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setOngoing(isPlaying)
            .addAction(
                NotificationCompat.Action.Builder(
                    android.R.drawable.ic_media_previous,
                    "Sebelumnya",
                    prevIntent
                ).build()
            )
            .addAction(
                NotificationCompat.Action.Builder(
                    playPauseIcon,
                    playPauseLabel,
                    playPauseIntent
                ).build()
            )
            .addAction(
                NotificationCompat.Action.Builder(
                    android.R.drawable.ic_media_next,
                    "Berikutnya",
                    nextIntent
                ).build()
            )
            .addAction(
                NotificationCompat.Action.Builder(
                    android.R.drawable.ic_menu_close_clear_cancel,
                    "Tutup",
                    stopIntent
                ).build()
            )

        val artwork = if (song != null && song.thumbnailUrl == cachedArtworkUrl) cachedArtworkBitmap else null
        if (artwork != null) {
            builder.setLargeIcon(artwork)
        }

        val session = mediaSession
        if (session != null) {
            builder.setStyle(
                MediaStyleNotificationHelper.MediaStyle(session)
                    .setShowActionsInCompactView(0, 1, 2)
                    .setShowCancelButton(true)
                    .setCancelButtonIntent(stopIntent)
            )
        }

        return builder.build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                CHANNEL_NAME,
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Kontrol pemutaran musik di bilah notifikasi dan Dynamic Bar"
                setShowBadge(false)
            }
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(channel)
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player
        if (player?.playWhenReady == false || player?.mediaItemCount == 0) {
            releaseWakeLock()
            stopSelf()
        }
    }

    override fun onDestroy() {
        artworkLoadJob?.cancel()
        serviceScope.cancel()
        releaseWakeLock()
        mediaSession?.run {
            removeSession(this)
            release()
            mediaSession = null
        }
        forwardingPlayer = null
        super.onDestroy()
    }
}
