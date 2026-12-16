package com.music.bitchord.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackForegroundStartTest {

    private class Api35AudioFocusHarness(
        private var foregroundActive: Boolean,
    ) {
        val events = mutableListOf<String>()
        var playWhenReady = false
            private set
        var state = "PAUSED"
            private set

        fun triggerPlayFromMediaId(
            castActive: Boolean = false,
            hasPlayableItems: Boolean = true,
            allowForegroundStart: Boolean = true,
        ): Boolean {
            val promoted = PlaybackForegroundStart.prepareBeforePlay(
                isForegroundActive = foregroundActive,
                castActive = castActive,
                hasPlayableItems = hasPlayableItems,
            ) {
                events += "startForeground"
                if (!allowForegroundStart) {
                    throw IllegalStateException("ForegroundServiceStartNotAllowedException")
                }
                foregroundActive = true
            }

            playWhenReady = true
            events += "requestAudioFocus"
            // Models Android 15 (API 35+, targetSdk >= 35) HardeningEnforcer /
            // AudioFocusManager: background focus requests fail unless an audio
            // foreground service is already active, resetting playWhenReady = false.
            if (!foregroundActive) {
                playWhenReady = false
                state = "PAUSED"
            } else {
                state = "PLAYING"
            }
            return promoted
        }
    }

    @Test
    fun `background playFromMediaId promotes service before ExoPlayer requests audio focus`() {
        val harness = Api35AudioFocusHarness(foregroundActive = false)

        val promoted = harness.triggerPlayFromMediaId(
            castActive = false,
            hasPlayableItems = true,
        )

        assertTrue(promoted)
        assertTrue(harness.playWhenReady)
        assertEquals("PLAYING", harness.state)
        assertEquals(listOf("startForeground", "requestAudioFocus"), harness.events)
    }

    @Test
    fun `foreground promotion is skipped when already active, casting, or queue is empty`() {
        assertFalse(
            PlaybackForegroundStart.shouldPromoteBeforePlay(
                isForegroundActive = true,
                castActive = false,
                hasPlayableItems = true,
            ),
        )
        assertFalse(
            PlaybackForegroundStart.shouldPromoteBeforePlay(
                isForegroundActive = false,
                castActive = true,
                hasPlayableItems = true,
            ),
        )
        assertFalse(
            PlaybackForegroundStart.shouldPromoteBeforePlay(
                isForegroundActive = false,
                castActive = false,
                hasPlayableItems = false,
            ),
        )
    }

    @Test
    fun `foreground start restriction exception is caught without aborting play dispatch`() {
        val harness = Api35AudioFocusHarness(foregroundActive = false)

        val promoted = harness.triggerPlayFromMediaId(
            castActive = false,
            hasPlayableItems = true,
            allowForegroundStart = false,
        )

        assertFalse(promoted)
        assertEquals(listOf("startForeground", "requestAudioFocus"), harness.events)
    }
}
