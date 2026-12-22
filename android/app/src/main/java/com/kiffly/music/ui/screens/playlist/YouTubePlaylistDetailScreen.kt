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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kiffly.music.data.remote.YouTubeAuthUtils
import com.kiffly.music.ui.components.SongItemRow
import com.kiffly.music.ui.navigation.Screen
import com.kiffly.music.ui.theme.CyanAccent
import com.kiffly.music.ui.theme.DarkBackground
import com.kiffly.music.ui.theme.DarkSurfaceCard
import com.kiffly.music.ui.theme.DarkSurfaceElevated
import com.kiffly.music.ui.theme.ErrorRed
import com.kiffly.music.ui.theme.PrimaryPurple
import com.kiffly.music.ui.theme.TextMuted
import com.kiffly.music.ui.theme.TextPrimary
import com.kiffly.music.ui.theme.TextSecondary
import com.kiffly.music.ui.util.LocalScreenReaderEnabled
import com.kiffly.music.ui.util.talkBackDescription
import com.kiffly.music.ui.util.talkBackHeading
import com.kiffly.music.ui.util.talkBackSemantics
import com.kiffly.music.ui.viewmodel.MusicViewModel

@Composable
fun YouTubePlaylistDetailScreen(
    playlistId: String,
    initialPlaylistName: String,
    viewModel: MusicViewModel,
    onBack: () -> Unit,
    onNavigate: (String) -> Unit
) {
    val detailTitle by viewModel.ytDetailTitle.collectAsState()
    val detailAuthor by viewModel.ytDetailAuthor.collectAsState()
    val detailPrivacy by viewModel.ytDetailPrivacy.collectAsState()
    val isEditable by viewModel.ytDetailEditable.collectAsState()
    val items by viewModel.ytDetailItems.collectAsState()
    val isLoading by viewModel.isLoadingYtDetail.collectAsState()
    val isLoadingMore by viewModel.isLoadingMoreYtDetail.collectAsState()
    val hasMore by viewModel.hasMoreYtDetail.collectAsState()
    val error by viewModel.ytDetailError.collectAsState()
    val currentSong by viewModel.currentSong.collectAsState()

    val context = LocalContext.current
    val screenReaderEnabled = LocalScreenReaderEnabled.current
    val listState = rememberLazyListState()

    var menuExpanded by remember { mutableStateOf(false) }
    var showEditDialog by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }

    val isSystemPlaylist = playlistId == "WL" || playlistId == "LL"
    val songs = remember(items) { items.map { it.song } }
    val displayTitle = detailTitle.ifBlank { initialPlaylistName }

    LaunchedEffect(playlistId) {
        viewModel.openYouTubePlaylist(playlistId, initialPlaylistName)
    }

    LaunchedEffect(listState, items.size, hasMore, isLoadingMore) {
        if (items.isNotEmpty() && hasMore && !isLoadingMore) {
            snapshotFlow {
                val layout = listState.layoutInfo
                val lastVisible = layout.visibleItemsInfo.lastOrNull()?.index ?: 0
                lastVisible to layout.totalItemsCount
            }.collect { (lastVisible, total) ->
                if (total > 0 && lastVisible >= total - 3) {
                    viewModel.loadMoreYouTubePlaylistItems()
                }
            }
        }
    }

    if (showEditDialog) {
        YouTubePlaylistEditDialog(
            dialogTitle = "Edit Playlist YouTube",
            initialName = displayTitle,
            initialPrivacy = detailPrivacy,
            confirmText = "Simpan",
            onDismiss = { showEditDialog = false },
            onConfirm = { newName, newPrivacy ->
                showEditDialog = false
                viewModel.renameYouTubePlaylist(playlistId, newName, newPrivacy) { _, msg ->
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                }
            }
        )
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            containerColor = DarkSurfaceElevated,
            title = { Text("Hapus Playlist YouTube?", color = TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    text = "Playlist \"$displayTitle\" akan dihapus permanen dari akun YouTube Anda.",
                    color = TextSecondary,
                    fontSize = 14.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteDialog = false
                        viewModel.deleteYouTubePlaylist(playlistId, displayTitle) { success, msg ->
                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                            if (success) onBack()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ErrorRed)
                ) {
                    Text("Hapus", color = Color.White)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) {
                    Text("Batal", color = TextSecondary)
                }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DarkBackground)
            .padding(horizontal = 16.dp)
    ) {
        Spacer(modifier = Modifier.height(14.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.talkBackSemantics(screenReaderEnabled) {
                    contentDescription = "Kembali ke daftar playlist"
                }
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = talkBackDescription(screenReaderEnabled, "Kembali"),
                    tint = TextPrimary
                )
            }

            Spacer(modifier = Modifier.width(6.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "PLAYLIST YOUTUBE",
                    fontSize = 10.sp,
                    color = CyanAccent,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp
                )
                Text(
                    text = displayTitle,
                    fontSize = 20.sp,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.talkBackHeading(screenReaderEnabled)
                )
                val subtitle = buildString {
                    append("${items.size} video")
                    append(" • ${YouTubeAuthUtils.privacyStatusLabel(detailPrivacy)}")
                    if (detailAuthor.isNotBlank()) append(" • $detailAuthor")
                }
                Text(
                    text = subtitle,
                    fontSize = 12.sp,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            IconButton(
                onClick = { viewModel.refreshCurrentYouTubePlaylist() },
                modifier = Modifier.talkBackSemantics(screenReaderEnabled) {
                    contentDescription = "Segarkan playlist"
                }
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = null,
                    tint = CyanAccent
                )
            }

            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier.talkBackSemantics(screenReaderEnabled) {
                        contentDescription = "Opsi playlist YouTube"
                    }
                ) {
                    Icon(
                        imageVector = Icons.Default.MoreVert,
                        contentDescription = null,
                        tint = TextPrimary
                    )
                }

                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                    modifier = Modifier.background(DarkSurfaceCard)
                ) {
                    if (songs.isNotEmpty()) {
                        DropdownMenuItem(
                            text = { Text("Simpan ke Playlist Lokal", color = TextPrimary) },
                            leadingIcon = { Icon(Icons.Default.SaveAlt, contentDescription = null, tint = CyanAccent) },
                            onClick = {
                                menuExpanded = false
                                viewModel.importYouTubePlaylistToLocal(displayTitle, songs) { _, msg ->
                                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                }
                            }
                        )
                    }
                    if (!isSystemPlaylist && isEditable) {
                        DropdownMenuItem(
                            text = { Text("Edit Nama & Privasi", color = TextPrimary) },
                            leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null, tint = PrimaryPurple) },
                            onClick = {
                                menuExpanded = false
                                showEditDialog = true
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Hapus Playlist YouTube", color = ErrorRed) },
                            leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null, tint = ErrorRed) },
                            onClick = {
                                menuExpanded = false
                                showDeleteDialog = true
                            }
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        if (songs.isNotEmpty()) {
            Button(
                onClick = {
                    viewModel.playQueue(songs, 0)
                    onNavigate(Screen.NowPlaying.route)
                },
                colors = ButtonDefaults.buttonColors(containerColor = PrimaryPurple),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("Putar Semua (${songs.size} Lagu/Video)")
            }
            Spacer(modifier = Modifier.height(12.dp))
        }

        when {
            isLoading -> {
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
            error != null && items.isEmpty() -> {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(24.dp)
                    ) {
                        Text(
                            text = error ?: "Gagal memuat playlist",
                            color = TextSecondary,
                            fontSize = 14.sp,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Button(
                            onClick = { viewModel.refreshCurrentYouTubePlaylist() },
                            colors = ButtonDefaults.buttonColors(containerColor = PrimaryPurple)
                        ) {
                            Text("Coba Lagi", color = Color.White)
                        }
                    }
                }
            }
            items.isEmpty() -> {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Playlist YouTube ini masih kosong.\nTambahkan lagu dari menu opsi lagu (⋮) lalu pilih playlist YouTube Anda.",
                        color = TextMuted,
                        fontSize = 14.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 24.dp)
                    )
                }
            }
            else -> {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 90.dp)
                ) {
                    itemsIndexed(
                        items = items,
                        key = { index, item -> "${item.setVideoId ?: item.song.id}_$index" }
                    ) { index, item ->
                        SongItemRow(
                            song = item.song,
                            isCurrentPlaying = currentSong?.id == item.song.id,
                            onClick = {
                                viewModel.playQueue(songs, index)
                                onNavigate(Screen.NowPlaying.route)
                            },
                            onDownloadClick = { viewModel.openDownloadDialog(item.song) },
                            onAddToPlaylistClick = { viewModel.openAddToPlaylistDialog(item.song) },
                            onPlayNextClick = { viewModel.playbackManager.queueManager.addToNext(item.song) },
                            onChannelClick = {
                                viewModel.openChannel(item.song)
                                onNavigate(Screen.Channel.route)
                            },
                            onRemoveFromPlaylistClick = if (isEditable) {
                                {
                                    viewModel.removeVideoFromYouTubePlaylist(playlistId, item) { _, msg ->
                                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                    }
                                }
                            } else null
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                    }

                    if (isLoadingMore) {
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 16.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(
                                    color = CyanAccent,
                                    modifier = Modifier.size(26.dp),
                                    strokeWidth = 2.5.dp
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun YouTubePlaylistEditDialog(
    dialogTitle: String,
    initialName: String = "",
    initialPrivacy: String = "PRIVATE",
    confirmText: String = "Buat",
    onDismiss: () -> Unit,
    onConfirm: (name: String, privacyStatus: String) -> Unit
) {
    var name by remember(initialName) { mutableStateOf(initialName) }
    var privacy by remember(initialPrivacy) { mutableStateOf(YouTubeAuthUtils.sanitizePrivacyStatus(initialPrivacy)) }

    val privacyOptions = listOf(
        "PRIVATE" to "Pribadi (hanya Anda)",
        "UNLISTED" to "Tidak Publik (dengan tautan)",
        "PUBLIC" to "Publik (semua orang)"
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DarkSurfaceElevated,
        title = { Text(dialogTitle, color = TextPrimary, fontWeight = FontWeight.Bold) },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    placeholder = { Text("Nama playlist YouTube", color = TextMuted) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                        focusedBorderColor = PrimaryPurple,
                        unfocusedBorderColor = TextMuted
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = "Privasi Playlist:",
                    color = TextSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(6.dp))
                privacyOptions.forEach { (code, label) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { privacy = code }
                            .padding(vertical = 8.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (privacy == code) Icons.Default.RadioButtonChecked else Icons.Default.RadioButtonUnchecked,
                            contentDescription = null,
                            tint = if (privacy == code) PrimaryPurple else TextMuted,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = label,
                            color = if (privacy == code) CyanAccent else TextPrimary,
                            fontSize = 13.sp
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val trimmed = name.trim()
                    if (trimmed.isNotBlank()) {
                        onConfirm(trimmed, privacy)
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = PrimaryPurple)
            ) {
                Text(confirmText, color = Color.White)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Batal", color = TextSecondary)
            }
        }
    )
}
