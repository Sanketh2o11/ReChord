package com.music.bitchord.playback.cast

/** The receiver may still hold the song from before a load that never reached it. */
internal class LeftoverSong {
    var held = false
        private set

    fun loadFailed() {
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
