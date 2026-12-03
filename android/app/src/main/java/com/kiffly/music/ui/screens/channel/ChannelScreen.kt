package com.kiffly.music.ui.screens.channel

import androidx.compose.foundation.background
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
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kiffly.music.ui.components.SongItemRow
import com.kiffly.music.ui.navigation.Screen
import com.kiffly.music.ui.theme.CyanAccent
import com.kiffly.music.ui.theme.DarkBackground
import com.kiffly.music.ui.theme.PrimaryPurple
import com.kiffly.music.ui.theme.TextMuted
import com.kiffly.music.ui.theme.TextPrimary
import com.kiffly.music.ui.util.LocalScreenReaderEnabled
import com.kiffly.music.ui.util.talkBackHeading
import com.kiffly.music.ui.util.talkBackSemantics
import com.kiffly.music.ui.viewmodel.MusicViewModel

@Composable
fun ChannelScreen(
    viewModel: MusicViewModel,
    onBack: () -> Unit,
    onNavigate: (String) -> Unit
) {
    val channelTitle by viewModel.channelTitle.collectAsState()
    val songs by viewModel.channelSongs.collectAsState()
    val isLoading by viewModel.isLoadingChannel.collectAsState()
    val isLoadingMore by viewModel.isLoadingMoreChannel.collectAsState()
    val hasMoreSongs by viewModel.hasMoreChannelSongs.collectAsState()
    val error by viewModel.channelError.collectAsState()
    val currentSong by viewModel.currentSong.collectAsState()
    val listState = rememberLazyListState()
    val screenReaderEnabled = LocalScreenReaderEnabled.current

    // Muat halaman berikutnya otomatis saat pengguna scroll mendekati bagian bawah daftar channel
    LaunchedEffect(listState, songs.size, hasMoreSongs, isLoadingMore) {
        if (songs.isNotEmpty() && hasMoreSongs && !isLoadingMore) {
            snapshotFlow {
                val layout = listState.layoutInfo
                val lastVisible = layout.visibleItemsInfo.lastOrNull()?.index ?: 0
                lastVisible to layout.totalItemsCount
            }.collect { (lastVisible, total) ->
                if (total > 0 && lastVisible >= total - 3) {
                    viewModel.loadMoreChannelSongs()
                }
            }
        }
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
                    contentDescription = "Kembali"
                }
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = null,
                    tint = TextPrimary
                )
            }
            Spacer(modifier = Modifier.width(6.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "CHANNEL YOUTUBE",
                    fontSize = 10.sp,
                    color = CyanAccent,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = channelTitle.ifBlank { "Channel" },
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.talkBackHeading(screenReaderEnabled)
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (songs.isNotEmpty()) {
            Button(
                onClick = {
                    viewModel.playQueue(songs, 0)
                    onNavigate(Screen.NowPlaying.route)
                },
                colors = ButtonDefaults.buttonColors(containerColor = PrimaryPurple),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .talkBackSemantics(screenReaderEnabled) {
                        role = Role.Button
                        contentDescription = "Putar semua ${songs.size} lagu"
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
                    text = "Putar Semua (${songs.size}${if (hasMoreSongs) "+" else ""} Lagu)",
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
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
                        Text(
                            text = "Memuat daftar musik channel...",
                            color = TextMuted,
                            fontSize = 13.sp
                        )
                    }
                }
            }
            error != null -> {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = error ?: "Gagal memuat channel",
                        color = TextMuted,
                        fontSize = 14.sp
                    )
                }
            }
            songs.isEmpty() -> {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Belum ada lagu di channel ini",
                        color = TextMuted,
                        fontSize = 14.sp
                    )
                }
            }
            else -> {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 90.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    itemsIndexed(
                        items = songs,
                        key = { _, song -> song.id }
                    ) { index, song ->
                        SongItemRow(
                            song = song,
                            isCurrentPlaying = currentSong?.id == song.id,
                            onClick = {
                                viewModel.playQueue(songs, index)
                                onNavigate(Screen.NowPlaying.route)
                            },
                            onDownloadClick = { viewModel.openDownloadDialog(song) },
                            onAddToPlaylistClick = { viewModel.openAddToPlaylistDialog(song) },
                            onPlayNextClick = { viewModel.playbackManager.queueManager.addToNext(song) }
                        )
                    }

                    if (isLoadingMore) {
                        item(key = "channel_loading_more") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 16.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CircularProgressIndicator(
                                    color = CyanAccent,
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = "Memuat konten berikutnya...",
                                    color = TextMuted,
                                    fontSize = 13.sp
                                )
                            }
                        }
                    } else if (!hasMoreSongs && songs.isNotEmpty()) {
                        item(key = "channel_end_footer") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 14.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Semua ${songs.size} konten channel ditampilkan",
                                    color = TextMuted,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
