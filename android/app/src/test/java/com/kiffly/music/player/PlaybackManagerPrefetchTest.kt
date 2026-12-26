package com.kiffly.music.player

import com.kiffly.music.data.model.Song
import org.junit.Assert.assertEquals
import org.junit.Test

class PlaybackManagerPrefetchTest {

    private fun song(id: String, isDownloaded: Boolean = false) = Song(
        id = id,
        title = "Title $id",
        artist = "Artist $id",
        duration = "03:00",
        isDownloaded = isDownloaded
    )

    @Test
    fun selectUpcomingPrefetchIds_picksNextOnlineUniqueSongs() {
        val queue = listOf(
            song("cur"),
            song("local_1", isDownloaded = true),
            song("dl_1", isDownloaded = true),
            song("next_1"),
            song("next_1"),
            song("next_2"),
            song("next_3")
        )

        val picked = PlaybackManager.selectUpcomingPrefetchIds(queue, currentIndex = 0, limit = 2)
        assertEquals(listOf("next_1", "next_2"), picked)
    }

    @Test
    fun selectUpcomingPrefetchIds_handlesEndOfQueueAndEmptyQueue() {
        val queue = listOf(song("a"), song("b"))
        assertEquals(emptyList<String>(), PlaybackManager.selectUpcomingPrefetchIds(queue, currentIndex = 1))
        assertEquals(emptyList<String>(), PlaybackManager.selectUpcomingPrefetchIds(emptyList(), currentIndex = 0))
    }
}
