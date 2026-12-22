package com.kiffly.music.ui.viewmodel

import com.kiffly.music.data.model.Song
import org.junit.Assert.assertEquals
import org.junit.Test

class MusicViewModelQueueTest {

    private fun song(id: String, title: String = "Song $id") = Song(
        id = id,
        title = title,
        artist = "Artist $id",
        duration = "03:00"
    )

    @Test
    fun buildRecommendationQueue_putsSelectedSongFirstAndDeduplicates() {
        val selected = song("s1", "Lagu Pilihan")
        val recs = listOf(song("r1"), song("s1"), song("r2"), song("r1"), song("r3"))

        val queue = MusicViewModel.buildRecommendationQueue(selected, recs, limit = 10)
        assertEquals(listOf("s1", "r1", "r2", "r3"), queue.map { it.id })
    }

    @Test
    fun buildRecommendationQueue_respectsLimitAndHandlesEmptyRecs() {
        val selected = song("s1")
        assertEquals(listOf("s1"), MusicViewModel.buildRecommendationQueue(selected, emptyList()).map { it.id })

        val manyRecs = (1..10).map { song("r$it") }
        val limited = MusicViewModel.buildRecommendationQueue(selected, manyRecs, limit = 3)
        assertEquals(listOf("s1", "r1", "r2", "r3"), limited.map { it.id })
    }
}
