package com.music.bitchord.connect

/** Where this phone's music is sounding, as a paired computer is told about it. */
internal enum class ConnectOutput {
    PHONE, PC, CAST, WATCH;

    /**
     * Whether the computer hears this phone's track, clock and queue. Not while
     * it is the speaker itself: the music is its own to report then.
     */
    val reportsPlayback: Boolean get() = this != PC

    /** Whose volume the computer sees and changes. */
    val volumeOf: ConnectOutput get() = if (this == PC) PHONE else this
}

internal fun connectOutput(
    pcSpeaker: Boolean,
    casting: Boolean,
    watch: Boolean,
    /** The TV was set up and has the music, not just a session with it. */
    castReady: Boolean = true,
): ConnectOutput = when {
    pcSpeaker -> ConnectOutput.PC
    casting && castReady -> ConnectOutput.CAST
    watch -> ConnectOutput.WATCH
    else -> ConnectOutput.PHONE
}

/** The watch's volume, 0..1, as told to a computer; [level] is (level, max), null until the watch says. */
internal fun watchVolumeForPc(level: Pair<Int, Int>?, lastSent: Float?, phone: Float): Float =
    // Unknown is not silent: the slider stays where it was.
    level?.let { (at, max) -> at.toFloat() / max } ?: lastSent ?: phone
