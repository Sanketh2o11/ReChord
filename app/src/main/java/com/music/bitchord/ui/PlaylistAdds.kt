package com.music.bitchord.ui

import com.music.bitchord.data.model.DetailPage
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.UiState

/** null means we don't know the contents. Only the empty-list message stands for zero rows. */
internal fun DetailPage.editableRows(noTracks: String): List<Song>? = when (val state = songs) {
    is UiState.Success -> state.data
    is UiState.Error -> if (state.message == noTracks) emptyList() else null
    UiState.Loading -> null
}

internal data class PlaylistAdds(val added: Int, val alreadyThere: Int, val failed: Int)

/** One destination, with distinct requested songs. A partial page proves presence only. */
internal suspend fun addMissingSongs(
    requested: List<Song>,
    open: List<Song>?,
    partial: Boolean,
    read: suspend () -> List<Song>?,
    add: suspend (List<Song>) -> Boolean,
): PlaylistAdds {
    val known = open.orEmpty().mapTo(HashSet()) { it.videoId }
    if (partial && requested.any { it.videoId !in known }) {
        val complete = read()
        if (complete == null) {
            val present = requested.count { it.videoId in known }
            return PlaylistAdds(0, present, requested.size - present)
        }
        complete.mapTo(known) { it.videoId }
    } else if (!partial && open == null) {
        // Preserve the existing best-effort behaviour for unopened and empty pages.
        read()?.mapTo(known) { it.videoId }
    }
    val missing = requested.filterNot { it.videoId in known }
    var added = 0
    for (chunk in missing.chunked(50)) {
        if (add(chunk)) added += chunk.size
    }
    return PlaylistAdds(added, requested.size - missing.size, missing.size - added)
}
