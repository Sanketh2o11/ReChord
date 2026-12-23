package com.music.bitchord.auth

import android.webkit.WebView
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.viewinterop.AndroidView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test

class LoginPageTest {
    @get:Rule val ui = createComposeRule()

    // Exercise the shared AndroidView release path without loading a URL or changing cookies.
    @Test fun disposalCancelsRetryAndRejectsLateCallbacksAcrossReopen() {
        val page = LoginPage()
        val showing = mutableStateOf(true)
        var destroyed = 0
        var delivered = 0
        var queued: Runnable? = null
        var removed: Runnable? = null
        ui.setContent {
            if (showing.value) {
                AndroidView(
                    factory = { context ->
                        object : WebView(context) {
                            override fun postDelayed(action: Runnable, delayMillis: Long): Boolean {
                                if (delayMillis != 12345L) return super.postDelayed(action, delayMillis)
                                queued = action
                                return true
                            }

                            override fun removeCallbacks(action: Runnable): Boolean {
                                if (action === queued) removed = action
                                return super.removeCallbacks(action)
                            }

                            override fun destroy() {
                                destroyed++
                                super.destroy()
                            }
                        }.also { page.attach(it) { delivered++ } }
                    },
                    onRelease = page::release,
                )
            }
        }
        val first = ui.runOnIdle {
            page.retryAfter(12345L)
            showing.value = false
            checkNotNull(page.view)
        }
        ui.runOnIdle {
            assertNull(page.view)
            assertEquals(1, destroyed)
            assertSame(checkNotNull(queued), removed)
            showing.value = true
        }
        ui.runOnIdle {
            checkNotNull(page.view)
            assertFalse(page.isCurrent(first))
            checkNotNull(queued).run()
            assertEquals(0, delivered)
            showing.value = false
        }
        ui.runOnIdle { assertEquals(2, destroyed) }
    }
}
