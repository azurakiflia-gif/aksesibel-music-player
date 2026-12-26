package com.kiffly.music.ui.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Test

class SearchHistoryTest {

    @Test
    fun updateSearchHistoryList_prependsDeduplicatesAndCapsItems() {
        var history = emptyList<String>()
        history = MusicViewModel.updateSearchHistoryList(history, "Noah")
        history = MusicViewModel.updateSearchHistoryList(history, "Dewa 19")
        history = MusicViewModel.updateSearchHistoryList(history, "  noah  ")
        assertEquals(listOf("noah", "Dewa 19"), history)

        var capped = emptyList<String>()
        for (i in 1..20) {
            capped = MusicViewModel.updateSearchHistoryList(capped, "Lagu $i", maxItems = 15)
        }
        assertEquals(15, capped.size)
        assertEquals("Lagu 20", capped.first())
        assertEquals("Lagu 6", capped.last())
    }

    @Test
    fun updateSearchHistoryList_ignoresBlankInput() {
        val initial = listOf("Tulus", "Sheila On 7")
        assertEquals(initial, MusicViewModel.updateSearchHistoryList(initial, "   "))
    }

    @Test
    fun removeSearchHistoryEntry_removesMatchingQueryCaseInsensitively() {
        val initial = listOf("Noah", "Dewa 19", "Tulus")
        val updated = MusicViewModel.removeSearchHistoryEntry(initial, "dewa 19")
        assertEquals(listOf("Noah", "Tulus"), updated)
    }

    @Test
    fun serializeAndDeserializeSearchHistory_roundTripsCleanly() {
        val items = listOf("Lagu \"Rock\" & Pop", "Dewa 19", "Sheila On 7")
        val json = MusicViewModel.serializeSearchHistory(items)
        val restored = MusicViewModel.deserializeSearchHistory(json)
        assertEquals(items, restored)
        assertEquals(emptyList<String>(), MusicViewModel.deserializeSearchHistory("not-json"))
    }
}
