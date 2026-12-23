package com.music.bitchord.ui

import com.music.bitchord.data.model.Song
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class PlaylistAddsTest {
    private val first = Song("1", "First", "Artist", null)
    private val later = Song("2", "Later", "Artist", null)

    @Test fun duplicateOnLaterPageDoesNotWrite() = runBlocking {
        val result = addMissingSongs(listOf(later), listOf(first), partial = true,
            read = { listOf(first, later) },
            add = { error("Duplicate write") },
        )
        assertEquals(PlaylistAdds(0, 1, 0), result)
    }

    @Test fun failedCompleteReadBlocksUnknownSongs() = runBlocking {
        val result = addMissingSongs(listOf(first, later), listOf(first), partial = true,
            read = { null },
            add = { error("Unverified write") },
        )
        assertEquals(PlaylistAdds(0, 1, 1), result)
    }

    @Test fun loadedPageNeedsNoRead() = runBlocking {
        val result = addMissingSongs(listOf(first, later), listOf(first), partial = false,
            read = { error("Unexpected fetch") },
            add = { assertEquals(listOf(later), it); true },
        )
        assertEquals(PlaylistAdds(1, 1, 0), result)
    }

    @Test fun unopenedPlaylistKeepsBestEffortFallback() = runBlocking {
        val result = addMissingSongs(listOf(first), null, partial = false,
            read = { null }, add = { true },
        )
        assertEquals(PlaylistAdds(1, 0, 0), result)
    }
}
