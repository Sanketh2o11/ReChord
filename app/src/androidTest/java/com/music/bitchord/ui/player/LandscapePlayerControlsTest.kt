package com.music.bitchord.ui.player

import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.music.bitchord.data.model.LikeStatus
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.playback.PlaybackPosition
import com.music.bitchord.ui.theme.BitChordTheme
import org.junit.Assert.assertEquals
import org.junit.After
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

// Experiment only, not for merge: the a0/a1/a2 tests run first, in that order, to show what the
// emulator cannot draw.
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
@RunWith(AndroidJUnit4::class)
class LandscapePlayerControlsTest {
    @get:Rule val ui = createComposeRule()

    private val phone = DpSize(800.dp, 380.dp)
    private val tablet = DpSize(1280.dp, 800.dp)
    private val taps = mutableListOf<String>()
    private var likeStatus by mutableStateOf(LikeStatus.INDIFFERENT)
    private var captionWasHidden = false
    private var blurWasReduced = false

    @Before fun showCaption() {
        captionWasHidden = AppSettings.hideSongStatus.value
        AppSettings.setHideSongStatus(false)
        blurWasReduced = AppSettings.reduceDynamicBlur.value
    }

    @After fun restoreCaption() {
        AppSettings.setHideSongStatus(captionWasHidden)
        AppSettings.setReduceDynamicBlur(blurWasReduced)
    }

    /** Caption and player with no like: no receipt, no filled heart. */
    @Test fun a0_captionWithoutLike() {
        probe("a0 show")
        show(phone)
        ui.mainClock.advanceTimeBy(5_000)
        ui.onNodeWithText("Playing from Road mix").assertIsDisplayed()
        probe("a0 done")
    }

    /** Everything the failing check draws, except the live blur. */
    @Test fun a1_likeWithBlurReduced() {
        AppSettings.setReduceDynamicBlur(true)
        changeOpensThePicker("a1")
    }

    @Test fun phoneOnItsSide() = controlsWork(phone)

    @Test fun tabletInLandscape() = controlsWork(tablet)

    @Test fun queueLabelOnAPhoneOnItsSide() = queueLabelShows(phone)

    @Test fun queueLabelOnATablet() = queueLabelShows(tablet)

    @Test fun hiddenSongStatusHidesTheQueueLabel() {
        AppSettings.setHideSongStatus(true)
        show(phone)
        ui.onNodeWithText("Playing from Road mix").assertDoesNotExist()
    }

    @Test fun a2_likeReceiptChangeOpensThePlaylistPicker() = changeOpensThePicker("a2")

    private fun probe(step: String) {
        Log.i("LandscapeProbe", step)
    }

    private fun changeOpensThePicker(run: String) {
        probe("$run show")
        show(phone)
        probe("$run tap Like")
        tap("Like")
        probe("$run receipt")
        ui.onNodeWithText("Added to Liked Music").assertIsDisplayed()
        probe("$run tap Change")
        ui.onNodeWithText("Change").assertIsDisplayed().performClick()
        ui.mainClock.advanceTimeBy(1_000)
        // The host opens the playlist picker from this callback.
        ui.runOnIdle { assertEquals(listOf("like", "picker"), taps) }
        ui.onNodeWithText("Change").assertDoesNotExist()
        probe("$run done")
    }

    @Test fun likeReceiptLeavesOnItsOwn() {
        show(phone)
        tap("Like")
        ui.onNodeWithText("Change").assertIsDisplayed()
        ui.mainClock.advanceTimeBy(5_000)
        ui.onNodeWithText("Change").assertDoesNotExist()
    }

    @Test fun changeIsOutOfReachUnderTheQueueOnAPhone() = changeHiddenUnder(phone, "Up next", "Up next")

    @Test fun changeIsOutOfReachUnderTheQueueOnATablet() = changeHiddenUnder(tablet, "Up next", "Up next")

    @Test fun changeIsOutOfReachUnderTheLyrics() = changeHiddenUnder(phone, "Lyrics", "Close lyrics")

    private fun changeHiddenUnder(size: DpSize, open: String, close: String) {
        show(size)
        tap("Like")
        ui.onNodeWithText("Change").assertIsDisplayed()
        tap(open, advanceMs = 700)
        ui.onNodeWithText("Change").assertIsNotDisplayed()
        // Still within the receipt's four seconds, so it was hidden rather than gone.
        tap(close, advanceMs = 700)
        ui.onNodeWithText("Change").assertIsDisplayed()
    }

    private fun tap(label: String, advanceMs: Long = 1_000) {
        ui.onNodeWithContentDescription(label).performClick()
        ui.mainClock.advanceTimeBy(advanceMs)
    }

    private fun queueLabelShows(size: DpSize) {
        show(size)
        ui.onNodeWithText("Playing from Road mix").assertIsDisplayed()
    }

    private fun controlsWork(size: DpSize) {
        show(size)
        for (label in listOf("Like", "Pause", "Next")) {
            ui.onNodeWithContentDescription(label).assertIsDisplayed()
            tap(label)
        }
        ui.runOnIdle { assertEquals(listOf("like", "pause", "next"), taps) }
    }

    private fun show(size: DpSize) {
        val song = Song(
            videoId = "v",
            title = "First",
            artist = "Artist",
            thumbnailUrl = null,
            playbackSource = "Road mix",
        )
        ui.mainClock.autoAdvance = false
        ui.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(size)) {
                BitChordTheme {
                    NowPlayingScreen(
                        song = song,
                        isPlaying = true,
                        isLoading = false,
                        position = PlaybackPosition(),
                        durationMs = 180_000,
                        audioVersionSwitching = false,
                        qualityUpgraded = false,
                        queue = listOf(song, song.copy(videoId = "w", title = "Second")),
                        queueIndex = 0,
                        hasPrevious = true,
                        hasNext = true,
                        repeatMode = 0,
                        shuffleEnabled = false,
                        autoplayEnabled = false,
                        signedIn = true,
                        accountName = null,
                        likeStatus = likeStatus,
                        onToggleLike = {
                            taps += "like"
                            likeStatus = LikeStatus.LIKE
                        },
                        onChangePlaylists = { taps += "picker" },
                        onPlayPause = { taps += "pause" },
                        onNext = { taps += "next" },
                        onPrevious = {},
                        previousRestarts = { false },
                        currentPlaybackSong = { song },
                        onBlockedControl = {},
                        onSeek = {},
                        onSeekFraction = {},
                        onToggleShuffle = {},
                        onCycleRepeat = {},
                        onToggleAutoplay = {},
                        onJumpTo = {},
                        onRemoveFromQueue = {},
                        onMoveInQueue = { _, _ -> },
                        onClearQueue = {},
                        onOpenMenu = {},
                        onOpenAlbum = {},
                        onOpenArtist = { _, _ -> },
                        onOpenPlaybackSource = {},
                        onListenTogether = {},
                        lyrics = null,
                        lyricsSource = null,
                        lyricsProviderStates = emptyMap(),
                        onSelectLyricsProvider = {},
                        lyricsUnavailable = false,
                        lyricsOffsetOpen = false,
                        onDismissLyricsOffset = {},
                        windowWidth = size.width,
                        windowHeight = size.height,
                    )
                }
            }
        }
        ui.mainClock.advanceTimeBy(1_000)
    }
}
