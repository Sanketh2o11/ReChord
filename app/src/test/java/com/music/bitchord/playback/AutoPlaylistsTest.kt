package com.music.bitchord.playback

import com.music.bitchord.data.YtMusicRepository.SongPage
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.Song
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AutoPlaylistsTest {
    @Test fun slowSecondPageKeepsCompletedCards() = runTest {
        val first = listOf(ShelfItem("Saved", "", null, null, "VLsaved"))
        val cards = autoPlaylistCards { publish ->
            publish(first)
            awaitCancellation()
        }
        assertEquals(first, cards)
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
