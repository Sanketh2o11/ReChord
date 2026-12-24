package com.music.bitchord.connect

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** What a paired computer is told while the phone's music sounds somewhere else. */
class ConnectOutputTest {

    private fun output(pc: Boolean = false, cast: Boolean = false, watch: Boolean = false) =
        connectOutput(pcSpeaker = pc, casting = cast, watch = watch)

    @Test
    fun aTvOrWatchAsSpeakerIsStillThisPhonesPlayback() {
        assertTrue(output(cast = true).reportsPlayback)
        assertTrue(output(watch = true).reportsPlayback)
    }

    @Test
    fun theComputerChangesTheVolumeOfWhatIsSounding() {
        assertEquals(ConnectOutput.CAST, output(cast = true).volumeOf)
        assertEquals(ConnectOutput.WATCH, output(watch = true).volumeOf)
        assertEquals(ConnectOutput.PHONE, output().volumeOf)
    }

    /** As before: the computer playing the phone's music is told nothing is playing here. */
    @Test
    fun theComputerAsSpeakerChangesNothing() {
        // Even while a receiver is still letting go.
        val pc = output(pc = true, cast = true)
        assertFalse(pc.reportsPlayback)
        assertEquals(ConnectOutput.PHONE, pc.volumeOf)
        assertTrue(output().reportsPlayback)
    }

    @Test
    fun `a TV that was not set up leaves the phone as the output`() {
        assertEquals(
            ConnectOutput.PHONE,
            connectOutput(pcSpeaker = false, casting = true, watch = false, castReady = false),
        )
    }

    @Test
    fun `an unknown watch volume leaves the computer's slider where it was`() {
        assertEquals(0.6f, watchVolumeForPc(level = null, lastSent = 0.6f, phone = 0.3f), 0f)
        assertEquals(0.3f, watchVolumeForPc(level = null, lastSent = null, phone = 0.3f), 0f)
        assertEquals(0.5f, watchVolumeForPc(level = 5 to 10, lastSent = 0.6f, phone = 0.3f), 0f)
    }
}
