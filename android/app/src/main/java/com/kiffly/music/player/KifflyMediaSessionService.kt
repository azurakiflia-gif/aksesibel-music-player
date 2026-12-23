package com.kiffly.music.player

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.view.KeyEvent
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.kiffly.music.KifflyMusicApp
import com.kiffly.music.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.util.concurrent.CopyOnWriteArraySet

class KifflyMediaSessionService : MediaSessionService() {

    private var mediaSession: MediaSession? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    companion object {
        const val CHANNEL_ID = "kiffly_music_playback"
        const val CHANNEL_NAME = "Pemutaran Latar Belakang Aksesibel Music Player"
        const val NOTIFICATION_ID = 2001

        const val ACTION_START_FOREGROUND = "com.kiffly.music.START_FOREGROUND"
        const val ACTION_STOP_FOREGROUND = "com.kiffly.music.STOP_FOREGROUND"
        const val ACTION_UPDATE_NOTIFICATION = "com.kiffly.music.UPDATE_NOTIFICATION"
    }

    /**
     * Bridges Media3 MediaSession (including Bluetooth speaker AVRCP Next/Previous/Play/Pause)
     * directly to [PlaybackManager] & [QueueManager] so hardware media controls work uniformly
     * across both local/cached ExoPlayer tracks and online YouTube playback.
     */
    private class SessionForwardingPlayer(
        private val playbackManager: PlaybackManager,
        private val queueManager: QueueManager
    ) : ForwardingPlayer(playbackManager.exoPlayer) {

        private val sessionListeners = CopyOnWriteArraySet<Player.Listener>()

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
            sessionListeners.forEach { listener ->
                listener.onAvailableCommandsChanged(advertisedCommands)
                listener.onMediaMetadataChanged(meta)
                listener.onPlaybackStateChanged(state)
                listener.onIsPlayingChanged(playing)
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
            playbackManager.seekTo(positionMs)
        }

        override fun getCurrentPosition(): Long = playbackManager.currentPositionMs.value

        override fun getDuration(): Long {
            val dur = playbackManager.durationMs.value
            return if (dur > 0L) dur else C.TIME_UNSET
        }

        override fun getMediaMetadata(): MediaMetadata {
            val song = queueManager.currentSong.value ?: return super.getMediaMetadata()
            return MediaMetadata.Builder()
                .setTitle(song.title)
                .setArtist(song.artist)
                .setArtworkUri(if (song.thumbnailUrl.isNotBlank()) Uri.parse(song.thumbnailUrl) else null)
                .build()
        }

        override fun getCurrentMediaItem(): MediaItem? {
            val song = queueManager.currentSong.value ?: return super.getCurrentMediaItem()
            return MediaItem.Builder()
                .setMediaId(song.id)
                .setMediaMetadata(mediaMetadata)
                .build()
        }

        override fun getMediaItemCount(): Int {
            val qSize = queueManager.queue.value.size
            return if (qSize > 0) qSize else if (queueManager.currentSong.value != null) 1 else 0
        }
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()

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
            val forwardingPlayer = SessionForwardingPlayer(playbackManager, queueManager)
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

            mediaSession = MediaSession.Builder(this, forwardingPlayer)
                .setSessionActivity(sessionActivity)
                .setCallback(callback)
                .build()

            // Keep MediaSession, Bluetooth AVRCP metadata, and foreground notification synced
            serviceScope.launch {
                combine(
                    queueManager.currentSong,
                    playbackManager.isPlaying,
                    playbackManager.isBuffering,
                    playbackManager.activeSource
                ) { _, _, _, _ -> Unit }
                    .collect {
                        forwardingPlayer.notifySessionStateChanged()
                        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                        if (queueManager.currentSong.value != null) {
                            try {
                                nm?.notify(NOTIFICATION_ID, buildNotification())
                            } catch (_: Exception) {
                            }
                        }
                    }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP_FOREGROUND -> {
                releaseWakeLock()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            else -> {
                acquireWakeLock()
                startForegroundSafely()
            }
        }
        return super.onStartCommand(intent, flags, startId)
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
            0,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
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

        val openAppIntent = createOpenAppPendingIntent()

        val title = song?.title ?: "Aksesibel Music Player"
        val artist = song?.artist ?: "Sedang memutar musik di latar belakang"

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(title)
            .setContentText(artist)
            .setSubText("Aksesibel Music Player")
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentIntent(openAppIntent)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                CHANNEL_NAME,
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Notifikasi pemutaran musik di layar belakang"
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
        serviceScope.cancel()
        releaseWakeLock()
        mediaSession?.run {
            release()
            mediaSession = null
        }
        super.onDestroy()
    }
}
