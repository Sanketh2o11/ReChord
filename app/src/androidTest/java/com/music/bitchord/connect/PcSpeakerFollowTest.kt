package com.music.bitchord.connect

import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.music.bitchord.playback.QueueShuffle
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** [PcSpeaker] against a real player and a recorded wire. No PC and no network. */
@RunWith(AndroidJUnit4::class)
class PcSpeakerFollowTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val sent = mutableListOf<ConnectMessage>()
    private lateinit var player: ExoPlayer
    private lateinit var speaker: PcSpeaker
    private var shuffleWas = false

    private val first = ConnectTrack(id = "qaTrack0001", title = "One")
    private val second = ConnectTrack(id = "qaTrack0002", title = "Two")
    private val playing = State(active = true, playing = true, track = first, positionMs = 5_000)

    @Before
    fun build() = onMain {
        shuffleWas = QueueShuffle.enabled.value
        QueueShuffle.setEnabled(false)
        player = ExoPlayer.Builder(instrumentation.targetContext).build()
        speaker = PcSpeaker(
            localPlayer = { player },
            send = { _, message -> sent.add(message) },
            notPortable = {},
            onChanged = {},
        )
    }

    @After
    fun release() = onMain {
        player.release()
        QueueShuffle.setEnabled(shuffleWas)
    }

    @Test
    fun followingAPlayingPcTakesItsQueueAndSendsNothing() = onMain {
        speaker.attach("pc", playing, Queue(listOf(first, second), 0))

        assertTrue(speaker.active)
        assertEquals("pc", speaker.peerId)
        assertTrue("the PC is playing", speaker.playWhenReady)
        assertFalse("the phone stays quiet", player.playWhenReady)
        assertEquals(2, player.mediaItemCount)
        assertEquals(first.id, player.currentMediaItem?.mediaId)
        assertEquals(emptyList<ConnectMessage>(), sent)
    }

    @Test
    fun aPhoneThatIsPlayingIsNotTakenOver() = onMain {
        player.setMediaItem(item("qaPhone0001"))
        player.prepare()
        player.play()

        speaker.attach("pc", playing, Queue(listOf(first), 0))

        assertFalse(speaker.active)
        assertEquals("qaPhone0001", player.currentMediaItem?.mediaId)
        assertEquals(emptyList<ConnectMessage>(), sent)
    }

    @Test
    fun aSongTappedWhileThePcIsTheSpeakerIsLoadedThere() = onMain {
        speaker.attach("pc", playing, Queue(listOf(first, second), 0))
        val tapped = item("qaTapped001")
        player.setMediaItems(listOf(tapped), 0, 0L)

        // The service reports the new timeline first, then the transition.
        speaker.onLocalQueueChanged()
        assertEquals(emptyList<ConnectMessage>(), sent)
        speaker.onLocalTransition(tapped, Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED)

        val load = sent.single() as Load
        assertEquals(listOf("qaTapped001"), load.tracks.map { it.id })
        assertEquals(0L, load.positionMs)
        assertTrue(load.playing)
    }

    private fun item(id: String) =
        MediaItem.Builder().setMediaId(id).setUri("file:///qa-not-there.wav").build()

    private fun onMain(block: () -> Unit) {
        // Hand assertion failures back to the test thread instead of crashing the app's.
        var failure: Throwable? = null
        instrumentation.runOnMainSync { runCatching(block).onFailure { failure = it } }
        failure?.let { throw it }
    }
}
