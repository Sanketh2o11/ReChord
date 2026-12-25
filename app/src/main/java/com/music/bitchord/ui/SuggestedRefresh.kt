package com.music.bitchord.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.music.bitchord.data.PlaylistSuggestions
import com.music.bitchord.data.model.BrowseType
import com.music.bitchord.data.model.DetailPage
import com.music.bitchord.data.model.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Whether "Suggested" on this page can be refreshed: the user's own playlists only. */
internal fun DetailPage.canRefreshSuggestions(owned: Boolean?): Boolean =
    browseId.startsWith("local:playlist:") ||
        (type == BrowseType.PLAYLIST && owned == true &&
            !browseId.startsWith("local:") && !isLikedPage(browseId))

/**
 * What each playlist page open right now has shown under "Suggested". Main
 * thread only. Keyed by browse id, so copies of one playlist share it.
 */
internal class SuggestedRefresh {
    private class Visit {
        val shown = ArrayList<Song>()
        var loading by mutableStateOf(false)
        var refreshed by mutableStateOf(false)
    }

    private val visits = mutableStateMapOf<String, Visit>()

    private fun visit(browseId: String) = visits.getOrPut(browseId) { Visit() }

    fun loading(browseId: String) = visits[browseId]?.loading == true

    fun refreshed(browseId: String) = visits[browseId]?.refreshed == true

    /** Whether this page has had suggestions, and so keeps its way to get more. */
    fun offered(browseId: String) = browseId in visits

    fun seen(browseId: String, songs: List<Song>) {
        visit(browseId).shown += songs
    }

    /** Forgets the pages no longer open. */
    fun retain(open: Set<String>) {
        visits.keys.filterNot { it in open }.forEach { visits.remove(it) }
    }

    /** Forgets everything, for a change of account or profile. */
    fun drop() = visits.clear()

    fun start(
        scope: CoroutineScope,
        browseId: String,
        current: List<Song>,
        load: suspend (shown: List<Song>) -> PlaylistSuggestions.Batch?,
        apply: (PlaylistSuggestions.Batch) -> Unit,
        fail: () -> Unit,
    ) {
        val visit = visit(browseId)
        if (visit.loading) return
        visit.loading = true
        visit.shown += current
        scope.launch {
            try {
                val batch = load(visit.shown.toList())
                // Closed, reopened or another account: the answer is for nobody.
                if (visits[browseId] !== visit) return@launch
                if (batch == null) {
                    fail()
                    return@launch
                }
                if (batch.startedOver) visit.shown.clear()
                visit.shown += batch.songs
                visit.refreshed = true
                apply(batch)
            } finally {
                visit.loading = false
            }
        }
    }

    /** YouTube's late suggestions, unless the page has been refreshed since. */
    fun append(browseId: String, current: List<Song>, late: List<Song>): List<Song> =
        if (refreshed(browseId)) current else current + late

    /** A batch as it can be shown now: without what the playlist holds or is being given. */
    fun rows(batch: List<Song>, playlist: List<Song>, adding: List<Song>): List<Song> =
        PlaylistSuggestions.merge(listOf(batch), playlist + adding)
}
