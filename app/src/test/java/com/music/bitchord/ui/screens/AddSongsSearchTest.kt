package com.music.bitchord.ui.screens

import com.music.bitchord.data.model.Song
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AddSongsSearchTest {
    private fun song(
        name: String,
        id: String = name,
        isVideo: Boolean = false,
        isPodcast: Boolean = false,
    ) = Song(id.padEnd(11, '_'), name, "Artist", null, isVideo = isVideo, isPodcast = isPodcast)

    private fun songs(vararg names: String) = names.map { song(it) }
    private fun titles(rows: List<Song>) = rows.map { it.title }

    private val matches = songs("m1", "m2", "m3", "m4", "m5", "m6")

    @Test fun theBestFourThenSimilarThenTheRest() {
        val rows = groupedRows(matches, songs("s1", "s2"))
        assertEquals(listOf("m1", "m2", "m3", "m4", "s1", "s2", "m5", "m6"), titles(rows.songs))
        assertEquals(4, rows.similarAt)
        assertEquals(6, rows.moreAt)
        assertEquals(rows.songs, rows.queue)
    }

    @Test fun fourMatchesOrFewerHaveNoMoreResults() {
        for (count in 1..4) {
            val rows = groupedRows(matches.take(count), songs("s1"))
            assertEquals(titles(matches.take(count)) + "s1", titles(rows.songs))
            assertEquals(count, rows.similarAt)
            assertNull(rows.moreAt)
        }
    }

    @Test fun similarHasNoRepeatsVideosOrPodcastsAndAtMostTen() {
        val station = listOf(
            song("m1"),
            song("m6", id = "other id"),
            song("video", isVideo = true),
            song("podcast", isPodcast = true),
        ) + songs("s1", "s1") + (2..20).map { song("s$it") }
        val rows = groupedRows(matches, station)
        assertEquals((1..10).map { "s$it" }, titles(rows.songs.subList(rows.similarAt!!, rows.moreAt!!)))
        // Every match is there, once.
        assertEquals(titles(matches), titles(rows.songs).filter { it.startsWith("m") })
    }

    @Test fun oneStationCallForTheFirstMatch() = runTest {
        val asked = mutableListOf<String>()
        withSimilar(matches, { asked += it; Result.success(songs("s1")) }) {}
        assertEquals(listOf(song("m1").videoId), asked)
    }

    @Test fun noMatchesAskForNothing() = runTest {
        val shown = mutableListOf<SearchRows>()
        withSimilar(emptyList(), { error("not needed") }) { shown += it }
        assertEquals(listOf(SearchRows(emptyList())), shown)
    }

    @Test fun theBestFourShowWhileLoadingButTheQueueHasEveryMatch() = runTest {
        val station = CompletableDeferred<Result<List<Song>>>()
        val shown = mutableListOf<SearchRows>()
        val job = launch { withSimilar(matches, { station.await() }) { shown += it } }
        advanceTimeBy(2_999)
        assertEquals(
            listOf(SearchRows(matches.take(4), queue = matches, similarAt = 4, loading = true)),
            shown,
        )
        station.complete(Result.success(songs("s1")))
        job.join()
        assertEquals(groupedRows(matches, songs("s1")), shown.last())
    }

    @Test fun similarFailingEmptyOrAllRepeatsGivesOnePlainList() = runTest {
        val answers = listOf(
            Result.failure(RuntimeException()),
            Result.success(emptyList()),
            Result.success(songs("m1", "m2")),
        )
        for (answer in answers) {
            val shown = mutableListOf<SearchRows>()
            withSimilar(matches, { answer }) { shown += it }
            assertEquals(SearchRows(matches), shown.last())
        }
    }

    @Test fun aSlowAnswerGivesOnePlainListAndIsIgnored() = runTest {
        val station = CompletableDeferred<Result<List<Song>>>()
        val shown = mutableListOf<SearchRows>()
        // A station call that carries on regardless of being given up on.
        val job = launch {
            withSimilar(matches, { withContext(NonCancellable) { station.await() } }) { shown += it }
        }
        advanceTimeBy(3_001)
        assertEquals(SearchRows(matches), shown.last())
        station.complete(Result.success(songs("s1")))
        job.join()
        assertEquals(2, shown.size)
    }

    @Test fun aCancelledSearchShowsNothingMore() = runTest {
        val station = CompletableDeferred<Result<List<Song>>>()
        val shown = mutableListOf<SearchRows>()
        val job = launch { withSimilar(matches, { station.await() }) { shown += it } }
        runCurrent()
        job.cancel()
        station.complete(Result.success(songs("s1")))
        job.join()
        assertEquals(1, shown.size)
    }
}
