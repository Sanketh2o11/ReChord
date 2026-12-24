package com.music.bitchord.playback.cast

/** A Cast receiver picked but not arrived: the last device picked must win. */
internal class PendingPick {
    /** The user picked a receiver. */
    fun castPicked() = Unit

    /** A session is starting, however it was asked for. */
    fun starting() = Unit

    /** Another device was picked. */
    fun otherPicked() = Unit

    /** The session arrived. False: it is no longer wanted. */
    fun arrived(): Boolean = true

    /** The session failed. False: nobody was waiting for it. */
    fun failed(): Boolean = true
}
