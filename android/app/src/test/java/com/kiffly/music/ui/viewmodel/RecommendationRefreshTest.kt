package com.kiffly.music.ui.viewmodel

import com.kiffly.music.data.model.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RecommendationRefreshTest {

    private fun song(id: String) = Song(id = id, title = "Song $id", artist = "Artist $id", duration = "03:00")

    @Test
    fun selectRefreshedRecommendations_prefersUnseenSongsAndDeduplicates() {
        val prev = listOf(song("a"), song("b"), song("c"))
        val incoming = listOf(
            song("a"), song("b"), song("d"), song("e"), song("d"), song("f"), song("g"), song("h"), song("i")
        )
        val seen = setOf("a", "b", "c")

        val result = MusicViewModel.selectRefreshedRecommendations(
            previousSongs = prev,
            incomingSongs = incoming,
            seenIds = seen,
            shuffle = { it }
        )

        assertEquals(listOf("d", "e", "f", "g", "h", "i"), result.map { it.id })
    }

    @Test
    fun selectRefreshedRecommendations_fillsWithNonPreviousWhenFewUnseen() {
        val prev = listOf(song("a"), song("b"))
        val incoming = listOf(song("a"), song("b"), song("c"), song("d"), song("e"))
        val seen = setOf("a", "b", "c", "d")

        val result = MusicViewModel.selectRefreshedRecommendations(
            previousSongs = prev,
            incomingSongs = incoming,
            seenIds = seen,
            shuffle = { it }
        )

        assertEquals(listOf("e", "c", "d"), result.map { it.id })
    }

    @Test
    fun selectRefreshedRecommendations_rotatesOrderWhenIdenticalListReturned() {
        val prev = listOf(song("1"), song("2"), song("3"), song("4"))
        val result = MusicViewModel.selectRefreshedRecommendations(
            previousSongs = prev,
            incomingSongs = prev,
            seenIds = setOf("1", "2", "3", "4"),
            shuffle = { it }
        )

        assertNotEquals(prev.map { it.id }, result.map { it.id })
        assertTrue(result.map { it.id }.toSet() == prev.map { it.id }.toSet())
    }
}
