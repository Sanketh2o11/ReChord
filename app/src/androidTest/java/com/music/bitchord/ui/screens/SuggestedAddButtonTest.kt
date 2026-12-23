package com.music.bitchord.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.music.bitchord.R
import com.music.bitchord.ui.SuggestedAdds
import com.music.bitchord.ui.components.QueueActionNotice
import com.music.bitchord.ui.components.QueueActionNoticeHost
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SuggestedAddButtonTest {
    @get:Rule val ui = createComposeRule()

    @Test fun pendingIgnoresTapsThenFailureAllowsRetryAndSuccessShowsCheck() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val plus = context.getString(R.string.add_to_playlist)
        val adding = context.getString(R.string.playlist_song_adding)
        val added = context.getString(R.string.song_added_to_playlist)
        val failed = context.getString(R.string.playlist_song_failed, "First")
        val gate = CompletableDeferred<Unit>()
        val adds = SuggestedAdds()
        val key = "playlist" to "song"
        var taps = 0
        ui.setContent {
            val scope = rememberCoroutineScope()
            var notice by remember { mutableStateOf<QueueActionNotice?>(null) }
            Column {
                SuggestedAddButton(adds.state(key), Color.Blue) {
                    taps++
                    adds.start(scope, key, send = {
                        gate.await()
                        if (taps == 1) Result.failure(IllegalStateException()) else Result.success(null)
                    }, move = {}, fail = { notice = QueueActionNotice(1, failed) })
                }
                QueueActionNoticeHost(notice)
            }
        }
        ui.onNodeWithContentDescription(plus).performClick()
        ui.onNodeWithContentDescription(adding).assertIsNotEnabled().performTouchInput { click() }
        ui.runOnIdle {
            assertEquals(1, taps)
            gate.complete(Unit)
        }
        ui.onNodeWithText(failed).assertIsDisplayed()
        ui.mainClock.autoAdvance = false
        ui.onNodeWithContentDescription(plus).performClick()
        ui.mainClock.advanceTimeBy(100)
        ui.onNodeWithContentDescription(added).assertIsDisplayed()
    }
}
