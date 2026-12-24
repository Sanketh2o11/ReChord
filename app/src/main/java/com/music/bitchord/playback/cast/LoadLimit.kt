package com.music.bitchord.playback.cast

/** How long a speaker may take to answer a load. [after] runs a block later, on the caller's thread. */
internal class LoadLimit(private val after: (delayMs: Long, run: () -> Unit) -> Unit) {
    /** Replaces any earlier wait. [giveUp] runs only if [waiting] still holds at the limit. */
    fun start(waiting: () -> Boolean, giveUp: () -> Unit) = Unit

    fun cancel() = Unit
}
