package com.kiffly.music.ui.screens.home

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kiffly.music.ui.components.SongItemRow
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
import java.util.Calendar

@Composable
fun HomeScreen(
    viewModel: MusicViewModel,
    onNavigate: (String) -> Unit
) {
    val recommendations by viewModel.recommendations.collectAsState()
    val youtubeAuthState by viewModel.youtubeAuthState.collectAsState()
    val isLoadingRecs by viewModel.isLoadingRecommendations.collectAsState()
    val isLoadingMoreRecs by viewModel.isLoadingMoreRecommendations.collectAsState()
    val currentSong by viewModel.currentSong.collectAsState()

    val isSearchBoxVisible by viewModel.isSearchBoxVisible.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()
    val lastSearchedQuery by viewModel.lastSearchedQuery.collectAsState()
    val searchHistory by viewModel.searchHistory.collectAsState()
    val searchResults by viewModel.searchResults.collectAsState()
    val isSearching by viewModel.isSearching.collectAsState()
    val searchError by viewModel.searchError.collectAsState()

    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val listState = rememberLazyListState()
    val screenReaderEnabled = LocalScreenReaderEnabled.current
    val searchFocusRequester = remember { FocusRequester() }

    val showSearchSection = isSearching || searchError != null || searchResults.isNotEmpty()
    val searchBoxShown = isSearchBoxVisible || showSearchSection

    LaunchedEffect(isSearchBoxVisible) {
        if (isSearchBoxVisible && !showSearchSection) {
            runCatching { searchFocusRequester.requestFocus() }
        }
    }

    BackHandler(enabled = searchBoxShown) {
        focusManager.clearFocus()
        viewModel.closeSearchBox()
    }

    // Automatically load fresh recommendations when scrolled to the bottom of HomeScreen
    LaunchedEffect(listState, showSearchSection, recommendations.size) {
        if (!showSearchSection && recommendations.isNotEmpty()) {
            snapshotFlow {
                val layout = listState.layoutInfo
                val lastVisible = layout.visibleItemsInfo.lastOrNull()?.index ?: 0
                lastVisible to layout.totalItemsCount
            }.collect { (lastVisible, total) ->
                if (total > 0 && lastVisible >= total - 2) {
                    viewModel.loadMoreRecommendations()
                }
            }
        }
    }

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
        } catch (_: Exception) {
            Toast.makeText(context, "Layanan penelusuran suara tidak tersedia di perangkat ini", Toast.LENGTH_SHORT).show()
        }
    }

    val baseGreeting = when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
        in 0..10 -> "Selamat Pagi"
        in 11..14 -> "Selamat Siang"
        in 15..18 -> "Selamat Sore"
        else -> "Selamat Malam"
    }
    val greeting = formatGreetingWithName(
        baseGreeting = baseGreeting,
        isLoggedIn = youtubeAuthState.isLoggedIn,
        accountName = youtubeAuthState.accountName
    )

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .background(DarkBackground)
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 16.dp, bottom = 90.dp)
    ) {
        // App Title, Greeting Header & Top-Right Search Trigger + Expandable Search Box
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = greeting,
                        fontSize = 13.sp,
                        color = CyanAccent,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Aksesibel Music Player",
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        modifier = Modifier.talkBackHeading(screenReaderEnabled)
                    )
                }

                IconButton(
                    onClick = {
                        if (searchBoxShown) {
                            focusManager.clearFocus()
                            viewModel.closeSearchBox()
                        } else {
                            viewModel.openSearchBox()
                        }
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .talkBackSemantics(screenReaderEnabled) {
                            role = Role.Button
                            contentDescription = if (searchBoxShown) "Tutup pencarian" else "Telusuri"
                        }
                ) {
                    Icon(
                        imageVector = if (searchBoxShown) Icons.Default.Close else Icons.Default.Search,
                        contentDescription = null,
                        tint = CyanAccent,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }

            AnimatedVisibility(
                visible = searchBoxShown,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Spacer(modifier = Modifier.height(14.dp))

                    // Kotak Pencarian di Beranda (penelusuran suara muncul setelah kotak edit tampil)
                    OutlinedTextField(
                        value = searchQuery,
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
                                if (searchQuery.isNotEmpty()) {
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
                                if (searchQuery.isNotBlank()) {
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
                            .focusRequester(searchFocusRequester)
                            .talkBackSemantics(screenReaderEnabled) {
                                contentDescription = "Cari lagu"
                            }
                    )

                    if (!showSearchSection && searchHistory.isNotEmpty()) {
                        val trimmedInput = searchQuery.trim()
                        val filteredHistory = remember(searchHistory, trimmedInput) {
                            if (trimmedInput.isEmpty()) {
                                searchHistory
                            } else {
                                searchHistory.filter { it.contains(trimmedInput, ignoreCase = true) }
                            }
                        }
                        if (filteredHistory.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Card(
                                shape = RoundedCornerShape(14.dp),
                                colors = CardDefaults.cardColors(containerColor = DarkSurfaceElevated),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 4.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "Riwayat Pencarian",
                                            color = CyanAccent,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.talkBackHeading(screenReaderEnabled)
                                        )
                                        TextButton(
                                            onClick = { viewModel.clearSearchHistory() },
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                            modifier = Modifier.talkBackSemantics(screenReaderEnabled) {
                                                role = Role.Button
                                                contentDescription = "Bersihkan riwayat pencarian"
                                            }
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.DeleteSweep,
                                                contentDescription = null,
                                                tint = TextSecondary,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(
                                                text = "Bersihkan",
                                                color = TextSecondary,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    }

                                    HorizontalDivider(color = TextMuted.copy(alpha = 0.2f))

                                    filteredHistory.forEachIndexed { index, historyItem ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable(role = talkBackRole(screenReaderEnabled)) {
                                                    focusManager.clearFocus()
                                                    viewModel.searchImmediately(historyItem)
                                                }
                                                .padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 4.dp)
                                                .talkBackSemantics(screenReaderEnabled) {
                                                    role = Role.Button
                                                    contentDescription = "Cari ulang $historyItem"
                                                },
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.History,
                                                contentDescription = null,
                                                tint = TextSecondary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(modifier = Modifier.width(12.dp))
                                            Text(
                                                text = historyItem,
                                                color = TextPrimary,
                                                fontSize = 14.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            IconButton(
                                                onClick = { viewModel.removeSearchHistoryItem(historyItem) },
                                                modifier = Modifier
                                                    .size(40.dp)
                                                    .talkBackSemantics(screenReaderEnabled) {
                                                        role = Role.Button
                                                        contentDescription = "Hapus $historyItem dari riwayat"
                                                    }
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Close,
                                                    contentDescription = null,
                                                    tint = TextMuted,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }
                                        if (index < filteredHistory.lastIndex) {
                                            HorizontalDivider(
                                                color = TextMuted.copy(alpha = 0.1f),
                                                modifier = Modifier.padding(horizontal = 14.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }

        // Inline Search Results when search is active/completed
        if (showSearchSection) {
            if (isSearching) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(180.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator(color = PrimaryPurple)
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = "Mencari...",
                                color = TextSecondary,
                                fontSize = 13.sp
                            )
                        }
                    }
                }
            } else if (searchError != null) {
                item {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp)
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
                            text = searchError ?: "Periksa koneksi internet Anda.",
                            color = TextMuted,
                            fontSize = 13.sp,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "Kembali ke Rekomendasi",
                            color = CyanAccent,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clickable(role = talkBackRole(screenReaderEnabled)) {
                                    focusManager.clearFocus()
                                    viewModel.closeSearchBox()
                                }
                                .talkBackSemantics(screenReaderEnabled) {
                                    role = Role.Button
                                    contentDescription = "Kembali ke rekomendasi"
                                }
                        )
                    }
                }
            } else if (searchResults.isNotEmpty()) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (lastSearchedQuery.isNotBlank()) {
                                "Hasil \"$lastSearchedQuery\" (${searchResults.size})"
                            } else {
                                "Hasil (${searchResults.size})"
                            },
                            color = TextPrimary,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .weight(1f)
                                .talkBackHeading(screenReaderEnabled)
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = "Tutup",
                                color = TextSecondary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier
                                    .clickable(role = talkBackRole(screenReaderEnabled)) {
                                    focusManager.clearFocus()
                                    viewModel.closeSearchBox()
                                }
                                    .talkBackSemantics(screenReaderEnabled) {
                                        role = Role.Button
                                        contentDescription = "Tutup hasil pencarian"
                                    }
                            )
                            Button(
                                onClick = {
                                    viewModel.playQueue(searchResults, 0)
                                    onNavigate(Screen.NowPlaying.route)
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = PrimaryPurple),
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier.talkBackSemantics(screenReaderEnabled) {
                                    contentDescription = "Putar semua"
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Default.PlayArrow,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "Putar Semua",
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }

                itemsIndexed(
                    items = searchResults,
                    key = { index, song -> "search_${song.id}_$index" }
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
                        onPlayNextClick = { viewModel.playbackManager.queueManager.addToNext(song) },
                        onChannelClick = {
                            viewModel.openChannel(song)
                            onNavigate(Screen.Channel.route)
                        }
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                }
            }
        } else {
            // Compact YouTube Login Banner when signed out
            if (!youtubeAuthState.isLoggedIn) {
                item {
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = DarkSurfaceElevated),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 14.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.AccountCircle,
                                contentDescription = null,
                                tint = CyanAccent,
                                modifier = Modifier.size(30.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Masuk Akun YouTube",
                                    color = TextPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Dapatkan rekomendasi pribadi & kelola playlist YouTube",
                                    color = TextSecondary,
                                    fontSize = 11.sp,
                                    lineHeight = 14.sp
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Button(
                                onClick = { onNavigate(Screen.YouTubeLogin.route) },
                                colors = ButtonDefaults.buttonColors(containerColor = PrimaryPurple),
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text("Masuk", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            // Clean, minimal action bar above recommendations (no clutter headings or account mode subtitle)
            if (recommendations.isNotEmpty() || !isLoadingRecs) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (recommendations.isNotEmpty()) {
                            Button(
                                onClick = {
                                    viewModel.playQueue(recommendations, 0)
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = PrimaryPurple),
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                                modifier = Modifier.talkBackSemantics(screenReaderEnabled) {
                                    contentDescription = "Putar semua"
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Default.PlayArrow,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Putar Semua",
                                    fontSize = 13.sp,
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        } else {
                            Spacer(modifier = Modifier.width(1.dp))
                        }

                        IconButton(
                            onClick = { viewModel.refreshRecommendations() },
                            modifier = Modifier
                                .size(38.dp)
                                .talkBackSemantics(screenReaderEnabled) {
                                    contentDescription = "Segarkan"
                                }
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = null,
                                tint = CyanAccent,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                }
            }

            if (isLoadingRecs) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(140.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = PrimaryPurple)
                    }
                }
            } else if (recommendations.isNotEmpty()) {
                itemsIndexed(
                    items = recommendations,
                    key = { index, song -> "rec_${song.id}_$index" }
                ) { index, song ->
                    SongItemRow(
                        song = song,
                        isCurrentPlaying = currentSong?.id == song.id,
                        onClick = {
                            viewModel.playQueue(recommendations, index)
                            if (!song.isDownloaded) {
                                onNavigate(Screen.NowPlaying.route)
                            }
                        },
                        onDownloadClick = { viewModel.openDownloadDialog(song) },
                        onAddToPlaylistClick = { viewModel.openAddToPlaylistDialog(song) },
                        onPlayNextClick = { viewModel.playbackManager.queueManager.addToNext(song) },
                        onChannelClick = {
                            viewModel.openChannel(song)
                            onNavigate(Screen.Channel.route)
                        }
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                }

                if (isLoadingMoreRecs) {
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

internal fun formatGreetingWithName(
    baseGreeting: String,
    isLoggedIn: Boolean,
    accountName: String
): String {
    if (!isLoggedIn) return baseGreeting
    val cleaned = accountName.trim().removePrefix("@")
    if (cleaned.isBlank() || cleaned.equals("Akun YouTube", ignoreCase = true)) {
        return baseGreeting
    }
    val firstToken = cleaned.split(Regex("\\s+")).firstOrNull().orEmpty()
        .trim { !it.isLetterOrDigit() }
    if (firstToken.isBlank()) return baseGreeting
    val displayName = firstToken.replaceFirstChar { ch ->
        if (ch.isLowerCase()) ch.titlecase() else ch.toString()
    }
    return "$baseGreeting, $displayName"
}
