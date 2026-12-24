package com.music.bitchord.ui.lockscreen

import android.media.AudioAttributes
import android.media.AudioManager
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LockScreenInterruptionTest {
    private val music = listOf(AudioAttributes.USAGE_MEDIA)

    @Test fun musicAloneDoesNotInterrupt() {
        assertFalse(LockScreenController.interrupted(AudioManager.MODE_NORMAL, music))
        assertFalse(LockScreenController.interrupted(AudioManager.MODE_NORMAL, emptyList()))
    }

    @Test fun ringingAndCallsInterrupt() {
        for (mode in listOf(AudioManager.MODE_RINGTONE, AudioManager.MODE_IN_CALL, AudioManager.MODE_IN_COMMUNICATION)) {
            assertTrue(LockScreenController.interrupted(mode, music))
        }
    }

    @Test fun alarmAndRingtoneSoundsInterruptInNormalMode() {
        for (usage in listOf(AudioAttributes.USAGE_ALARM, AudioAttributes.USAGE_NOTIFICATION_RINGTONE)) {
            assertTrue(LockScreenController.interrupted(AudioManager.MODE_NORMAL, music + usage))
        }
    }

    @Test fun musicHeldByAudioFocusIsNotPlaying() {
        fun show(playWhenReady: Boolean, held: Boolean, showWhenPaused: Boolean, hasItem: Boolean = true) =
            LockScreenController.hasTrackToShow(hasItem, playWhenReady, held, showWhenPaused)

        assertTrue(show(playWhenReady = true, held = false, showWhenPaused = false))
        assertFalse(show(playWhenReady = true, held = true, showWhenPaused = false))
        assertFalse(show(playWhenReady = true, held = true, showWhenPaused = true))
        assertFalse(show(playWhenReady = false, held = false, showWhenPaused = false))
        assertTrue(show(playWhenReady = false, held = false, showWhenPaused = true))
        assertFalse(show(playWhenReady = true, held = false, showWhenPaused = true, hasItem = false))
    }
}
