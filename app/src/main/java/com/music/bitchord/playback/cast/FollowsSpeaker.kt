package com.music.bitchord.playback.cast

/** Whether the phone's queue goes to the song a speaker reports. */
internal fun followsSpeaker(loading: Boolean, speakerId: String, phoneId: String?): Boolean =
    speakerId.isNotEmpty() && phoneId != speakerId
