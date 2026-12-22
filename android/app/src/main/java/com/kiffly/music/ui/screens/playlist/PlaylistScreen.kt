package com.kiffly.music.ui.screens.playlist

import android.widget.Toast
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.WatchLater
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.kiffly.music.data.local.dao.PlaylistWithCount
import com.kiffly.music.data.model.YouTubePlaylist
import com.kiffly.music.data.remote.YouTubeAuthUtils
import com.kiffly.music.ui.navigation.Screen
import com.kiffly.music.ui.theme.CyanAccent
import com.kiffly.music.ui.theme.DarkBackground
import com.kiffly.music.ui.theme.DarkSurfaceCard
import com.kiffly.music.ui.theme.DarkSurfaceElevated
import com.kiffly.music.ui.theme.ErrorRed
import com.kiffly.music.ui.theme.PrimaryPurple
import com.kiffly.music.ui.theme.SuccessGreen
import com.kiffly.music.ui.theme.TextMuted
import com.kiffly.music.ui.theme.TextPrimary
import com.kiffly.music.ui.theme.TextSecondary
import com.kiffly.music.ui.util.LocalScreenReaderEnabled
import com.kiffly.music.ui.util.talkBackDescription
import com.kiffly.music.ui.util.talkBackHeading
import com.kiffly.music.ui.util.talkBackRole
import com.kiffly.music.ui.util.talkBackSemantics
import com.kiffly.music.ui.viewmodel.MusicViewModel

@Composable
fun PlaylistScreen(
    viewModel: MusicViewModel,
    onNavigate: (String) -> Unit
) {
    val playlists by viewModel.playlistsWithCount.collectAsState()
    val youtubeAuthState by viewModel.youtubeAuthState.collectAsState()
    val youtubePlaylists by viewModel.youtubePlaylists.collectAsState()
    val isLoadingYt by viewModel.isLoadingYouTubePlaylists.collectAsState()
    val ytError by viewModel.youtubePlaylistsError.collectAsState()
    val selectedTab by viewModel.playlistSelectedTab.collectAsState()

    val context = LocalContext.current
    val screenReaderEnabled = LocalScreenReaderEnabled.current

    var showCreateLocalDialog by remember { mutableStateOf(false) }
    var newPlaylistName by remember { mutableStateOf("") }
    var playlistToDelete by remember { mutableStateOf<PlaylistWithCount?>(null) }

    var showCreateYtDialog by remember { mutableStateOf(false) }
    var ytPlaylistToEdit by remember { mutableStateOf<YouTubePlaylist?>(null) }
    var ytPlaylistToDelete by remember { mutableStateOf<YouTubePlaylist?>(null) }

    LaunchedEffect(selectedTab, youtubeAuthState.isLoggedIn) {
        if (selectedTab == 1 && youtubeAuthState.isLoggedIn && youtubePlaylists.isEmpty()) {
            viewModel.loadYouTubePlaylists()
        }
    }

    // Create Local Playlist Dialog
    if (showCreateLocalDialog) {
        AlertDialog(
            onDismissRequest = { showCreateLocalDialog = false },
            title = { Text("Buat Playlist Lokal", color = TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = newPlaylistName,
                    onValueChange = { newPlaylistName = it },
                    placeholder = { Text("contoh: Lagu Favoritku", color = TextMuted) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                        focusedBorderColor = PrimaryPurple,
                        unfocusedBorderColor = TextMuted
                    )
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val trimmed = newPlaylistName.trim()
                        if (trimmed.isNotBlank()) {
                            viewModel.createPlaylist(trimmed)
                            Toast.makeText(context, "Playlist \"$trimmed\" dibuat", Toast.LENGTH_SHORT).show()
                            newPlaylistName = ""
                            showCreateLocalDialog = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = PrimaryPurple)
                ) {
                    Text("Buat")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreateLocalDialog = false }) {
                    Text("Batal", color = TextSecondary)
                }
            },
            containerColor = DarkSurfaceElevated
        )
    }

    // Delete Local Playlist Dialog
    if (playlistToDelete != null) {
        val target = playlistToDelete!!
        AlertDialog(
            onDismissRequest = { playlistToDelete = null },
            title = { Text("Hapus Playlist?", color = TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    text = "Playlist \"${target.name}\" beserta daftar lagunya di playlist ini akan dihapus.",
                    color = TextSecondary,
                    fontSize = 14.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deletePlaylist(target)
                        Toast.makeText(context, "Playlist \"${target.name}\" dihapus", Toast.LENGTH_SHORT).show()
                        playlistToDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ErrorRed)
                ) {
                    Text("Hapus", color = Color.White)
                }
            },
            dismissButton = {
                TextButton(onClick = { playlistToDelete = null }) {
                    Text("Batal", color = TextSecondary)
                }
            },
            containerColor = DarkSurfaceElevated
        )
    }

    // Create YouTube Playlist Dialog
    if (showCreateYtDialog) {
        YouTubePlaylistEditDialog(
            dialogTitle = "Buat Playlist YouTube",
            initialName = "",
            initialPrivacy = "PRIVATE",
            confirmText = "Buat di YouTube",
            onDismiss = { showCreateYtDialog = false },
            onConfirm = { name, privacy ->
                showCreateYtDialog = false
                viewModel.createYouTubePlaylist(name, privacy) { _, msg ->
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                }
            }
        )
    }

    // Edit YouTube Playlist Dialog
    if (ytPlaylistToEdit != null) {
        val target = ytPlaylistToEdit!!
        YouTubePlaylistEditDialog(
            dialogTitle = "Edit Playlist YouTube",
            initialName = target.title,
            initialPrivacy = target.privacyStatus,
            confirmText = "Simpan",
            onDismiss = { ytPlaylistToEdit = null },
            onConfirm = { newName, newPrivacy ->
                ytPlaylistToEdit = null
                viewModel.renameYouTubePlaylist(target.id, newName, newPrivacy) { _, msg ->
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                }
            }
        )
    }

    // Delete YouTube Playlist Dialog
    if (ytPlaylistToDelete != null) {
        val target = ytPlaylistToDelete!!
        AlertDialog(
            onDismissRequest = { ytPlaylistToDelete = null },
            containerColor = DarkSurfaceElevated,
            title = { Text("Hapus Playlist YouTube?", color = TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    text = "Playlist \"${target.title}\" akan dihapus permanen dari akun YouTube Anda.",
                    color = TextSecondary,
                    fontSize = 14.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        ytPlaylistToDelete = null
                        viewModel.deleteYouTubePlaylist(target.id, target.title) { _, msg ->
                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ErrorRed)
                ) {
                    Text("Hapus", color = Color.White)
                }
            },
            dismissButton = {
                TextButton(onClick = { ytPlaylistToDelete = null }) {
                    Text("Batal", color = TextSecondary)
                }
            }
        )
    }

    val showFab = selectedTab == 0 || youtubeAuthState.isLoggedIn

    Scaffold(
        floatingActionButton = {
            if (showFab) {
                FloatingActionButton(
                    onClick = {
                        if (selectedTab == 0) {
                            showCreateLocalDialog = true
                        } else {
                            showCreateYtDialog = true
                        }
                    },
                    containerColor = PrimaryPurple,
                    contentColor = Color.White
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = talkBackDescription(
                            screenReaderEnabled,
                            if (selectedTab == 0) "Buat Playlist Lokal Baru" else "Buat Playlist YouTube Baru"
                        )
                    )
                }
            }
        },
        containerColor = DarkBackground
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp)
        ) {
            Spacer(modifier = Modifier.height(16.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "KOLEKSI SAYA",
                        fontSize = 11.sp,
                        color = CyanAccent,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Playlist Saya",
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        modifier = Modifier.talkBackHeading(screenReaderEnabled)
                    )
                }

                if (selectedTab == 1 && youtubeAuthState.isLoggedIn) {
                    IconButton(
                        onClick = { viewModel.loadYouTubePlaylists(forceRefresh = true) },
                        modifier = Modifier.talkBackSemantics(screenReaderEnabled) {
                            contentDescription = "Segarkan playlist YouTube"
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = null,
                            tint = CyanAccent
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Segmented Tabs: Lokal vs YouTube
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(DarkSurfaceElevated)
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                PlaylistTabChip(
                    label = "Lokal (${playlists.size})",
                    selected = selectedTab == 0,
                    onClick = { viewModel.setPlaylistSelectedTab(0) },
                    modifier = Modifier.weight(1f)
                )
                PlaylistTabChip(
                    label = if (youtubeAuthState.isLoggedIn) {
                        "YouTube (${youtubePlaylists.size})"
                    } else {
                        "YouTube"
                    },
                    selected = selectedTab == 1,
                    onClick = { viewModel.setPlaylistSelectedTab(1) },
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            if (selectedTab == 0) {
                // Local Room Playlists
                if (playlists.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.padding(horizontal = 24.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.QueueMusic,
                                contentDescription = null,
                                tint = TextMuted.copy(alpha = 0.5f),
                                modifier = Modifier.size(64.dp)
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = "Belum ada playlist lokal",
                                color = TextPrimary,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Tekan tombol + di kanan bawah atau pilih \"Tambahkan ke Playlist\" pada opsi lagu (⋮).",
                                color = TextMuted,
                                fontSize = 13.sp,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 90.dp)
                    ) {
                        items(playlists, key = { it.id }) { playlist ->
                            PlaylistItemRow(
                                playlist = playlist,
                                onClick = {
                                    onNavigate(Screen.PlaylistDetail.createRoute(playlist.id, playlist.name))
                                },
                                onDelete = {
                                    playlistToDelete = playlist
                                }
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                        }
                    }
                }
            } else {
                // YouTube Account Playlists
                when {
                    !youtubeAuthState.isLoggedIn -> {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.padding(horizontal = 24.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.AccountCircle,
                                    contentDescription = null,
                                    tint = CyanAccent,
                                    modifier = Modifier.size(64.dp)
                                )
                                Spacer(modifier = Modifier.height(12.dp))
                                Text(
                                    text = "Hubungkan Akun YouTube",
                                    color = TextPrimary,
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.Bold,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = "Masuk untuk melihat, membuat, mengedit, dan menghapus playlist yang tersimpan di akun YouTube Anda.",
                                    color = TextSecondary,
                                    fontSize = 13.sp,
                                    textAlign = TextAlign.Center,
                                    lineHeight = 18.sp
                                )
                                Spacer(modifier = Modifier.height(18.dp))
                                Button(
                                    onClick = { onNavigate(Screen.YouTubeLogin.route) },
                                    colors = ButtonDefaults.buttonColors(containerColor = PrimaryPurple),
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.Login,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Masuk ke Akun YouTube", color = Color.White, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                    isLoadingYt -> {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                CircularProgressIndicator(color = PrimaryPurple)
                                Spacer(modifier = Modifier.height(12.dp))
                                Text("Memuat playlist YouTube...", color = TextSecondary, fontSize = 13.sp)
                            }
                        }
                    }
                    ytError != null && youtubePlaylists.isEmpty() -> {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.padding(horizontal = 24.dp)
                            ) {
                                Text(
                                    text = ytError ?: "Gagal memuat playlist YouTube",
                                    color = TextSecondary,
                                    fontSize = 14.sp,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(modifier = Modifier.height(14.dp))
                                Button(
                                    onClick = { viewModel.loadYouTubePlaylists(forceRefresh = true) },
                                    colors = ButtonDefaults.buttonColors(containerColor = PrimaryPurple)
                                ) {
                                    Text("Coba Lagi", color = Color.White)
                                }
                            }
                        }
                    }
                    youtubePlaylists.isEmpty() -> {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.padding(horizontal = 24.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.QueueMusic,
                                    contentDescription = null,
                                    tint = TextMuted.copy(alpha = 0.5f),
                                    modifier = Modifier.size(64.dp)
                                )
                                Spacer(modifier = Modifier.height(12.dp))
                                Text(
                                    text = "Belum ada playlist di akun YouTube",
                                    color = TextPrimary,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = "Tekan tombol + di kanan bawah untuk membuat playlist YouTube baru.",
                                    color = TextMuted,
                                    fontSize = 13.sp,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                    else -> {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(bottom = 90.dp)
                        ) {
                            item {
                                Text(
                                    text = "Terhubung sebagai ${youtubeAuthState.accountName.ifBlank { "Akun YouTube" }}",
                                    color = SuccessGreen,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.padding(bottom = 10.dp)
                                )
                            }
                            items(youtubePlaylists, key = { it.id }) { pl ->
                                YouTubePlaylistRow(
                                    playlist = pl,
                                    onClick = {
                                        onNavigate(Screen.YouTubePlaylistDetail.createRoute(pl.id, pl.title))
                                    },
                                    onEdit = { ytPlaylistToEdit = pl },
                                    onDelete = { ytPlaylistToDelete = pl }
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlaylistTabChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val screenReaderEnabled = LocalScreenReaderEnabled.current
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(9.dp))
            .background(if (selected) PrimaryPurple else Color.Transparent)
            .clickable(role = talkBackRole(screenReaderEnabled, Role.Tab)) { onClick() }
            .talkBackSemantics(screenReaderEnabled) {
                role = Role.Tab
                contentDescription = if (selected) "$label, dipilih" else label
            }
            .padding(vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (selected) Color.White else TextSecondary,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun YouTubePlaylistRow(
    playlist: YouTubePlaylist,
    onClick: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val screenReaderEnabled = LocalScreenReaderEnabled.current
    val privacyLabel = YouTubeAuthUtils.privacyStatusLabel(playlist.privacyStatus)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(DarkSurfaceElevated)
            .clickable(role = talkBackRole(screenReaderEnabled)) { onClick() }
            .talkBackSemantics(screenReaderEnabled, mergeDescendants = true) {
                contentDescription = buildString {
                    append(playlist.title)
                    if (playlist.videoCountText.isNotBlank()) append(", ${playlist.videoCountText}")
                    append(", $privacyLabel")
                }
            }
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(52.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(
                    if (playlist.isSystemPlaylist) CyanAccent.copy(alpha = 0.16f)
                    else PrimaryPurple.copy(alpha = 0.2f)
                ),
            contentAlignment = Alignment.Center
        ) {
            when {
                playlist.thumbnailUrl.isNotBlank() -> {
                    AsyncImage(
                        model = playlist.thumbnailUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(52.dp)
                    )
                }
                playlist.id == "WL" -> {
                    Icon(
                        imageVector = Icons.Default.WatchLater,
                        contentDescription = null,
                        tint = CyanAccent,
                        modifier = Modifier.size(26.dp)
                    )
                }
                playlist.id == "LL" -> {
                    Icon(
                        imageVector = Icons.Default.Favorite,
                        contentDescription = null,
                        tint = CyanAccent,
                        modifier = Modifier.size(26.dp)
                    )
                }
                else -> {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.QueueMusic,
                        contentDescription = null,
                        tint = PrimaryPurple,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = playlist.title,
                color = TextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            val subText = buildString {
                if (playlist.videoCountText.isNotBlank()) {
                    append(playlist.videoCountText)
                } else {
                    append("Playlist YouTube")
                }
                if (!playlist.isSystemPlaylist) {
                    append(" • $privacyLabel")
                }
            }
            Text(
                text = subText,
                color = CyanAccent,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (!playlist.isSystemPlaylist && playlist.isEditable) {
            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier.talkBackSemantics(screenReaderEnabled) {
                        contentDescription = "Opsi playlist ${playlist.title}"
                    }
                ) {
                    Icon(
                        imageVector = Icons.Default.MoreVert,
                        contentDescription = null,
                        tint = TextMuted
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                    modifier = Modifier.background(DarkSurfaceCard)
                ) {
                    DropdownMenuItem(
                        text = { Text("Edit Nama & Privasi", color = TextPrimary) },
                        leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null, tint = PrimaryPurple) },
                        onClick = {
                            menuExpanded = false
                            onEdit()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Hapus Playlist", color = ErrorRed) },
                        leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null, tint = ErrorRed) },
                        onClick = {
                            menuExpanded = false
                            onDelete()
                        }
                    )
                }
            }
        }
    }
}

@Composable
fun PlaylistItemRow(
    playlist: PlaylistWithCount,
    onClick: () -> Unit,
    onDelete: () -> Unit
) {
    val screenReaderEnabled = LocalScreenReaderEnabled.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(DarkSurfaceElevated)
            .clickable(role = talkBackRole(screenReaderEnabled)) { onClick() }
            .talkBackSemantics(screenReaderEnabled, mergeDescendants = true) {
                contentDescription = "${playlist.name}, ${playlist.songCount} lagu"
            }
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(PrimaryPurple.copy(alpha = 0.2f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.QueueMusic,
                contentDescription = null,
                tint = PrimaryPurple,
                modifier = Modifier.size(26.dp)
            )
        }

        Spacer(modifier = Modifier.width(14.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = playlist.name,
                color = TextPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = "${playlist.songCount} lagu • Ketuk untuk membuka",
                color = CyanAccent,
                fontSize = 12.sp
            )
        }

        IconButton(onClick = onDelete) {
            Icon(
                imageVector = Icons.Default.Delete,
                contentDescription = "Hapus playlist ${playlist.name}",
                tint = TextMuted,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}
