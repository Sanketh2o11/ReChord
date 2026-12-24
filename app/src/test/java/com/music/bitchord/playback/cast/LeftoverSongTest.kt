package com.music.bitchord.playback.cast

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LeftoverSongTest {
    private val song = LeftoverSong().apply { loadFailed() }

    @Test
    fun `the old song is stopped again until the receiver is empty`() {
        assertTrue(song.stillThere(idle = false, reportedId = "old", phoneId = "new"))
        assertTrue(song.stillThere(idle = false, reportedId = "next-old", phoneId = "new"))
        assertTrue(song.held)
        assertFalse(song.stillThere(idle = true, reportedId = null, phoneId = "new"))
        assertFalse(song.held)
    }

    @Test
    fun `a load that did arrive is left playing`() {
        assertTrue(song.held)
        assertFalse(song.stillThere(idle = false, reportedId = "new", phoneId = "new"))
        assertFalse(song.held)
    }

    @Test
    fun `a newer load ends the watch for the old song`() {
        assertTrue(song.held)
        song.clear()
        assertFalse(song.stillThere(idle = false, reportedId = "old", phoneId = "new"))
    }
}
