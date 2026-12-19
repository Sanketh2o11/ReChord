package com.music.bitchord.ui

import com.music.bitchord.data.model.Song
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlaylistSessionTest {
    @Test fun reopenedRowDetectsDelayedAddAndRemove() = runBlocking {
        val cache = PlaylistSession()
        val entries = listOf("a", "b").map { Song("v", "Song", "Artist", null, setVideoId = it) }
        cache.matches("p", "v") { emptyList() }
        for (confirmed in listOf(entries, emptyList())) {
            val copied = cache.revision("p") to cache.peek("p", "v")
            cache.invalidate("p")
            assertNull(copied.takeIf { it.first == cache.revision("p") })
            assertEquals(confirmed, cache.matches("p", "v") { confirmed })
        }
    }

    @Test fun confirmationDiscardsLateResultsOnlyForTheEditedPlaylist() = runBlocking {
        val cache = PlaylistSession()
        val entry = Song("v", "Song", "Artist", null, setVideoId = "old")
        val before = cache.revision("p")
        val other = cache.revision("q")
        val unaffected = cache.matches("q", "v") {
            assertNull(cache.matches("p", "v") {
                cache.invalidate("p")
                listOf(entry)
            })
            emptyList()
        }
        assertEquals(before + 1, cache.revision("p"))
        assertEquals(other, cache.revision("q"))
        assertNull(cache.peek("p", "v"))
        assertEquals(unaffected, cache.matches("q", "v") { error("unrelated reread") })
        assertEquals(emptyList<Song>(), cache.matches("p", "v") { emptyList() })
    }

    @Test fun reopeningReusesHitsAndMissesUntilEditOrExpiry() = runBlocking {
        var now = 0L
        val cache = PlaylistSession { now }
        cache.catalogLoaded()
        assertEquals(true, cache.catalogFresh())
        var calls = 0
        suspend fun read(video: String) = cache.matches("p", video) {
            calls++
            listOf("first", "second").map { Song("v", "Song", "Artist", null, setVideoId = it) }
        }
        repeat(2) {
            assertEquals(emptyList<Song>(), read("absent"))
            assertEquals(listOf("first", "second"), read("v")?.map { it.setVideoId })
        }
        assertEquals(2, calls)
        cache.invalidate("p")
        assertNull(cache.peek("p", "v"))
        assertNull(cache.matches("p", "v") { null })
        read("v")
        now += 120_000
        assertEquals(false, cache.catalogFresh())
        read("v")
        assertEquals(4, calls)
    }
}
