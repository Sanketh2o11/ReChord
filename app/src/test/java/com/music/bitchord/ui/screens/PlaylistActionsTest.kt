package com.music.bitchord.ui.screens

import com.music.bitchord.data.model.BrowseType
import com.music.bitchord.data.model.DetailPage
import com.music.bitchord.data.model.UiState
import com.music.bitchord.data.model.LikeStatus
import com.music.bitchord.data.model.LibraryState
import org.junit.Assert.assertEquals
import org.junit.Test

class PlaylistActionsTest {
    @Test fun retryOnlyMissingEligibleCatalogEntries() {
        val page = DetailPage("VLPL1", "", "", null, UiState.Success(emptyList()), BrowseType.PLAYLIST)
        fun retry(target: DetailPage = page, signedIn: Boolean = true, owned: Boolean? = true, listed: Boolean = false) =
            shouldReloadPlaylists(target, signedIn, owned, listed, "No tracks here")

        assertEquals(true, retry())
        assertEquals(true, retry(owned = null))
        assertEquals(true, retry(page.copy(songs = UiState.Error("No tracks here"))))
        assertEquals(false, retry(listed = true))
        for (id in listOf("LM", "VLLM", "local:123")) assertEquals(false, retry(page.copy(browseId = id)))
        assertEquals(false, retry(page.copy(type = BrowseType.ALBUM)))
        assertEquals(false, retry(signedIn = false))
        assertEquals(false, retry(page.copy(library = LibraryState("PL1", false))))
        assertEquals(false, retry(owned = false))
        assertEquals(false, retry(page.copy(songs = UiState.Loading)))
        assertEquals(false, retry(page.copy(songs = UiState.Error("No signal"))))
    }

    @Test fun headerPriority() {
        for (owned in listOf(true, false, null)) {
            for (library in listOf(null, LibraryState("id", false))) {
                for (type in BrowseType.values()) {
                    for (id in listOf("VLLM", "LM", "VLPL1")) {
                        assertEquals(PlaylistAction.Disabled, playlistAction(id, type, false, owned, true, library))
                    }
                }
                for (id in listOf("VLLM", "LM")) {
                    for (listed in listOf(true, false)) {
                        assertEquals(PlaylistAction.Liked, playlistAction(id, BrowseType.PLAYLIST, true, owned, listed, library))
                    }
                }
                val fallback = if (library != null) PlaylistAction.Library else PlaylistAction.Disabled
                assertEquals(fallback, playlistAction("album", BrowseType.ALBUM, true, owned, true, library))
                assertEquals(PlaylistAction.Local, playlistAction("local:1", BrowseType.PLAYLIST, true, owned, true, library))
                assertEquals(PlaylistAction.Local, playlistAction("local:1", BrowseType.PLAYLIST, false, owned, false, library))
                assertEquals(fallback, playlistAction("VLPL1", BrowseType.PLAYLIST, true, owned, false, library))
                val expected = if (owned == true && library == null) PlaylistAction.AddSongs else fallback
                assertEquals(expected, playlistAction("VLPL1", BrowseType.PLAYLIST, true, owned, true, library))
            }
        }
    }

    @Test fun savedAndUnsavedAlwaysUseLibraryEvenWithWrongOwnership() {
        for (saved in listOf(true, false)) {
            for (owned in listOf(true, false)) {
                assertEquals("saved=$saved", PlaylistAction.Library,
                    playlistAction("VLPL1", BrowseType.PLAYLIST, true, owned, true, library = LibraryState("PL1", saved)))
            }
        }
    }

    @Test fun addEndpointsAreExclusive() {
        for (id in listOf("VLLM", "LM", "VLPL1")) {
            val action = playlistAction(id, BrowseType.PLAYLIST, true, true, true, null)
            val calls = mutableListOf<String>()
            action.dispatchAdd({ calls.add("rate") }, { calls.add("edit") })
            assertEquals(listOf(if (id == "VLPL1") "edit" else "rate"), calls)
        }
    }

    @Test fun onlyConfirmedAddsAndDuplicatesTick() {
        assertEquals(AddRow.Added, addResult(1, 0, 0))
        assertEquals(AddRow.Added, addResult(0, 1, 0))
        assertEquals(AddRow.Ready, addResult(0, 0, 1))
        assertEquals(AddRow.Ready, addResult(0, 0, 0))
        assertEquals(AddRow.Added, addRow(true, null))
        assertEquals(AddRow.Adding, addRow(false, AddRow.Adding))
        assertEquals(AddRow.Ready, addRow(true, AddRow.Added, LikeStatus.INDIFFERENT))
        assertEquals(AddRow.Adding, addRow(false, AddRow.Adding, LikeStatus.LIKE))
        assertEquals(AddRow.Added, addRow(false, null, LikeStatus.LIKE))
    }
}
