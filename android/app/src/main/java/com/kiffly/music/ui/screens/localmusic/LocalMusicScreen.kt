package com.kiffly.music.ui.screens.localmusic

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SdCard
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import com.kiffly.music.data.local.FolderCategory
import com.kiffly.music.data.local.LocalFolder
import com.kiffly.music.data.model.Song
import com.kiffly.music.ui.components.AddToPlaylistDialog
import com.kiffly.music.ui.navigation.Screen
import com.kiffly.music.ui.theme.CyanAccent
import com.kiffly.music.ui.theme.DarkBackground
import com.kiffly.music.ui.theme.DarkSurfaceElevated
import com.kiffly.music.ui.theme.PrimaryPurple
import com.kiffly.music.ui.theme.TextMuted
import com.kiffly.music.ui.theme.TextPrimary
import com.kiffly.music.ui.theme.TextSecondary
import com.kiffly.music.ui.util.LocalScreenReaderEnabled
import com.kiffly.music.ui.util.talkBackHeading
import com.kiffly.music.ui.util.talkBackRole
import com.kiffly.music.ui.util.talkBackSemantics
import com.kiffly.music.ui.viewmodel.MusicViewModel

@Composable
fun LocalMusicScreen(
    viewModel: MusicViewModel,
    onNavigate: (String) -> Unit
) {
    val context = LocalContext.current
    val screenReaderEnabled = LocalScreenReaderEnabled.current
    val folders by viewModel.localFolders.collectAsState()
    val selectedCategory by viewModel.selectedCategory.collectAsState()
    val selectedFolder by viewModel.selectedFolder.collectAsState()
    val isLoading by viewModel.isLoadingLocalMusic.collectAsState()
    val currentSong by viewModel.currentSong.collectAsState()
    val isPlaying by viewModel.isPlaying.collectAsState()
    val playlists by viewModel.playlists.collectAsState()

    var folderForPlaylist by remember { mutableStateOf<LocalFolder?>(null) }
    var songForPlaylistInTab by remember { mutableStateOf<Song?>(null) }
    var showFolderPickerDialog by remember { mutableStateOf(false) }

    val permissionToRequest = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }

    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, permissionToRequest) == PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasPermission = granted
        if (granted) {
            viewModel.loadLocalMusic(context)
        }
    }

    LaunchedEffect(hasPermission) {
        if (hasPermission) {
            viewModel.loadLocalMusic(context)
        }
    }

    // Group all folders by category
    val foldersByCategory = remember(folders) {
        folders.groupBy { it.category }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DarkBackground)
            .padding(horizontal = 16.dp)
    ) {
        Spacer(modifier = Modifier.height(16.dp))

        // Navigation Header based on Level (Category Overview vs Category Folders vs Folder Songs)
        if (selectedFolder != null) {
            // Level 3: Songs in selected folder
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = { viewModel.selectLocalFolder(null) },
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(DarkSurfaceElevated)
                        .talkBackSemantics(screenReaderEnabled) {
                            contentDescription = "Kembali ke daftar folder ${selectedCategory?.title ?: ""}"
                        }
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = null,
                        tint = TextPrimary
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = selectedFolder!!.name,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.talkBackHeading(screenReaderEnabled)
                    )
                    Text(
                        text = "${selectedFolder!!.songs.size} file audio • ${selectedCategory?.title ?: "Lokal"}",
                        fontSize = 12.sp,
                        color = CyanAccent
                    )
                }
            }
        } else if (selectedCategory != null) {
            // Level 2: Folders in selected category
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = { viewModel.selectCategory(null) },
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(DarkSurfaceElevated)
                        .talkBackSemantics(screenReaderEnabled) {
                            contentDescription = "Kembali ke pilihan kategori folder"
                        }
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = null,
                        tint = TextPrimary
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = selectedCategory!!.title,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        modifier = Modifier.talkBackHeading(screenReaderEnabled)
                    )
                    val catFolders = foldersByCategory[selectedCategory] ?: emptyList()
                    Text(
                        text = "${catFolders.size} folder • ${catFolders.sumOf { it.songs.size }} file audio",
                        fontSize = 12.sp,
                        color = CyanAccent
                    )
                }
            }
        } else {
            // Level 1: Category Overview
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "PENYIMPANAN PERANGKAT",
                        fontSize = 11.sp,
                        color = CyanAccent,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Kategori Musik Lokal",
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        modifier = Modifier.talkBackHeading(screenReaderEnabled)
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (hasPermission && folders.isNotEmpty()) {
                        IconButton(
                            onClick = { showFolderPickerDialog = true },
                            modifier = Modifier
                                .size(42.dp)
                                .clip(CircleShape)
                                .background(DarkSurfaceElevated)
                                .talkBackSemantics(screenReaderEnabled) {
                                    contentDescription = "Tambah folder ke playlist"
                                }
                        ) {
                            Icon(
                                imageVector = Icons.Default.PlaylistAdd,
                                contentDescription = null,
                                tint = CyanAccent
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                    }

                    IconButton(
                        onClick = {
                            if (hasPermission) {
                                viewModel.loadLocalMusic(context, forceRefresh = true)
                            } else {
                                permissionLauncher.launch(permissionToRequest)
                            }
                        },
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(DarkSurfaceElevated)
                            .talkBackSemantics(screenReaderEnabled) {
                                contentDescription = "Pindai ulang folder lokal"
                            }
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = null,
                            tint = PrimaryPurple
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Main Body Content
        if (!hasPermission) {
            // Permission Card
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(DarkSurfaceElevated)
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Default.Storage,
                        contentDescription = null,
                        tint = CyanAccent,
                        modifier = Modifier.size(56.dp)
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = "Izin Akses Audio Diperlukan",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        modifier = Modifier.talkBackHeading(screenReaderEnabled)
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Aksesibel Music Player memerlukan izin membaca audio untuk mengelompokkan folder dan memutar file musik di perangkat maupun kartu memori Anda.",
                        fontSize = 13.sp,
                        color = TextSecondary,
                        modifier = Modifier.padding(horizontal = 8.dp)
                    )
                    Spacer(modifier = Modifier.height(20.dp))
                    Button(
                        onClick = { permissionLauncher.launch(permissionToRequest) },
                        colors = ButtonDefaults.buttonColors(containerColor = PrimaryPurple),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.talkBackSemantics(screenReaderEnabled) {
                            role = Role.Button
                            contentDescription = "Berikan izin membaca audio perangkat"
                        }
                    ) {
                        Text("Izinkan Akses Audio", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
            }
        } else if (isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = PrimaryPurple, strokeWidth = 3.dp)
                    Spacer(modifier = Modifier.height(12.dp))
                    Text("Memindai folder musik internal & kartu memori...", color = TextMuted, fontSize = 13.sp)
                }
            }
        } else if (folders.isEmpty()) {
            // Empty State
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Default.Folder,
                        contentDescription = null,
                        tint = TextMuted,
                        modifier = Modifier.size(64.dp)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "Tidak Ada File Audio Ditemukan",
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        fontSize = 16.sp
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Belum ditemukan file audio (MP3, M4A, WAV, FLAC, OGG) di penyimpanan internal maupun kartu memori (SD Card).",
                        color = TextMuted,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 24.dp)
                    )
                }
            }
        } else if (selectedFolder != null) {
            // Level 3: Songs inside Selected Folder
            val folder = selectedFolder!!

            Button(
                onClick = {
                    viewModel.playLocalFolder(folder, startIndex = 0)
                    onNavigate(Screen.NowPlaying.route)
                },
                colors = ButtonDefaults.buttonColors(containerColor = PrimaryPurple),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .talkBackSemantics(screenReaderEnabled) {
                        role = Role.Button
                        contentDescription = "Putar semua (${folder.songs.size} lagu)"
                    }
            ) {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Putar Semua (${folder.songs.size} Lagu)",
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Button(
                onClick = { folderForPlaylist = folder },
                colors = ButtonDefaults.buttonColors(containerColor = DarkSurfaceElevated),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .talkBackSemantics(screenReaderEnabled) {
                        role = Role.Button
                        contentDescription = "Tambah folder ${folder.name} ke playlist"
                    }
            ) {
                Icon(
                    imageVector = Icons.Default.PlaylistAdd,
                    contentDescription = null,
                    tint = CyanAccent,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Tambah Folder ke Playlist",
                    color = TextPrimary,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 90.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                itemsIndexed(folder.songs) { index, song ->
                    val isThisSongPlaying = currentSong?.localFilePath == song.localFilePath
                    var songMenuExpanded by remember { mutableStateOf(false) }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (isThisSongPlaying) PrimaryPurple.copy(alpha = 0.2f)
                                else DarkSurfaceElevated
                            )
                            .clickable(role = talkBackRole(screenReaderEnabled)) {
                                viewModel.playLocalFolder(folder, startIndex = index)
                                onNavigate(Screen.NowPlaying.route)
                            }
                            .talkBackSemantics(screenReaderEnabled, mergeDescendants = true) {
                                role = Role.Button
                                contentDescription = "${song.title}, ${song.artist}${if (song.duration != "00:00") ", ${song.duration}" else ""}${if (isThisSongPlaying) ", sedang diputar" else ""}"
                            }
                            .padding(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 4.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (isThisSongPlaying) PrimaryPurple
                                        else DarkBackground
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (isThisSongPlaying && isPlaying) Icons.Default.PlayArrow else Icons.Default.MusicNote,
                                    contentDescription = null,
                                    tint = if (isThisSongPlaying) Color.White else CyanAccent,
                                    modifier = Modifier.size(20.dp)
                                )
                            }

                            Spacer(modifier = Modifier.width(12.dp))

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = song.title,
                                    fontSize = 14.sp,
                                    fontWeight = if (isThisSongPlaying) FontWeight.Bold else FontWeight.SemiBold,
                                    color = if (isThisSongPlaying) CyanAccent else TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = "${song.artist} • ${song.duration}",
                                    fontSize = 12.sp,
                                    color = TextMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            Box {
                                IconButton(
                                    onClick = { songMenuExpanded = true },
                                    modifier = Modifier.talkBackSemantics(screenReaderEnabled) {
                                        contentDescription = "Opsi"
                                    }
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.MoreVert,
                                        contentDescription = null,
                                        tint = TextSecondary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }

                                DropdownMenu(
                                    expanded = songMenuExpanded,
                                    onDismissRequest = { songMenuExpanded = false },
                                    modifier = Modifier.background(DarkSurfaceElevated)
                                ) {
                                    DropdownMenuItem(
                                        leadingIcon = {
                                            Icon(Icons.Default.PlayArrow, contentDescription = null, tint = PrimaryPurple, modifier = Modifier.size(20.dp))
                                        },
                                        text = { Text("Putar Sekarang", color = TextPrimary) },
                                        onClick = {
                                            songMenuExpanded = false
                                            viewModel.playLocalFolder(folder, startIndex = index)
                                            onNavigate(Screen.NowPlaying.route)
                                        }
                                    )
                                    DropdownMenuItem(
                                        leadingIcon = {
                                            Icon(Icons.AutoMirrored.Filled.QueueMusic, contentDescription = null, tint = CyanAccent, modifier = Modifier.size(20.dp))
                                        },
                                        text = { Text("Tambahkan ke Antrian", color = TextPrimary) },
                                        onClick = {
                                            songMenuExpanded = false
                                            viewModel.playbackManager.queueManager.addToNext(song)
                                        }
                                    )
                                    DropdownMenuItem(
                                        leadingIcon = {
                                            Icon(Icons.Default.PlaylistAdd, contentDescription = null, tint = PrimaryPurple, modifier = Modifier.size(20.dp))
                                        },
                                        text = { Text("Tambahkan ke Playlist", color = TextPrimary) },
                                        onClick = {
                                            songMenuExpanded = false
                                            songForPlaylistInTab = song
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        } else if (selectedCategory != null) {
            // Level 2: Folders belonging strictly to Selected Category
            val categoryFolders = foldersByCategory[selectedCategory] ?: emptyList()

            Text(
                text = "FOLDER DALAM ${selectedCategory!!.title.uppercase()}",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = TextMuted,
                letterSpacing = 1.sp,
                modifier = Modifier.padding(bottom = 8.dp)
            )

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 90.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(categoryFolders) { folder ->
                    FolderCardItem(
                        folder = folder,
                        onClick = { viewModel.selectLocalFolder(folder) },
                        onAddToPlaylistClick = { folderForPlaylist = folder }
                    )
                }
            }
        } else {
            // Level 1: Category Cards (Categorized according to content, NOT all folders displayed)
            Text(
                text = "PILIH KATEGORI KONTEN",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = TextMuted,
                letterSpacing = 1.sp,
                modifier = Modifier.padding(bottom = 12.dp)
            )

            val availableCategories = FolderCategory.values().filter { cat ->
                foldersByCategory[cat]?.isNotEmpty() == true
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 90.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(availableCategories) { category ->
                    val catFolders = foldersByCategory[category] ?: emptyList()
                    val totalMp3 = catFolders.sumOf { it.songs.size }
                    val catIcon: ImageVector = when (category) {
                        FolderCategory.SD_CARD -> Icons.Default.SdCard
                        FolderCategory.MUSIC -> Icons.Default.MusicNote
                        FolderCategory.DOWNLOADS -> Icons.Default.Download
                        FolderCategory.RECORDINGS -> Icons.Default.Mic
                        FolderCategory.OTHER -> Icons.Default.Folder
                    }

                    CategoryCardItem(
                        title = category.title,
                        description = category.description,
                        folderCount = catFolders.size,
                        songCount = totalMp3,
                        icon = catIcon,
                        onClick = { viewModel.selectCategory(category) }
                    )
                }
            }
        }
    }

    // Dialog pemilih folder cepat di dalam Tab Lokal
    if (showFolderPickerDialog) {
        Dialog(onDismissRequest = { showFolderPickerDialog = false }) {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = DarkSurfaceElevated),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp)
                ) {
                    Text(
                        text = "Pilih Folder untuk Playlist",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Ketuk folder untuk memasukkan semua lagunya ke playlist",
                        fontSize = 12.sp,
                        color = TextMuted
                    )
                    Spacer(modifier = Modifier.height(12.dp))

                    LazyColumn(modifier = Modifier.weight(1f, fill = false)) {
                        items(folders) { folder ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable(role = talkBackRole(screenReaderEnabled)) {
                                        showFolderPickerDialog = false
                                        folderForPlaylist = folder
                                    }
                                    .talkBackSemantics(screenReaderEnabled, mergeDescendants = true) {
                                        role = Role.Button
                                        contentDescription = "Folder ${folder.name}, ${folder.songs.size} lagu"
                                    }
                                    .padding(vertical = 10.dp, horizontal = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Folder,
                                    contentDescription = null,
                                    tint = PrimaryPurple,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = folder.name,
                                        color = TextPrimary,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${folder.songs.size} lagu",
                                        color = CyanAccent,
                                        fontSize = 12.sp
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    Row(modifier = Modifier.fillMaxWidth()) {
                        Spacer(modifier = Modifier.weight(1f))
                        TextButton(onClick = { showFolderPickerDialog = false }) {
                            Text("Tutup", color = TextSecondary)
                        }
                    }
                }
            }
        }
    }

    // Dialog Tambah Seluruh Folder ke Playlist di Tab Lokal
    folderForPlaylist?.let { targetFolder ->
        AddToPlaylistDialog(
            playlists = playlists,
            onDismiss = { folderForPlaylist = null },
            onPlaylistSelected = { playlistId ->
                val targetPlaylist = playlists.find { it.id == playlistId }
                viewModel.addFolderToPlaylist(playlistId, targetFolder)
                Toast.makeText(
                    context,
                    "Folder \"${targetFolder.name}\" (${targetFolder.songs.size} lagu) ditambahkan ke playlist ${targetPlaylist?.name ?: ""}".trim(),
                    Toast.LENGTH_SHORT
                ).show()
            },
            onCreateNewPlaylist = { name ->
                viewModel.createPlaylistAndAddFolder(name, targetFolder)
                Toast.makeText(
                    context,
                    "Playlist \"$name\" dibuat dengan ${targetFolder.songs.size} lagu dari \"${targetFolder.name}\"",
                    Toast.LENGTH_SHORT
                ).show()
            },
            dialogTitle = "Tambah Folder ke Playlist",
            subtitle = "${targetFolder.name} • ${targetFolder.songs.size} lagu",
            defaultNewPlaylistName = targetFolder.name,
            autoCloseOnCreate = true
        )
    }

    // Dialog Tambah Lagu Lokal ke Playlist di Tab Lokal
    songForPlaylistInTab?.let { targetSong ->
        AddToPlaylistDialog(
            song = targetSong,
            playlists = playlists,
            onDismiss = { songForPlaylistInTab = null },
            onPlaylistSelected = { playlistId ->
                val targetPlaylist = playlists.find { it.id == playlistId }
                viewModel.addSongToPlaylist(playlistId, targetSong)
                Toast.makeText(
                    context,
                    "\"${targetSong.title}\" ditambahkan ke playlist ${targetPlaylist?.name ?: ""}".trim(),
                    Toast.LENGTH_SHORT
                ).show()
            },
            onCreateNewPlaylist = { name ->
                viewModel.createPlaylistAndAddSong(name, targetSong)
                Toast.makeText(
                    context,
                    "Playlist \"$name\" dibuat & \"${targetSong.title}\" ditambahkan",
                    Toast.LENGTH_SHORT
                ).show()
            },
            autoCloseOnCreate = true
        )
    }
}

@Composable
fun CategoryCardItem(
    title: String,
    description: String,
    folderCount: Int,
    songCount: Int,
    icon: ImageVector,
    onClick: () -> Unit
) {
    val screenReaderEnabled = LocalScreenReaderEnabled.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(DarkSurfaceElevated)
            .clickable(role = talkBackRole(screenReaderEnabled)) { onClick() }
            .talkBackSemantics(screenReaderEnabled, mergeDescendants = true) {
                role = Role.Button
                contentDescription = "$title, $folderCount folder, $songCount lagu"
            }
            .padding(18.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(PrimaryPurple.copy(alpha = 0.2f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = CyanAccent,
                    modifier = Modifier.size(28.dp)
                )
            }

            Spacer(modifier = Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = description,
                    fontSize = 12.sp,
                    color = TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "$folderCount Folder • $songCount Lagu",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = CyanAccent
                )
            }
        }
    }
}

@Composable
fun FolderCardItem(
    folder: LocalFolder,
    onClick: () -> Unit,
    onAddToPlaylistClick: () -> Unit
) {
    val screenReaderEnabled = LocalScreenReaderEnabled.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(DarkSurfaceElevated)
            .padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(role = talkBackRole(screenReaderEnabled)) { onClick() }
                    .talkBackSemantics(screenReaderEnabled, mergeDescendants = true) {
                        role = Role.Button
                        contentDescription = "${folder.name}, ${folder.songs.size} lagu"
                    }
                    .padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(PrimaryPurple.copy(alpha = 0.2f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Folder,
                        contentDescription = null,
                        tint = PrimaryPurple,
                        modifier = Modifier.size(26.dp)
                    )
                }

                Spacer(modifier = Modifier.width(14.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = folder.name,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = folder.path,
                        fontSize = 11.sp,
                        color = TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(CyanAccent.copy(alpha = 0.15f))
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "${folder.songs.size} Lagu",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = CyanAccent
                    )
                }
            }

            IconButton(
                onClick = onAddToPlaylistClick,
                modifier = Modifier.talkBackSemantics(screenReaderEnabled) {
                    contentDescription = "Tambah folder ${folder.name} ke playlist"
                }
            ) {
                Icon(
                    imageVector = Icons.Default.PlaylistAdd,
                    contentDescription = null,
                    tint = CyanAccent,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}
