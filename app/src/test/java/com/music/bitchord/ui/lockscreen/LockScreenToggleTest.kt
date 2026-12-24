package com.music.bitchord.ui.lockscreen

import org.junit.Assert.assertEquals
import org.junit.Test

class LockScreenToggleTest {
    private fun toggle(on: Boolean, granted: Boolean): List<String> {
        val calls = mutableListOf<String>()
        LockScreenAccess.requestEnabled(on, granted, { calls += "set $it" }) { calls += "ask" }
        return calls
    }

    @Test fun turningOnWithoutPermissionAsksAndStaysOff() {
        assertEquals(listOf("ask"), toggle(on = true, granted = false))
    }

    @Test fun turningOnWithPermissionEnables() {
        assertEquals(listOf("set true"), toggle(on = true, granted = true))
    }

    @Test fun turningOffNeverAsks() {
        assertEquals(listOf("set false"), toggle(on = false, granted = false))
        assertEquals(listOf("set false"), toggle(on = false, granted = true))
    }
}
