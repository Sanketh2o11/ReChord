package com.music.bitchord.data.settings

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** The player's party button is there for everyone who never touched its switch. */
@RunWith(AndroidJUnit4::class)
class ListenTogetherButtonDefaultTest {
    private val prefs = InstrumentationRegistry.getInstrumentation().targetContext
        .getSharedPreferences("bitchord_settings", Context.MODE_PRIVATE)
    private var saved: Any? = null

    @Before fun forgetTheChoice() {
        saved = prefs.all[KEY]
        prefs.edit().remove(KEY).commit()
        AppSettings.reload()
    }

    @After fun restoreTheChoice() {
        prefs.edit().apply {
            (saved as? Boolean)?.let { putBoolean(KEY, it) } ?: remove(KEY)
        }.commit()
        AppSettings.reload()
    }

    @Test fun shownByDefault() {
        assertTrue(AppSettings.showListenTogetherButton.value)
    }

    @Test fun turningItOffIsKept() {
        AppSettings.setShowListenTogetherButton(false)
        AppSettings.reload()
        assertFalse(AppSettings.showListenTogetherButton.value)
    }

    private companion object {
        const val KEY = "show_listen_together_button"
    }
}
