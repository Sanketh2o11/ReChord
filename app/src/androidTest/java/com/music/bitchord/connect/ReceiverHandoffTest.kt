package com.music.bitchord.connect

import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.music.bitchord.playback.cast.CastSink
import com.music.bitchord.playback.cast.PhoneReceivers
import com.music.bitchord.playback.cast.RemoteSpeaker
import com.music.bitchord.playback.cast.Speakers
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** A PC's song going to the TV or watch, and their place going to the PC. No devices and no network. */
@RunWith(AndroidJUnit4::class)
class ReceiverHandoffTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val receiver = FakeReceiver()
    private val speakers = Speakers(listOf(receiver))
    private var casting = false
    private lateinit var player: ExoPlayer
    private lateinit var receivers: PhoneReceivers

    @Before
    fun build() = onMain {
        player = ExoPlayer.Builder(instrumentation.targetContext).build()
        player.setMediaItems(listOf(item("qaPhone0001")), 0, 7_000L)
        // The player reports to the receivers as the service does.
        player.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) =
                speakers.onLocalTransition(mediaItem, reason)

            override fun onTimelineChanged(timeline: Timeline, reason: Int) {
                if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) speakers.onLocalQueueChanged()
            }

            override fun onRepeatModeChanged(repeatMode: Int) = speakers.onLocalRepeatChanged(repeatMode)
        })
        receivers = PhoneReceivers({ player }, { speakers }, { listOf(receiver) }, { casting })
    }

    @After
    fun release() = onMain { player.release() }

    @Test
    fun theReceiverWithTheMusicGetsOneLoadAtTheAskedPlace() = onMain {
        receiver.active = true

        assertTrue(load(playing = false))

        assertEquals(listOf("load qaTrack0002 42000 false"), receiver.calls)
        assertEquals("qaTrack0002", player.currentMediaItem?.mediaId)
        assertEquals(42_000L, player.currentPosition)
        assertEquals(Player.REPEAT_MODE_ALL, player.repeatMode)
        assertFalse(player.playWhenReady)
    }

    @Test
    fun aReceiverStillConnectingTakesTheNewSongAndThePhoneStaysQuiet() = onMain {
        casting = true
        player.playWhenReady = true

        assertTrue(load(playing = true))

        assertEquals("qaTrack0002" to true, receiver.arrival)
        assertEquals("qaTrack0002", player.currentMediaItem?.mediaId)
        assertFalse(player.playWhenReady)
    }

    @Test
    fun withThePhoneAsOutputTheQueueIsLeftToTheOrdinaryPath() = onMain {
        assertFalse(load(playing = true))

        assertEquals("qaPhone0001", player.currentMediaItem?.mediaId)
        assertEquals(emptyList<String>(), receiver.calls)
    }

    /** A session that could not be set up, or is ending, never brings the receiver. */
    @Test
    fun aChosenReceiverThatIsNotThereDoesNotKeepThePcsSong() = onMain {
        casting = true

        assertFalse(load(playing = true))

        assertEquals("qaPhone0001", player.currentMediaItem?.mediaId)
        assertNull(receiver.arrival)
    }

    @Test
    fun thePcStartsWhereTheReceiverWasNotWhereThePhoneWasPaused() = onMain {
        player.setMediaItems(listOf(item("qaTrack0001"), item("qaTrack0002")), 0, 7_000L)
        receiver.active = true
        receiver.mediaId = "qaTrack0002"
        receiver.positionMs = 90_000L
        receiver.playWhenReady = true
        receiver.calls.clear()
        val sent = mutableListOf<ConnectMessage>()
        val pc = PcSpeaker({ player }, { _, message -> sent.add(message) }, {}, {})

        pc.start("pc", receivers.handOff(::isPortable))

        val load = sent.single() as Load
        assertEquals("qaTrack0002", load.tracks[load.index].id)
        assertEquals(90_000L, load.positionMs)
        assertTrue(load.playing)
        assertFalse(receiver.active)
        assertFalse(player.playWhenReady)
    }

    @Test
    fun aSongStillWaitingForItsReceiverGoesToThePcStillToPlay() = onMain {
        casting = true
        load(playing = true)

        val handoff = receivers.handOff(::isPortable)

        assertEquals("qaTrack0002", handoff?.mediaId)
        assertEquals(true, handoff?.playing)
        assertNull(receiver.arrival)
    }

    @Test
    fun aSongThePcCannotPlayDoesNotTakeItFromTheReceiver() = onMain {
        receiver.active = true
        receiver.mediaId = "content://local/1"

        assertNull(receivers.handOff(::isPortable))

        assertTrue(receiver.active)
    }

    private fun load(playing: Boolean) = receivers.load(
        listOf(item("qaTrack0001"), item("qaTrack0002")), 1, 42_000L, playing, Player.REPEAT_MODE_ALL,
    )

    private fun item(id: String) =
        MediaItem.Builder().setMediaId(id).setUri("file:///qa-not-there.wav").build()

    private fun onMain(block: () -> Unit) {
        // Hand assertion failures back to the test thread instead of crashing the app's.
        var failure: Throwable? = null
        instrumentation.runOnMainSync { runCatching(block).onFailure { failure = it } }
        failure?.let { throw it }
    }

    /** A Cast or watch receiver that only writes down what it is told. */
    private class FakeReceiver : RemoteSpeaker {
        val calls = mutableListOf<String>()
        var arrival: Pair<String, Boolean>? = null
        override var sink: CastSink? = null
        override var active = false
        override var mediaId: String? = null
        override var playWhenReady = false
        override var positionMs = 0L
        override val isPlaying = false
        override val playbackState = Player.STATE_READY
        override val durationMs = 200_000L
        override val deviceVolume = 0
        override fun play() = Unit
        override fun pause() = Unit
        override fun seekTo(positionMs: Long) = Unit
        override fun setVolume(fraction: Float) = Unit

        override fun restoreQueueCurrent(item: MediaItem?, positionMs: Long, playWhenReady: Boolean): Boolean {
            calls.add("load ${item?.mediaId} $positionMs $playWhenReady")
            return true
        }

        override fun playOnArrival(mediaId: String, playing: Boolean) {
            arrival = mediaId to playing
        }

        override fun arrivalPlay(mediaId: String): Boolean? = arrival?.takeIf { it.first == mediaId }?.second

        override fun letGo() {
            active = false
            arrival = null
        }

        override fun onLocalTransition(item: MediaItem?, reason: Int) {
            if (active) calls.add("transition")
        }

        override fun onLocalQueueChanged() {
            if (active) calls.add("queue")
        }

        override fun onLocalRepeatChanged(repeatMode: Int) {
            if (active) calls.add("repeat")
        }

        override fun onLocalStartedPlaying(player: Player) = Unit
    }
}
