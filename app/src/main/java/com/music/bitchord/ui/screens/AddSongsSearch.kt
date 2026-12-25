package com.music.bitchord.ui.screens

import com.music.bitchord.data.PlaylistSuggestions
import com.music.bitchord.data.model.Song
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull

private const val TOP_MATCHES = 4
private const val SIMILAR_MAX = 10
private const val SIMILAR_WAIT_MS = 3_000L

/**
 * The search list on screen, in the order it is shown. The headings go above the
 * rows at [similarAt] and [moreAt]. [queue] is what a tap plays from, which while
 * similar songs load is every match and not only the ones showing.
 */
internal data class SearchRows(
    val songs: List<Song>,
    val queue: List<Song> = songs,
    val similarAt: Int? = null,
    val moreAt: Int? = null,
    val loading: Boolean = false,
)

/**
 * The best matches, then songs from [station] that aren't among the matches, then
 * the other matches. With nothing similar it is just the matches.
 */
internal fun groupedRows(matches: List<Song>, station: List<Song>): SearchRows {
    val similar = PlaylistSuggestions.merge(listOf(station), matches, SIMILAR_MAX)
    if (similar.isEmpty()) return SearchRows(matches)
    val top = matches.take(TOP_MATCHES)
    val rest = matches.drop(TOP_MATCHES)
    return SearchRows(
        songs = top + similar + rest,
        similarAt = top.size,
        moreAt = (top.size + similar.size).takeIf { rest.isNotEmpty() },
    )
}

/**
 * Shows the best [matches] while the first one's station loads, then the grouped
 * list. A station that is slow to answer is given up on.
 */
internal suspend fun withSimilar(
    matches: List<Song>,
    radio: suspend (videoId: String) -> Result<List<Song>>,
    show: (SearchRows) -> Unit,
): Unit = coroutineScope {
    val first = matches.firstOrNull() ?: return@coroutineScope show(SearchRows(matches))
    val top = matches.take(TOP_MATCHES)
    show(SearchRows(top, queue = matches, similarAt = top.size, loading = true))
    val station = async { radio(first.videoId).getOrDefault(emptyList()) }
    val answer = withTimeoutOrNull(SIMILAR_WAIT_MS) { station.await() }
    show(groupedRows(matches, answer.orEmpty()))
    station.cancel()
}
