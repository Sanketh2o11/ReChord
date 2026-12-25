package com.music.bitchord.ui

import com.music.bitchord.data.model.BrowseType
import com.music.bitchord.data.model.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Liked Music's own page never shows "Suggested". */
class LikedSuggestionsTest {
    private val shelf = listOf(Song("suggested__", "Suggested", "Artist", null))

    /** The first page and the late fill-in both take their rows from here. */
    @Test fun youTubesOwnShelfIsDroppedOnLikedMusic() {
        assertTrue(pageSuggestions("VLLM", shelf).isEmpty())
        assertTrue(pageSuggestions("LM", shelf).isEmpty())
        assertEquals(shelf, pageSuggestions("VLPL123", shelf))
    }

    @Test fun ourStationsSkipLikedMusicEvenThoughItIsOwned() {
        assertFalse(wantsStationSuggestions("VLLM", BrowseType.PLAYLIST, local = false, owned = true))
        assertFalse(wantsStationSuggestions("LM", BrowseType.PLAYLIST, local = false, owned = true))
        assertTrue(wantsStationSuggestions("VLPL123", BrowseType.PLAYLIST, local = false, owned = true))
        assertTrue(wantsStationSuggestions("local:1", BrowseType.PLAYLIST, local = true, owned = false))
        assertFalse(wantsStationSuggestions("VLPL123", BrowseType.PLAYLIST, local = false, owned = false))
    }
}
