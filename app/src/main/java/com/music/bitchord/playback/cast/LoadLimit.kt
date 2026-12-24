package com.music.bitchord.playback.cast

import androidx.media3.common.Player

/** How long a speaker may take to start a song. [after] runs a block later, on the caller's thread. */
internal class LoadLimit(private val after: (delayMs: Long, run: () -> Unit) -> Unit) {
    private var generation = 0
    private var song: String? = null

    /** The last wait ran out, and its song has not been ready since. */
    var gaveUp = false
        private set

    /** Replaces any earlier wait. [giveUp] runs unless [mediaId] is heard to have started first. */
    fun start(mediaId: String, giveUp: () -> Unit) {
        val mine = ++generation
        song = mediaId
        gaveUp = false
        after(WAIT_MS) {
            if (mine == generation) {
                gaveUp = true
                giveUp()
            }
        }
    }

    /** The speaker reports [mediaId] in [state]: anything but buffering ends its wait. */
    fun heard(mediaId: String, state: Int) {
        if (mediaId != song || state == Player.STATE_BUFFERING) return
        generation++
        if (state == Player.STATE_READY) gaveUp = false
    }

    /** The speaker went on to [mediaId] by itself: the old wait is over. */
    fun movedTo(mediaId: String, state: Int, giveUp: () -> Unit) {
        if (state == Player.STATE_BUFFERING) start(mediaId, giveUp) else cancel()
    }

    /** What a reported [state] means to the listener: after giving up, buffering stays paused. */
    fun reads(state: Int): Int =
        if (gaveUp && state == Player.STATE_BUFFERING) Player.STATE_IDLE else state

    fun cancel() {
        generation++
        song = null
        gaveUp = false
    }

    private companion object {
        /** Long enough for the watch's slowest honest start, about 15 s measured. */
        const val WAIT_MS = 30_000L
    }
}
