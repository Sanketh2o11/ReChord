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

internal fun connectOutput(pcSpeaker: Boolean, casting: Boolean, watch: Boolean): ConnectOutput = when {
    pcSpeaker -> ConnectOutput.PC
    casting -> ConnectOutput.CAST
    watch -> ConnectOutput.WATCH
    else -> ConnectOutput.PHONE
}
