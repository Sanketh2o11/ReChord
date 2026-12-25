package com.music.bitchord.ui

import com.music.bitchord.data.PlaylistSuggestions
import com.music.bitchord.data.model.DetailPage
import com.music.bitchord.data.model.Song
import kotlinx.coroutines.CoroutineScope

/** Whether "Suggested" on this page can be refreshed: the user's own playlists only. */
internal fun DetailPage.canRefreshSuggestions(owned: Boolean?): Boolean = false

/** What each playlist page open right now has shown under "Suggested". */
internal class SuggestedRefresh {
    fun loading(browseId: String) = false

    fun refreshed(browseId: String) = false

    fun offered(browseId: String) = false

    fun seen(browseId: String, songs: List<Song>) {}

    /** Forgets the pages no longer open. */
    fun retain(open: Set<String>) {}

    /** Forgets everything, for a change of account or profile. */
    fun drop() {}

    fun start(
        scope: CoroutineScope,
        browseId: String,
        current: List<Song>,
        load: suspend (shown: List<Song>) -> PlaylistSuggestions.Batch?,
        apply: (PlaylistSuggestions.Batch) -> Unit,
        fail: () -> Unit,
    ) {}

    /** YouTube's late suggestions, unless the page has been refreshed since. */
    fun append(browseId: String, current: List<Song>, late: List<Song>): List<Song> = current + late

    /** A batch as it can be shown now: without what the playlist holds or is being given. */
    fun rows(batch: List<Song>, playlist: List<Song>, adding: List<Song>): List<Song> = batch
}
