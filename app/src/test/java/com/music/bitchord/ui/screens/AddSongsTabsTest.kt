package com.music.bitchord.ui.screens

import com.music.bitchord.data.PlaylistSuggestions
import com.music.bitchord.data.model.LikeStatus
import com.music.bitchord.data.model.Song
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AddSongsTabsTest {
    private fun song(name: String, isVideo: Boolean = false) =
        Song(name.padEnd(11, '_'), name, "Artist $name", null, isVideo = isVideo)

    private fun ids(songs: List<Song>) = songs.map { it.videoId }

    private val station = (1..50).map { song("radio$it") }

    @Test fun tabsFollowThePageType() {
        assertEquals(listOf(AddTab.Suggested, AddTab.Recent, AddTab.Liked), addTabs(likedPage = false))
        assertEquals(listOf(AddTab.Suggested, AddTab.Recent), addTabs(likedPage = true))
    }

    @Test fun songsAlreadyInAreLeftOut() {
        val held = heldSongs(null, listOf(song("in")), emptySet())
        assertEquals(ids(listOf(song("out"))), ids(offeredSongs(listOf(song("in"), song("out"), song("out")), held)))
    }

    @Test fun aSongAddedHereStaysWhenThePlaylistUpdates() {
        val opened = heldSongs(null, listOf(song("in")), emptySet())
        val added = song("added")
        val later = heldSongs(opened, listOf(song("in"), added, song("late page")), setOf(added.videoId))
        assertEquals(ids(listOf(added)), ids(offeredSongs(listOf(song("in"), added, song("late page")), later)))
    }

    @Test fun suggestedOffersUpToThirtyWithoutThePlaylistOrLikes() = runTest {
        val playlist = listOf(song("radio1"), song("seed"))
        val picks = PlaylistSuggestions.forAdd(
            playlist, liked = setOf(song("radio2").videoId),
            radio = { Result.success(station) },
            history = { error("not needed") },
        ).getOrThrow()
        assertEquals(30, picks.size)
        assertEquals(ids(listOf(song("radio3"))), ids(picks.take(1)))
    }

    @Test fun anEmptyPlaylistIsSeededFromHistory() = runTest {
        val seeds = mutableListOf<String>()
        val picks = PlaylistSuggestions.forAdd(
            emptyList(),
            radio = { seeds += it; Result.success(station) },
            history = { Result.success(listOf(song("played"))) },
        ).getOrThrow()
        assertEquals(listOf(song("played").videoId), seeds)
        assertEquals(30, picks.size)
    }

    @Test fun everyStationFailingIsAFailure() = runTest {
        val result = PlaylistSuggestions.forAdd(
            listOf(song("seed")),
            radio = { Result.failure(RuntimeException("offline")) },
            history = { Result.success(emptyList()) },
        )
        assertTrue(result.isFailure)
    }

    @Test fun aTabLoadsOnlyWhenShownAndOnlyOnce() = runTest {
        val asked = mutableListOf<AddTab>()
        val tabs = AddTabs(this) { tab, _ -> asked += tab; Result.success(SongBatch(listOf(song("a")))) }
        assertTrue(asked.isEmpty())
        tabs.show(AddTab.Suggested)
        tabs.show(AddTab.Suggested)
        testScheduler.advanceUntilIdle()
        tabs.show(AddTab.Suggested)
        testScheduler.advanceUntilIdle()
        assertEquals(listOf(AddTab.Suggested), asked)
    }

    @Test fun oneTabFailingLeavesTheOthersAlone() = runTest {
        var offline = true
        val slow = CompletableDeferred<Unit>()
        val tabs = AddTabs(this) { tab, _ ->
            if (tab == AddTab.Suggested) slow.await()
            if (tab == AddTab.Recent && offline) Result.failure(RuntimeException("offline"))
            else Result.success(SongBatch(listOf(song(tab.name))))
        }
        tabs.show(AddTab.Suggested)
        tabs.show(AddTab.Recent)
        testScheduler.runCurrent()
        assertTrue(tabs[AddTab.Recent]!!.failed)
        assertNull(tabs[AddTab.Suggested])
        slow.complete(Unit)
        testScheduler.advanceUntilIdle()
        assertEquals(false, tabs[AddTab.Suggested]!!.failed)
        offline = false
        tabs.retry(AddTab.Recent)
        testScheduler.advanceUntilIdle()
        assertEquals(false, tabs[AddTab.Recent]!!.failed)
        assertEquals(1, tabs[AddTab.Recent]!!.songs.size)
    }

    @Test fun moreRowsAreAppendedAndAFailedPageKeepsTheOldOnes() = runTest {
        var offline = true
        val tabs = AddTabs(this) { _, token ->
            when {
                token == null -> Result.success(SongBatch(listOf(song("one")), next = "page2"))
                offline -> Result.failure(RuntimeException("offline"))
                else -> Result.success(SongBatch(listOf(song("one"), song("two"))))
            }
        }
        tabs.show(AddTab.Liked)
        testScheduler.advanceUntilIdle()
        tabs.more(AddTab.Liked)
        testScheduler.advanceUntilIdle()
        assertEquals(1, tabs[AddTab.Liked]!!.songs.size)
        assertTrue(tabs[AddTab.Liked]!!.failed)
        offline = false
        tabs.retry(AddTab.Liked)
        testScheduler.advanceUntilIdle()
        assertEquals(ids(listOf(song("one"), song("two"))), ids(tabs[AddTab.Liked]!!.songs))
        assertNull(tabs[AddTab.Liked]!!.next)
    }

    @Test fun recentAndLikedKeepSongsOnly() {
        assertEquals(ids(listOf(song("song"))), ids(songsOnly(listOf(song("clip", isVideo = true), song("song")))))
    }

    @Test fun likedMusicLikesInsteadOfEditing() {
        var likes = 0
        var edits = 0
        PlaylistAction.Liked.dispatchAdd(like = { likes++ }, edit = { edits++ })
        assertEquals(1, likes)
        assertEquals(0, edits)
        assertEquals(AddRow.Added, addRow(false, null, LikeStatus.LIKE))
    }
}
