package com.music.bitchord.ui

import com.music.bitchord.data.model.Song
import com.music.bitchord.playback.ShortLivedCache

/** Main-thread cache for one listener. Empty matches are valid, failed reads are not. */
internal class PlaylistSession(private val now: () -> Long = { System.nanoTime() / 1_000_000 }) {
    private val ttlMs = 120_000L
    private val rows = ShortLivedCache<Pair<String, String>, List<Song>>(ttlMs, 128, now)
    private var revision = 0
    private var catalogUntil = Long.MIN_VALUE

    fun catalogFresh() = now() < catalogUntil

    fun catalogLoaded() {
        catalogUntil = now() + ttlMs
    }

    fun peek(id: String, video: String) = rows.get(id to video)

    suspend fun matches(id: String, video: String, fetch: suspend () -> List<Song>?): List<Song>? {
        peek(id, video)?.let { return it }
        val start = revision
        val entries = fetch()?.filter { it.videoId == video } ?: return null
        if (start == revision) rows.put(id to video, entries)
        return entries
    }

    fun invalidate(id: String) {
        revision++
        rows.removeIf { it.first == id }
    }
}
