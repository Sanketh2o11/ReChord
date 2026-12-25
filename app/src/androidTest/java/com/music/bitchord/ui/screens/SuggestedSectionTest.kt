package com.music.bitchord.ui.screens

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.music.bitchord.R
import com.music.bitchord.data.model.Song
import com.music.bitchord.ui.theme.rememberArtworkPalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SuggestedSectionTest {
    @get:Rule val ui = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val refresh = context.getString(R.string.refresh)
    private val heading = context.getString(R.string.suggested)

    private var songs by mutableStateOf(listOf(song("First"), song("Second")))
    private var query by mutableStateOf("")
    private var loading by mutableStateOf(false)
    private var taps = 0

    private fun song(name: String) = Song(name.padEnd(11, '_'), name, "Artist", null)

    private fun show() = ui.setContent {
        val palette = rememberArtworkPalette(imageUrl = null)
        LazyColumn(Modifier.fillMaxSize()) {
            suggestedSection(
                suggested = songs,
                palette = palette,
                query = query,
                refresh = SuggestedRefreshAction(loading) { taps++; loading = true },
            )
        }
    }

    private fun button() = ui.onNodeWithTag("refresh-suggested")

    @Test fun buttonFollowsTheLastRow() {
        show()
        button().assertIsDisplayed().assertHeightIsAtLeast(androidx.compose.ui.unit.Dp(48f))
        ui.onNodeWithText(refresh).assertIsDisplayed()
        assertTrue(button().getUnclippedBoundsInRoot().top >= ui.onNodeWithText("Second").getUnclippedBoundsInRoot().bottom)
    }

    @Test fun whileLoadingTheOldRowsStayAndTapsAreIgnored() {
        ui.mainClock.autoAdvance = false
        show()
        button().performClick()
        ui.mainClock.advanceTimeBy(100)
        ui.onNodeWithText("First").assertIsDisplayed()
        // Laid out to hold the pill's size, but neither drawn nor read out.
        ui.onNodeWithText(refresh).assertDoesNotExist()
        button().assertContentDescriptionEquals(refresh)
        button().assertIsNotEnabled().performTouchInput { click() }
        ui.runOnIdle { assertEquals(1, taps) }
    }

    @Test fun thePillKeepsItsSizeWhileLoading() {
        ui.mainClock.autoAdvance = false
        show()
        val before = button().getUnclippedBoundsInRoot()
        button().performClick()
        ui.mainClock.advanceTimeBy(100)
        button().assertIsNotEnabled()
        assertEquals(before, button().getUnclippedBoundsInRoot())
    }

    @Test fun newRowsReplaceTheOld() {
        show()
        button().performClick()
        songs = listOf(song("Third"))
        loading = false
        ui.onNodeWithText("Third").assertIsDisplayed()
        ui.onNodeWithText("First").assertDoesNotExist()
        button().assertIsEnabled()
    }

    @Test fun afterAFailureTheRowsStayAndTheButtonWorksAgain() {
        show()
        button().performClick()
        loading = false
        ui.onNodeWithText("First").assertIsDisplayed()
        button().assertIsEnabled().performClick()
        ui.runOnIdle { assertEquals(2, taps) }
    }

    @Test fun hiddenWhileFiltering() {
        show()
        button().assertIsDisplayed()
        query = "fir"
        button().assertDoesNotExist()
    }

    @Test fun headingAndButtonStayOnceEverySuggestionIsAdded() {
        show()
        songs = emptyList()
        ui.onNodeWithText(heading).assertIsDisplayed()
        button().assertIsDisplayed()
    }
}
