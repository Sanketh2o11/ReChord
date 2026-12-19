package com.music.bitchord.ui

import androidx.compose.runtime.mutableStateMapOf
import com.music.bitchord.data.model.Song
import com.music.bitchord.playback.ShortLivedCache

/** Main-thread cache for one listener. Empty matches are valid, failed reads are not. */
internal class PlaylistSession(private val now: () -> Long = { System.nanoTime() / 1_000_000 }) {
    private val ttlMs = 120_000L
    private val rows = ShortLivedCache<Pair<String, String>, List<Song>>(ttlMs, 128, now)
    private val revisions = mutableStateMapOf<String, Int>()
    private var catalogUntil = Long.MIN_VALUE

    fun catalogFresh() = now() < catalogUntil

    fun catalogLoaded() {
        catalogUntil = now() + ttlMs
    }

    fun revision(id: String) = revisions[id] ?: 0

    fun peek(id: String, video: String) = rows.get(id to video)

    suspend fun matches(id: String, video: String, fetch: suspend () -> List<Song>?): List<Song>? {
        peek(id, video)?.let { return it }
        val start = revision(id)
        val entries = fetch()?.filter { it.videoId == video } ?: return null
        if (start != revision(id)) return null
        rows.put(id to video, entries)
        return entries
    }

    fun invalidate(id: String) {
        revisions[id] = revision(id) + 1
        rows.removeIf { it.first == id }
    }
}
