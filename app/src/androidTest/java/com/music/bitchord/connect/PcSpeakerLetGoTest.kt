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

/** What ending a follow does to the PC and to the phone's own queue. No PC and no network. */
@RunWith(AndroidJUnit4::class)
class PcSpeakerLetGoTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val sent = mutableListOf<ConnectMessage>()
    private val follows = mutableListOf<Boolean>()
    private lateinit var player: ExoPlayer
    private lateinit var speaker: PcSpeaker
    private var shuffleWas = false

    private val first = ConnectTrack(id = "qaTrack0001", title = "One")
    private val second = ConnectTrack(id = "qaTrack0002", title = "Two")
    private val playing = State(active = true, playing = true, track = first, positionMs = 5_000)
    private val queue = Queue(listOf(first, second), 0)
    private val letGo = listOf(Control("pause"), Release(stop = true))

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
            onFollowChanged = { follows.add(it) },
        )
        // The phone's own paused queue.
        player.setMediaItems(listOf(item("qaPhone0001"), item("qaPhone0002")), 1, 7_000L)
        player.repeatMode = Player.REPEAT_MODE_ONE
    }

    @After
    fun release() = onMain {
        player.release()
        QueueShuffle.setEnabled(shuffleWas)
    }

    /** The service keeps its AutoPlay off the queue exactly while this flag is set. */
    @Test
    fun followingLastsUntilThePhoneSendsItsOwnMusic() = onMain {
        speaker.attach("pc", playing, queue)
        assertTrue(speaker.following)

        tap("qaTapped001")

        assertFalse(speaker.following)
        assertEquals(listOf(true, false), follows)
    }

    @Test
    fun movingAlongTheFollowedQueueSendsNothing() = onMain {
        speaker.attach("pc", playing, queue)
        speaker.onState(playing.copy(track = second, positionMs = 0))
        speaker.onLocalTransition(player.currentMediaItem, Player.MEDIA_ITEM_TRANSITION_REASON_SEEK)

        assertEquals(second.id, player.currentMediaItem?.mediaId)
        assertEquals(emptyList<ConnectMessage>(), sent)
    }

    @Test
    fun endingAFollowLeavesThePcAloneAndBringsThePausedQueueBack() = onMain {
        speaker.attach("pc", playing, queue)
        speaker.stop(false, PcSpeaker.StopReason.ENDED)

        assertEquals(emptyList<ConnectMessage>(), sent)
        assertFalse(speaker.active)
        assertPhoneQueueIsBack()
    }

    @Test
    fun aPcThatLeavesTheNetworkGivesThePausedQueueBack() = onMain {
        speaker.attach("pc", playing, queue)
        speaker.onPeerGone()

        assertPhoneQueueIsBack()
    }

    @Test
    fun aFollowedPcHandingItsMusicOverGetsNothingBack() = onMain {
        speaker.attach("pc", playing, queue)
        speaker.onPeerLoad()

        assertFalse(speaker.active)
        assertEquals(emptyList<ConnectMessage>(), sent)
    }

    @Test
    fun takingTheMusicOverKeepsThePcsQueueAndStopsThePc() = onMain {
        speaker.attach("pc", playing, queue)
        speaker.stop(false)

        assertEquals(letGo, sent)
        assertEquals(listOf(first.id, second.id), ids())
    }

    @Test
    fun endingAfterThePhoneSentItsOwnMusicStillStopsThePc() = onMain {
        speaker.attach("pc", playing, queue)
        tap("qaTapped001")
        sent.clear()

        speaker.stop(false, PcSpeaker.StopReason.ENDED)

        assertEquals(letGo, sent)
        assertEquals(listOf("qaTapped001"), ids())
    }

    /** What a new Cast session does first: the receiver reads this player next. */
    @Test
    fun takingBackAPlayingFollowedPcLeavesThePhoneAtItsSongAndPlace() = onMain {
        speaker.attach("pc", playing, queue)
        speaker.stop(resumeHere = true)

        assertEquals(letGo, sent)
        assertTrue(player.playWhenReady)
        assertEquals(first.id, player.currentMediaItem?.mediaId)
        assertTrue(player.currentPosition >= playing.positionMs)
    }

    @Test
    fun aLateReportOrDropFromATakenBackPcChangesNothing() = onMain {
        speaker.attach("pc", playing, queue)
        speaker.stop(resumeHere = true)
        player.pause()
        sent.clear()

        speaker.onState(playing.copy(track = second, positionMs = 0))
        speaker.onQueue(queue)
        speaker.onPeerGone()

        assertFalse(speaker.active)
        assertFalse(player.playWhenReady)
        assertEquals(first.id, player.currentMediaItem?.mediaId)
        assertEquals(listOf(first.id, second.id), ids())
        assertEquals(emptyList<ConnectMessage>(), sent)
    }

    @Test
    fun tappingThePcsSongInAnotherListMakesThatListThePhonesOwn() = onMain {
        speaker.attach("pc", playing, queue)
        tap(first.id)
        assertFalse(speaker.following)

        speaker.onPeerGone()

        assertEquals(listOf(first.id), ids())
        assertEquals(listOf(true, false), follows)
    }

    private fun assertPhoneQueueIsBack() {
        assertEquals(listOf("qaPhone0001", "qaPhone0002"), ids())
        assertEquals(1, player.currentMediaItemIndex)
        assertEquals(7_000L, player.currentPosition)
        assertEquals(Player.REPEAT_MODE_ONE, player.repeatMode)
        assertFalse(player.playWhenReady)
    }

    /** A song picked on the phone, reported as the service would. */
    private fun tap(id: String) {
        val tapped = item(id)
        player.setMediaItems(listOf(tapped), 0, 0L)
        speaker.onLocalQueueChanged()
        speaker.onLocalTransition(tapped, Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED)
    }

    private fun ids() = (0 until player.mediaItemCount).map { player.getMediaItemAt(it).mediaId }

    private fun item(id: String) =
        MediaItem.Builder().setMediaId(id).setUri("file:///qa-not-there.wav").build()

    private fun onMain(block: () -> Unit) {
        // Hand assertion failures back to the test thread instead of crashing the app's.
        var failure: Throwable? = null
        instrumentation.runOnMainSync { runCatching(block).onFailure { failure = it } }
        failure?.let { throw it }
    }
}
