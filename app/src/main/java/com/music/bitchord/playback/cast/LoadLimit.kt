package com.music.bitchord.playback.cast

/** How long a speaker may take to answer a load. [after] runs a block later, on the caller's thread. */
internal class LoadLimit(private val after: (delayMs: Long, run: () -> Unit) -> Unit) {
    private var generation = 0

    /** Replaces any earlier wait. [giveUp] runs only if [waiting] still holds at the limit. */
    fun start(mediaId: String, waiting: () -> Boolean = { true }, giveUp: () -> Unit) {
        val mine = ++generation
        after(WAIT_MS) { if (mine == generation && waiting()) giveUp() }
    }

    /** The speaker reports [mediaId] in [state]. */
    fun heard(mediaId: String, state: Int) = Unit

    /** The speaker went on to [mediaId] by itself. */
    fun movedTo(mediaId: String, state: Int, giveUp: () -> Unit) = Unit

    /** What a reported [state] means to the listener. */
    fun reads(state: Int): Int = state

    fun cancel() {
        generation++
    }

    private companion object {
        /** Long enough for the watch's slowest honest start, about 15 s measured. */
        const val WAIT_MS = 30_000L
    }
}
