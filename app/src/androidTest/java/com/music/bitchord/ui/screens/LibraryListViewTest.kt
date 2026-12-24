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
import com.music.bitchord.ui.theme.BitChordTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LibraryListViewTest {
    @get:Rule val ui = createComposeRule()

    private val longName = "Road trip " + "with a very long playlist name ".repeat(8)

    private fun show(direction: LayoutDirection) {
        val items = listOf("Gym", longName, "أغاني الطريق").map {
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

    @Test fun searchesEmptiesAndSwitchesView() {
        show(LayoutDirection.Ltr)
        ui.onNodeWithText("Gym").assertIsDisplayed()
        ui.onNodeWithText(longName).assertIsDisplayed()

        ui.onNode(hasSetTextAction()).performTextInput("gym")
        ui.onNodeWithText(longName).assertDoesNotExist()

        ui.onNode(hasSetTextAction()).performTextReplacement("zzz")
        ui.onNodeWithText("No results for “zzz”").assertIsDisplayed()

        ui.onNode(hasSetTextAction()).performTextClearance()
        ui.onNodeWithContentDescription("Grid view").performClick()
        ui.onNodeWithContentDescription("List view").assertIsDisplayed()
        ui.onNodeWithText("Gym").assertIsDisplayed()
    }

    @Test fun rightToLeftListAndSearch() {
        show(LayoutDirection.Rtl)
        ui.onNodeWithText("أغاني الطريق").assertIsDisplayed()
        ui.onNodeWithText(longName).assertIsDisplayed()
        ui.onNode(hasSetTextAction()).performTextInput("أغاني")
        ui.onNodeWithText("أغاني الطريق").assertIsDisplayed()
        ui.onNodeWithText("Gym").assertDoesNotExist()
    }
}
