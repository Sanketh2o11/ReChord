package com.music.bitchord.ui

import com.music.bitchord.data.model.Song
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlaylistSessionTest {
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
