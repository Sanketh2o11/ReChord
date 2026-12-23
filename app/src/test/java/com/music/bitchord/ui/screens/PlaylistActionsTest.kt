package com.music.bitchord.ui.screens

import com.music.bitchord.data.model.BrowseType
import org.junit.Assert.assertEquals
import org.junit.Test

class PlaylistActionsTest {
    private fun action(id: String = "VLPL1", owned: Boolean = false, library: Boolean = false,
                       signedIn: Boolean = true, type: BrowseType = BrowseType.PLAYLIST) =
        playlistAction(id, type, signedIn, owned, library)

    @Test fun ownershipCanArriveLate() {
        assertEquals(PlaylistAction.Disabled, action())
        assertEquals(PlaylistAction.AddSongs, action(owned = true))
    }

    @Test fun preserveLibraryAndGuestRules() {
        assertEquals(PlaylistAction.Library, action(library = true))
        assertEquals(PlaylistAction.Library, action(owned = true, library = true, type = BrowseType.ALBUM))
        assertEquals(PlaylistAction.Disabled, action(owned = true, signedIn = false))
        for (id in listOf("VLLM", "LM", "local:1")) {
            assertEquals(PlaylistAction.Disabled, action(id, owned = true))
            assertEquals(PlaylistAction.Library, action(id, owned = true, library = true))
        }
    }

    @Test fun onlyConfirmedAddsAndDuplicatesTick() {
        assertEquals(AddRow.Added, addResult(1, 0, 0))
        assertEquals(AddRow.Added, addResult(0, 1, 0))
        assertEquals(AddRow.Ready, addResult(0, 0, 1))
        assertEquals(AddRow.Ready, addResult(0, 0, 0))
        assertEquals(AddRow.Added, addRow(true, null))
        assertEquals(AddRow.Adding, addRow(false, AddRow.Adding))
    }
}
