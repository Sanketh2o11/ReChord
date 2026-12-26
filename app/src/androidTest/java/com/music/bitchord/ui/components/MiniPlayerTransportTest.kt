package com.music.bitchord.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Search
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.test.platform.app.InstrumentationRegistry
import com.music.bitchord.R
import com.music.bitchord.data.model.Song
import com.music.bitchord.ui.components.backdrop.backdrops.rememberLayerBackdrop
import com.music.bitchord.ui.components.floatingtabbar.rememberFloatingTabBarScrollConnection
import com.music.bitchord.ui.theme.ReChordTheme
import dev.chrisbanes.haze.HazeState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** Both mini players end at play/pause; skipping is a swipe or a TalkBack action. */
class MiniPlayerTransportTest {
    @get:Rule val ui = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val song = Song(videoId = "a", title = "Track", artist = "Artist", thumbnailUrl = null)
    private var nexts = 0
    private var previouses = 0
    private var blocks = 0

    private fun setMiniPlayer(locked: Boolean = false) = ui.setContent {
        ReChordTheme(darkTheme = true) {
            MiniPlayer(
                song = song, isPlaying = false, isLoading = false, hazeState = remember { HazeState() },
                liked = false, onPlayPause = {}, onExpand = {},
                onNext = { nexts++ }, onPrevious = { previouses++ },
                controlsLocked = locked, onBlockedControl = { blocks++ },
            )
        }
    }

    private fun setGlassBar() = ui.setContent {
        ReChordTheme(darkTheme = true) {
            CompositionLocalProvider(LocalAppBackdrop provides rememberLayerBackdrop()) {
                GlassNavBar(
                    tabs = listOf(BottomTab("Home", Icons.Rounded.Home), BottomTab("Search", Icons.Rounded.Search)),
                    selectedIndex = 0, onTabSelected = {},
                    scrollConnection = rememberFloatingTabBarScrollConnection(),
                    song = song, isPlaying = false, isLoading = false, liked = false,
                    onPlayPause = {}, onExpand = {},
                    onNext = { nexts++ }, onPrevious = { previouses++ },
                )
            }
        }
    }

    private fun assertNoNextButtonAndSwipeStillSkips() {
        ui.onNodeWithContentDescription(context.getString(R.string.widget_next)).assertDoesNotExist()
        ui.onNodeWithContentDescription(context.getString(R.string.like)).assertHasClickAction()
        ui.onNodeWithContentDescription(context.getString(R.string.play)).assertHasClickAction()
        ui.onNodeWithText("Track").performTouchInput { swipeLeft() }
        ui.runOnIdle {
            assertEquals(1, nexts)
            assertEquals(0, previouses)
        }
    }

    private fun runSkipActions() {
        val actions = ui.onNodeWithText("Track").fetchSemanticsNode().config[SemanticsActions.CustomActions]
        assertEquals(
            listOf(context.getString(R.string.widget_next), context.getString(R.string.widget_previous)),
            actions.map { it.label },
        )
        ui.runOnUiThread { actions.forEach { it.action() } }
    }

    @Test fun miniPlayerHasNoNextButtonAndStillSwipes() {
        setMiniPlayer()
        assertNoNextButtonAndSwipeStillSkips()
    }

    @Test fun glassBarHasNoNextButtonAndStillSwipes() {
        setGlassBar()
        assertNoNextButtonAndSwipeStillSkips()
    }

    @Test fun talkBackActionsSkip() {
        setMiniPlayer()
        runSkipActions()
        ui.runOnIdle {
            assertEquals(1, nexts)
            assertEquals(1, previouses)
        }
    }

    @Test fun talkBackActionsRespectTheHostLock() {
        setMiniPlayer(locked = true)
        runSkipActions()
        ui.runOnIdle {
            assertEquals(2, blocks)
            assertEquals(0, nexts + previouses)
        }
    }
}
