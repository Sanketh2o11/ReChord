package com.music.bitchord.playback.cast

/** The receiver may still hold the song from before a load that never reached it. */
internal class LeftoverSong {
    var held = false
        private set

    /** The load has not shown up on the receiver. */
    val missed: Boolean get() = held

    fun loadFailed(receiverIds: Set<String>, idle: Boolean) {
        held = true
    }

    fun clear() {
        held = false
    }

    /** Whether a report shows the old song still there, so it is to be stopped again. */
    fun stillThere(idle: Boolean, reportedId: String?, phoneId: String?): Boolean {
        if (idle || reportedId == phoneId) held = false
        return held
    }
}
