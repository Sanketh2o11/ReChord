package com.music.bitchord.ui.lockscreen

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.music.bitchord.data.model.Song
import com.music.bitchord.ui.player.LockScreenNowPlaying
import com.music.bitchord.ui.player.rememberLockScreenTrackSwipe
import com.music.bitchord.ui.theme.BitChordTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LockScreenControlsTest {
    @get:Rule val ui = createComposeRule()

    @Test fun onlyTransportLikeAndLyricsCanBeTapped() {
        val song = Song(videoId = "v", title = "First", artist = "Artist", thumbnailUrl = null)
        ui.mainClock.autoAdvance = false
        ui.setContent {
            BitChordTheme(darkTheme = true) {
                LockScreenNowPlaying(
                    song = song,
                    isPlaying = true,
                    isLoading = false,
                    positionMs = { 0L },
                    durationMs = 180_000,
                    liked = false,
                    canLike = true,
                    hasNext = true,
                    onToggleLike = {},
                    onPrevious = {},
                    onPlayPause = {},
                    onNext = {},
                    onSeek = {},
                    lyricsOpen = false,
                    onToggleLyrics = {},
                    swipe = rememberLockScreenTrackSwipe(song),
                )
            }
        }
        ui.mainClock.advanceTimeBy(1_000)
        val labels = ui.onAllNodes(hasClickAction()).fetchSemanticsNodes().map {
            it.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString().orEmpty()
        }
        assertEquals(listOf("Like", "Lyrics", "Next", "Pause", "Previous"), labels.sorted())
    }
}
