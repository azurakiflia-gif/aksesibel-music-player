package com.kiffly.music.ui.screens.search

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kiffly.music.ui.navigation.Screen
import com.kiffly.music.ui.components.SongItemRow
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

val QuickGenreTags = listOf(
    "Pop Populer",
    "Musik Indonesia",
    "Lo-Fi Santai",
    "Rock Klasik",
    "EDM & Elektronik",
    "Gitar Akustik",
    "Hip Hop & RnB",
    "Musik Jazz"
)

@Composable
fun SearchScreen(
    viewModel: MusicViewModel,
    onNavigate: (String) -> Unit
) {
    val query by viewModel.searchQuery.collectAsState()
    val results by viewModel.searchResults.collectAsState()
    val isSearching by viewModel.isSearching.collectAsState()
    val error by viewModel.searchError.collectAsState()
    val currentSong by viewModel.currentSong.collectAsState()

    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val screenReaderEnabled = LocalScreenReaderEnabled.current

    // Voice Search Intent Launcher
    val voiceSearchLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spokenMatches = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            val spokenQuery = spokenMatches?.firstOrNull()
            if (!spokenQuery.isNullOrBlank()) {
                viewModel.searchImmediately(spokenQuery)
            }
        }
    }

    val launchVoiceSearch = {
        try {
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "id-ID")
                putExtra(RecognizerIntent.EXTRA_PROMPT, "Ucapkan judul lagu atau penyanyi...")
            }
            voiceSearchLauncher.launch(intent)
        } catch (e: Exception) {
            Toast.makeText(context, "Layanan penelusuran suara tidak tersedia di perangkat ini", Toast.LENGTH_SHORT).show()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DarkBackground)
            .padding(horizontal = 16.dp)
    ) {
        Spacer(modifier = Modifier.height(16.dp))

        Text(
            text = "Cari Musik",
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold,
            color = TextPrimary,
            modifier = Modifier.talkBackHeading(screenReaderEnabled)
        )

        Spacer(modifier = Modifier.height(14.dp))

        // Search Bar with Voice Search Button
        OutlinedTextField(
            value = query,
            onValueChange = { viewModel.onSearchQueryChanged(it) },
            placeholder = { Text("Cari lagu atau artis", color = TextMuted) },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = null,
                    tint = TextSecondary
                )
            },
            trailingIcon = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (query.isNotEmpty()) {
                        IconButton(
                            onClick = { viewModel.onSearchQueryChanged("") },
                            modifier = Modifier.talkBackSemantics(screenReaderEnabled) {
                                contentDescription = "Hapus"
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = null,
                                tint = TextSecondary
                            )
                        }
                    }
                    if (query.isNotBlank()) {
                        IconButton(
                            onClick = {
                                viewModel.submitSearch()
                                focusManager.clearFocus()
                            },
                            modifier = Modifier.talkBackSemantics(screenReaderEnabled) {
                                role = Role.Button
                                contentDescription = "Konfirmasi penelusuran"
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = null,
                                tint = PrimaryPurple
                            )
                        }
                    }
                    IconButton(
                        onClick = launchVoiceSearch,
                        modifier = Modifier.talkBackSemantics(screenReaderEnabled) {
                            contentDescription = "Pencarian suara"
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Default.Mic,
                            contentDescription = null,
                            tint = CyanAccent
                        )
                    }
                }
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(
                onSearch = {
                    viewModel.submitSearch()
                    focusManager.clearFocus()
                }
            ),
            shape = RoundedCornerShape(14.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = DarkSurfaceElevated,
                unfocusedContainerColor = DarkSurfaceElevated,
                focusedBorderColor = PrimaryPurple,
                unfocusedBorderColor = Color.Transparent,
                focusedTextColor = TextPrimary,
                unfocusedTextColor = TextPrimary
            ),
            modifier = Modifier
                .fillMaxWidth()
                .talkBackSemantics(screenReaderEnabled) {
                    contentDescription = "Cari lagu"
                }
        )

        Spacer(modifier = Modifier.height(14.dp))

        // Quick Category Chips
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(vertical = 4.dp)
        ) {
            items(QuickGenreTags) { tag ->
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .background(DarkSurfaceElevated)
                        .clickable(
                            onClickLabel = if (screenReaderEnabled) "Cari lagu kategori $tag" else null,
                            role = talkBackRole(screenReaderEnabled)
                        ) { viewModel.searchImmediately(tag) }
                        .talkBackSemantics(screenReaderEnabled) {
                            role = Role.Button
                            contentDescription = "Kategori lagu: $tag. Ketuk untuk mencari."
                        }
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = tag,
                        color = TextSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Search Results or Loading or Empty State
        if (isSearching) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = 80.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = PrimaryPurple)
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "Mencari musik...",
                        color = TextSecondary,
                        fontSize = 13.sp,
                        modifier = Modifier.talkBackSemantics(screenReaderEnabled) {
                            contentDescription = "Sedang mencari musik, mohon tunggu sebentar"
                        }
                    )
                }
            }
        } else if (error != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = 80.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(24.dp)
                ) {
                    Text(
                        text = "Pencarian Gagal",
                        color = TextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.talkBackHeading(screenReaderEnabled)
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = error ?: "Periksa koneksi internet Anda.",
                        color = TextMuted,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else if (results.isNotEmpty()) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 90.dp)
            ) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${results.size} Lagu Ditemukan",
                            color = TextSecondary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.talkBackSemantics(screenReaderEnabled) {
                                contentDescription = "Hasil pencarian: ${results.size} lagu ditemukan"
                            }
                        )
                        Text(
                            text = "Putar Semua",
                            color = PrimaryPurple,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clickable(
                                    onClickLabel = if (screenReaderEnabled) "Putar semua lagu yang ditemukan" else null,
                                    role = talkBackRole(screenReaderEnabled)
                                ) {
                                    viewModel.playQueue(results, 0)
                                    onNavigate(Screen.NowPlaying.route)
                                }
                                .talkBackSemantics(screenReaderEnabled) {
                                    role = Role.Button
                                    contentDescription = "Putar semua ${results.size} lagu yang ditemukan"
                                }
                        )
                    }
                }
                itemsIndexed(
                    items = results,
                    key = { index, song -> "sr_${song.id}_$index" }
                ) { _, song ->
                    SongItemRow(
                        song = song,
                        isCurrentPlaying = currentSong?.id == song.id,
                        onClick = {
                            viewModel.playSongWithRecommendations(song)
                            if (!song.isDownloaded) {
                                onNavigate(Screen.NowPlaying.route)
                            }
                        },
                        onDownloadClick = { viewModel.openDownloadDialog(song) },
                        onAddToPlaylistClick = { viewModel.openAddToPlaylistDialog(song) },
                        onPlayNextClick = { viewModel.playbackManager.queueManager.addToNext(song) }
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                }
            }
        } else if (query.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = 80.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Tidak ada lagu yang ditemukan untuk '$query'",
                    color = TextMuted,
                    fontSize = 14.sp,
                    modifier = Modifier.talkBackSemantics(screenReaderEnabled) {
                        contentDescription = "Tidak ada lagu yang ditemukan untuk pencarian $query"
                    }
                )
            }
        } else {
            // Initial Empty Search State with prominent Voice Search Button
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = 80.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        modifier = Modifier
                            .size(76.dp)
                            .clip(CircleShape)
                            .background(PrimaryPurple.copy(alpha = 0.2f))
                            .clickable(
                                onClickLabel = if (screenReaderEnabled) "Mulai penelusuran suara" else null,
                                role = talkBackRole(screenReaderEnabled)
                            ) { launchVoiceSearch() }
                            .talkBackSemantics(screenReaderEnabled) {
                                role = Role.Button
                                contentDescription = "Tombol penelusuran suara. Ketuk dua kali untuk mencari musik dengan berbicara."
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Mic,
                            contentDescription = null,
                            tint = CyanAccent,
                            modifier = Modifier.size(38.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = "Cari Musik dengan Suara",
                        color = TextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Ketuk ikon mikrofon untuk berbicara atau ketik judul lagu di atas",
                        color = TextMuted,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 32.dp)
                    )
                }
            }
        }
    }
}
