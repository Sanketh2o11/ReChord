package com.music.bitchord.playback.cast

/** Whether Play must load the song again: the receiver holds nothing and nothing is on its way. */
internal fun playReloads(waiting: Boolean, receiverIdle: Boolean): Boolean = !waiting && receiverIdle
