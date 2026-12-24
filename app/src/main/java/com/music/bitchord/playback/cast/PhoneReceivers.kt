package com.music.bitchord.playback.cast

import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer

/** What a receiver was playing when another output took over. */
internal class Handoff(val mediaId: String, val positionMs: Long, val playing: Boolean)

/** Moving music to and from the receivers that keep the phone's queue: Cast and the watch. Main thread. */
internal class PhoneReceivers(
    private val player: () -> ExoPlayer?,
    /** The composite the service's player listeners report to. */
    private val speakers: () -> Speakers,
    private val receivers: () -> List<RemoteSpeaker>,
    /** Readies the service for a new queue; false refuses it. */
    private val beforeLoad: () -> Boolean = { true },
) {
    /** Whether a receiver, not the phone, has the music. */
    val chosen: Boolean get() = receivers().any { it.active }

    /** Replaces the queue of the receiver that has the music. False: not taken, the phone plays it. */
    fun load(items: List<MediaItem>, index: Int, positionMs: Long, playing: Boolean, repeatMode: Int): Boolean {
        val player = player() ?: return false
        if (!chosen || !beforeLoad()) return false
        val speakers = speakers()
        // Told of the swap itself, a receiver would load the song at 0 and playing.
        speakers.quietly {
            player.playWhenReady = false
            player.repeatMode = repeatMode
            player.setMediaItems(items, index, positionMs)
        }
        val item = player.currentMediaItem ?: return true
        speakers.restoreQueueCurrent(item, positionMs, playing)
        return true
    }

    /** The receiver's place, having let go of it; null when none has the music or [accept] refuses it. */
    fun handOff(accept: (String) -> Boolean): Handoff? {
        val player = player() ?: return null
        val local = player.currentMediaItem?.mediaId
        val from = receivers().firstOrNull { it.active } ?: return null
        val handoff = Handoff(from.mediaId ?: local ?: return null, from.positionMs, from.playWhenReady)
        if (!accept(handoff.mediaId)) return null
        receivers().forEach { it.letGo() }
        return handoff
    }
}
