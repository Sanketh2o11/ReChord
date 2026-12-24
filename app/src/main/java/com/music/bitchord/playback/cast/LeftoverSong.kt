package com.music.bitchord.playback.cast

/**
 * A load that failed may leave the receiver playing what it had before. Those
 * songs, by media id, are stopped again; anything else is another sender's and is
 * left alone. An old song another sender starts cannot be told apart, so it is
 * stopped too, until the receiver reports empty.
 */
internal class LeftoverSong {
    private var ids = emptySet<String>()

    /** Old songs are still to be stopped. */
    var held = false
        private set

    /** The load has not shown up on the receiver. */
    var missed = false
        private set

    /** [receiverIds] is what the receiver held when the load failed. */
    fun loadFailed(receiverIds: Set<String>, idle: Boolean) {
        ids = receiverIds
        held = !idle && receiverIds.isNotEmpty()
        missed = true
    }

    fun clear() {
        held = false
        missed = false
    }

    /** Whether a report shows an old song still there, so it is to be stopped again. */
    fun stillThere(idle: Boolean, reportedId: String?, phoneId: String?): Boolean {
        if (reportedId != null && reportedId == phoneId) missed = false
        if (idle || reportedId == phoneId || reportedId !in ids) held = false
        return held
    }
}
