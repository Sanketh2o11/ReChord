package com.music.bitchord.ui.components

import com.music.bitchord.data.model.HomeShelf
import com.music.bitchord.data.model.ShelfItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LikedMusicCoverTest {
    private fun shelf(id: String, url: String?, title: String = "Liked Music") =
        HomeShelf("Playlist", listOf(ShelfItem(title, "", url, null, id)))

    @Test fun usesAccountArtRegardlessOfLanguageOrDuplicateTitles() {
        val shelves = listOf(shelf("VLother", "unrelated"), shelf("VLLM", "cover", "Favoris"))
        assertEquals("cover", shelves.likedMusicCover())
    }

    @Test fun acceptsShortIdAndSkipsMissingImages() {
        assertEquals("art", listOf(shelf("VLLM", " "), shelf("LM", "art")).likedMusicCover())
    }

    @Test fun neverBorrowsAnotherPlaylistsArtwork() {
        assertNull(listOf(shelf("VLLM", null), shelf("VLother", "wrong")).likedMusicCover())
    }
}
