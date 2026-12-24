package com.music.bitchord.playback

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** "Replace music videos with tracks" against a PC's queue that is only being followed. */
class MusicVideoReplacementTest {

    /** A swapped row has a new id, which the PC would be told to load from the start. */
    @Test
    fun aFollowedPcsQueueIsNeverRewritten() {
        assertFalse(shouldReplaceMusicVideos(settingActive = true, followingPeer = true))
    }

    @Test
    fun thePhonesOwnQueueFollowsTheSetting() {
        assertTrue(shouldReplaceMusicVideos(settingActive = true, followingPeer = false))
        assertFalse(shouldReplaceMusicVideos(settingActive = false, followingPeer = false))
    }
}
