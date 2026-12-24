package com.music.bitchord.playback.cast

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PendingPickTest {

    private val pick = PendingPick()

    @Test
    fun aReceiverOvertakenWhileConnectingDoesNotTakeOver() {
        pick.castPicked()
        // Before the framework has even said it is starting.
        pick.otherPicked()
        pick.starting()

        assertFalse(pick.arrived())
    }

    @Test
    fun itsFailureIsNotAnnounced() {
        pick.starting()
        pick.otherPicked()

        assertFalse(pick.failed())
    }

    @Test
    fun pickingTheReceiverAgainBringsItBack() {
        pick.castPicked()
        pick.otherPicked()
        pick.castPicked()

        assertTrue(pick.arrived())
    }

    @Test
    fun aLaterSessionIsNotHeldAgainstAnOldPick() {
        pick.castPicked()
        pick.otherPicked()
        pick.arrived()
        pick.starting()

        assertTrue(pick.arrived())
    }

    @Test
    fun anotherDeviceWithNothingPendingChangesNothing() {
        pick.otherPicked()

        assertTrue(pick.arrived())
    }
}
