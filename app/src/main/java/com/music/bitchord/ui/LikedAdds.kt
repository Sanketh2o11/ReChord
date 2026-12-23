package com.music.bitchord.ui

import com.music.bitchord.data.model.DetailPage
import com.music.bitchord.data.model.LikeStatus
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.UiState
import com.music.bitchord.playback.contextEntryKey

internal fun isLikedPage(id: String) = id == "VLLM" || id == "LM"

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

internal fun DetailPage.prependLiked(song: Song): DetailPage {
    if (!isLikedPage(browseId) || songs is UiState.Loading) return this
    val existing = (songs as? UiState.Success)?.data.orEmpty()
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
