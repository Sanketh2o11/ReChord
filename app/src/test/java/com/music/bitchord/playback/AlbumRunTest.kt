package com.music.bitchord.playback

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which neighbours join without a mix while "Mix album tracks" is off. */
class AlbumRunTest {

    @Test
    fun `same album and artist join, whatever the case or spacing`() {
        assertTrue(isSameAlbumRun("Abbey Road", "The Beatles", " abbey road", "the beatles "))
    }

    @Test
    fun `another album or another artist does not`() {
        assertFalse(isSameAlbumRun("Abbey Road", "The Beatles", "Revolver", "The Beatles"))
        assertFalse(isSameAlbumRun("Greatest Hits", "Queen", "Greatest Hits", "ABBA"))
    }

    @Test
    fun `tracks without an album title are never a run`() {
        assertFalse(isSameAlbumRun(null, "Queen", null, "Queen"))
        assertFalse(isSameAlbumRun("", "Queen", "", "Queen"))
    }
}
