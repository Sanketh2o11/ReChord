package com.music.bitchord.playback.cast

/** What a receiver's status means for a queue load still being waited for. */
internal enum class ExpectedLoad { IGNORE, CHECK_PLACE, FAILED }

internal fun expectedLoad(
    accepted: Boolean,
    expected: String,
    remoteId: String?,
    idleWithError: Boolean,
): ExpectedLoad = if (!accepted || remoteId != expected) ExpectedLoad.IGNORE else ExpectedLoad.CHECK_PLACE
