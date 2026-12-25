package com.music.bitchord

import com.music.bitchord.data.PlaylistSuggestions
import com.music.bitchord.data.model.Song
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** The next rows the Refresh button under "Suggested" asks for. */
class PlaylistSuggestionsRefreshTest {

    private fun id(name: String) = name.padEnd(11, '_')
    private fun song(name: String, videoId: String = id(name)) = Song(videoId, name, "Artist $name", null)
    private fun songs(prefix: String, count: Int) = (1..count).map { song("$prefix$it") }
    private fun List<Song>.ids() = map { it.videoId }

    private val playlist = listOf(song("a"), song("b"))

    @Test
    fun `a new batch repeats nothing shown or in the playlist, by id or by name`() = runTest {
        val first = songs("n", 10)
        val station = first + song("a") + song("n1", id("again")) + songs("m", 4)
        val batch = PlaylistSuggestions.refresh(playlist, first, first, Random(0)) { station }
        assertEquals(songs("m", 4).ids(), batch?.songs?.ids())
    }

    @Test
    fun `a two song playlist goes deeper into the same stations`() = runTest {
        var current = songs("n", 10)
        val shown = current.toMutableList()
        repeat(3) {
            val batch = PlaylistSuggestions.refresh(playlist, current, shown, Random(0)) { songs("n", 40) }
            assertNotNull(batch)
            assertEquals(10, batch!!.songs.size)
            assertTrue(batch.songs.none { it in shown })
            current = batch.songs
            shown += current
        }
    }

    @Test
    fun `spent stations are followed by stations for the songs on screen`() = runTest {
        val current = songs("n", 10)
        val batch = PlaylistSuggestions.refresh(playlist, current, current, Random(0)) { seed ->
            if (seed in playlist.ids()) current else songs("m", 3)
        }
        assertEquals(songs("m", 3).ids().toSet(), batch?.songs?.ids()?.toSet())
        assertEquals(false, batch?.startedOver)
    }

    @Test
    fun `with nothing new anywhere it starts over, within six calls`() = runTest {
        val long = songs("p", 8)
        val current = songs("n", 10)
        val before = songs("m", 10)
        var calls = 0
        val batch = PlaylistSuggestions.refresh(long, current, before + current, Random(0)) {
            calls++
            before + current
        }
        assertEquals(true, batch?.startedOver)
        assertEquals(before.ids(), batch?.songs?.ids())
        assertEquals(6, calls)
    }

    @Test
    fun `every station failing gives no batch`() = runTest {
        var calls = 0
        assertNull(PlaylistSuggestions.refresh(playlist, songs("n", 10), emptyList()) { calls++; null })
        assertEquals(2, calls)
    }

    @Test
    fun `a playlist with nothing to seed from uses the suggested songs`() = runTest {
        val asked = mutableListOf<String>()
        val current = songs("n", 3)
        val batch = PlaylistSuggestions.refresh(emptyList(), current, current, Random(0)) {
            asked += it
            songs("m", 2)
        }
        assertEquals(songs("m", 2).ids(), batch?.songs?.ids())
        assertTrue(asked.isNotEmpty() && asked.all { it in current.ids() })
    }

    @Test
    fun `first load is unchanged`() = runTest {
        val asked = mutableListOf<String>()
        val picks = PlaylistSuggestions.pick(playlist, Random(0)) { asked += it; songs("n", 30) }
        assertEquals(songs("n", 10).ids(), picks.ids())
        assertEquals(listOf(id("b"), id("a")), asked)
    }
}
