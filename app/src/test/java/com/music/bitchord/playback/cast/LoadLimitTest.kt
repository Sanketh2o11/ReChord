package com.music.bitchord.playback.cast

import androidx.media3.common.Player
import org.junit.Assert.assertEquals
import org.junit.Test

class LoadLimitTest {

    private val later = mutableListOf<() -> Unit>()
    private val limit = LoadLimit { _, run -> later.add(run) }
    private var givenUp = 0

    private fun start(song: String = "a") = limit.start(song) { givenUp++ }
    private fun movedTo(song: String, state: Int) = limit.movedTo(song, state) { givenUp++ }
    private fun timePasses() = later.toList().also { later.clear() }.forEach { it() }
    /** Only the oldest wait reaches its limit. */
    private fun oldestExpires() = later.removeAt(0).invoke()

    @Test
    fun anUnansweredLoadIsGivenUp() {
        start()
        timePasses()

        assertEquals(1, givenUp)
    }

    @Test
    fun aSongThatStartedIsNotGivenUpForALaterRebuffer() {
        start()
        limit.heard("a", Player.STATE_READY)
        limit.heard("a", Player.STATE_BUFFERING)
        timePasses()

        assertEquals(0, givenUp)
    }

    @Test
    fun anotherSongBeingReadyDoesNotEndTheWait() {
        start("b")
        limit.heard("a", Player.STATE_READY)
        timePasses()

        assertEquals(1, givenUp)
    }

    @Test
    fun onlyTheNewestLoadCounts() {
        start()
        start("b")
        oldestExpires()

        assertEquals(0, givenUp)
        timePasses()
        assertEquals(1, givenUp)
    }

    @Test
    fun aCancelledWaitDoesNothing() {
        start()
        limit.cancel()
        timePasses()

        assertEquals(0, givenUp)
    }

    @Test
    fun aSongTheSpeakerWentOnToGetsItsOwnWait() {
        start("a")
        movedTo("b", Player.STATE_BUFFERING)
        oldestExpires()

        assertEquals(0, givenUp)
        timePasses()
        assertEquals(1, givenUp)
    }

    @Test
    fun aSongTheSpeakerWentOnToAndStartedIsNotGivenUp() {
        start("a")
        movedTo("b", Player.STATE_READY)
        timePasses()

        assertEquals(0, givenUp)
    }

    @Test
    fun afterGivingUpBufferingReadsAsPausedUntilTheSongIsReady() {
        start()
        assertEquals(Player.STATE_BUFFERING, limit.reads(Player.STATE_BUFFERING))
        timePasses()

        assertEquals(Player.STATE_IDLE, limit.reads(Player.STATE_BUFFERING))
        limit.heard("a", Player.STATE_BUFFERING)
        assertEquals(Player.STATE_IDLE, limit.reads(Player.STATE_BUFFERING))

        limit.heard("a", Player.STATE_READY)
        assertEquals(Player.STATE_BUFFERING, limit.reads(Player.STATE_BUFFERING))
    }
}
