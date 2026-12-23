package com.music.bitchord.ui.screens

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.music.bitchord.R
import com.music.bitchord.data.model.Song
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AddSongsSheetTest {
    @get:Rule val ui = createComposeRule()

    @Test fun retryThenAddWithoutDismissing() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val plus = context.getString(R.string.add_to_playlist)
        val tick = context.getString(R.string.song_added_to_playlist)
        val first = Song("1", "First", "Artist", null)
        val second = Song("2", "Second", "Artist", null)
        var attempts = 0
        var complete: ((Int, Int, Int) -> Unit)? = null
        ui.setContent {
            AddSongsSheet(
                existing = listOf(first),
                onAdd = { song, callback ->
                    assertEquals(second, song)
                    complete = callback
                },
                onDismiss = { error("Unexpected dismissal") },
                search = {
                    if (++attempts == 1) Result.failure(IllegalStateException())
                    else Result.success(listOf(first, second))
                },
            )
        }
        ui.onNode(hasSetTextAction()).performTextInput("Artist")
        ui.mainClock.advanceTimeBy(500)
        ui.onNodeWithText(context.getString(R.string.retry)).performClick()
        ui.mainClock.advanceTimeBy(500)
        ui.onNodeWithContentDescription(tick).assertExists()
        ui.onNodeWithContentDescription(plus).performClick()
        ui.onNodeWithContentDescription(plus).assertDoesNotExist()
        ui.runOnIdle { checkNotNull(complete)(0, 0, 1) }
        ui.onNodeWithContentDescription(plus).performClick()
        ui.runOnIdle { checkNotNull(complete)(1, 0, 0) }
        ui.onAllNodesWithContentDescription(tick).assertCountEquals(2)
    }
}
