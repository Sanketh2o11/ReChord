package com.music.bitchord.playback.cast

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LeftoverSongTest {
    private fun failed(ids: Set<String> = setOf("old", "next-old"), idle: Boolean = false) =
        LeftoverSong().apply { loadFailed(ids, idle) }

    private val song = failed()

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

    @Test
    fun `an empty receiver is not watched`() {
        for (empty in listOf(failed(idle = true), failed(ids = emptySet()))) {
            assertFalse(empty.held)
            assertFalse(empty.stillThere(idle = false, reportedId = "old", phoneId = "new"))
            assertTrue(empty.missed)
        }
    }

    @Test
    fun `another sender's song is left playing`() {
        assertFalse(song.stillThere(idle = false, reportedId = "theirs", phoneId = "new"))
        assertFalse(song.held)
        assertFalse(song.stillThere(idle = false, reportedId = "old", phoneId = "new"))
        assertTrue(song.missed)
    }

    @Test
    fun `a song with no id is left playing`() {
        assertFalse(song.stillThere(idle = false, reportedId = null, phoneId = "new"))
        assertFalse(song.held)
    }

    @Test
    fun `the load is no longer missed once it shows up or is replaced`() {
        song.stillThere(idle = false, reportedId = "new", phoneId = "new")
        assertFalse(song.missed)
        val replaced = failed()
        replaced.clear()
        assertFalse(replaced.missed)
    }
}
