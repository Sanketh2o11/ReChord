package com.music.bitchord.playback.cast

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FollowsSpeakerTest {
    @Test
    fun `a late report about an older song is not followed while loading`() {
        assertFalse(followsSpeaker(loading = true, speakerId = "b", phoneId = "d"))
    }

    @Test
    fun `the speaker moving on by itself is followed`() {
        assertTrue(followsSpeaker(loading = false, speakerId = "b", phoneId = "a"))
        assertFalse(followsSpeaker(loading = false, speakerId = "a", phoneId = "a"))
        assertFalse(followsSpeaker(loading = false, speakerId = "", phoneId = "a"))
    }
}
