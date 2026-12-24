package com.music.bitchord.ui.player

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.music.bitchord.data.model.LikeStatus
import com.music.bitchord.data.model.Song
import com.music.bitchord.playback.PlaybackPosition
import com.music.bitchord.ui.theme.BitChordTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LandscapePlayerControlsTest {
    @get:Rule val ui = createComposeRule()

    @Test fun phoneOnItsSide() = controlsWork(DpSize(800.dp, 380.dp))

    @Test fun tabletInLandscape() = controlsWork(DpSize(1280.dp, 800.dp))

    private fun controlsWork(size: DpSize) {
        val song = Song(videoId = "v", title = "First", artist = "Artist", thumbnailUrl = null)
        val taps = mutableListOf<String>()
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
                        likeStatus = LikeStatus.INDIFFERENT,
                        onToggleLike = { taps += "like" },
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
        for (label in listOf("Like", "Pause", "Next")) {
            ui.onNodeWithContentDescription(label).assertIsDisplayed().performClick()
            ui.mainClock.advanceTimeBy(1_000)
        }
        ui.runOnIdle { assertEquals(listOf("like", "pause", "next"), taps) }
    }
}
