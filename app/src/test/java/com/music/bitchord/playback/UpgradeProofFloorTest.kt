package com.music.bitchord.playback

import org.junit.Assert.assertEquals
import org.junit.Test

class UpgradeProofFloorTest {

    private val full = 1L * 1024 * 1024

    private fun floor(fullyBuffered: Boolean, durationMs: Long, positionMs: Long = 0L) =
        UpgradeProofFloor.minBytes(fullyBuffered, durationMs, positionMs, full)

    @Test
    fun `a partly buffered track is held to the full floor`() {
        assertEquals(full, floor(fullyBuffered = false, durationMs = 5_000))
    }

    @Test
    fun `a fully buffered short track is held to 32 kbps of what is left`() {
        assertEquals(80_000L, floor(true, durationMs = 20_000))
        assertEquals(40_000L, floor(true, durationMs = 20_000, positionMs = 10_000))
    }

    @Test
    fun `the floor never drops under 16 KiB or rises over the full floor`() {
        assertEquals(16L * 1024, floor(true, durationMs = 1_000))
        assertEquals(16L * 1024, floor(true, durationMs = 1_000, positionMs = 9_000))
        assertEquals(full, floor(true, durationMs = 600_000))
    }
}
