package com.kiffly.music.ui.navigation

import android.app.Activity
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.navArgument
import com.kiffly.music.ui.components.AddToPlaylistDialog
import com.kiffly.music.ui.components.BottomNavBar
import com.kiffly.music.ui.components.DownloadOptionDialog
import com.kiffly.music.ui.components.MiniPlayer
import com.kiffly.music.ui.screens.channel.ChannelScreen
import com.kiffly.music.ui.screens.downloadmanager.DownloadManagerScreen
import com.kiffly.music.ui.screens.downloads.DownloadsScreen
import com.kiffly.music.ui.screens.history.HistoryScreen
import com.kiffly.music.ui.screens.home.HomeScreen
import com.kiffly.music.ui.screens.localmusic.LocalMusicScreen
import com.kiffly.music.ui.screens.nowplaying.NowPlayingScreen
import com.kiffly.music.ui.screens.playlist.PlaylistDetailScreen
import com.kiffly.music.ui.screens.playlist.PlaylistScreen
import com.kiffly.music.ui.screens.playlist.YouTubePlaylistDetailScreen
import com.kiffly.music.ui.screens.search.SearchScreen
import com.kiffly.music.ui.screens.settings.SettingsScreen
import com.kiffly.music.ui.screens.settings.YouTubeLoginScreen
import com.kiffly.music.ui.screens.splash.SplashScreen
import com.kiffly.music.ui.theme.CyanAccent
import com.kiffly.music.ui.theme.DarkBackground
import com.kiffly.music.ui.theme.DarkSurfaceCard
import com.kiffly.music.ui.theme.DarkSurfaceElevated
import com.kiffly.music.ui.theme.ErrorRed
import com.kiffly.music.ui.theme.PrimaryPurple
import com.kiffly.music.ui.theme.PrimaryPurpleLight
import com.kiffly.music.ui.theme.SuccessGreen
import com.kiffly.music.ui.theme.TextMuted
import com.kiffly.music.ui.theme.TextPrimary
import com.kiffly.music.ui.theme.TextSecondary
import com.kiffly.music.ui.util.LocalScreenReaderEnabled
import com.kiffly.music.ui.viewmodel.AppUpdateUiState
import com.kiffly.music.ui.viewmodel.DownloadViewModel
import com.kiffly.music.ui.viewmodel.MusicViewModel
import com.kiffly.music.ui.viewmodel.SettingsViewModel

@Composable
fun KifflyNavHost(
    navController: NavHostController,
    musicViewModel: MusicViewModel,
    downloadViewModel: DownloadViewModel,
    settingsViewModel: SettingsViewModel
) {
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route

    val currentSong by musicViewModel.currentSong.collectAsState()
    val isPlaying by musicViewModel.isPlaying.collectAsState()
    val isAudioOnlyMode by musicViewModel.isAudioOnlyMode.collectAsState()
    val videoOverlayBounds by musicViewModel.videoOverlayBounds.collectAsState()

    val songToDownload by musicViewModel.selectedSongForDownload.collectAsState()
    val videoInfo by musicViewModel.videoInfo.collectAsState()
    val isLoadingVideoInfo by musicViewModel.isLoadingVideoInfo.collectAsState()

    val songForPlaylist by musicViewModel.selectedSongForPlaylist.collectAsState()
    val playlists by musicViewModel.playlists.collectAsState()
    val youtubeAuthState by musicViewModel.youtubeAuthState.collectAsState()
    val youtubePlaylists by musicViewModel.youtubePlaylists.collectAsState()
    val updateState by settingsViewModel.updateState.collectAsState()
    val isMandatoryUpdateLocked = settingsViewModel.isMandatoryUpdateLocked(updateState)

    LaunchedEffect(Unit) {
        settingsViewModel.checkForUpdates(silent = true)
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                settingsViewModel.checkForUpdates(silent = true)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(isMandatoryUpdateLocked) {
        if (isMandatoryUpdateLocked) {
            musicViewModel.playbackManager.explicitPause()
        }
    }

    BackHandler(enabled = isMandatoryUpdateLocked) {
        // Kunci tombol kembali selama pembaruan wajib belum terpasang
    }

    val showBottomBar = currentRoute in listOf(
        Screen.Home.route,
        Screen.Playlists.route,
        Screen.History.route,
        Screen.Downloads.route,
        Screen.LocalMusic.route,
        Screen.Settings.route
    )

    val showMiniPlayer = showBottomBar && currentSong != null
    val context = LocalContext.current
    val hasUpdateDialog = updateState is AppUpdateUiState.Available ||
        updateState is AppUpdateUiState.Downloading ||
        updateState is AppUpdateUiState.PermissionRequired ||
        updateState is AppUpdateUiState.ReadyToInstall ||
        (updateState as? AppUpdateUiState.Error)?.showDialog == true
    val hasGlobalOverlay = songToDownload != null || songForPlaylist != null || hasUpdateDialog

    LaunchedEffect(currentRoute, hasGlobalOverlay, isAudioOnlyMode) {
        musicViewModel.playbackManager.notifyUiTransition()
    }

    // Global Download Option Dialog
    if (songToDownload != null) {
        DownloadOptionDialog(
            song = songToDownload!!,
            videoInfo = videoInfo,
            isLoadingInfo = isLoadingVideoInfo,
            onDismiss = { musicViewModel.closeDownloadDialog() },
            onConfirmDownload = { mediaType, format, quality ->
                val targetSong = songToDownload!!
                Toast.makeText(
                    context,
                    "Mengunduh (${format.uppercase()} • $quality): ${targetSong.title}...",
                    Toast.LENGTH_SHORT
                ).show()
                downloadViewModel.startDownload(targetSong, mediaType, quality, format) { success, msg ->
                    if (success) {
                        navController.navigate(Screen.DownloadManager.route)
                    } else {
                        Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                    }
                }
                musicViewModel.closeDownloadDialog()
            }
        )
    }

    // Global Add To Playlist Dialog
    if (songForPlaylist != null) {
        val targetSong = songForPlaylist!!
        val canAddToYouTube = youtubeAuthState.isLoggedIn && !targetSong.id.startsWith("local_")
        AddToPlaylistDialog(
            song = targetSong,
            playlists = playlists,
            onDismiss = { musicViewModel.closeAddToPlaylistDialog() },
            onPlaylistSelected = { playlistId ->
                val targetPlaylist = playlists.find { it.id == playlistId }
                musicViewModel.addSongToPlaylist(playlistId, targetSong)
                Toast.makeText(
                    context,
                    "\"${targetSong.title}\" ditambahkan ke playlist ${targetPlaylist?.name ?: ""}".trim(),
                    Toast.LENGTH_SHORT
                ).show()
                musicViewModel.closeAddToPlaylistDialog()
            },
            onCreateNewPlaylist = { name ->
                musicViewModel.createPlaylist(name)
                Toast.makeText(context, "Playlist \"$name\" dibuat", Toast.LENGTH_SHORT).show()
            },
            youtubePlaylists = youtubePlaylists,
            showYouTubeSection = canAddToYouTube,
            onYouTubePlaylistSelected = if (canAddToYouTube) {
                { ytPl ->
                    musicViewModel.addSongToYouTubePlaylist(ytPl.id, ytPl.title, targetSong) { _, msg ->
                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                    }
                    musicViewModel.closeAddToPlaylistDialog()
                }
            } else null,
            onCreateNewYouTubePlaylist = if (canAddToYouTube) {
                { newName ->
                    musicViewModel.createYouTubePlaylist(
                        title = newName,
                        privacyStatus = "PRIVATE",
                        initialVideoId = targetSong.id
                    ) { _, msg ->
                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                    }
                    musicViewModel.closeAddToPlaylistDialog()
                }
            } else null
        )
    }

    // Global App Update Dialog
    if (hasUpdateDialog) {
        when (val state = updateState) {
            is AppUpdateUiState.Available -> {
                val isMandatory = state.info.isMandatory
                val sizeMb = if (state.info.sizeBytes > 0L) {
                    String.format(java.util.Locale.US, " (%.1f MB)", state.info.sizeBytes / (1024.0 * 1024.0))
                } else ""
                AlertDialog(
                    onDismissRequest = {
                        if (!isMandatory) settingsViewModel.dismissUpdateDialog()
                    },
                    properties = DialogProperties(
                        dismissOnBackPress = !isMandatory,
                        dismissOnClickOutside = !isMandatory
                    ),
                    containerColor = DarkSurfaceElevated,
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.AutoAwesome,
                                contentDescription = null,
                                tint = CyanAccent,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (isMandatory) "Pembaruan Wajib!" else "Pembaruan Tersedia!",
                                color = TextPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 18.sp
                            )
                        }
                    },
                    text = {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = "Versi baru v${state.info.versionName}$sizeMb siap dipasang.",
                                color = CyanAccent,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                            if (isMandatory) {
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = "Versi aplikasi lama sudah tidak dapat digunakan lagi. Anda wajib memperbarui aplikasi terlebih dahulu sebelum melanjutkan.",
                                    color = ErrorRed,
                                    fontSize = 12.sp,
                                    lineHeight = 17.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Playlist, riwayat, & unduhan Anda tetap aman.",
                                color = SuccessGreen,
                                fontSize = 11.sp
                            )

                            val sections = state.info.changelogSections
                            if (sections.isNotEmpty() || state.info.releaseNotes.isNotBlank()) {
                                Spacer(modifier = Modifier.height(10.dp))
                                Text(
                                    text = "Yang Baru di Pembaruan Ini:",
                                    color = PrimaryPurpleLight,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Card(
                                    shape = RoundedCornerShape(12.dp),
                                    colors = CardDefaults.cardColors(containerColor = DarkSurfaceCard),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(max = 260.dp)
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .verticalScroll(rememberScrollState())
                                            .padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        if (sections.isNotEmpty()) {
                                            sections.forEach { section ->
                                                if (sections.size > 1) {
                                                    Text(
                                                        text = "Versi ${section.versionName}",
                                                        color = CyanAccent,
                                                        fontSize = 12.sp,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                }
                                                section.bullets.forEach { bullet ->
                                                    Row(verticalAlignment = Alignment.Top) {
                                                        Icon(
                                                            imageVector = Icons.Default.CheckCircle,
                                                            contentDescription = null,
                                                            tint = CyanAccent,
                                                            modifier = Modifier
                                                                .padding(top = 2.dp)
                                                                .size(14.dp)
                                                        )
                                                        Spacer(modifier = Modifier.width(8.dp))
                                                        Text(
                                                            text = bullet,
                                                            color = TextPrimary,
                                                            fontSize = 12.sp,
                                                            lineHeight = 17.sp
                                                        )
                                                    }
                                                }
                                            }
                                        } else {
                                            Text(
                                                text = state.info.releaseNotes,
                                                color = TextSecondary,
                                                fontSize = 12.sp,
                                                lineHeight = 17.sp
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    },
                    confirmButton = {
                        Button(
                            onClick = { settingsViewModel.downloadAndInstallUpdate(state.info) },
                            colors = ButtonDefaults.buttonColors(containerColor = PrimaryPurple)
                        ) {
                            Text("Unduh & Pasang", color = TextPrimary, fontWeight = FontWeight.Bold)
                        }
                    },
                    dismissButton = {
                        if (isMandatory) {
                            TextButton(onClick = { (context as? Activity)?.finishAffinity() }) {
                                Text("Keluar Aplikasi", color = TextSecondary)
                            }
                        } else {
                            TextButton(onClick = { settingsViewModel.dismissUpdateDialog() }) {
                                Text("Nanti", color = TextSecondary)
                            }
                        }
                    }
                )
            }
            is AppUpdateUiState.Downloading -> {
                val isMandatory = state.info.isMandatory
                AlertDialog(
                    onDismissRequest = {},
                    properties = DialogProperties(
                        dismissOnBackPress = false,
                        dismissOnClickOutside = false
                    ),
                    containerColor = DarkSurfaceElevated,
                    title = {
                        Text(
                            text = if (isMandatory) "Mengunduh Pembaruan Wajib" else "Mengunduh Pembaruan",
                            color = TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                    },
                    text = {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = "Mengunduh v${state.info.versionName}: ${state.progressPercent}%",
                                color = TextSecondary,
                                fontSize = 13.sp
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            LinearProgressIndicator(
                                progress = { (state.progressPercent / 100f).coerceIn(0f, 1f) },
                                color = CyanAccent,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    },
                    confirmButton = {}
                )
            }
            is AppUpdateUiState.PermissionRequired -> {
                val isMandatory = state.info.isMandatory
                AlertDialog(
                    onDismissRequest = {
                        if (!isMandatory) settingsViewModel.dismissUpdateDialog()
                    },
                    properties = DialogProperties(
                        dismissOnBackPress = !isMandatory,
                        dismissOnClickOutside = !isMandatory
                    ),
                    containerColor = DarkSurfaceElevated,
                    title = {
                        Text(
                            text = "Izin Pemasangan Diperlukan",
                            color = TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                    },
                    text = {
                        Text(
                            text = "Aktifkan izin \"Izinkan dari sumber ini\" agar aplikasi bisa memasang pembaruan v${state.info.versionName}.",
                            color = TextSecondary,
                            fontSize = 13.sp
                        )
                    },
                    confirmButton = {
                        Button(
                            onClick = { settingsViewModel.openInstallPermissionSettings() },
                            colors = ButtonDefaults.buttonColors(containerColor = PrimaryPurple)
                        ) {
                            Text("Buka Pengaturan", color = TextPrimary)
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { settingsViewModel.retryInstallPendingApk() }) {
                            Text("Lanjutkan Pasang", color = CyanAccent)
                        }
                    }
                )
            }
            is AppUpdateUiState.ReadyToInstall -> {
                val isMandatory = state.info.isMandatory
                AlertDialog(
                    onDismissRequest = {
                        if (!isMandatory) settingsViewModel.dismissUpdateDialog()
                    },
                    properties = DialogProperties(
                        dismissOnBackPress = !isMandatory,
                        dismissOnClickOutside = !isMandatory
                    ),
                    containerColor = DarkSurfaceElevated,
                    title = {
                        Text(
                            text = "Pembaruan Siap Dipasang",
                            color = TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                    },
                    text = {
                        Text(
                            text = "File APK v${state.info.versionName} sudah siap. Ketuk Pasang Sekarang untuk melanjutkan.",
                            color = TextSecondary,
                            fontSize = 13.sp
                        )
                    },
                    confirmButton = {
                        Button(
                            onClick = { settingsViewModel.retryInstallPendingApk() },
                            colors = ButtonDefaults.buttonColors(containerColor = PrimaryPurple)
                        ) {
                            Text("Pasang Sekarang", color = TextPrimary)
                        }
                    },
                    dismissButton = {
                        if (isMandatory) {
                            TextButton(onClick = { (context as? Activity)?.finishAffinity() }) {
                                Text("Keluar Aplikasi", color = TextSecondary)
                            }
                        } else {
                            TextButton(onClick = { settingsViewModel.dismissUpdateDialog() }) {
                                Text("Tutup", color = TextSecondary)
                            }
                        }
                    }
                )
            }
            is AppUpdateUiState.Error -> {
                val pendingInfo = state.pendingInfo
                val isMandatory = pendingInfo?.isMandatory == true
                AlertDialog(
                    onDismissRequest = {
                        if (!isMandatory) settingsViewModel.dismissUpdateDialog()
                    },
                    properties = DialogProperties(
                        dismissOnBackPress = !isMandatory,
                        dismissOnClickOutside = !isMandatory
                    ),
                    containerColor = DarkSurfaceElevated,
                    title = {
                        Text(
                            text = "Pembaruan Gagal",
                            color = TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                    },
                    text = {
                        Text(
                            text = state.message,
                            color = TextSecondary,
                            fontSize = 13.sp
                        )
                    },
                    confirmButton = {
                        if (pendingInfo != null) {
                            Button(
                                onClick = { settingsViewModel.downloadAndInstallUpdate(pendingInfo) },
                                colors = ButtonDefaults.buttonColors(containerColor = PrimaryPurple)
                            ) {
                                Text("Coba Lagi", color = TextPrimary, fontWeight = FontWeight.Bold)
                            }
                        } else {
                            TextButton(onClick = { settingsViewModel.dismissUpdateDialog() }) {
                                Text("Tutup", color = CyanAccent)
                            }
                        }
                    },
                    dismissButton = {
                        if (isMandatory) {
                            TextButton(onClick = { (context as? Activity)?.finishAffinity() }) {
                                Text("Keluar Aplikasi", color = TextSecondary)
                            }
                        } else if (pendingInfo != null) {
                            TextButton(onClick = { settingsViewModel.dismissUpdateDialog() }) {
                                Text("Tutup", color = TextSecondary)
                            }
                        }
                    }
                )
            }
            else -> Unit
        }
    }

    if (isMandatoryUpdateLocked) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(DarkBackground)
        )
    } else {
    Scaffold(
        containerColor = DarkBackground,
        bottomBar = {
            if (showBottomBar) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(DarkBackground)
                ) {
                    if (showMiniPlayer) {
                        MiniPlayer(
                            currentSong = currentSong,
                            isPlaying = isPlaying,
                            currentPositionMsFlow = musicViewModel.currentPositionMs,
                            durationMsFlow = musicViewModel.durationMs,
                            onPlayPauseClick = { if (!hasGlobalOverlay) musicViewModel.togglePlayPause() },
                            onNextClick = { musicViewModel.next() },
                            onExpandClick = { navController.navigate(Screen.NowPlaying.route) }
                        )
                    }
                    BottomNavBar(
                        currentRoute = currentRoute,
                        onNavigate = { route ->
                            navController.navigate(route) {
                                popUpTo(Screen.Home.route) {
                                    saveState = true
                                }
                                launchSingleTop = true
                                restoreState = true
                            }
                        }
                    )
                }
            }
        }
    ) { paddingValues ->
        val density = LocalDensity.current
        var containerRootPos by remember { mutableStateOf(IntOffset.Zero) }
        val activeOnlineYouTube = currentSong != null &&
            !currentSong!!.isDownloaded &&
            !currentSong!!.id.startsWith("local_")
        val showVideoOverlay = currentRoute == Screen.NowPlaying.route &&
            activeOnlineYouTube &&
            !isAudioOnlyMode &&
            videoOverlayBounds != null &&
            songToDownload == null &&
            songForPlaylist == null &&
            !hasUpdateDialog

        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .onGloballyPositioned { coords ->
                    val pos = coords.positionInRoot()
                    containerRootPos = IntOffset(pos.x.toInt(), pos.y.toInt())
                }
        ) {
            val playerBoxModifier = if (showVideoOverlay) {
                val bounds = videoOverlayBounds!!
                val widthDp = with(density) { bounds.widthPx.toDp() }
                val heightDp = with(density) { bounds.heightPx.toDp() }
                Modifier
                    .offset {
                        IntOffset(
                            bounds.xPx - containerRootPos.x,
                            bounds.yPx - containerRootPos.y
                        )
                    }
                    .size(width = widthDp, height = heightDp)
                    .zIndex(2f)
                    .clip(RoundedCornerShape(24.dp))
                    .alpha(1f)
            } else {
                Modifier
                    .size(1.dp)
                    .zIndex(-1f)
                    .clipToBounds()
                    .alpha(0.001f)
            }

            // Global persistent YouTube player attached to Activity window;
            // suppress accessibility, focus & touch whenever hidden or when a screen reader is active.
            val screenReaderEnabled = LocalScreenReaderEnabled.current
            Box(modifier = playerBoxModifier) {
                AndroidView(
                    modifier = Modifier
                        .fillMaxSize()
                        .clipToBounds(),
                    factory = { ctx ->
                        musicViewModel.playbackManager.getOrCreatePlayerView(ctx).apply {
                            clipToOutline = true
                            clipChildren = true
                            val block = screenReaderEnabled || !showVideoOverlay
                            importantForAccessibility = if (block) {
                                View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                            } else {
                                View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
                            }
                            descendantFocusability = if (showVideoOverlay) {
                                ViewGroup.FOCUS_AFTER_DESCENDANTS
                            } else {
                                ViewGroup.FOCUS_BLOCK_DESCENDANTS
                            }
                            isFocusable = showVideoOverlay
                            isFocusableInTouchMode = showVideoOverlay
                            isClickable = showVideoOverlay
                            isLongClickable = showVideoOverlay
                        }
                    },
                    update = { view ->
                        if (!view.clipToOutline) {
                            view.clipToOutline = true
                        }
                        if (!view.clipChildren) {
                            view.clipChildren = true
                        }
                        val targetA11y = if (screenReaderEnabled || !showVideoOverlay) {
                            View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                        } else {
                            View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
                        }
                        if (view.importantForAccessibility != targetA11y) {
                            view.importantForAccessibility = targetA11y
                        }
                        val targetFocus = if (showVideoOverlay) {
                            ViewGroup.FOCUS_AFTER_DESCENDANTS
                        } else {
                            ViewGroup.FOCUS_BLOCK_DESCENDANTS
                        }
                        if (view.descendantFocusability != targetFocus) {
                            view.descendantFocusability = targetFocus
                        }
                        if (view.isFocusable != showVideoOverlay) {
                            view.isFocusable = showVideoOverlay
                            view.isFocusableInTouchMode = showVideoOverlay
                        }
                        if (view.isClickable != showVideoOverlay) {
                            view.isClickable = showVideoOverlay
                            view.isLongClickable = showVideoOverlay
                        }
                    }
                )
            }

            NavHost(
                navController = navController,
                startDestination = Screen.Splash.route,
                modifier = Modifier.fillMaxSize()
            ) {
            composable(Screen.Splash.route) {
                SplashScreen(
                    onSplashFinished = {
                        navController.navigate(Screen.Home.route) {
                            popUpTo(Screen.Splash.route) { inclusive = true }
                        }
                    }
                )
            }

            composable(Screen.Home.route) {
                HomeScreen(
                    viewModel = musicViewModel,
                    onNavigate = { route -> navController.navigate(route) }
                )
            }

            composable(Screen.Search.route) {
                SearchScreen(
                    viewModel = musicViewModel,
                    onNavigate = { route -> navController.navigate(route) }
                )
            }

            composable(Screen.LocalMusic.route) {
                LocalMusicScreen(
                    viewModel = musicViewModel,
                    onNavigate = { route -> navController.navigate(route) }
                )
            }

            composable(Screen.Playlists.route) {
                PlaylistScreen(
                    viewModel = musicViewModel,
                    onNavigate = { route -> navController.navigate(route) }
                )
            }

            composable(
                route = Screen.PlaylistDetail.route,
                arguments = listOf(
                    navArgument("playlistId") { type = NavType.LongType },
                    navArgument("playlistName") { type = NavType.StringType }
                )
            ) { backStackEntry ->
                val playlistId = backStackEntry.arguments?.getLong("playlistId") ?: 0L
                val playlistName = backStackEntry.arguments?.getString("playlistName") ?: "Playlist"
                PlaylistDetailScreen(
                    playlistId = playlistId,
                    playlistName = playlistName,
                    viewModel = musicViewModel,
                    onBack = { navController.popBackStack() },
                    onNavigate = { route -> navController.navigate(route) }
                )
            }

            composable(Screen.Downloads.route) {
                DownloadsScreen(
                    viewModel = downloadViewModel,
                    onNavigate = { route -> navController.navigate(route) }
                )
            }

            composable(Screen.DownloadManager.route) {
                DownloadManagerScreen(
                    viewModel = downloadViewModel,
                    onBack = { navController.popBackStack() }
                )
            }

            composable(Screen.History.route) {
                HistoryScreen(
                    viewModel = musicViewModel,
                    onBack = { navController.popBackStack() },
                    onNavigate = { route -> navController.navigate(route) }
                )
            }

            composable(Screen.Channel.route) {
                ChannelScreen(
                    viewModel = musicViewModel,
                    onBack = { navController.popBackStack() },
                    onNavigate = { route -> navController.navigate(route) }
                )
            }

            composable(Screen.Settings.route) {
                SettingsScreen(
                    viewModel = settingsViewModel,
                    onOpenYouTubeLogin = {
                        navController.navigate(Screen.YouTubeLogin.route)
                    }
                )
            }

            composable(Screen.YouTubeLogin.route) {
                YouTubeLoginScreen(
                    authManager = settingsViewModel.youtubeAuthManager,
                    accountService = settingsViewModel.youtubeAccountService,
                    onLoginSuccess = {
                        musicViewModel.loadRecommendations(forceNextSeed = false)
                        musicViewModel.loadYouTubePlaylists(forceRefresh = true)
                        navController.popBackStack()
                    },
                    onBack = { navController.popBackStack() }
                )
            }

            composable(
                route = Screen.YouTubePlaylistDetail.route,
                arguments = listOf(
                    navArgument("playlistId") { type = NavType.StringType },
                    navArgument("playlistName") { type = NavType.StringType }
                )
            ) { backStackEntry ->
                val playlistId = backStackEntry.arguments?.getString("playlistId").orEmpty()
                val playlistName = backStackEntry.arguments?.getString("playlistName") ?: "Playlist YouTube"
                YouTubePlaylistDetailScreen(
                    playlistId = playlistId,
                    initialPlaylistName = playlistName,
                    viewModel = musicViewModel,
                    onBack = { navController.popBackStack() },
                    onNavigate = { route -> navController.navigate(route) }
                )
            }

            composable(Screen.NowPlaying.route) {
                NowPlayingScreen(
                    viewModel = musicViewModel,
                    onCollapse = { navController.popBackStack() },
                    isExternalOverlayOpen = hasGlobalOverlay,
                    onOpenChannel = { song ->
                        musicViewModel.openChannel(song)
                        navController.navigate(Screen.Channel.route)
                    }
                )
            }
        }
    }
}
    }
}
