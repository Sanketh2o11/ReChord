package com.music.bitchord.ui

import com.music.bitchord.data.model.BrowseType
import com.music.bitchord.data.model.DetailPage
import com.music.bitchord.data.model.LikeStatus
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.UiState
import com.music.bitchord.playback.contextEntryKey

internal fun isLikedPage(id: String) = id == "VLLM" || id == "LM"

/** YouTube's "Suggested" rows for a page. Liked Music shows none. */
internal fun pageSuggestions(browseId: String, suggested: List<Song>): List<Song> =
    if (isLikedPage(browseId)) emptyList() else suggested

/** Whether a page YouTube offered nothing for gets station suggestions. */
internal fun wantsStationSuggestions(browseId: String, type: BrowseType, local: Boolean, owned: Boolean): Boolean =
    !isLikedPage(browseId) && (local || (type == BrowseType.PLAYLIST && owned))

internal enum class RatingResult { Changed, Unchanged, Failed }

internal fun changeRating(
    signedIn: Boolean,
    previous: LikeStatus,
    target: LikeStatus,
    publish: (LikeStatus) -> Unit,
    request: ((Boolean) -> Unit) -> Unit,
    result: (RatingResult) -> Unit,
) {
    if (!signedIn) return result(RatingResult.Failed)
    if (previous == target) return result(RatingResult.Unchanged)
    publish(target)
    request { accepted ->
        if (!accepted) publish(previous)
        result(if (accepted) RatingResult.Changed else RatingResult.Failed)
    }
}

internal fun DetailPage.prependLiked(song: Song, noTracks: String): DetailPage {
    if (!isLikedPage(browseId)) return this
    val existing = editableRows(noTracks) ?: return this
    return copy(songs = UiState.Success(listOf(song) + existing.filterNot { it.videoId == song.videoId }))
}

// A rating has no playlist entry ID. A later page may supply one for the same video.
internal fun newPageSongs(id: String, existing: List<Song>, incoming: List<Song>): List<Song> {
    val liked = isLikedPage(id)
    fun key(song: Song) = if (liked) song.videoId else song.contextEntryKey()
    val known = existing.mapTo(HashSet(), ::key)
    return incoming.filter { known.add(key(it)) }
}

// A new head changes the list size without advancing the server cursor.
internal fun snapshotCaughtUp(id: String, existing: List<Song>, snapshot: List<Song>): Boolean {
    if (!isLikedPage(id)) return snapshot.size >= existing.size
    val tail = existing.lastOrNull() ?: return true
    return snapshot.any { it.videoId == tail.videoId }
}
