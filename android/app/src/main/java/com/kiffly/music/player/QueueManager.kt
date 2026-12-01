package com.kiffly.music.player

import com.kiffly.music.data.model.RepeatMode
import com.kiffly.music.data.model.Song
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.random.Random

class QueueManager {

    private val _queue = MutableStateFlow<List<Song>>(emptyList())
    val queue: StateFlow<List<Song>> = _queue.asStateFlow()

    private val _currentIndex = MutableStateFlow<Int>(-1)
    val currentIndex: StateFlow<Int> = _currentIndex.asStateFlow()

    private val _currentSong = MutableStateFlow<Song?>(null)
    val currentSong: StateFlow<Song?> = _currentSong.asStateFlow()

    private val _isShuffle = MutableStateFlow(false)
    val isShuffle: StateFlow<Boolean> = _isShuffle.asStateFlow()

    private val _repeatMode = MutableStateFlow(RepeatMode.OFF)
    val repeatMode: StateFlow<RepeatMode> = _repeatMode.asStateFlow()

    private val playedIndices = mutableSetOf<Int>()

    @Synchronized
    fun setQueue(songs: List<Song>, startIndex: Int = 0) {
        if (songs.isEmpty()) {
            clearQueue()
            return
        }
        _queue.value = ArrayList(songs)
        val validIndex = startIndex.coerceIn(0, songs.size - 1)
        _currentIndex.value = validIndex
        _currentSong.value = songs[validIndex]
        playedIndices.clear()
        playedIndices.add(validIndex)
    }

    @Synchronized
    fun playSongImmediately(song: Song) {
        val currentList = ArrayList(_queue.value)
        val existingIndex = currentList.indexOfFirst { it.id == song.id }
        if (existingIndex >= 0) {
            _currentIndex.value = existingIndex
            _currentSong.value = currentList[existingIndex]
            playedIndices.add(existingIndex)
        } else {
            val insertIndex = (_currentIndex.value + 1).coerceIn(0, currentList.size)
            currentList.add(insertIndex, song)
            _queue.value = currentList
            _currentIndex.value = insertIndex
            _currentSong.value = song
            playedIndices.add(insertIndex)
        }
    }

    @Synchronized
    fun addToNext(song: Song) {
        val list = ArrayList(_queue.value)
        val nextIndex = (_currentIndex.value + 1).coerceIn(0, list.size)
        list.add(nextIndex, song)
        _queue.value = list
    }

    @Synchronized
    fun addToQueue(song: Song) {
        val list = ArrayList(_queue.value)
        list.add(song)
        _queue.value = list
        if (_currentSong.value == null) {
            _currentIndex.value = 0
            _currentSong.value = song
        }
    }

    @Synchronized
    fun removeFromQueue(index: Int) {
        val list = ArrayList(_queue.value)
        if (index in list.indices) {
            list.removeAt(index)
            _queue.value = list
            if (index == _currentIndex.value) {
                if (list.isEmpty()) {
                    clearQueue()
                } else {
                    val newIdx = index.coerceIn(0, list.size - 1)
                    _currentIndex.value = newIdx
                    _currentSong.value = list[newIdx]
                }
            } else if (index < _currentIndex.value) {
                _currentIndex.value -= 1
            }
        }
    }

    @Synchronized
    fun clearQueue() {
        _queue.value = emptyList()
        _currentIndex.value = -1
        _currentSong.value = null
        playedIndices.clear()
    }

    @Synchronized
    fun next(isAutoCompletion: Boolean = false): Song? {
        val list = _queue.value
        if (list.isEmpty()) return null

        // If RepeatMode.ONE and track completed automatically, replay current
        if (_repeatMode.value == RepeatMode.ONE && isAutoCompletion) {
            return _currentSong.value
        }

        // Shuffle logic
        if (_isShuffle.value && list.size > 1) {
            val unplayed = list.indices.filter { it !in playedIndices }
            val nextIndex = if (unplayed.isNotEmpty()) {
                unplayed.random()
            } else {
                playedIndices.clear()
                val remaining = list.indices.filter { it != _currentIndex.value }
                if (remaining.isNotEmpty()) remaining.random() else _currentIndex.value
            }
            _currentIndex.value = nextIndex
            _currentSong.value = list[nextIndex]
            playedIndices.add(nextIndex)
            return _currentSong.value
        }

        // Sequential logic
        val nextIndex = _currentIndex.value + 1
        return if (nextIndex < list.size) {
            _currentIndex.value = nextIndex
            _currentSong.value = list[nextIndex]
            playedIndices.add(nextIndex)
            _currentSong.value
        } else {
            // End of queue reached
            if (_repeatMode.value == RepeatMode.ALL) {
                _currentIndex.value = 0
                _currentSong.value = list[0]
                playedIndices.clear()
                playedIndices.add(0)
                _currentSong.value
            } else {
                // Playback finished
                null
            }
        }
    }

    @Synchronized
    fun previous(currentPosSeconds: Long = 0): Song? {
        val list = _queue.value
        if (list.isEmpty()) return null

        // If played more than 3 seconds, restart current track
        if (currentPosSeconds > 3) {
            return _currentSong.value
        }

        val prevIndex = _currentIndex.value - 1
        return if (prevIndex >= 0) {
            _currentIndex.value = prevIndex
            _currentSong.value = list[prevIndex]
            _currentSong.value
        } else {
            if (_repeatMode.value == RepeatMode.ALL) {
                val lastIdx = list.size - 1
                _currentIndex.value = lastIdx
                _currentSong.value = list[lastIdx]
                _currentSong.value
            } else {
                // Remain on first track
                _currentIndex.value = 0
                _currentSong.value = list[0]
                _currentSong.value
            }
        }
    }

    fun toggleShuffle() {
        _isShuffle.value = !_isShuffle.value
        playedIndices.clear()
        if (_currentIndex.value >= 0) {
            playedIndices.add(_currentIndex.value)
        }
    }

    fun toggleRepeat() {
        _repeatMode.value = when (_repeatMode.value) {
            RepeatMode.OFF -> RepeatMode.ALL
            RepeatMode.ALL -> RepeatMode.ONE
            RepeatMode.ONE -> RepeatMode.OFF
        }
    }
}
