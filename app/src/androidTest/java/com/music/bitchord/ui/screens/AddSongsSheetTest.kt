package com.music.bitchord.ui.screens

import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.music.bitchord.R
import com.music.bitchord.data.model.Song
import com.music.bitchord.ui.theme.rememberArtworkPalette
import kotlinx.coroutines.CompletableDeferred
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
    private val queued = mutableListOf<List<String>>()
    private var finish: ((Int, Int, Int) -> Unit)? = null

    private fun show(
        liked: Boolean = false,
        suggested: List<Song> = listOf(song("Already"), song("First"), song("Second")),
        recent: Result<List<Song>> = Result.success(listOf(song("Heard"))),
        search: suspend (String) -> Result<List<Song>> = { Result.success(listOf(song("Found"))) },
        radio: suspend (String) -> Result<List<Song>> = { Result.success(emptyList()) },
    ) = ui.setContent {
        AddSongsScreen(
            playlistName = "Road mix",
            palette = { rememberArtworkPalette(imageUrl = null) },
            existing = existing,
            liked = liked,
            onAdd = { song, result -> added += song; finish = result },
            onDismiss = {},
            onPlay = { songs, index ->
                played += songs[index].title
                queued += songs.map { it.title }
            },
            search = search,
            radio = radio,
            suggest = { _, _ -> Result.success(suggested) },
            recent = { recent },
            likedSongs = { Result.success(SongBatch(listOf(song("Loved")))) },
        )
    }

    private fun addButtons() = ui.onAllNodesWithContentDescription(string(R.string.add_to_playlist))
    private fun ticks() = ui.onAllNodesWithContentDescription(string(R.string.song_added_to_playlist))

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
        ui.runOnIdle { finish!!(1, 0, 0) }
        ticks().assertCountEquals(2)
        ui.onNode(hasSetTextAction()).assertIsDisplayed()
    }

    private val matches = Result.success((1..5).map { song("Match$it") })
    private val twoMatches = Result.success(listOf(song("Found"), song("Other")))

    private fun type(text: String) {
        ui.onNode(hasSetTextAction()).performTextInput(text)
        ui.mainClock.advanceTimeBy(500)
        // Puts the keyboard away, so more of the list is on screen.
        ui.onNode(hasSetTextAction()).performImeAction()
    }

    private fun answer(station: CompletableDeferred<Result<List<Song>>>, vararg names: String) {
        ui.runOnIdle { station.complete(Result.success(names.map(::song))) }
        ui.mainClock.advanceTimeBy(100)
    }

    private fun scrollTo(matcher: SemanticsMatcher) =
        ui.onNode(hasScrollToNodeAction()).performScrollToNode(matcher)

    private fun top(title: String) = ui.onNodeWithText(title).fetchSemanticsNode().boundsInRoot.top

    private fun assertInOrder(vararg texts: String) =
        assertEquals(texts.toList(), texts.sortedBy(::top))

    /** Taps the first row and returns what would play: the list in its visible order. */
    private fun queueFrom(title: String): List<String> {
        scrollTo(hasText(title))
        ui.onNodeWithText(title).performClick()
        return ui.runOnIdle { queued.last() }
    }

    private val allMatches = (1..5).map { "Match$it" }

    @Test fun theBestMatchesShowWithSimilarSongsLoadingUnderThem() {
        val station = CompletableDeferred<Result<List<Song>>>()
        show(search = { matches }, radio = { station.await() })
        type("mat")
        assertEquals(allMatches, queueFrom("Match1"))
        ui.onNodeWithText("Match5").assertDoesNotExist()
        ui.onNodeWithText(string(R.string.more_results)).assertDoesNotExist()
        scrollTo(hasTestTag("similarLoading"))
        ui.onNodeWithTag("similarLoading").assertIsDisplayed()
        ui.onNodeWithText(string(R.string.similar_songs)).assertIsDisplayed()

        answer(station, "Alike")
        ui.onNodeWithTag("similarLoading").assertDoesNotExist()
        assertEquals(allMatches.take(4) + "Alike" + "Match5", queueFrom("Match1"))
        scrollTo(hasText("Match5"))
        assertInOrder("Alike", string(R.string.more_results), "Match5")
        scrollTo(hasText(string(R.string.similar_songs)))
        ui.onNodeWithText(string(R.string.similar_songs)).assertIsDisplayed()
    }

    @Test fun aSlowStationLeavesOnePlainList() {
        val station = CompletableDeferred<Result<List<Song>>>()
        show(search = { twoMatches }, radio = { station.await() })
        type("fou")
        ui.mainClock.advanceTimeBy(3_000)
        ui.onNodeWithTag("similarLoading").assertDoesNotExist()
        answer(station, "Alike")
        ui.onNodeWithText("Alike").assertDoesNotExist()
        ui.onNodeWithText(string(R.string.similar_songs)).assertDoesNotExist()
        ui.onNodeWithText(string(R.string.more_results)).assertDoesNotExist()
        assertInOrder("Found", "Other")
    }

    @Test fun anOldQuerysSimilarSongsNeverShowUnderANewOne() {
        val old = CompletableDeferred<Result<List<Song>>>()
        show(
            search = { Result.success(listOf(song(if (it == "old") "Before" else "After"))) },
            radio = { if (it == song("Before").videoId) old.await() else Result.success(emptyList()) },
        )
        ui.onNode(hasSetTextAction()).performTextInput("old")
        ui.mainClock.advanceTimeBy(500)
        ui.onNodeWithText("Before").assertIsDisplayed()
        ui.onNode(hasSetTextAction()).performTextReplacement("new")
        ui.mainClock.advanceTimeBy(500)
        answer(old, "Stale")
        ui.onNodeWithText("After").assertIsDisplayed()
        ui.onNodeWithText("Stale").assertDoesNotExist()
    }

    @Test fun addingASimilarSongTicksItWhereItIs() {
        show(search = { twoMatches }, radio = { Result.success(listOf(song("Alike"))) })
        type("fou")
        val heading = string(R.string.similar_songs)
        assertInOrder("Found", "Other", heading, "Alike")
        ui.onNodeWithText(string(R.string.more_results)).assertDoesNotExist()
        addButtons()[2].performClick()
        ui.runOnIdle {
            assertEquals(listOf("Alike"), added.map { it.title })
            existing = existing + song("Alike")
            finish!!(1, 0, 0)
        }
        ticks().assertCountEquals(1)
        assertInOrder("Found", "Other", heading, "Alike")
    }

    @Test fun theClearButtonReturnsToTheTabThatWasOpen() {
        show()
        ui.onNodeWithText(string(R.string.liked_tab)).performClick()
        type("fou")
        ui.onNodeWithContentDescription("Clear search").performClick()
        ui.onNodeWithText(string(R.string.liked_tab)).assertIsSelected()
        ui.onNodeWithText("Loved").assertIsDisplayed()
    }
}
