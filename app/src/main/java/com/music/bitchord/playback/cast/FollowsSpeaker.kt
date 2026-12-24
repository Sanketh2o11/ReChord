package com.music.bitchord.playback.cast

/** Whether the phone's queue goes to the song a speaker reports. */
internal fun followsSpeaker(loading: Boolean, speakerId: String, phoneId: String?): Boolean =
    // While a load is on its way, another song is a late report about an older one.
    !loading && speakerId.isNotEmpty() && phoneId != speakerId
