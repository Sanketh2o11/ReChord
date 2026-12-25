package com.music.bitchord.ui.screens

import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.music.bitchord.R
import com.music.bitchord.data.model.ArtistRef
import com.music.bitchord.data.model.Song
import com.music.bitchord.ui.theme.rememberArtworkPalette
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AddSongsSheetTest {
    @get:Rule val ui = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private fun string(id: Int) = context.getString(id)

    private fun song(name: String) = Song(name.padEnd(11, '_'), name, "Artist", null)

    private var existing by mutableStateOf(listOf(song("Already")))
    private val added = mutableListOf<Song>()
    private val played = mutableListOf<String>()
    private var finish: ((Int, Int, Int) -> Unit)? = null
    private val finishes = mutableListOf<(Int, Int, Int) -> Unit>()
    private val loads = mutableListOf<AddTab>()
    private var recentLoads = 0

    private fun found(name: String = "Found") = Song(
        name.padEnd(11, '_'), name, "Singer", null,
        artistId = "UCsinger", artists = listOf(ArtistRef("Singer", "UCsinger")),
        albumId = "MPalbum", albumName = "Record",
    )

    private fun similarTo(name: String) = context.getString(R.string.shelf_similar_to, name)
    private val moreFromAlbum get() = context.getString(R.string.more_from, "Record")
    private val moreFromArtist get() = context.getString(R.string.more_from, "Singer")

    private fun show(
        liked: Boolean = false,
        suggested: List<Song> = listOf(song("Already"), song("First"), song("Second")),
        recent: Result<List<Song>> = Result.success(listOf(song("Heard"))),
        search: suspend (String) -> Result<List<Song>> = { Result.success(listOf(song("Found"))) },
        newSongs: (AddTab) -> List<Song> = { tab ->
            when (tab) {
                is AddTab.Album -> listOf(found(), song("Track"))
                is AddTab.Artist -> listOf(song("Hit"))
                else -> listOf(found(), song("Already"), song("Alike"))
            }
        },
    ) = ui.setContent {
        AddSongsScreen(
            playlistName = "Road mix",
            palette = { rememberArtworkPalette(imageUrl = null) },
            existing = existing,
            liked = liked,
            onAdd = { song, result -> added += song; finish = result; finishes += result },
            onDismiss = {},
            onPlay = { songs, index -> played += songs[index].title },
            search = search,
            suggest = { _, _ -> Result.success(suggested) },
            recent = { recentLoads++; recent },
            likedSongs = { Result.success(SongBatch(listOf(song("Loved")))) },
            newSongs = { tab, _ -> loads += tab; Result.success(SongBatch(newSongs(tab))) },
        )
    }

    private fun addButtons() = ui.onAllNodesWithContentDescription(string(R.string.add_to_playlist))
    private fun ticks() = ui.onAllNodesWithContentDescription(string(R.string.song_added_to_playlist))
    private fun field() = ui.onNode(hasSetTextAction())

    private fun searchFor(text: String) {
        field().performTextInput(text)
        ui.mainClock.advanceTimeBy(500)
    }

    /** Answers the last add and lets the tick run its time. */
    private fun answer(added: Int = 1, failed: Int = 0) {
        ui.runOnIdle { finish!!(added, 0, failed) }
        ui.mainClock.advanceTimeBy(1_000)
    }

    @Test fun ownPlaylistsOpenOnSuggestedWithThreeTabs() {
        show()
        ui.onNodeWithText(string(R.string.add_songs)).assertIsDisplayed()
        ui.onNodeWithText("Road mix").assertIsDisplayed()
        ui.onNodeWithText(string(R.string.suggested)).assertIsSelected()
        ui.onNodeWithText(string(R.string.recently_played)).assertIsDisplayed()
        ui.onNodeWithText(string(R.string.liked_tab)).assertIsDisplayed()
        ui.onNodeWithText("First").assertIsDisplayed()
        ui.onNodeWithText("Already").assertDoesNotExist()
    }

    @Test fun likedMusicHasNoLikedTab() {
        show(liked = true)
        ui.onNodeWithText(string(R.string.recently_played)).assertIsDisplayed()
        ui.onNodeWithText(string(R.string.liked_tab)).assertDoesNotExist()
    }

    @Test fun playDoesNotAddAndAddDoesNotPlay() {
        show()
        ui.onNodeWithText("First").performClick()
        ui.runOnIdle {
            assertEquals(listOf("First"), played)
            assertEquals(0, added.size)
        }
        addButtons()[1].performClick()
        ui.runOnIdle {
            assertEquals(listOf("First"), played)
            assertEquals(listOf("Second"), added.map { it.title })
        }
        ui.onNodeWithText(string(R.string.add_songs)).assertIsDisplayed()
    }

    @Test fun anAddedSongStaysInPlaceWithATick() {
        show()
        addButtons()[0].performClick()
        ui.runOnIdle {
            existing = existing + song("First")
            finish!!(1, 0, 0)
        }
        ui.onNodeWithText("First").assertIsDisplayed()
        ticks().assertCountEquals(1)
    }

    @Test fun theTabIsStillThereAfterASearch() {
        show()
        ui.onNodeWithText(string(R.string.recently_played)).performClick()
        ui.onNodeWithText("Heard").assertIsDisplayed()
        ui.onNode(hasSetTextAction()).performTextInput("fou")
        ui.mainClock.advanceTimeBy(500)
        ui.onNodeWithText("Found").assertIsDisplayed()
        ui.onNodeWithText(string(R.string.recently_played)).assertDoesNotExist()
        ui.onNode(hasSetTextAction()).performTextClearance()
        ui.onNodeWithText(string(R.string.recently_played)).assertIsSelected()
        ui.onNodeWithText("Heard").assertIsDisplayed()
    }

    @Test fun oneTabFailingDoesNotAffectTheOthers() {
        show(recent = Result.failure(RuntimeException()))
        ui.onNodeWithText(string(R.string.recently_played)).performClick()
        ui.onNodeWithText(string(R.string.retry)).assertIsDisplayed()
        ui.onNodeWithText(string(R.string.suggested)).performClick()
        ui.onNodeWithText("First").assertIsDisplayed()
        ui.onNodeWithText(string(R.string.retry)).assertDoesNotExist()
    }

    @Test fun retryThenAddFromSearchWithoutDismissing() {
        var attempts = 0
        show(search = {
            if (++attempts == 1) Result.failure(RuntimeException())
            else Result.success(listOf(song("Already"), song("Found")))
        })
        ui.onNode(hasSetTextAction()).performTextInput("fou")
        ui.mainClock.advanceTimeBy(500)
        ui.onNodeWithText(string(R.string.retry)).performClick()
        ui.mainClock.advanceTimeBy(500)
        // A song already in the playlist is still listed in search, ticked.
        ticks().assertCountEquals(1)
        addButtons()[0].performClick()
        ui.runOnIdle { finish!!(0, 0, 1) }
        addButtons()[0].performClick()
        // The tick shows on the search row before the screen moves on.
        ui.mainClock.autoAdvance = false
        ui.runOnUiThread { finish!!(1, 0, 0) }
        ui.mainClock.advanceTimeBy(100)
        ticks().assertCountEquals(2)
        ui.mainClock.autoAdvance = true
        ui.mainClock.advanceTimeBy(1_000)
        ui.onNodeWithText(similarTo("Found")).assertIsSelected()
    }

    @Test fun addingFromSearchGoesToSimilarWithTheListsAlreadyLoading() {
        show(search = { Result.success(listOf(found())) })
        searchFor("fou")
        addButtons()[0].performClick()
        ui.runOnIdle { assertEquals(3, loads.distinct().size) }
        field().assertTextContains("fou")
        answer()
        ui.onNodeWithText("fou").assertDoesNotExist()
        field().assertIsNotFocused()
        ui.onNodeWithText(similarTo("Found")).assertIsSelected()
        ui.onNodeWithText("Alike").assertIsDisplayed()
        // Neither the added song nor one already in the playlist is offered.
        ui.onNodeWithText("Found").assertDoesNotExist()
        ui.onNodeWithText("Already").assertDoesNotExist()
        ui.onNodeWithText(moreFromAlbum).performScrollTo().performClick()
        ui.onNodeWithText("Track").assertIsDisplayed()
        ui.onNodeWithText(moreFromArtist).performScrollTo().performClick()
        ui.onNodeWithText("Hit").assertIsDisplayed()
        ui.runOnIdle { assertEquals(3, loads.size) }
    }

    @Test fun aFailedAddStaysOnTheSearchWithNoNewTabs() {
        show(search = { Result.success(listOf(found())) })
        searchFor("fou")
        addButtons()[0].performClick()
        answer(added = 0, failed = 1)
        field().assertTextContains("fou")
        ui.onNodeWithText(context.getString(R.string.playlist_song_failed, "Found")).assertIsDisplayed()
        field().performTextClearance()
        ui.onNodeWithText(string(R.string.suggested)).assertIsSelected()
        ui.onNodeWithText(similarTo("Found")).assertDoesNotExist()
    }

    @Test fun aChangedSearchIsNotPulledAway() {
        show(search = { Result.success(listOf(found())) })
        searchFor("fou")
        addButtons()[0].performClick()
        field().performTextReplacement("other")
        answer()
        field().assertTextContains("other")
        ui.onNodeWithText(similarTo("Found")).assertDoesNotExist()
        field().performTextClearance()
        ui.onNodeWithText(similarTo("Found")).assertIsSelected()
    }

    @Test fun addingInsideATabMakesNoNewTabs() {
        show()
        addButtons()[0].performClick()
        answer()
        ui.onNodeWithText(string(R.string.suggested)).assertIsSelected()
        ui.onNodeWithText(similarTo("First")).assertDoesNotExist()
        ui.runOnIdle { assertEquals(0, loads.size) }
    }

    @Test fun theUsualTabsKeepTheirSongs() {
        show(search = { Result.success(listOf(found())) })
        ui.onNodeWithText(string(R.string.recently_played)).performClick()
        searchFor("fou")
        addButtons()[0].performClick()
        answer()
        ui.onNodeWithText(string(R.string.recently_played)).performScrollTo().performClick()
        ui.onNodeWithText("Heard").assertIsDisplayed()
        ui.runOnIdle { assertEquals(1, recentLoads) }
    }

    @Test fun anAlbumWithNoOtherSongHasNoTab() {
        show(
            search = { Result.success(listOf(found())) },
            newSongs = { if (it is AddTab.Album) listOf(found()) else listOf(song("Alike")) },
        )
        searchFor("fou")
        addButtons()[0].performClick()
        answer()
        ui.onNodeWithText(similarTo("Found")).assertIsSelected()
        ui.onNodeWithText(moreFromAlbum).assertDoesNotExist()
        ui.onNodeWithText(moreFromArtist).assertExists()
    }

    @Test fun theLastSongTappedGetsTheTabs() {
        show(search = { Result.success(listOf(found("One"), found("Two"))) })
        searchFor("fou")
        addButtons()[0].performClick()
        addButtons()[0].performClick()
        ui.runOnIdle {
            finishes[1](1, 0, 0)
            finishes[0](1, 0, 0)
        }
        ui.mainClock.advanceTimeBy(1_000)
        ui.onNodeWithText(similarTo("Two")).assertIsSelected()
        ui.onNodeWithText(similarTo("One")).assertDoesNotExist()
    }
}
