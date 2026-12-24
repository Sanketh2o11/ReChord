package com.music.bitchord.ui.screens

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.music.bitchord.data.model.HomeShelf
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.ui.theme.BitChordTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LibraryListViewTest {
    @get:Rule val ui = createComposeRule()

    private val longName = "Road trip " + "with a very long playlist name ".repeat(8)

    // The view choice is saved, so every test starts from the list and leaves it there.
    @Before @After fun listView() = AppSettings.setLibraryGridView(false)

    private fun bounds(title: String) = ui.onNodeWithText(title).getUnclippedBoundsInRoot()

    private fun assertStacked() {
        assertEquals(bounds("Gym").left, bounds(longName).left)
        assertTrue(bounds(longName).top > bounds("Gym").top)
    }

    private fun assertSideBySide() {
        assertEquals(bounds("Gym").top, bounds(longName).top)
        assertTrue(bounds("Gym").left != bounds(longName).left)
    }

    private fun show(
        direction: LayoutDirection,
        titles: List<String> = listOf("Gym", longName, "أغاني الطريق"),
    ) {
        val items = titles.map {
            ShelfItem(title = it, subtitle = "", thumbnailUrl = null, videoId = null, browseId = it)
        }
        ui.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                BitChordTheme {
                    LibraryGridPage(
                        shelf = HomeShelf("Playlists", items),
                        gridState = rememberLazyGridState(),
                        onItemClick = {},
                        onItemLongPress = {},
                        contentPadding = PaddingValues(),
                    )
                }
            }
        }
    }

    @Test fun searchNarrowsReportsNoMatchAndClears() {
        show(LayoutDirection.Ltr)
        ui.onNodeWithText("Gym").assertIsDisplayed()

        ui.onNode(hasSetTextAction()).performTextInput("gym")
        ui.onNodeWithText(longName).assertDoesNotExist()

        ui.onNode(hasSetTextAction()).performTextReplacement("zzz")
        ui.onNodeWithText("No results for “zzz”").assertIsDisplayed()
        ui.onNodeWithText("Gym").assertDoesNotExist()

        ui.onNode(hasSetTextAction()).performTextClearance()
        ui.onNodeWithText("No results for “zzz”").assertDoesNotExist()
        ui.onNodeWithText("Gym").assertIsDisplayed()
        ui.onNodeWithText(longName).assertIsDisplayed()
    }

    @Test fun emptyShelfSearchesWithoutCrashing() {
        show(LayoutDirection.Ltr, titles = emptyList())
        ui.onNodeWithText("No results", substring = true).assertDoesNotExist()
        ui.onNode(hasSetTextAction()).performTextInput("gym")
        ui.onNodeWithText("No results for “gym”").assertIsDisplayed()
    }

    @Test fun switchingViewChangesTheLayout() {
        show(LayoutDirection.Ltr)
        assertStacked()
        ui.onNodeWithContentDescription("Grid view").performClick()
        ui.waitForIdle()
        assertSideBySide()
        ui.onNodeWithContentDescription("List view").performClick()
        ui.waitForIdle()
        assertStacked()
    }

    @Test fun gridChoiceSurvivesRestart() {
        show(LayoutDirection.Ltr)
        ui.onNodeWithContentDescription("Grid view").performClick()
        ui.waitForIdle()
        // Forget the value in memory, then read the saved one as a cold start does.
        ui.runOnIdle {
            AppSettings.libraryGridView.value = false
            AppSettings.reload()
        }
        ui.waitForIdle()
        ui.onNodeWithContentDescription("List view").assertIsDisplayed()
        assertSideBySide()
    }

    @Test fun rightToLeftMirrorsListAndGrid() {
        show(LayoutDirection.Rtl)
        val middle = ui.onRoot().getUnclippedBoundsInRoot().right / 2
        // The title's own node: it starts beside the art, on the right.
        val title = ui.onNodeWithText("Gym", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue(title.left > middle)

        ui.onNodeWithContentDescription("Grid view").performClick()
        ui.waitForIdle()
        assertTrue(bounds("Gym").left > bounds(longName).left)

        ui.onNode(hasSetTextAction()).performTextInput("أغاني")
        ui.onNodeWithText("أغاني الطريق").assertIsDisplayed()
        ui.onNodeWithText("Gym").assertDoesNotExist()
    }
}
