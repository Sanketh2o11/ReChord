package com.music.bitchord.playback.cast

import org.junit.Assert.assertEquals
import org.junit.Test

class ExpectedLoadTest {

    @Test
    fun anAcceptedLoadTheReceiverCannotPlayHasFailed() {
        assertEquals(ExpectedLoad.FAILED, expectedLoad(true, "new", "new", idleWithError = true))
    }

    /** An idle receiver often names no track at all. */
    @Test
    fun anErrorWithNoTrackNamedAfterAcceptanceHasFailed() {
        assertEquals(ExpectedLoad.FAILED, expectedLoad(true, "new", null, idleWithError = true))
    }

    @Test
    fun anErrorBeforeTheLoadIsAcceptedIsTheOldTracks() {
        assertEquals(ExpectedLoad.IGNORE, expectedLoad(false, "new", "old", idleWithError = true))
        assertEquals(ExpectedLoad.IGNORE, expectedLoad(false, "new", null, idleWithError = true))
    }

    @Test
    fun anErrorNamingAnotherTrackIsIgnored() {
        assertEquals(ExpectedLoad.IGNORE, expectedLoad(true, "new", "old", idleWithError = true))
    }

    @Test
    fun aLoadThatWorksIsStillCheckedForItsPlace() {
        assertEquals(ExpectedLoad.CHECK_PLACE, expectedLoad(true, "new", "new", idleWithError = false))
        assertEquals(ExpectedLoad.IGNORE, expectedLoad(true, "new", "old", idleWithError = false))
        assertEquals(ExpectedLoad.IGNORE, expectedLoad(true, "new", null, idleWithError = false))
    }
}
