package com.music.bitchord.playback

import com.music.bitchord.data.YtMusicRepository.LibraryCards
import com.music.bitchord.data.YtMusicRepository.SongPage
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.Song
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AutoPlaylistsTest {
    private val first = listOf(ShelfItem("Saved", "", null, null, "VLsaved"))
    private val full = AutoPlaylistCache(first + ShelfItem("Other", "", null, null, "VLother"), 0L)

    @Test fun partialRefreshKeepsExpiredListAndTimestamp() = runTest {
        val refreshed = refreshAutoPlaylists(full, { 60_000L }) { LibraryCards(first, complete = false) }
        assertEquals(full, refreshed)
        assertEquals(false, refreshed?.fresh(60_000L))
    }

    @Test fun emptyRefreshPreservesSnapshotAndTimestamp() = runTest {
        val empty = LibraryCards(emptyList(), complete = false)
        assertEquals(full, refreshAutoPlaylists(full, { 60_000L }) { empty })
        assertEquals(AutoPlaylistCache(emptyList(), null), refreshAutoPlaylists(null, { 0L }) { empty })
    }

    @Test fun completeRefreshReflectsDeletions() = runTest {
        val likedOnly = listOf(ShelfItem("Liked Music", "", null, null, "VLLM"))
        for (remaining in listOf(first, likedOnly)) {
            val refreshed = refreshAutoPlaylists(full, { 60_000L }) { LibraryCards(remaining, complete = true) }
            assertEquals(AutoPlaylistCache(remaining, 60_000L), refreshed)
        }
    }

    @Test fun partialFirstLoadRetriesImmediately() = runTest {
        val partial = refreshAutoPlaylists(null, { 0L }) { LibraryCards(first, complete = false) }
        assertEquals(AutoPlaylistCache(first, null), partial)
        val retried = refreshAutoPlaylists(partial, { 1L }) { LibraryCards(full.cards, complete = true) }
        assertEquals(full.cards, retried?.cards)
    }

    @Test fun slowSecondPageKeepsCompletedCards() = runTest {
        val cards = autoPlaylistCards { publish ->
            publish(first)
            awaitCancellation()
        }
        assertEquals(LibraryCards(first, complete = false), cards)
        assertNull(autoPlaylistCards { awaitCancellation() })
    }

    @Test fun emptyLikedNeverSeedsDislikedTracks() = runTest {
        val disliked = ShelfItem("Disliked tracks", "", null, null, "VLother")
        val reads = mutableListOf<String>()
        val page = autoLikedPage { id ->
            reads.add(id)
            val songs = if (id == disliked.browseId) listOf(Song("wrong", "Other", "Artist", null)) else emptyList()
            Result.success(SongPage(songs, null))
        }
        assertEquals(listOf("VLLM", "LM", "FEmusic_liked_videos"), reads)
        val seeded = mutableSetOf<String>()
        page?.seedAutoLikes { seeded.addAll(it) }
        assertEquals(emptySet<String>(), seeded)
        assertEquals(emptyList<Song>(), page?.songs)
        assertNull(autoLikedPage { Result.failure(IllegalStateException("offline")) })
    }
}
