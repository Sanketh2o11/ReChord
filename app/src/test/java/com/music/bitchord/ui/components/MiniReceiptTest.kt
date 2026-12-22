package com.music.bitchord.ui.components

import com.music.bitchord.data.model.Song
import org.junit.Assert.assertEquals
import org.junit.Test

class MiniReceiptTest {
    private val song = Song(videoId = "a", title = "Track", artist = "Artist", thumbnailUrl = null)

    @Test fun waitsForLikeThenDismissesOnRollback() {
        assertEquals(MiniReceipt.Pending, MiniReceipt.Pending.update(song, song, false))
        val shown = MiniReceipt.Pending.update(song, song, true)
        assertEquals(MiniReceipt.Visible, shown)
        assertEquals(null, shown?.update(song, song, false))
    }

    @Test fun changingTrackOrLosingEligibilityDismissesEvenWhilePending() {
        for (state in MiniReceipt.values()) {
            assertEquals(null, state.update(song, song.copy(videoId = "b"), true))
            assertEquals(null, state.update(song, song.copy(localUri = "file:///b"), true))
            assertEquals(null, state.update(song, null, false))
        }
    }
}
