package com.kiffly.music.ui.viewmodel

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.kiffly.music.data.model.DownloadTaskInfo
import com.kiffly.music.data.model.Song
import com.kiffly.music.data.repository.DownloadRepository
import com.kiffly.music.data.repository.MusicRepository
import com.kiffly.music.player.PlaybackManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

enum class DownloadFilter {
    ALL,
    AUDIO,
    VIDEO
}

class DownloadViewModel(
    private val musicRepository: MusicRepository,
    private val downloadRepository: DownloadRepository,
    private val playbackManager: PlaybackManager
) : ViewModel() {

    private val _selectedFilter = MutableStateFlow(DownloadFilter.ALL)
    val selectedFilter: StateFlow<DownloadFilter> = _selectedFilter.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    val downloadedSongs: StateFlow<List<Song>> = combine(
        musicRepository.getDownloadedSongs(),
        _selectedFilter,
        _searchQuery
    ) { songs, filter, query ->
        songs.filter { song ->
            val matchesFilter = when (filter) {
                DownloadFilter.ALL -> true
                DownloadFilter.AUDIO -> !song.isVideo
                DownloadFilter.VIDEO -> song.isVideo
            }
            val matchesQuery = query.isBlank() ||
                    song.title.contains(query, ignoreCase = true) ||
                    song.artist.contains(query, ignoreCase = true)
            matchesFilter && matchesQuery
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val activeTasks: StateFlow<List<DownloadTaskInfo>> = downloadRepository.tasks

    fun setFilter(filter: DownloadFilter) {
        _selectedFilter.value = filter
    }

    fun onSearchQueryChanged(q: String) {
        _searchQuery.value = q
    }

    fun playSong(song: Song) {
        playbackManager.playSong(song)
    }

    fun cancelTask(taskId: String) {
        viewModelScope.launch {
            downloadRepository.cancelTask(taskId)
        }
    }

    fun startDownload(
        song: Song,
        mediaType: String,
        quality: String,
        format: String = if (mediaType == "video") "mp4" else "m4a",
        onResult: (Boolean, String) -> Unit = { _, _ -> }
    ) {
        viewModelScope.launch {
            val result = downloadRepository.startDownload(song, mediaType, quality, format)
            if (result.isSuccess) {
                onResult(true, "Unduhan dimulai")
            } else {
                val err = result.exceptionOrNull()?.localizedMessage ?: "Gagal memulai unduhan"
                onResult(false, err)
            }
        }
    }

    fun deleteDownloadedSong(song: Song) {
        viewModelScope.launch {
            musicRepository.deleteDownloadedSong(song)
        }
    }

    fun renameDownloadedSong(song: Song, newTitle: String) {
        viewModelScope.launch {
            musicRepository.renameDownloadedSong(song.id, newTitle)
        }
    }

    fun shareSong(context: Context, song: Song) {
        val path = song.localFilePath ?: return
        val file = File(path)
        if (!file.exists()) return

        try {
            val uri: Uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.provider",
                file
            )
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = if (song.isVideo) "video/mp4" else "audio/*"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, song.title)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, "Share ${song.title}"))
        } catch (e: Exception) {
            // Fallback generic send
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "*/*"
                putExtra(Intent.EXTRA_STREAM, Uri.fromFile(file))
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(Intent.createChooser(intent, "Share"))
        }
    }
}

class DownloadViewModelFactory(
    private val musicRepository: MusicRepository,
    private val downloadRepository: DownloadRepository,
    private val playbackManager: PlaybackManager
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        return DownloadViewModel(musicRepository, downloadRepository, playbackManager) as T
    }
}
