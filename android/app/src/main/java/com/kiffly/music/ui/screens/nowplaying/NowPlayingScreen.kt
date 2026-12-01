package com.kiffly.music.ui.screens.nowplaying

import android.util.Log
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.OndemandVideo
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import kotlin.math.abs
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.kiffly.music.data.model.RepeatMode
import com.kiffly.music.player.CacheState
import com.kiffly.music.player.PlaybackManager
import com.kiffly.music.ui.theme.CyanAccent
import com.kiffly.music.ui.theme.DarkBackground
import com.kiffly.music.ui.theme.DarkSurfaceElevated
import com.kiffly.music.ui.theme.PrimaryPurple
import com.kiffly.music.ui.theme.PrimaryPurpleLight
import com.kiffly.music.ui.theme.TextMuted
import com.kiffly.music.ui.theme.TextPrimary
import com.kiffly.music.ui.theme.TextSecondary
import com.kiffly.music.ui.viewmodel.MusicViewModel

fun formatMs(ms: Long): String {
    if (ms <= 0) return "00:00"
    val totalSec = ms / 1000
    val m = totalSec / 60
    val s = totalSec % 60
    val h = m / 60
    return if (h > 0) {
        String.format("%02d:%02d:%02d", h, m % 60, s)
    } else {
        String.format("%02d:%02d", m, s)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NowPlayingScreen(
    viewModel: MusicViewModel,
    onCollapse: () -> Unit,
    isExternalOverlayOpen: Boolean = false,
    onOpenChannel: ((com.kiffly.music.data.model.Song) -> Unit)? = null
) {
    val currentSong by viewModel.currentSong.collectAsState()
    val isPlaying by viewModel.isPlaying.collectAsState()
    val currentPosMs by viewModel.currentPositionMs.collectAsState()
    val durationMs by viewModel.durationMs.collectAsState()
    val isBuffering by viewModel.isBuffering.collectAsState()
    val isShuffle by viewModel.isShuffle.collectAsState()
    val repeatMode by viewModel.repeatMode.collectAsState()
    val queue by viewModel.currentQueue.collectAsState()
    val pitchSemitones by viewModel.pitchSemitones.collectAsState()
    val pitchFactor by viewModel.pitchFactor.collectAsState()
    val cacheState by viewModel.cacheState.collectAsState()
    val harmonicAnalysis by viewModel.harmonicAnalysis.collectAsState()
    val isAnalyzingHarmony by viewModel.isAnalyzingHarmony.collectAsState()
    val isAudioOnlyMode by viewModel.isAudioOnlyMode.collectAsState()
    val isEqEnabled by viewModel.isEqEnabled.collectAsState()
    val selectedEqPreset by viewModel.selectedEqPreset.collectAsState()
    val eqBands by viewModel.eqBands.collectAsState()
    val boosterPercent by viewModel.boosterPercent.collectAsState()

    var showQueueSheet by remember { mutableStateOf(false) }
    var showEqSheet by remember { mutableStateOf(false) }
    var isUserDraggingSlider by remember { mutableStateOf(false) }
    var sliderDragValue by remember { mutableFloatStateOf(0f) }
    var menuExpanded by remember { mutableStateOf(false) }
    val context = androidx.compose.ui.platform.LocalContext.current

    DisposableEffect(Unit) {
        onDispose {
            viewModel.clearVideoOverlayBounds()
        }
    }

    if (currentSong == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(DarkBackground),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Tidak ada lagu yang sedang diputar", color = TextMuted)
                Spacer(modifier = Modifier.height(12.dp))
                IconButton(onClick = onCollapse) {
                    Icon(imageVector = Icons.Default.KeyboardArrowDown, contentDescription = "Tutup", tint = TextPrimary)
                }
            }
        }
        return
    }

    val song = currentSong!!
    val isOnlineYouTube = !song.isDownloaded && !song.id.startsWith("local_")
    val hasBlockingOverlay = showEqSheet || showQueueSheet || menuExpanded || isExternalOverlayOpen
    val isVideoVisible = isOnlineYouTube && !isAudioOnlyMode

    LaunchedEffect(hasBlockingOverlay) {
        viewModel.playbackManager.notifyUiTransition()
    }

    LaunchedEffect(isVideoVisible) {
        if (!isVideoVisible) {
            viewModel.clearVideoOverlayBounds()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFF1E1430), DarkBackground, DarkBackground)
                )
            )
            .padding(horizontal = 20.dp)
    ) {
        Spacer(modifier = Modifier.height(14.dp))

        // Top Navigation Bar (Responsive layout: Collapse | Source | Queue, Equalizer & Audio/Video)
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val isCompactTopBar = maxWidth < 330.dp
            val actionSpacing = if (isCompactTopBar) 4.dp else 6.dp

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .clickable(role = Role.Button) { onCollapse() }
                        .semantics {
                            role = Role.Button
                            contentDescription = "Tutup pemutar"
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.KeyboardArrowDown,
                        contentDescription = null,
                        tint = TextPrimary,
                        modifier = Modifier.size(28.dp)
                    )
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "MEMUTAR DARI",
                        fontSize = 9.sp,
                        color = TextMuted,
                        letterSpacing = 0.8.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (song.isDownloaded || song.id.startsWith("local_")) "Musik Offline" else "Aksesibel Music",
                        fontSize = 11.sp,
                        color = if (song.isDownloaded || song.id.startsWith("local_")) PrimaryPurpleLight else CyanAccent,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(actionSpacing)
                ) {
                    // Queue Button
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(DarkSurfaceElevated.copy(alpha = 0.85f))
                            .clickable(role = Role.Button) { showQueueSheet = true }
                            .semantics {
                                role = Role.Button
                                contentDescription = "Antrean (${queue.size})"
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.QueueMusic,
                            contentDescription = null,
                            tint = TextPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    // Equalizer & Volume Booster Button (Top Right beside Audio/Video)
                    val eqActive = isEqEnabled || boosterPercent > 0
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(
                                if (eqActive) PrimaryPurple.copy(alpha = 0.28f)
                                else DarkSurfaceElevated.copy(alpha = 0.85f)
                            )
                            .clickable(role = Role.Button) { showEqSheet = true }
                            .semantics {
                                role = Role.Button
                                contentDescription = if (eqActive) "Equalizer aktif" else "Equalizer"
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Equalizer,
                            contentDescription = null,
                            tint = if (eqActive) CyanAccent else TextPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    // Mode Audio / Mode Video Toggle at Top Right (for online YouTube playback)
                    if (isOnlineYouTube) {
                        Row(
                            modifier = Modifier
                                .height(36.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .background(
                                    if (isAudioOnlyMode) DarkSurfaceElevated.copy(alpha = 0.85f)
                                    else CyanAccent.copy(alpha = 0.22f)
                                )
                                .clickable(role = Role.Button) { viewModel.toggleAudioOnlyMode() }
                                .semantics {
                                    role = Role.Button
                                    contentDescription = if (isAudioOnlyMode) "Mode Audio" else "Mode Video"
                                }
                                .padding(horizontal = if (isCompactTopBar) 9.dp else 11.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (isAudioOnlyMode) Icons.Default.Headphones else Icons.Default.OndemandVideo,
                                contentDescription = null,
                                tint = if (isAudioOnlyMode) PrimaryPurpleLight else CyanAccent,
                                modifier = Modifier.size(16.dp)
                            )
                            if (!isCompactTopBar) {
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = if (isAudioOnlyMode) "Audio" else "Video",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (isAudioOnlyMode) TextPrimary else CyanAccent,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        // Center Visual: Artwork or YouTube Video Overlay Target (Square 1:1 with Ambient Glow)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.92f)
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(24.dp))
                    .background(DarkSurfaceElevated)
                    .onGloballyPositioned { coords ->
                        if (isVideoVisible) {
                            val pos = coords.positionInRoot()
                            viewModel.updateVideoOverlayBounds(
                                xPx = pos.x.toInt(),
                                yPx = pos.y.toInt(),
                                widthPx = coords.size.width,
                                heightPx = coords.size.height
                            )
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                if (isOnlineYouTube && !isAudioOnlyMode) {
                    // Placeholder behind the persistent YouTubePlayerView video overlay
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Default.OndemandVideo,
                            contentDescription = null,
                            tint = CyanAccent.copy(alpha = 0.7f),
                            modifier = Modifier.size(56.dp)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Memuat tampilan video...",
                            color = TextSecondary,
                            fontSize = 13.sp
                        )
                    }
                } else {
                    // Album Artwork
                    if (song.thumbnailUrl.isNotBlank()) {
                        AsyncImage(
                            model = song.thumbnailUrl,
                            contentDescription = "Sampul ${song.title}",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.MusicNote,
                            contentDescription = null,
                            tint = PrimaryPurple,
                            modifier = Modifier.size(90.dp)
                        )
                    }

                    // Ambient gradient overlay at bottom
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.5f)),
                                    startY = 300f
                                )
                            )
                    )
                }

                // Buffering indicator overlay
                if (isBuffering && (isAudioOnlyMode || !isOnlineYouTube)) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.5f)),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(
                            color = CyanAccent,
                            modifier = Modifier.size(48.dp),
                            strokeWidth = 3.dp
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(24.dp))

        // Song Title, Artist & More Options (3 Dots)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = song.title,
                    color = TextPrimary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.semantics { heading() }
                )
                Spacer(modifier = Modifier.height(4.dp))
                if (onOpenChannel != null && !song.id.startsWith("local_")) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(role = Role.Button) { onOpenChannel(song) }
                            .semantics(mergeDescendants = true) {
                                role = Role.Button
                                contentDescription = "Channel ${song.artist}"
                            }
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = song.artist,
                            color = CyanAccent,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = CyanAccent,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                } else {
                    Text(
                        text = song.artist,
                        color = TextSecondary,
                        fontSize = 15.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Direct Download Button for online YouTube songs
            if (!song.isDownloaded && !song.id.startsWith("local_")) {
                IconButton(onClick = { viewModel.openDownloadDialog(song) }) {
                    Icon(
                        imageVector = Icons.Default.Download,
                        contentDescription = "Unduh",
                        tint = CyanAccent,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }

            // More Options (3 Dots)
            Box {
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(
                        imageVector = Icons.Default.MoreVert,
                        contentDescription = "Opsi",
                        tint = TextPrimary,
                        modifier = Modifier.size(26.dp)
                    )
                }

                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                    modifier = Modifier.background(DarkSurfaceElevated)
                ) {
                    // 1. Tambahkan ke Antrian
                    DropdownMenuItem(
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.QueueMusic,
                                contentDescription = null,
                                tint = PrimaryPurpleLight,
                                modifier = Modifier.size(20.dp)
                            )
                        },
                        text = { Text("Tambahkan ke Antrian", color = TextPrimary) },
                        onClick = {
                            menuExpanded = false
                            viewModel.playbackManager.queueManager.addToNext(song)
                        }
                    )

                    // 2. Tambahkan ke Playlist
                    DropdownMenuItem(
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.PlaylistAdd,
                                contentDescription = null,
                                tint = PrimaryPurpleLight,
                                modifier = Modifier.size(20.dp)
                            )
                        },
                        text = { Text("Tambahkan ke Playlist", color = TextPrimary) },
                        onClick = {
                            menuExpanded = false
                            viewModel.openAddToPlaylistDialog(song)
                        }
                    )

                    // 3. Bagikan Lagu
                    DropdownMenuItem(
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.Share,
                                contentDescription = null,
                                tint = CyanAccent,
                                modifier = Modifier.size(20.dp)
                            )
                        },
                        text = { Text("Bagikan", color = TextPrimary) },
                        onClick = {
                            menuExpanded = false
                            val shareIntent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(android.content.Intent.EXTRA_SUBJECT, song.title)
                                val textToShare = if (song.id.startsWith("local_")) {
                                    "Mendengarkan \"${song.title}\" oleh ${song.artist} di Aksesibel Music Player"
                                } else {
                                    "Dengarkan \"${song.title}\" oleh ${song.artist} di Aksesibel Music Player:\nhttps://youtu.be/${song.id}"
                                }
                                putExtra(android.content.Intent.EXTRA_TEXT, textToShare)
                            }
                            context.startActivity(android.content.Intent.createChooser(shareIntent, "Bagikan Lagu"))
                        }
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Effective Duration & Position resolution
        val effectiveDurationMs = when {
            durationMs > 0L -> durationMs
            song.durationSeconds > 0 -> song.durationSeconds * 1000L
            else -> 0L
        }
        val effectiveDurationSec = (effectiveDurationMs / 1000f).coerceAtLeast(0f)

        val effectiveCurrentMs = currentPosMs.coerceAtLeast(0L)
        val effectiveCurrentSec = (effectiveCurrentMs / 1000f).coerceAtLeast(0f)

        // Seek Bar (Slider) - Fully responsive with fast seek support
        val sliderPosition = if (isUserDraggingSlider) {
            sliderDragValue
        } else if (effectiveDurationSec > 0f) {
            (effectiveCurrentSec / effectiveDurationSec).coerceIn(0f, 1f)
        } else 0f

        val displayPosMs = if (isUserDraggingSlider) {
            (sliderDragValue * effectiveDurationMs).toLong()
        } else effectiveCurrentMs

        Slider(
            value = sliderPosition,
            onValueChange = {
                isUserDraggingSlider = true
                sliderDragValue = it
            },
            onValueChangeFinished = {
                val targetSec = (sliderDragValue * effectiveDurationSec).coerceAtLeast(0f)
                val targetMs = (targetSec * 1000f).toLong()
                viewModel.seekTo(targetMs)
                isUserDraggingSlider = false
            },
            colors = SliderDefaults.colors(
                thumbColor = PrimaryPurple,
                activeTrackColor = PrimaryPurple,
                inactiveTrackColor = TextMuted.copy(alpha = 0.3f)
            ),
            modifier = Modifier
                .fillMaxWidth()
                .semantics {
                    contentDescription = "Penggeser durasi musik"
                }
        )

        // Timestamps (cleared from TalkBack live tree so ticking time is not announced continuously)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clearAndSetSemantics {},
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = formatMs(displayPosMs),
                fontSize = 12.sp,
                color = TextMuted
            )
            Text(
                text = formatMs(effectiveDurationMs),
                fontSize = 12.sp,
                color = TextMuted
            )
        }

        Spacer(modifier = Modifier.height(20.dp))

        // Playback Controls (Shuffle, Rewind -10s, Prev, Play/Pause, Next, FastForward +10s, Repeat)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Shuffle
            IconButton(onClick = { viewModel.toggleShuffle() }) {
                Icon(
                    imageVector = Icons.Default.Shuffle,
                    contentDescription = if (isShuffle) "Acak aktif" else "Acak",
                    tint = if (isShuffle) PrimaryPurple else TextMuted,
                    modifier = Modifier.size(22.dp)
                )
            }

            // Rewind -10 Detik
            IconButton(
                onClick = { viewModel.fastRewind(10) },
                modifier = Modifier.size(40.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.FastRewind,
                    contentDescription = "Mundur 10 detik",
                    tint = TextSecondary,
                    modifier = Modifier.size(26.dp)
                )
            }

            // Previous Button
            IconButton(
                onClick = { viewModel.previous() },
                modifier = Modifier.size(44.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.SkipPrevious,
                    contentDescription = "Sebelumnya",
                    tint = TextPrimary,
                    modifier = Modifier.size(34.dp)
                )
            }

            // Play / Pause glowing radial button (disabled while another feature/dialog/sheet is open)
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.radialGradient(
                            colors = listOf(PrimaryPurpleLight, PrimaryPurple)
                        )
                    )
                    .clickable(
                        enabled = !hasBlockingOverlay,
                        role = Role.Button
                    ) {
                        if (!hasBlockingOverlay) {
                            viewModel.togglePlayPause()
                        }
                    }
                    .semantics {
                        role = Role.Button
                        if (hasBlockingOverlay) {
                            disabled()
                        }
                        contentDescription = if (isPlaying) "Jeda" else "Putar"
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(34.dp)
                )
            }

            // Next Button
            IconButton(
                onClick = { viewModel.next() },
                modifier = Modifier.size(44.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.SkipNext,
                    contentDescription = "Berikutnya",
                    tint = TextPrimary,
                    modifier = Modifier.size(34.dp)
                )
            }

            // Fast Forward +10 Detik
            IconButton(
                onClick = { viewModel.fastForward(10) },
                modifier = Modifier.size(40.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.FastForward,
                    contentDescription = "Maju 10 detik",
                    tint = TextSecondary,
                    modifier = Modifier.size(26.dp)
                )
            }

            // Repeat Mode Toggle
            IconButton(onClick = { viewModel.toggleRepeat() }) {
                Icon(
                    imageVector = if (repeatMode == RepeatMode.ONE) Icons.Default.RepeatOne else Icons.Default.Repeat,
                    contentDescription = when (repeatMode) {
                        RepeatMode.ONE -> "Ulangi satu"
                        RepeatMode.ALL -> "Ulangi semua"
                        else -> "Ulangi"
                    },
                    tint = if (repeatMode != RepeatMode.OFF) PrimaryPurple else TextMuted,
                    modifier = Modifier.size(22.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Pitch Control Menu with automatic Key display
        PitchControlSection(
            pitchSemitones = pitchSemitones,
            harmonicAnalysis = harmonicAnalysis,
            isAnalyzingHarmony = isAnalyzingHarmony,
            onDecrease = { viewModel.decreasePitch() },
            onIncrease = { viewModel.increasePitch() },
            onReset = { viewModel.resetPitch() }
        )

        Spacer(modifier = Modifier.height(20.dp))
    }

    // Modal Bottom Sheet for Queue
    if (showQueueSheet) {
        ModalBottomSheet(
            onDismissRequest = { showQueueSheet = false },
            sheetState = rememberModalBottomSheetState(),
            containerColor = DarkSurfaceElevated
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Antrean Lagu (${queue.size} lagu)",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        modifier = Modifier
                            .weight(1f)
                            .semantics { heading() }
                    )

                    if (queue.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0xFF4A2028))
                                .clickable(role = Role.Button) {
                                    viewModel.clearQueue()
                                    showQueueSheet = false
                                    onCollapse()
                                }
                                .semantics {
                                    role = Role.Button
                                    contentDescription = "Hapus antrean"
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.DeleteSweep,
                                contentDescription = null,
                                tint = Color(0xFFFF8A8A),
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Hapus Antrean",
                                color = Color(0xFFFFB3B3),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(14.dp))

                LazyColumn(modifier = Modifier.fillMaxWidth()) {
                    itemsIndexed(queue) { index, item ->
                        val isThisItemPlaying = item.id == song.id
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isThisItemPlaying) PrimaryPurple.copy(alpha = 0.15f) else Color.Transparent)
                                .padding(vertical = 6.dp, horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable(role = Role.Button) {
                                        viewModel.playbackManager.queueManager.setQueue(queue, index)
                                        viewModel.playSong(item)
                                    }
                                    .semantics(mergeDescendants = true) {
                                        contentDescription = "${item.title}, ${item.artist}${if (isThisItemPlaying) ", sedang diputar" else ""}"
                                    }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${index + 1}",
                                    color = if (isThisItemPlaying) PrimaryPurple else TextMuted,
                                    fontSize = 13.sp,
                                    modifier = Modifier.width(28.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.title,
                                        color = if (isThisItemPlaying) PrimaryPurple else TextPrimary,
                                        fontSize = 14.sp,
                                        fontWeight = if (isThisItemPlaying) FontWeight.Bold else FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = item.artist,
                                        color = TextSecondary,
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (isThisItemPlaying) {
                                    Icon(
                                        imageVector = Icons.Default.PlayArrow,
                                        contentDescription = "Sedang diputar",
                                        tint = PrimaryPurple,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }

                            IconButton(
                                onClick = {
                                    val willBeEmpty = queue.size <= 1
                                    viewModel.removeFromQueue(index)
                                    if (willBeEmpty) {
                                        showQueueSheet = false
                                        onCollapse()
                                    }
                                },
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Hapus ${item.title} dari antrean",
                                    tint = TextMuted,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }

    // Modal Bottom Sheet for Equalizer & Volume Booster
    if (showEqSheet) {
        ModalBottomSheet(
            onDismissRequest = { showEqSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = DarkSurfaceElevated
        ) {
            EqualizerBottomSheetContent(
                isEqEnabled = isEqEnabled,
                selectedPreset = selectedEqPreset,
                presets = viewModel.eqPresets,
                bands = eqBands,
                boosterPercent = boosterPercent,
                isVideoMode = isOnlineYouTube && !isAudioOnlyMode,
                onSwitchToAudioMode = { viewModel.setAudioOnlyMode(true) },
                onToggleEq = { viewModel.setEqEnabled(it) },
                onSelectPreset = { viewModel.selectEqPreset(it) },
                onAdjustBand = { index, delta -> viewModel.adjustEqBand(index, delta) },
                onIncreaseBooster = { viewModel.increaseBooster() },
                onDecreaseBooster = { viewModel.decreaseBooster() },
                onSetBoosterPercent = { viewModel.setBoosterPercent(it) },
                onResetAll = { viewModel.resetEqAndBooster() }
            )
        }
    }
}

@Composable
fun PitchControlSection(
    pitchSemitones: Float,
    harmonicAnalysis: com.kiffly.music.player.SongHarmonicAnalysis?,
    isAnalyzingHarmony: Boolean,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier
) {
    val pitchText = when {
        abs(pitchSemitones) < 0.01f -> "Normal (0 ST)"
        else -> {
            val formatted = if (abs(pitchSemitones) % 1f == 0f) {
                pitchSemitones.toInt().toString()
            } else {
                String.format(java.util.Locale.US, "%.1f", pitchSemitones)
            }
            if (pitchSemitones > 0f) "+$formatted Semitone" else "$formatted Semitone"
        }
    }

    val transposedKeyText = harmonicAnalysis?.let {
        com.kiffly.music.player.MusicKeyAndChordAnalyzer.formatTransposedKey(it, pitchSemitones)
    }
    val originalKeyText = harmonicAnalysis?.let {
        com.kiffly.music.player.MusicKeyAndChordAnalyzer.formatOriginalKey(it)
    }

    val keySpeechSuffix = if (transposedKeyText != null) ", kunci $transposedKeyText" else ""

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(DarkSurfaceElevated.copy(alpha = 0.85f))
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        // Automatic Key Header Row (updates automatically with 0.5 semitone pitch shifts)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(DarkBackground.copy(alpha = 0.7f))
                .semantics {
                    contentDescription = if (transposedKeyText != null) {
                        "Kunci nada lagu saat ini $transposedKeyText"
                    } else if (isAnalyzingHarmony) {
                        "Sedang menganalisis kunci nada lagu"
                    } else {
                        "Kunci nada lagu belum tersedia"
                    }
                }
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.MusicNote,
                contentDescription = null,
                tint = CyanAccent,
                modifier = Modifier.size(15.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = when {
                    transposedKeyText != null && abs(pitchSemitones) >= 0.01f ->
                        "Kunci: $transposedKeyText (Asli: $originalKeyText)"
                    transposedKeyText != null ->
                        "Kunci: $transposedKeyText"
                    isAnalyzingHarmony ->
                        "Mendeteksi kunci nada..."
                    else ->
                        "Menunggu data kunci nada..."
                },
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (transposedKeyText != null) TextPrimary else TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Button Turun Nada (-0.5)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(DarkBackground)
                    .clickable(role = Role.Button) { onDecrease() }
                    .semantics {
                        role = Role.Button
                        contentDescription = "Turun 0,5 nada, $pitchText$keySpeechSuffix"
                    },
                contentAlignment = Alignment.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Remove,
                        contentDescription = null,
                        tint = if (pitchSemitones > -6f) TextPrimary else TextMuted,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "-0.5 Nada",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (pitchSemitones > -6f) TextPrimary else TextMuted
                    )
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            // Button Reset Nada
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (abs(pitchSemitones) < 0.01f) PrimaryPurple.copy(alpha = 0.35f) else DarkBackground)
                    .clickable(role = Role.Button) { onReset() }
                    .semantics {
                        role = Role.Button
                        contentDescription = "Reset nada, $pitchText$keySpeechSuffix"
                    },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Reset",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (abs(pitchSemitones) < 0.01f) CyanAccent else TextPrimary
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            // Button Naik Nada (+0.5)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(DarkBackground)
                    .clickable(role = Role.Button) { onIncrease() }
                    .semantics {
                        role = Role.Button
                        contentDescription = "Naik 0,5 nada, $pitchText$keySpeechSuffix"
                    },
                contentAlignment = Alignment.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = null,
                        tint = if (pitchSemitones < 6f) TextPrimary else TextMuted,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "+0.5 Nada",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (pitchSemitones < 6f) TextPrimary else TextMuted
                    )
                }
            }
        }
    }
}

@Composable
private fun EqualizerBottomSheetContent(
    isEqEnabled: Boolean,
    selectedPreset: String,
    presets: List<com.kiffly.music.player.EqPresetOption>,
    bands: List<com.kiffly.music.player.EqBandState>,
    boosterPercent: Int,
    isVideoMode: Boolean,
    onSwitchToAudioMode: () -> Unit,
    onToggleEq: (Boolean) -> Unit,
    onSelectPreset: (String) -> Unit,
    onAdjustBand: (Int, Int) -> Unit,
    onIncreaseBooster: () -> Unit,
    onDecreaseBooster: () -> Unit,
    onSetBoosterPercent: (Int) -> Unit,
    onResetAll: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp)
    ) {
        if (isVideoMode) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(PrimaryPurple.copy(alpha = 0.2f))
                    .clickable(role = Role.Button) { onSwitchToAudioMode() }
                    .semantics {
                        role = Role.Button
                        contentDescription = "Pindah ke Mode Audio"
                    }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Headphones,
                    contentDescription = null,
                    tint = CyanAccent,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "Mode Video aktif. Ketuk untuk pindah ke Mode Audio agar Equalizer & Booster langsung bekerja.",
                    color = TextPrimary,
                    fontSize = 12.sp,
                    lineHeight = 16.sp
                )
            }
        }
        // Header + Switch Equalizer
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Equalizer & Volume Booster",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary,
                    modifier = Modifier.semantics { heading() }
                )
                Text(
                    text = if (isEqEnabled) "Preset aktif: $selectedPreset" else "Equalizer nonaktif",
                    fontSize = 12.sp,
                    color = TextSecondary
                )
            }
            Switch(
                checked = isEqEnabled,
                onCheckedChange = onToggleEq,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.White,
                    checkedTrackColor = PrimaryPurple,
                    uncheckedThumbColor = TextMuted,
                    uncheckedTrackColor = DarkBackground
                ),
                modifier = Modifier.semantics {
                    contentDescription = if (isEqEnabled) "Equalizer aktif" else "Equalizer nonaktif"
                }
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Preset Row
        Text(
            text = "Preset Suara",
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = TextSecondary
        )
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            presets.forEach { preset ->
                val selected = isEqEnabled && selectedPreset == preset.name
                FilterChip(
                    selected = selected,
                    onClick = { onSelectPreset(preset.name) },
                    label = { Text(preset.name, fontSize = 12.sp) },
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = DarkBackground,
                        labelColor = TextSecondary,
                        selectedContainerColor = PrimaryPurple,
                        selectedLabelColor = Color.White
                    )
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // 5-Band Equalizer Controls
        Text(
            text = "Frekuensi Equalizer",
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = TextSecondary
        )
        Spacer(modifier = Modifier.height(8.dp))

        bands.forEach { band ->
            val dbLabel = if (band.levelDb > 0) "+${band.levelDb} dB" else "${band.levelDb} dB"
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(DarkBackground)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = band.label,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary,
                    modifier = Modifier.width(72.dp)
                )

                Text(
                    text = dbLabel,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (band.levelDb != 0 && isEqEnabled) CyanAccent else TextSecondary
                )

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(DarkSurfaceElevated)
                            .clickable(role = Role.Button) { onAdjustBand(band.index, -1) }
                            .semantics {
                                role = Role.Button
                                contentDescription = "Kurangi ${band.label}, $dbLabel"
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Remove,
                            contentDescription = null,
                            tint = TextPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(DarkSurfaceElevated)
                            .clickable(role = Role.Button) { onAdjustBand(band.index, +1) }
                            .semantics {
                                role = Role.Button
                                contentDescription = "Tambah ${band.label}, $dbLabel"
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = null,
                            tint = TextPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Volume Booster Section (Inside Equalizer Menu)
        Text(
            text = "Volume Booster",
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = TextSecondary
        )
        Spacer(modifier = Modifier.height(8.dp))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(DarkBackground)
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                        contentDescription = null,
                        tint = if (boosterPercent > 0) CyanAccent else TextSecondary,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "Penguat Volume",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TextPrimary
                    )
                }

                Text(
                    text = if (boosterPercent > 0) "+$boosterPercent%" else "Normal (0%)",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (boosterPercent > 0) CyanAccent else TextMuted
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            LinearProgressIndicator(
                progress = { (boosterPercent / 200f).coerceIn(0f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .clearAndSetSemantics {},
                color = if (boosterPercent >= 150) Color(0xFFFF9800) else CyanAccent,
                trackColor = DarkSurfaceElevated
            )

            Spacer(modifier = Modifier.height(12.dp))

            // Responsive Volume Down / Reset / Volume Up button row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Turun Volume (-10%)
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(42.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(DarkSurfaceElevated)
                        .clickable(role = Role.Button) { onDecreaseBooster() }
                        .semantics {
                            role = Role.Button
                            contentDescription = "Turun booster, $boosterPercent%"
                        },
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.VolumeDown,
                        contentDescription = null,
                        tint = if (boosterPercent > 0) TextPrimary else TextMuted,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Turun",
                        color = if (boosterPercent > 0) TextPrimary else TextMuted,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                // Normal / Reset (0%)
                Box(
                    modifier = Modifier
                        .weight(0.8f)
                        .height(42.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            if (boosterPercent == 0) PrimaryPurple.copy(alpha = 0.35f)
                            else DarkSurfaceElevated
                        )
                        .clickable(role = Role.Button) { onSetBoosterPercent(0) }
                        .semantics {
                            role = Role.Button
                            contentDescription = "Normal 0%"
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Normal",
                        color = if (boosterPercent == 0) CyanAccent else TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                // Naik Volume (+10%)
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(42.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (boosterPercent < 200) PrimaryPurple else DarkSurfaceElevated)
                        .clickable(role = Role.Button) { onIncreaseBooster() }
                        .semantics {
                            role = Role.Button
                            contentDescription = "Naik booster, $boosterPercent%"
                        },
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Naik",
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Quick Boost Level Buttons (0%, 50%, 100%, 150%, 200%)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(0, 50, 100, 150, 200).forEach { level ->
                    val selected = boosterPercent == level
                    FilterChip(
                        selected = selected,
                        onClick = { onSetBoosterPercent(level) },
                        label = {
                            Text(
                                text = if (level == 0) "0%" else "+$level%",
                                fontSize = 11.sp
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = DarkSurfaceElevated,
                            labelColor = TextSecondary,
                            selectedContainerColor = PrimaryPurple,
                            selectedLabelColor = Color.White
                        )
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Reset Button
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(DarkBackground)
                .clickable(role = Role.Button) { onResetAll() }
                .semantics {
                    role = Role.Button
                    contentDescription = "Reset Equalizer"
                },
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.RestartAlt,
                contentDescription = null,
                tint = TextSecondary,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = "Reset Equalizer & Booster",
                color = TextPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold
            )
        }

        Spacer(modifier = Modifier.height(24.dp))
    }
}

