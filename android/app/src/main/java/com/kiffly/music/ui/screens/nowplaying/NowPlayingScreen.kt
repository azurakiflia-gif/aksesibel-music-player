package com.kiffly.music.ui.screens.nowplaying

import android.util.Log
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.filled.GraphicEq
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
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import kotlin.math.abs
import kotlin.math.roundToInt
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import coil.compose.AsyncImage
import com.kiffly.music.data.model.RepeatMode
import com.kiffly.music.player.AiSeparationUiState
import com.kiffly.music.player.CacheState
import com.kiffly.music.player.PlaybackManager
import com.kiffly.music.ui.theme.CyanAccent
import com.kiffly.music.ui.theme.DarkBackground
import com.kiffly.music.ui.theme.DarkSurfaceCard
import com.kiffly.music.ui.theme.DarkSurfaceElevated
import com.kiffly.music.ui.theme.PrimaryPurple
import com.kiffly.music.ui.theme.PrimaryPurpleLight
import com.kiffly.music.ui.theme.SuccessGreen
import com.kiffly.music.ui.theme.TextMuted
import com.kiffly.music.ui.theme.TextPrimary
import com.kiffly.music.ui.theme.TextSecondary
import com.kiffly.music.ui.util.LocalScreenReaderEnabled
import com.kiffly.music.ui.util.talkBackClearAndSetSemantics
import com.kiffly.music.ui.util.talkBackClearSemantics
import com.kiffly.music.ui.util.talkBackDescription
import com.kiffly.music.ui.util.talkBackHeading
import com.kiffly.music.ui.util.talkBackRole
import com.kiffly.music.ui.util.talkBackSemantics
import com.kiffly.music.ui.viewmodel.MusicViewModel
import kotlinx.coroutines.delay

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
    var showAiSepDialog by remember { mutableStateOf(false) }
    val aiSeparationState by viewModel.aiSeparationState.collectAsState()
    val stemDownloadProgress by viewModel.stemDownloadProgress.collectAsState()
    var menuExpanded by remember { mutableStateOf(false) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val screenReaderEnabled = LocalScreenReaderEnabled.current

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
    val hasBlockingOverlay = showEqSheet || showQueueSheet || showAiSepDialog || menuExpanded || isExternalOverlayOpen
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
                        .size(42.dp)
                        .clip(CircleShape)
                        .clickable(role = talkBackRole(screenReaderEnabled)) { onCollapse() }
                        .talkBackSemantics(screenReaderEnabled) {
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
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(DarkSurfaceElevated.copy(alpha = 0.85f))
                            .clickable(role = talkBackRole(screenReaderEnabled)) { showQueueSheet = true }
                            .talkBackSemantics(screenReaderEnabled) {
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
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(
                                if (eqActive) PrimaryPurple.copy(alpha = 0.28f)
                                else DarkSurfaceElevated.copy(alpha = 0.85f)
                            )
                            .clickable(role = talkBackRole(screenReaderEnabled)) { showEqSheet = true }
                            .talkBackSemantics(screenReaderEnabled) {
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
                                .height(40.dp)
                                .clip(RoundedCornerShape(20.dp))
                                .background(
                                    if (isAudioOnlyMode) DarkSurfaceElevated.copy(alpha = 0.85f)
                                    else CyanAccent.copy(alpha = 0.22f)
                                )
                                .clickable(role = talkBackRole(screenReaderEnabled)) { viewModel.toggleAudioOnlyMode() }
                                .talkBackSemantics(screenReaderEnabled) {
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
                    modifier = Modifier.talkBackHeading(screenReaderEnabled)
                )
                Spacer(modifier = Modifier.height(4.dp))
                if (onOpenChannel != null && !song.id.startsWith("local_")) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(role = talkBackRole(screenReaderEnabled)) { onOpenChannel(song) }
                            .talkBackSemantics(screenReaderEnabled, mergeDescendants = true) {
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

                    // 4. Pisahkan Vokal & Musik (AI Demucs / MDX-Net)
                    DropdownMenuItem(
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.GraphicEq,
                                contentDescription = null,
                                tint = CyanAccent,
                                modifier = Modifier.size(20.dp)
                            )
                        },
                        text = { Text("Pisahkan Vokal & Musik (AI)", color = TextPrimary) },
                        onClick = {
                            menuExpanded = false
                            viewModel.resetAiSeparation()
                            showAiSepDialog = true
                        }
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Isolated Seek Bar & Timestamps so playback ticks do not recompose buttons on NowPlayingScreen
        NowPlayingSeekBarSection(
            viewModel = viewModel,
            fallbackDurationSeconds = song.durationSeconds,
            screenReaderEnabled = screenReaderEnabled
        )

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
                        role = talkBackRole(screenReaderEnabled)
                    ) {
                        if (!hasBlockingOverlay) {
                            viewModel.togglePlayPause()
                        }
                    }
                    .talkBackSemantics(screenReaderEnabled) {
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
                            .talkBackHeading(screenReaderEnabled)
                    )

                    if (queue.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0xFF4A2028))
                                .clickable(role = talkBackRole(screenReaderEnabled)) {
                                    viewModel.clearQueue()
                                    showQueueSheet = false
                                    onCollapse()
                                }
                                .talkBackSemantics(screenReaderEnabled) {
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
                                    .clickable(role = talkBackRole(screenReaderEnabled)) {
                                        viewModel.playbackManager.queueManager.setQueue(queue, index)
                                        viewModel.playSong(item)
                                    }
                                    .talkBackSemantics(screenReaderEnabled, mergeDescendants = true) {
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
                isPlaying = isPlaying,
                readOutputMeterLevels = { viewModel.getLiveOutputMeterLevels() },
                onSwitchToAudioMode = { viewModel.setAudioOnlyMode(true) },
                onToggleEq = { viewModel.setEqEnabled(it) },
                onSelectPreset = { viewModel.selectEqPreset(it) },
                onAdjustBand = { index, delta -> viewModel.adjustEqBand(index, delta) },
                onSetBandLevel = { index, level -> viewModel.setEqBandLevel(index, level) },
                onIncreaseBooster = { viewModel.increaseBooster() },
                onDecreaseBooster = { viewModel.decreaseBooster() },
                onSetBoosterPercent = { viewModel.setBoosterPercent(it) },
                onResetAll = { viewModel.resetEqAndBooster() }
            )
        }
    }

    // Dialog Pemisah Vokal & Instrumen AI (MVSEP Cloud)
    if (showAiSepDialog) {
        AiSeparationDialog(
            song = song,
            currentPlayingSongId = song.id,
            isPlayerPlaying = isPlaying,
            state = aiSeparationState,
            stemDownloadProgress = stemDownloadProgress,
            hasMvsepToken = viewModel.getMvsepToken().isNotBlank(),
            onStartMvsep = { model, fmtCode ->
                viewModel.startMvsepSeparation(song, model, fmtCode)
            },
            onCancel = { viewModel.cancelAiSeparation() },
            onPlayStem = { stem, jobId, onDone ->
                val targetBase = (aiSeparationState as? AiSeparationUiState.Completed)?.baseSong ?: song
                val stemId = "stem_${jobId}_${stem.id}"
                if (song.id == stemId) {
                    viewModel.togglePlayPause()
                    onDone()
                } else {
                    viewModel.playSeparatedStem(stem, targetBase, jobId) { _, msg ->
                        onDone()
                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                    }
                }
            },
            onSaveStem = { stem, jobId, onDone ->
                val targetBase = (aiSeparationState as? AiSeparationUiState.Completed)?.baseSong ?: song
                viewModel.saveSeparatedStem(stem, targetBase, jobId) { _, msg ->
                    onDone()
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                }
            },
            onResetForAnother = { viewModel.resetAiSeparation() },
            onDismiss = {
                showAiSepDialog = false
                if (aiSeparationState is AiSeparationUiState.Running) {
                    Toast.makeText(
                        context,
                        "Pemisahan vokal tetap berjalan di latar belakang",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        )
    }
}

@Composable
private fun AiSeparationDialog(
    song: com.kiffly.music.data.model.Song,
    currentPlayingSongId: String,
    isPlayerPlaying: Boolean,
    state: AiSeparationUiState,
    stemDownloadProgress: com.kiffly.music.ui.viewmodel.MusicViewModel.StemDownloadProgress?,
    hasMvsepToken: Boolean,
    onStartMvsep: (com.kiffly.music.player.MvsepModelOption, String) -> Unit,
    onCancel: () -> Unit,
    onPlayStem: (com.kiffly.music.data.remote.dto.StemResultDto, String, () -> Unit) -> Unit,
    onSaveStem: (com.kiffly.music.data.remote.dto.StemResultDto, String, () -> Unit) -> Unit,
    onResetForAnother: () -> Unit,
    onDismiss: () -> Unit
) {
    var selectedMvsepCategory by remember { mutableStateOf(com.kiffly.music.player.MvsepClient.CATEGORIES.first()) }
    var selectedMvsepModel by remember { mutableStateOf(com.kiffly.music.player.MvsepClient.MODELS.first()) }
    var selectedMvsepFormat by remember { mutableStateOf("0") } // "0" = MP3 320, "1" = WAV

    var loadingPlayStemId by remember(state) { mutableStateOf<String?>(null) }
    var loadingSaveStemId by remember(state) { mutableStateOf<String?>(null) }
    val displayTitle = (state as? AiSeparationUiState.Completed)?.baseSong?.title ?: song.title
    val screenReaderEnabled = LocalScreenReaderEnabled.current

    Dialog(onDismissRequest = onDismiss) {
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = DarkSurfaceElevated),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp)
            ) {
                Text(
                    text = "Pisahkan Vokal & Musik (AI)",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary,
                    modifier = Modifier.talkBackHeading(screenReaderEnabled)
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = displayTitle,
                    fontSize = 13.sp,
                    color = CyanAccent,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.height(14.dp))

                when (state) {
                    is AiSeparationUiState.Idle,
                    is AiSeparationUiState.Error -> {
                        if (state is AiSeparationUiState.Error) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color(0xFF4A2028))
                                    .padding(10.dp)
                            ) {
                                Text(
                                    text = state.message,
                                    color = Color(0xFFFFB4AB),
                                    fontSize = 12.sp
                                )
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                        }

                        val catModels = remember(selectedMvsepCategory) {
                            com.kiffly.music.player.MvsepClient.modelsForCategory(selectedMvsepCategory)
                        }
                        Text(
                            text = "1. Kategori (12 Pilihan)",
                            color = TextSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                com.kiffly.music.player.MvsepClient.CATEGORIES.forEach { cat ->
                                    FilterChip(
                                        selected = selectedMvsepCategory == cat,
                                        onClick = {
                                            selectedMvsepCategory = cat
                                            selectedMvsepModel = com.kiffly.music.player.MvsepClient.modelsForCategory(cat).first()
                                        },
                                        label = { Text(cat, fontSize = 12.sp) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = PrimaryPurple,
                                            selectedLabelColor = Color.White,
                                            containerColor = DarkSurfaceCard,
                                            labelColor = TextSecondary
                                        )
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = "2. Pilih Model AI (${catModels.size} Model)",
                                color = TextSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                catModels.forEach { m ->
                                    val isSelected = selectedMvsepModel.id == m.id
                                    Card(
                                        shape = RoundedCornerShape(10.dp),
                                        colors = CardDefaults.cardColors(
                                            containerColor = if (isSelected) PrimaryPurple.copy(alpha = 0.28f) else DarkSurfaceCard
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable(role = talkBackRole(screenReaderEnabled, Role.RadioButton)) { selectedMvsepModel = m }
                                            .talkBackSemantics(screenReaderEnabled, mergeDescendants = true) {
                                                role = Role.RadioButton
                                                contentDescription = "${m.name}, ${m.desc}${if (isSelected) ", dipilih" else ""}"
                                            }
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 8.dp)
                                        ) {
                                            Text(
                                                text = m.name,
                                                color = if (isSelected) CyanAccent else TextPrimary,
                                                fontSize = 13.sp,
                                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold
                                            )
                                            Spacer(modifier = Modifier.height(2.dp))
                                            Text(
                                                text = m.desc,
                                                color = TextMuted,
                                                fontSize = 11.sp
                                            )
                                        }
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = "Format Hasil",
                                color = TextSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(
                                    selected = selectedMvsepFormat == "0",
                                    onClick = { selectedMvsepFormat = "0" },
                                    label = { Text("MP3 320 kbps", fontSize = 12.sp) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = PrimaryPurple,
                                        selectedLabelColor = Color.White,
                                        containerColor = DarkSurfaceCard,
                                        labelColor = TextSecondary
                                    )
                                )
                                FilterChip(
                                    selected = selectedMvsepFormat == "1",
                                    onClick = { selectedMvsepFormat = "1" },
                                    label = { Text("WAV Lossless", fontSize = 12.sp) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = PrimaryPurple,
                                        selectedLabelColor = Color.White,
                                        containerColor = DarkSurfaceCard,
                                        labelColor = TextSecondary
                                    )
                                )
                            }

                        if (!hasMvsepToken) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "Token MVSEP belum diatur.",
                                color = Color(0xFFFFB4AB),
                                fontSize = 12.sp
                            )
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            TextButton(
                                onClick = onDismiss,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Tutup", color = TextSecondary)
                            }
                            Button(
                                onClick = {
                                    onStartMvsep(selectedMvsepModel, selectedMvsepFormat)
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = PrimaryPurple),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .weight(1.4f)
                                    .talkBackSemantics(screenReaderEnabled) { contentDescription = "Mulai pisahkan vokal dan musik" }
                            ) {
                                Text("Mulai Pisahkan", color = Color.White, fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    is AiSeparationUiState.Running -> {
                        Text(
                            text = if (state.engineUsed.isNotBlank()) "Engine: ${state.engineUsed.uppercase()}" else "Memproses...",
                            color = PrimaryPurpleLight,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "${state.step} (${state.progress.toInt()}%)",
                            color = TextSecondary,
                            fontSize = 13.sp
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        LinearProgressIndicator(
                            progress = { (state.progress / 100f).coerceIn(0f, 1f) },
                            color = CyanAccent,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            TextButton(onClick = onDismiss) {
                                Text("Sembunyikan di Latar Belakang", color = CyanAccent)
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            TextButton(onClick = onCancel) {
                                Text("Batalkan", color = Color(0xFFFF8A80))
                            }
                        }
                    }

                    is AiSeparationUiState.Completed -> {
                        Text(
                            text = "Selesai (${state.job.engineUsed.uppercase()})",
                            color = SuccessGreen,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(10.dp))

                        if (stemDownloadProgress != null) {
                            val dlMb = stemDownloadProgress.downloadedBytes / (1024.0 * 1024.0)
                            val totMb = stemDownloadProgress.totalBytes / (1024.0 * 1024.0)
                            val progressDetail = when {
                                stemDownloadProgress.percent >= 0 && stemDownloadProgress.totalBytes > 0L ->
                                    String.format(
                                        java.util.Locale.US,
                                        "%d%% (%.1f / %.1f MB)",
                                        stemDownloadProgress.percent,
                                        dlMb,
                                        totMb
                                    )
                                stemDownloadProgress.downloadedBytes > 0L ->
                                    String.format(java.util.Locale.US, "%.1f MB diunduh...", dlMb)
                                else -> "Menghubungkan..."
                            }
                            Card(
                                shape = RoundedCornerShape(12.dp),
                                colors = CardDefaults.cardColors(containerColor = PrimaryPurple.copy(alpha = 0.2f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 10.dp)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp)
                                ) {
                                    Text(
                                        text = "${stemDownloadProgress.action}: ${stemDownloadProgress.label}",
                                        color = TextPrimary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = progressDetail,
                                        color = CyanAccent,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Spacer(modifier = Modifier.height(8.dp))
                                    if (stemDownloadProgress.percent >= 0) {
                                        LinearProgressIndicator(
                                            progress = { (stemDownloadProgress.percent / 100f).coerceIn(0f, 1f) },
                                            color = CyanAccent,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    } else {
                                        LinearProgressIndicator(
                                            color = CyanAccent,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                }
                            }
                        }

                        state.job.stems.forEach { stem ->
                            val stemSongId = "stem_${state.job.jobId}_${stem.id}"
                            val isSelectedStem = currentPlayingSongId == stemSongId
                            val isStemPlayingNow = isSelectedStem && isPlayerPlaying
                            val isLoadingThisPlay = loadingPlayStemId == stem.id
                            val isLoadingThisSave = loadingSaveStemId == stem.id
                            val sizeMb = if (stem.sizeBytes > 0L) {
                                String.format(java.util.Locale.US, "%.1f MB", stem.sizeBytes / (1024.0 * 1024.0))
                            } else ""
                            Card(
                                shape = RoundedCornerShape(12.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = if (isSelectedStem) PrimaryPurple.copy(alpha = 0.25f) else DarkSurfaceCard
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = stem.label,
                                            color = if (isSelectedStem) CyanAccent else TextPrimary,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        val activeStemProg = stemDownloadProgress?.takeIf { it.stemId == stem.id }
                                        val subText = buildString {
                                            if (activeStemProg != null) {
                                                append(
                                                    if (activeStemProg.percent >= 0) "${activeStemProg.action} ${activeStemProg.percent}%"
                                                    else "${activeStemProg.action}..."
                                                )
                                            } else {
                                                if (isStemPlayingNow) append("Sedang diputar")
                                                else if (isSelectedStem) append("Dijeda")
                                            }
                                            if (sizeMb.isNotBlank()) {
                                                if (isNotEmpty()) append(" • ")
                                                append(sizeMb)
                                            }
                                        }
                                        if (subText.isNotBlank()) {
                                            Text(
                                                text = subText,
                                                color = when {
                                                    activeStemProg != null -> CyanAccent
                                                    isStemPlayingNow -> SuccessGreen
                                                    else -> TextMuted
                                                },
                                                fontSize = 11.sp
                                            )
                                        }
                                    }
                                    if (isLoadingThisPlay) {
                                        CircularProgressIndicator(
                                            color = PrimaryPurpleLight,
                                            strokeWidth = 2.dp,
                                            modifier = Modifier
                                                .padding(horizontal = 12.dp)
                                                .size(20.dp)
                                        )
                                    } else {
                                        IconButton(
                                            onClick = {
                                                loadingPlayStemId = stem.id
                                                onPlayStem(stem, state.job.jobId) {
                                                    if (loadingPlayStemId == stem.id) loadingPlayStemId = null
                                                }
                                            },
                                            modifier = Modifier.talkBackSemantics(screenReaderEnabled) {
                                                contentDescription = if (isStemPlayingNow) "Jeda ${stem.label}" else "Putar ${stem.label}"
                                            }
                                        ) {
                                            Icon(
                                                imageVector = if (isStemPlayingNow) Icons.Default.Pause else Icons.Default.PlayArrow,
                                                contentDescription = null,
                                                tint = if (isStemPlayingNow) CyanAccent else PrimaryPurpleLight
                                            )
                                        }
                                    }
                                    if (isLoadingThisSave) {
                                        CircularProgressIndicator(
                                            color = CyanAccent,
                                            strokeWidth = 2.dp,
                                            modifier = Modifier
                                                .padding(horizontal = 12.dp)
                                                .size(20.dp)
                                        )
                                    } else {
                                        IconButton(
                                            onClick = {
                                                loadingSaveStemId = stem.id
                                                onSaveStem(stem, state.job.jobId) {
                                                    if (loadingSaveStemId == stem.id) loadingSaveStemId = null
                                                }
                                            },
                                            modifier = Modifier.talkBackSemantics(screenReaderEnabled) {
                                                contentDescription = "Simpan ${stem.label}"
                                            }
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Download,
                                                contentDescription = null,
                                                tint = CyanAccent
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            TextButton(onClick = onResetForAnother) {
                                Text("Proses Model Lain", color = CyanAccent, fontSize = 12.sp)
                            }
                            TextButton(onClick = onDismiss) {
                                Text("Tutup", color = TextSecondary)
                            }
                        }
                    }
                }
            }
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
    val screenReaderEnabled = LocalScreenReaderEnabled.current
    val transposedKeyText = harmonicAnalysis?.let {
        com.kiffly.music.player.MusicKeyAndChordAnalyzer.formatTransposedKey(it, pitchSemitones)
    }
    val originalKeyText = harmonicAnalysis?.let {
        com.kiffly.music.player.MusicKeyAndChordAnalyzer.formatOriginalKey(it)
    }

    val pitchText = if (screenReaderEnabled) {
        when {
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
    } else ""
    val keySpeechSuffix = if (screenReaderEnabled && transposedKeyText != null) ", kunci $transposedKeyText" else ""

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
                .talkBackSemantics(screenReaderEnabled) {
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
                    .clickable(role = talkBackRole(screenReaderEnabled)) { onDecrease() }
                    .talkBackSemantics(screenReaderEnabled) {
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
                    .clickable(role = talkBackRole(screenReaderEnabled)) { onReset() }
                    .talkBackSemantics(screenReaderEnabled) {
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
                    .clickable(role = talkBackRole(screenReaderEnabled)) { onIncrease() }
                    .talkBackSemantics(screenReaderEnabled) {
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
    isPlaying: Boolean,
    readOutputMeterLevels: () -> Pair<Float, Float>,
    onSwitchToAudioMode: () -> Unit,
    onToggleEq: (Boolean) -> Unit,
    onSelectPreset: (String) -> Unit,
    onAdjustBand: (Int, Int) -> Unit,
    onSetBandLevel: (Int, Int) -> Unit,
    onIncreaseBooster: () -> Unit,
    onDecreaseBooster: () -> Unit,
    onSetBoosterPercent: (Int) -> Unit,
    onResetAll: () -> Unit
) {
    val screenReaderEnabled = LocalScreenReaderEnabled.current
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
                    .clickable(role = talkBackRole(screenReaderEnabled)) { onSwitchToAudioMode() }
                    .talkBackSemantics(screenReaderEnabled) {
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
                    modifier = Modifier.talkBackHeading(screenReaderEnabled)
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
                modifier = Modifier.talkBackSemantics(screenReaderEnabled) {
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

        // 5-Band Graphic Equalizer (Curve + Vertical Sliders with + / - buttons)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Grafik Equalizer",
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = TextSecondary
            )
            Text(
                text = "-12 s/d +12 dB",
                fontSize = 11.sp,
                color = TextMuted
            )
        }
        Spacer(modifier = Modifier.height(8.dp))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(DarkBackground)
                .padding(horizontal = 10.dp, vertical = 12.dp)
        ) {
            EqGraphicCurveCanvas(
                bands = bands,
                isEqEnabled = isEqEnabled,
                screenReaderEnabled = screenReaderEnabled,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(8.dp))

            EqLiveLevelMeter(
                isPlaying = isPlaying,
                readOutputMeterLevels = readOutputMeterLevels,
                screenReaderEnabled = screenReaderEnabled,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                bands.forEach { band ->
                    val dbLabel = if (band.levelDb > 0) "+${band.levelDb} dB" else "${band.levelDb} dB"
                    val isAtMax = band.levelDb >= EQ_MAX_DB
                    val isAtMin = band.levelDb <= EQ_MIN_DB

                    Column(
                        modifier = Modifier.weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = if (band.levelDb > 0) "+${band.levelDb}" else "${band.levelDb}",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (band.levelDb != 0 && isEqEnabled) CyanAccent else TextSecondary,
                            maxLines = 1,
                            softWrap = false,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.talkBackClearSemantics(screenReaderEnabled)
                        )

                        Spacer(modifier = Modifier.height(4.dp))

                        // + Button
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 3.dp)
                                .height(36.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    if (!isAtMax) DarkSurfaceElevated
                                    else DarkSurfaceElevated.copy(alpha = 0.4f)
                                )
                                .clickable(
                                    enabled = !isAtMax,
                                    role = talkBackRole(screenReaderEnabled)
                                ) { onAdjustBand(band.index, +1) }
                                .talkBackSemantics(screenReaderEnabled) {
                                    role = Role.Button
                                    if (isAtMax) disabled()
                                    contentDescription = "Tambah ${band.label}, $dbLabel"
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = null,
                                tint = if (!isAtMax) TextPrimary else TextMuted,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        Spacer(modifier = Modifier.height(6.dp))

                        // Vertical Draggable & Tappable Slider
                        VerticalEqSlider(
                            bandIndex = band.index,
                            bandLabel = band.label,
                            levelDb = band.levelDb,
                            isEqEnabled = isEqEnabled,
                            screenReaderEnabled = screenReaderEnabled,
                            onValueChange = { nextDb -> onSetBandLevel(band.index, nextDb) },
                            onAdjustDelta = { delta -> onAdjustBand(band.index, delta) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(124.dp)
                        )

                        Spacer(modifier = Modifier.height(6.dp))

                        // - Button
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 3.dp)
                                .height(36.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    if (!isAtMin) DarkSurfaceElevated
                                    else DarkSurfaceElevated.copy(alpha = 0.4f)
                                )
                                .clickable(
                                    enabled = !isAtMin,
                                    role = talkBackRole(screenReaderEnabled)
                                ) { onAdjustBand(band.index, -1) }
                                .talkBackSemantics(screenReaderEnabled) {
                                    role = Role.Button
                                    if (isAtMin) disabled()
                                    contentDescription = "Kurangi ${band.label}, $dbLabel"
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Remove,
                                contentDescription = null,
                                tint = if (!isAtMin) TextPrimary else TextMuted,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        Spacer(modifier = Modifier.height(6.dp))

                        Text(
                            text = band.label,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TextPrimary,
                            maxLines = 1,
                            softWrap = false,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.talkBackClearSemantics(screenReaderEnabled)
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
                    .talkBackClearSemantics(screenReaderEnabled),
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
                        .clickable(role = talkBackRole(screenReaderEnabled)) { onDecreaseBooster() }
                        .talkBackSemantics(screenReaderEnabled) {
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
                        .clickable(role = talkBackRole(screenReaderEnabled)) { onSetBoosterPercent(0) }
                        .talkBackSemantics(screenReaderEnabled) {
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
                        .clickable(role = talkBackRole(screenReaderEnabled)) { onIncreaseBooster() }
                        .talkBackSemantics(screenReaderEnabled) {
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
                .clickable(role = talkBackRole(screenReaderEnabled)) { onResetAll() }
                .talkBackSemantics(screenReaderEnabled) {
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

@Composable
private fun NowPlayingSeekBarSection(
    viewModel: MusicViewModel,
    fallbackDurationSeconds: Long,
    screenReaderEnabled: Boolean
) {
    val currentPosMs by viewModel.currentPositionMs.collectAsState()
    val durationMs by viewModel.durationMs.collectAsState()
    var isUserDraggingSlider by remember { mutableStateOf(false) }
    var sliderDragValue by remember { mutableFloatStateOf(0f) }

    val effectiveDurationMs = when {
        durationMs > 0L -> durationMs
        fallbackDurationSeconds > 0 -> fallbackDurationSeconds * 1000L
        else -> 0L
    }
    val effectiveDurationSec = (effectiveDurationMs / 1000f).coerceAtLeast(0f)

    val effectiveCurrentMs = currentPosMs.coerceAtLeast(0L)
    val effectiveCurrentSec = (effectiveCurrentMs / 1000f).coerceAtLeast(0f)

    val sliderPosition = if (isUserDraggingSlider) {
        sliderDragValue
    } else if (effectiveDurationSec > 0f) {
        (effectiveCurrentSec / effectiveDurationSec).coerceIn(0f, 1f)
    } else 0f

    val displayPosMs = if (isUserDraggingSlider) {
        (sliderDragValue * effectiveDurationMs).toLong()
    } else effectiveCurrentMs

    val localView = LocalView.current
    val latestDisplayPosMs = rememberUpdatedState(displayPosMs)
    val latestDurationMs = rememberUpdatedState(effectiveDurationMs)

    val sliderA11yModifier = remember(screenReaderEnabled, viewModel, localView) {
        if (screenReaderEnabled) {
            Modifier.talkBackClearAndSetSemantics(enabled = true) {
                contentDescription = "Penggeser durasi musik"
                customActions = listOf(
                    CustomAccessibilityAction("Mundur 10 detik") {
                        viewModel.fastRewind(10)
                        true
                    },
                    CustomAccessibilityAction("Maju 10 detik") {
                        viewModel.fastForward(10)
                        true
                    },
                    CustomAccessibilityAction("Cek posisi lagu") {
                        val posText = formatMs(latestDisplayPosMs.value)
                        val durText = formatMs(latestDurationMs.value)
                        @Suppress("DEPRECATION")
                        localView.announceForAccessibility("Posisi $posText dari $durText")
                        true
                    }
                )
            }
        } else {
            Modifier
        }
    }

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
            .then(sliderA11yModifier)
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .talkBackClearSemantics(screenReaderEnabled),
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
}

internal const val EQ_MIN_DB = -12
internal const val EQ_MAX_DB = 12

internal fun eqDbToFraction(levelDb: Int): Float {
    return ((levelDb - EQ_MIN_DB).toFloat() / (EQ_MAX_DB - EQ_MIN_DB).toFloat()).coerceIn(0f, 1f)
}

internal fun eqYToDb(yPx: Float, totalHeightPx: Float, verticalPaddingPx: Float = 0f): Int {
    val usableHeight = (totalHeightPx - verticalPaddingPx * 2f).coerceAtLeast(1f)
    val clampedY = (yPx - verticalPaddingPx).coerceIn(0f, usableHeight)
    val fraction = 1f - (clampedY / usableHeight)
    val rawDb = EQ_MIN_DB + fraction * (EQ_MAX_DB - EQ_MIN_DB)
    return rawDb.roundToInt().coerceIn(EQ_MIN_DB, EQ_MAX_DB)
}

@Composable
private fun EqGraphicCurveCanvas(
    bands: List<com.kiffly.music.player.EqBandState>,
    isEqEnabled: Boolean,
    screenReaderEnabled: Boolean,
    modifier: Modifier = Modifier
) {
    val lineColor = if (isEqEnabled) CyanAccent else TextMuted
    val secondaryColor = if (isEqEnabled) PrimaryPurple else TextMuted.copy(alpha = 0.5f)
    val gridColor = TextMuted.copy(alpha = 0.22f)
    val zeroLineColor = TextSecondary.copy(alpha = 0.45f)

    Row(
        modifier = modifier
            .height(96.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF14141F))
            .padding(horizontal = 8.dp, vertical = 8.dp)
            .talkBackClearSemantics(screenReaderEnabled),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier
                .width(26.dp)
                .fillMaxHeight(),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.End
        ) {
            Text(text = "+12", fontSize = 9.sp, color = TextMuted, maxLines = 1, softWrap = false)
            Text(text = "0", fontSize = 9.sp, color = TextSecondary, maxLines = 1, softWrap = false)
            Text(text = "-12", fontSize = 9.sp, color = TextMuted, maxLines = 1, softWrap = false)
        }

        Spacer(modifier = Modifier.width(6.dp))

        Canvas(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
        ) {
            val w = size.width
            val h = size.height
            val padY = 6.dp.toPx()
            val usableH = (h - padY * 2f).coerceAtLeast(1f)
            val topY = padY
            val midY = padY + usableH * 0.5f
            val botY = padY + usableH

            val dash = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)
            // Horizontal grid lines (+12, 0, -12 dB)
            drawLine(gridColor, Offset(0f, topY), Offset(w, topY), strokeWidth = 1.dp.toPx(), pathEffect = dash)
            drawLine(zeroLineColor, Offset(0f, midY), Offset(w, midY), strokeWidth = 1.2.dp.toPx())
            drawLine(gridColor, Offset(0f, botY), Offset(w, botY), strokeWidth = 1.dp.toPx(), pathEffect = dash)

            if (bands.isEmpty()) return@Canvas

            val count = bands.size
            val slotW = w / count.toFloat()
            val points = bands.mapIndexed { idx, band ->
                val cx = slotW * idx + slotW * 0.5f
                val frac = eqDbToFraction(band.levelDb)
                val cy = topY + (1f - frac) * usableH
                Offset(cx, cy)
            }

            // Faint vertical guides and segmented LED bar meters centered on 0 dB baseline
            val barWidth = (slotW * 0.44f).coerceIn(14.dp.toPx(), 26.dp.toPx())
            val segmentsPerHalf = 6
            val segGap = 2.dp.toPx()
            val halfH = (usableH * 0.5f - segGap).coerceAtLeast(1f)
            val segH = ((halfH - segGap * (segmentsPerHalf - 1)) / segmentsPerHalf).coerceAtLeast(2.dp.toPx())
            val unlitLedColor = Color(0xFF222233)

            points.forEachIndexed { idx, pt ->
                drawLine(
                    color = gridColor.copy(alpha = 0.14f),
                    start = Offset(pt.x, topY),
                    end = Offset(pt.x, botY),
                    strokeWidth = 1.dp.toPx()
                )
                val levelDb = bands[idx].levelDb
                val litUp = if (levelDb > 0) ((levelDb / EQ_MAX_DB.toFloat()) * segmentsPerHalf).roundToInt().coerceIn(0, segmentsPerHalf) else 0
                val litDown = if (levelDb < 0) ((abs(levelDb) / abs(EQ_MIN_DB).toFloat()) * segmentsPerHalf).roundToInt().coerceIn(0, segmentsPerHalf) else 0
                val leftX = pt.x - barWidth * 0.5f

                // Upper LED segments (+1..+12 dB)
                for (s in 0 until segmentsPerHalf) {
                    val segBottom = midY - segGap - s * (segH + segGap)
                    val segTop = segBottom - segH
                    val isLit = s < litUp
                    val segColor = when {
                        !isLit -> unlitLedColor
                        !isEqEnabled -> TextMuted.copy(alpha = 0.55f)
                        s >= 5 -> Color(0xFFFF5252) // Peak red
                        s >= 4 -> Color(0xFFFFB74D) // High amber
                        s >= 2 -> CyanAccent        // Mid boost cyan
                        else -> SuccessGreen        // Low boost green
                    }
                    drawRoundRect(
                        color = segColor,
                        topLeft = Offset(leftX, segTop),
                        size = Size(barWidth, segH),
                        cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
                    )
                }

                // Lower LED segments (-1..-12 dB)
                for (s in 0 until segmentsPerHalf) {
                    val segTop = midY + segGap + s * (segH + segGap)
                    val isLit = s < litDown
                    val segColor = when {
                        !isLit -> unlitLedColor
                        !isEqEnabled -> TextMuted.copy(alpha = 0.55f)
                        s >= 4 -> Color(0xFFE040FB) // Deep cut magenta
                        s >= 2 -> PrimaryPurpleLight
                        else -> PrimaryPurple
                    }
                    drawRoundRect(
                        color = segColor,
                        topLeft = Offset(leftX, segTop),
                        size = Size(barWidth, segH),
                        cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
                    )
                }
            }

            // Smooth cubic Bezier response curve connecting all bands
            val curvePath = Path().apply {
                moveTo(0f, points.first().y)
                lineTo(points.first().x, points.first().y)
                for (i in 0 until points.size - 1) {
                    val p0 = points[i]
                    val p1 = points[i + 1]
                    val cpX = (p0.x + p1.x) * 0.5f
                    cubicTo(cpX, p0.y, cpX, p1.y, p1.x, p1.y)
                }
                lineTo(w, points.last().y)
            }

            val fillPath = Path().apply {
                addPath(curvePath)
                lineTo(w, midY)
                lineTo(0f, midY)
                close()
            }

            drawPath(
                path = fillPath,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        lineColor.copy(alpha = if (isEqEnabled) 0.14f else 0.06f),
                        secondaryColor.copy(alpha = 0.02f)
                    ),
                    startY = topY,
                    endY = botY
                )
            )

            drawPath(
                path = curvePath,
                color = lineColor,
                style = Stroke(
                    width = 2.dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
            )

            // Node dots at each frequency band
            points.forEach { pt ->
                drawCircle(
                    color = lineColor.copy(alpha = 0.30f),
                    radius = 5.5.dp.toPx(),
                    center = pt
                )
                drawCircle(
                    color = if (isEqEnabled) Color.White else TextSecondary,
                    radius = 2.8.dp.toPx(),
                    center = pt
                )
            }
        }
    }
}

@Composable
private fun EqLiveLevelMeter(
    isPlaying: Boolean,
    readOutputMeterLevels: () -> Pair<Float, Float>,
    screenReaderEnabled: Boolean,
    modifier: Modifier = Modifier
) {
    val currentReader by rememberUpdatedState(readOutputMeterLevels)
    var level by remember { mutableFloatStateOf(0f) }
    var peak by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(isPlaying) {
        if (!isPlaying) {
            while (level > 0.005f || peak > 0.005f) {
                level = (level * 0.72f).let { if (it < 0.005f) 0f else it }
                peak = (peak * 0.80f).let { if (it < 0.005f) 0f else it }
                delay(55L)
            }
            return@LaunchedEffect
        }
        while (true) {
            val (nextLevel, nextPeak) = currentReader()
            level = nextLevel.coerceIn(0f, 1f)
            peak = nextPeak.coerceIn(0f, 1f)
            delay(60L)
        }
    }

    Row(
        modifier = modifier
            .height(24.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xFF14141F))
            .padding(horizontal = 8.dp)
            .talkBackClearSemantics(screenReaderEnabled),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "OUT",
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            color = TextSecondary,
            letterSpacing = 0.5.sp,
            modifier = Modifier.width(26.dp)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Canvas(
            modifier = Modifier
                .weight(1f)
                .height(10.dp)
        ) {
            val totalSegs = 24
            val gap = 2.dp.toPx()
            val segW = ((size.width - gap * (totalSegs - 1)) / totalSegs).coerceAtLeast(2.dp.toPx())
            val litSegs = (level * totalSegs).roundToInt().coerceIn(0, totalSegs)
            val peakIdx = if (peak > 0.02f) (peak * totalSegs).roundToInt().coerceIn(1, totalSegs) - 1 else -1
            val unlitColor = Color(0xFF222233)

            for (i in 0 until totalSegs) {
                val x = i * (segW + gap)
                val isLit = i < litSegs
                val isPeakCap = i == peakIdx
                val segColor = when {
                    isPeakCap -> Color.White
                    !isLit -> unlitColor
                    i >= 20 -> Color(0xFFFF5252) // Clipping / hot zone
                    i >= 16 -> Color(0xFFFFB74D) // High output amber
                    i >= 10 -> CyanAccent        // Mid output cyan
                    else -> SuccessGreen         // Normal output green
                }
                drawRoundRect(
                    color = segColor,
                    topLeft = Offset(x, 0f),
                    size = Size(segW, size.height),
                    cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
                )
            }
        }
    }
}

@Composable
private fun VerticalEqSlider(
    bandIndex: Int,
    bandLabel: String,
    levelDb: Int,
    isEqEnabled: Boolean,
    screenReaderEnabled: Boolean,
    onValueChange: (Int) -> Unit,
    onAdjustDelta: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val currentOnValueChange by rememberUpdatedState(onValueChange)
    val currentOnAdjustDelta by rememberUpdatedState(onAdjustDelta)
    val currentLevelDb by rememberUpdatedState(levelDb)
    val currentIsEqEnabled by rememberUpdatedState(isEqEnabled)
    val dbLabel = if (levelDb > 0) "+$levelDb dB" else "$levelDb dB"
    val activeColor = if (isEqEnabled) CyanAccent else TextMuted
    val secondaryColor = if (isEqEnabled) PrimaryPurple else TextMuted.copy(alpha = 0.55f)

    val a11yModifier = if (screenReaderEnabled) {
        Modifier.clearAndSetSemantics {
            contentDescription = "Slider $bandLabel, $dbLabel"
            customActions = listOf(
                CustomAccessibilityAction("Naikkan 1 dB") {
                    currentOnAdjustDelta(+1)
                    true
                },
                CustomAccessibilityAction("Turunkan 1 dB") {
                    currentOnAdjustDelta(-1)
                    true
                },
                CustomAccessibilityAction("Reset ke 0 dB") {
                    currentOnValueChange(0)
                    true
                }
            )
        }
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .then(a11yModifier)
            .pointerInput(bandIndex) {
                val thumbPadPx = 12.dp.toPx()
                detectTapGestures { offset ->
                    val nextDb = eqYToDb(offset.y, size.height.toFloat(), thumbPadPx)
                    if (nextDb != currentLevelDb || !currentIsEqEnabled) {
                        currentOnValueChange(nextDb)
                    }
                }
            }
            .pointerInput(bandIndex) {
                val thumbPadPx = 12.dp.toPx()
                detectVerticalDragGestures { change, _ ->
                    change.consume()
                    val nextDb = eqYToDb(change.position.y, size.height.toFloat(), thumbPadPx)
                    if (nextDb != currentLevelDb) {
                        currentOnValueChange(nextDb)
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = size.width * 0.5f
            val padY = 12.dp.toPx()
            val usableH = (size.height - padY * 2f).coerceAtLeast(1f)
            val topY = padY
            val midY = padY + usableH * 0.5f
            val trackW = 5.dp.toPx()

            // Inactive background track
            drawRoundRect(
                color = DarkSurfaceElevated,
                topLeft = Offset(cx - trackW * 0.5f, topY),
                size = Size(trackW, usableH),
                cornerRadius = CornerRadius(trackW * 0.5f, trackW * 0.5f)
            )

            // 0 dB center notch tick
            drawLine(
                color = TextSecondary.copy(alpha = 0.55f),
                start = Offset(cx - 9.dp.toPx(), midY),
                end = Offset(cx + 9.dp.toPx(), midY),
                strokeWidth = 1.2.dp.toPx(),
                cap = StrokeCap.Round
            )

            val frac = eqDbToFraction(levelDb)
            val thumbY = topY + (1f - frac) * usableH

            // Active bar fill from 0 dB baseline to thumb
            val fillTop = minOf(thumbY, midY)
            val fillHeight = abs(thumbY - midY)
            if (fillHeight > 0.5f) {
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = if (levelDb >= 0) {
                            listOf(activeColor, secondaryColor)
                        } else {
                            listOf(secondaryColor, activeColor)
                        },
                        startY = fillTop,
                        endY = fillTop + fillHeight
                    ),
                    topLeft = Offset(cx - trackW * 0.5f, fillTop),
                    size = Size(trackW, fillHeight),
                    cornerRadius = CornerRadius(trackW * 0.5f, trackW * 0.5f)
                )
            }

            // Thumb outer halo
            drawCircle(
                color = activeColor.copy(alpha = if (isEqEnabled) 0.25f else 0.14f),
                radius = 12.dp.toPx(),
                center = Offset(cx, thumbY)
            )
            // Thumb body
            drawCircle(
                color = activeColor,
                radius = 8.dp.toPx(),
                center = Offset(cx, thumbY)
            )
            // Thumb center dot
            drawCircle(
                color = DarkBackground,
                radius = 3.dp.toPx(),
                center = Offset(cx, thumbY)
            )
        }
    }
}


