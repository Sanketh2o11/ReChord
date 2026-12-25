package com.music.bitchord.ui

import com.music.bitchord.data.PlaylistSuggestions.Batch
import com.music.bitchord.data.model.BrowseType
import com.music.bitchord.data.model.DetailPage
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.UiState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class SuggestedRefreshTest {
    private val refresh = SuggestedRefresh()
    private fun song(name: String, videoId: String = name.padEnd(11, '_')) = Song(videoId, name, "Artist $name", null)

    private val gate = CompletableDeferred<Batch?>()
    private var loads = 0
    private var failures = 0
    private val applied = mutableListOf<Batch>()

    private fun TestScope.tap(current: List<Song> = listOf(song("old"))) {
        refresh.start(this, "list", current, load = { loads++; gate.await() }, apply = { applied += it }, fail = { failures++ })
        testScheduler.runCurrent()
    }

    private fun TestScope.land(batch: Batch?) {
        gate.complete(batch)
        testScheduler.advanceUntilIdle()
    }

    @Test fun doubleTapLoadsAndAppliesOnce() = runTest {
        tap()
        tap()
        assertEquals(true, refresh.loading("list"))
        land(Batch(listOf(song("new"))))
        assertEquals(1, loads)
        assertEquals(1, applied.size)
        assertEquals(false, refresh.loading("list"))
        assertEquals(true, refresh.refreshed("list"))
    }

    @Test fun failureKeepsTheRowsAndAllowsAnotherTap() = runTest {
        tap()
        land(null)
        assertEquals(1, failures)
        assertEquals(0, applied.size)
        assertEquals(false, refresh.loading("list"))
        assertEquals(false, refresh.refreshed("list"))
    }

    @Test fun everythingShownThisVisitIsHandedToTheNextLoad() = runTest {
        refresh.seen("list", listOf(song("added")))
        var shown = emptyList<Song>()
        refresh.start(this, "list", listOf(song("old")), load = { shown = it; null }, apply = {}, fail = {})
        testScheduler.advanceUntilIdle()
        assertEquals(listOf(song("added"), song("old")), shown)
        assertEquals(true, refresh.offered("list"))
        refresh.retain(emptySet())
        assertEquals(false, refresh.offered("list"))
    }

    @Test fun resultIsDroppedOnceThePageCloses() = runTest {
        tap()
        refresh.retain(setOf("another"))
        land(Batch(listOf(song("new"))))
        assertEquals(1, loads)
        assertEquals(0, applied.size)
        assertEquals(0, failures)
    }

    @Test fun resultIsDroppedAfterAnAccountChange() = runTest {
        tap()
        refresh.drop()
        land(null)
        assertEquals(1, loads)
        assertEquals(0, applied.size)
        assertEquals(0, failures)
    }

    @Test fun lateSuggestionsAreIgnoredAfterARefresh() = runTest {
        tap()
        land(Batch(listOf(song("new"))))
        assertEquals(listOf(song("new")), refresh.append("list", listOf(song("new")), listOf(song("late"))))
        assertEquals(listOf(song("late")), refresh.append("other", emptyList(), listOf(song("late"))))
    }

    @Test fun aSongBeingAddedIsNotOfferedAgain() {
        val batch = listOf(song("here"), song("adding", "secondid___"), song("new"))
        assertEquals(listOf(song("new")), refresh.rows(batch, listOf(song("here")), listOf(song("adding"))))
    }

    @Test fun onlyTheUsersOwnPlaylistsCanBeRefreshed() {
        fun page(id: String, type: BrowseType = BrowseType.PLAYLIST) =
            DetailPage(id, "", "", null, UiState.Success(emptyList()), type)
        assertEquals(true, page("VLPL1").canRefreshSuggestions(true))
        assertEquals(true, page("local:playlist:1").canRefreshSuggestions(null))
        assertEquals(false, page("VLPL1").canRefreshSuggestions(false))
        assertEquals(false, page("VLPL1").canRefreshSuggestions(null))
        assertEquals(false, page("VLLM").canRefreshSuggestions(true))
        assertEquals(false, page("local:all").canRefreshSuggestions(true))
        assertEquals(false, page("MPRE1", BrowseType.ALBUM).canRefreshSuggestions(true))
    }
}
