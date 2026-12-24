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
    /** A Cast receiver is chosen, though it may not have arrived. */
    private val casting: () -> Boolean,
    /** Readies the service for a new queue; false refuses it. */
    private val beforeLoad: () -> Boolean = { true },
) {
    /** Whether a receiver, not the phone, has the music. */
    val chosen: Boolean get() = casting() || receivers().any { it.active }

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
        if (!speakers.restoreQueueCurrent(item, positionMs, playing)) {
            receivers().forEach { it.playOnArrival(item.mediaId, playing) }
        }
        return true
    }

    /** The receiver's place, having let go of it; null when none has the music or [accept] refuses it. */
    fun handOff(accept: (String) -> Boolean): Handoff? {
        val player = player() ?: return null
        val local = player.currentMediaItem?.mediaId
        val from = receivers().firstOrNull { it.active }
        val handoff = if (from != null) {
            Handoff(from.mediaId ?: local ?: return null, from.positionMs, from.playWhenReady)
        } else {
            // Still connecting: the phone's player holds the place, the receiver the intent.
            if (local == null) return null
            val play = receivers().firstNotNullOfOrNull { it.arrivalPlay(local) } ?: return null
            Handoff(local, player.currentPosition.coerceAtLeast(0L), play)
        }
        if (!accept(handoff.mediaId)) return null
        receivers().forEach { it.letGo() }
        return handoff
    }
}
