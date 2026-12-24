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
}
