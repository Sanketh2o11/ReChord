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
    fun load(items: List<MediaItem>, index: Int, positionMs: Long, playing: Boolean, repeatMode: Int): Boolean = false

    /** The receiver's place, having let go of it; null when none has the music or [accept] refuses it. */
    fun handOff(accept: (String) -> Boolean): Handoff? = null
}
