package com.music.bitchord.playback.cast

/** A Cast receiver picked but not arrived: the last device picked must win. */
internal class PendingPick {
    private var pending = false
    private var dropped = false

    /** The user picked a receiver. */
    fun castPicked() {
        pending = true
        dropped = false
    }

    /** A session is starting, however it was asked for. */
    fun starting() {
        if (!pending) castPicked()
    }

    /** Another device was picked. */
    fun otherPicked() {
        if (pending) dropped = true
    }

    /** The session arrived. False: it is no longer wanted. */
    fun arrived(): Boolean = settle()

    /** The session failed. False: nobody was waiting for it. */
    fun failed(): Boolean = settle()

    private fun settle(): Boolean {
        val wanted = !dropped
        pending = false
        dropped = false
        return wanted
    }
}
