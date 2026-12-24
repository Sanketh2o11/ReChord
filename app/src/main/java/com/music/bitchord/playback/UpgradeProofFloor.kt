package com.music.bitchord.playback

/** How many bytes an audition must have loaded before its upgrade is believed. */
internal object UpgradeProofFloor {
    /** 32 kbps, below any real stream. */
    private const val SHORT_TRACK_BYTES_PER_SECOND = 4_000L
    private const val SHORT_TRACK_MIN_BYTES = 16L * 1024

    /**
     * Measured: "buffered through 23466ms" with 2.7kB actually cached, and the
     * swap then looped. A short track (or the short tail left of one) can be
     * wholly buffered in under [fullFloorBytes], and holding it to that meant
     * it could never finish upgrading. Fully buffered, the floor shrinks with
     * what is left to play, so a few kilobytes claiming a whole song still wait.
     */
    fun minBytes(
        fullyBuffered: Boolean,
        durationMs: Long,
        positionMs: Long,
        fullFloorBytes: Long,
    ): Long {
        if (!fullyBuffered) return fullFloorBytes
        val remainingMs = (durationMs - positionMs).coerceAtLeast(0L)
        return (remainingMs * SHORT_TRACK_BYTES_PER_SECOND / 1000)
            .coerceIn(SHORT_TRACK_MIN_BYTES, fullFloorBytes)
    }
}
