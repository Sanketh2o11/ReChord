package com.music.bitchord.playback.cast

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayReloadsTest {

    @Test
    fun aReceiverLeftWithNothingIsLoadedAgain() {
        assertTrue(playReloads(waiting = false, receiverIdle = true))
    }

    @Test
    fun aLoadOnItsWayOrAHeldSongIsOnlyPlayed() {
        assertFalse(playReloads(waiting = true, receiverIdle = true))
        assertFalse(playReloads(waiting = false, receiverIdle = false))
    }
}
