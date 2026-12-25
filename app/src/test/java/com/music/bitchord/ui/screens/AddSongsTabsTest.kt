package com.music.bitchord.ui.screens

import com.music.bitchord.data.PlaylistSuggestions
import com.music.bitchord.data.YtMusicRepository
import com.music.bitchord.data.model.ArtistPage
import com.music.bitchord.data.model.ArtistRef
import com.music.bitchord.data.model.LikeStatus
import com.music.bitchord.data.model.Song
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
            else Result.success(SongBatch(listOf(song(tab.toString()))))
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

    @Test fun recentKeepsSongsOnly() {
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

    private fun searchRow(
        title: String = "Kelu Krishna",
        artist: String = "Vasuki Vaibhav",
        artists: List<ArtistRef> = listOf(ArtistRef("Vasuki Vaibhav", "UCvasuki")),
        artistId: String? = "UCvasuki",
        albumId: String? = "MPalbum",
        albumName: String? = "Rama Rama Re",
    ) = Song(
        "seed_______", title, artist, null,
        artistId = artistId, artists = artists, albumId = albumId, albumName = albumName,
    )

    private val similar = AddTab.Similar("seed_______", "Kelu Krishna")
    private val album = AddTab.Album("seed_______", "MPalbum", "Rama Rama Re")
    private val artist = AddTab.Artist("seed_______", "UCvasuki", "Vasuki Vaibhav")

    @Test fun newTabsGoInFrontOfTheUsualOnes() {
        val new = afterAddTabs(searchRow())
        assertEquals(listOf(similar, album, artist), new)
        assertEquals(new + listOf(AddTab.Suggested, AddTab.Recent, AddTab.Liked), addTabs(false, new))
        assertEquals(new + listOf(AddTab.Suggested, AddTab.Recent), addTabs(true, new))
    }

    @Test fun aMissingAlbumOrArtistLeavesThatTabOut() {
        assertEquals(listOf(similar, artist), afterAddTabs(searchRow(albumId = null)))
        assertEquals(listOf(similar, artist), afterAddTabs(searchRow(albumName = null)))
        assertEquals(listOf(similar, album), afterAddTabs(searchRow(artists = emptyList(), artistId = null)))
    }

    @Test fun aSingleHasNoAlbumTab() {
        val tabs = afterAddTabs(searchRow(title = "Attention", albumName = " attention "))
        assertTrue(tabs.none { it is AddTab.Album })
    }

    @Test fun anAlbumWithNoOtherSongIsNoticedOnceLoaded() {
        val seed = searchRow()
        assertTrue(albumHasNoOtherSong(TabSongs(listOf(seed)), seed.videoId))
        assertTrue(albumHasNoOtherSong(TabSongs(emptyList()), seed.videoId))
        assertFalse(albumHasNoOtherSong(TabSongs(listOf(seed, song("other"))), seed.videoId))
        assertFalse(albumHasNoOtherSong(TabSongs(listOf(seed), next = "more"), seed.videoId))
        assertFalse(albumHasNoOtherSong(TabSongs(emptyList(), failed = true), seed.videoId))
        assertFalse(albumHasNoOtherSong(null, seed.videoId))
    }

    @Test fun artistNameAndIdComeFromTheSameCredit() {
        val tabs = afterAddTabs(
            searchRow(
                artist = "B. V. Shrunga, Vasuki Vaibhav",
                artists = listOf(ArtistRef("B. V. Shrunga"), ArtistRef("Vasuki Vaibhav", "UCvasuki")),
            ),
        )
        assertTrue(artist in tabs)
    }

    @Test fun withoutCreditsOnlyOneClearNameIsUsed() {
        assertTrue(artist in afterAddTabs(searchRow(artists = emptyList())))
        listOf("Shrunga, Vasuki", "Shrunga & Vasuki", "Shrunga and Vasuki", "Shrunga feat. Vasuki").forEach {
            val tabs = afterAddTabs(searchRow(artist = it, artists = emptyList()))
            assertTrue(it, tabs.none { tab -> tab is AddTab.Artist })
        }
    }

    @Test fun similarKeepsSongsOnly() = runTest {
        val batch = afterAddBatch(
            similar, null,
            radio = { Result.success(listOf(song("clip", isVideo = true), song("song"))) },
        ).getOrThrow()
        assertEquals(ids(listOf(song("song"))), ids(batch.songs))
        assertNull(batch.next)
    }

    @Test fun albumPagesThroughItsOwnRowsNotTheSuggestedOnes() = runTest {
        val browse: suspend (String) -> Result<YtMusicRepository.SongPage> = {
            Result.success(YtMusicRepository.SongPage(listOf(song("track")), "page2", suggested = listOf(song("no"))))
        }
        val first = afterAddBatch(album, null, browse = browse).getOrThrow()
        assertEquals(ids(listOf(song("track"))), ids(first.songs))
        val second = afterAddBatch(
            album, first.next,
            moreSongs = { token ->
                assertEquals("page2", token)
                Result.success(YtMusicRepository.SongPage(listOf(song("last")), null))
            },
        ).getOrThrow()
        assertEquals(ids(listOf(song("last"))), ids(second.songs))
        assertNull(second.next)
    }

    @Test fun artistLoadsTheLandingThenTheFullListThenItsPages() = runTest {
        val asked = mutableListOf<String>()
        val load: suspend (String?) -> SongBatch = { token ->
            afterAddBatch(
                artist, token,
                landing = {
                    asked += "landing $it"
                    Result.success(ArtistPage(listOf(song("hit")), "VLall", emptyList()))
                },
                browse = {
                    asked += "browse $it"
                    Result.success(YtMusicRepository.SongPage(listOf(song("all")), "page2"))
                },
                moreSongs = {
                    asked += "more $it"
                    Result.success(YtMusicRepository.SongPage(listOf(song("end")), null))
                },
            ).getOrThrow()
        }
        val first = load(null)
        assertEquals(listOf("landing UCvasuki"), asked)
        val second = load(first.next)
        val third = load(second.next)
        assertEquals(listOf("landing UCvasuki", "browse VLall", "more page2"), asked)
        assertNull(third.next)
    }

    @Test fun aLateAnswerForAReplacedSongIsIgnored() = runTest {
        val slow = CompletableDeferred<Unit>()
        var calls = 0
        val tabs = AddTabs(this) { _, _ ->
            val call = ++calls
            if (call == 1) withContext(NonCancellable) { slow.await() }
            else delay(10)
            Result.success(SongBatch(listOf(song("answer$call"))))
        }
        tabs.show(similar)
        testScheduler.runCurrent()
        tabs.drop(listOf(similar))
        tabs.show(similar)
        testScheduler.runCurrent()
        slow.complete(Unit)
        testScheduler.runCurrent()
        assertNull(tabs[similar])
        // The dropped load ending must not let the new one be started twice.
        tabs.show(similar)
        testScheduler.advanceUntilIdle()
        assertEquals(2, calls)
        assertEquals(ids(listOf(song("answer2"))), ids(tabs[similar]!!.songs))
    }
}
