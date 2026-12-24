package com.music.bitchord.playback.cast

import org.junit.Assert.assertEquals
import org.junit.Test

class LoadLimitTest {

    private val later = mutableListOf<() -> Unit>()
    private val limit = LoadLimit { _, run -> later.add(run) }
    private var waiting = true
    private var givenUp = 0

    private fun start() = limit.start({ waiting }) { givenUp++ }
    private fun timePasses() = later.toList().also { later.clear() }.forEach { it() }

    @Test
    fun anUnansweredLoadIsGivenUp() {
        start()
        timePasses()

        assertEquals(1, givenUp)
    }

    @Test
    fun anAnsweredLoadIsNot() {
        start()
        waiting = false
        timePasses()

        assertEquals(0, givenUp)
    }

    @Test
    fun onlyTheNewestLoadCounts() {
        start()
        start()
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
}
