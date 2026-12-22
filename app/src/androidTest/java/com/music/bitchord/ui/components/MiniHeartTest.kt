package com.music.bitchord.ui.components

import androidx.compose.runtime.remember
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performTouchInput
import androidx.test.platform.app.InstrumentationRegistry
import com.music.bitchord.R
import com.music.bitchord.data.model.Song
import com.music.bitchord.ui.theme.BitChordTheme
import dev.chrisbanes.haze.HazeState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class MiniHeartTest {
    @get:Rule val ui = createComposeRule()

    @Test fun tappingHeartOnlyTogglesLike() {
        var likes = 0
        var expands = 0
        ui.setContent {
            BitChordTheme(darkTheme = true) {
                MiniPlayer(
                    song = Song(videoId = "a", title = "Track", artist = "Artist", thumbnailUrl = null),
                    isPlaying = false, isLoading = false, hazeState = remember { HazeState() },
                    liked = false, onToggleLike = { likes++ },
                    onPlayPause = {}, onNext = {}, onPrevious = {}, onExpand = { expands++ },
                )
            }
        }
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        ui.onNodeWithContentDescription(context.getString(R.string.like)).performTouchInput { click() }
        ui.runOnIdle {
            assertEquals(1, likes)
            assertEquals(0, expands)
        }
    }
}
