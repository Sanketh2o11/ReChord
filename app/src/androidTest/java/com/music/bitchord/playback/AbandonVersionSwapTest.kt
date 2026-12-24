package com.music.bitchord.playback

import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.Job
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** A version swap given up part-way, as when the phone starts following a PC. */
@RunWith(AndroidJUnit4::class)
class AbandonVersionSwapTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private lateinit var active: ExoPlayer
    private lateinit var standby: ExoPlayer

    @Before
    fun build() = onMain {
        active = ExoPlayer.Builder(instrumentation.targetContext).build()
        standby = ExoPlayer.Builder(instrumentation.targetContext).build()
        active.setMediaItems(listOf(item("qaPhone0001"), item("qaPhone0002")), 1, 7_000L)
        standby.setMediaItems(listOf(item("qaPhone0001"), item("qaOtherCut1")), 1, 7_000L)
        // Half-way through the fade.
        active.volume = 0.7f
        standby.volume = 0.7f
    }

    @After
    fun release() = onMain {
        active.release()
        standby.release()
    }

    @Test
    fun aRunningSwapIsCancelledAndCleanedUp() = onMain {
        val job = Job()

        assertTrue(abandonVersionSwap(job, active, standby))

        assertTrue(job.isCancelled)
        assertEquals(0, standby.mediaItemCount)
        assertEquals(1f, standby.volume)
        assertEquals(1f, active.volume)
        // The phone's own song and place are what they were.
        assertEquals("qaPhone0002", active.currentMediaItem?.mediaId)
        assertEquals(7_000L, active.currentPosition)
    }

    @Test
    fun withNoSwapRunningNothingIsTouched() = onMain {
        val finished = Job().apply { complete() }

        assertFalse(abandonVersionSwap(finished, active, standby))
        assertFalse(abandonVersionSwap(null, active, standby))

        assertEquals(2, standby.mediaItemCount)
        assertEquals(0.7f, standby.volume)
        assertEquals(0.7f, active.volume)
    }

    private fun item(id: String) = MediaItem.Builder().setMediaId(id).setUri("bitchord://watch?v=$id").build()

    private fun onMain(block: () -> Unit) {
        // Hand assertion failures back to the test thread instead of crashing the app's.
        var failure: Throwable? = null
        instrumentation.runOnMainSync { runCatching(block).onFailure { failure = it } }
        failure?.let { throw it }
    }
}
