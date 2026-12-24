package com.music.bitchord.connect

import android.os.SystemClock
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.music.bitchord.playback.QueueShuffle
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Following a PC that has shuffle on, from a phone that has it off, must not change
 * the PC. Expected to FAIL at 26becfe75: the phone sends its own shuffle flag.
 */
@RunWith(AndroidJUnit4::class)
class PcSpeakerShuffleTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val sent = mutableListOf<ConnectMessage>()
    private lateinit var player: ExoPlayer
    private lateinit var speaker: PcSpeaker
    private var shuffleWas = false

    private val track = ConnectTrack(id = "qaTrack0001", title = "One")
    private val shuffled = State(active = true, playing = true, track = track, shuffle = true)

    @Before
    fun follow() = instrumentation.runOnMainSync {
        shuffleWas = QueueShuffle.enabled.value
        QueueShuffle.setEnabled(false)
        player = ExoPlayer.Builder(instrumentation.targetContext).build()
        speaker = PcSpeaker({ player }, { _, message -> sent.add(message) }, {}, {})
        speaker.attach("pc", shuffled, Queue(listOf(track), 0))
    }

    @After
    fun release() = instrumentation.runOnMainSync {
        player.release()
        QueueShuffle.setEnabled(shuffleWas)
    }

    @Test
    fun laterReportsDoNotPushThePhonesShuffle() {
        instrumentation.runOnMainSync { speaker.onState(shuffled) }
        SystemClock.sleep(3_500) // past PcSpeaker's 3 s settling time
        instrumentation.runOnMainSync { speaker.onState(shuffled) }

        assertEquals(emptyList<ConnectMessage>(), sent)
    }

    @Test
    fun aQueueChangeOnThePhoneDoesNotPushItsShuffle() {
        instrumentation.runOnMainSync { speaker.onLocalQueueChanged() }

        assertEquals(emptyList<ConnectMessage>(), sent)
    }
}
