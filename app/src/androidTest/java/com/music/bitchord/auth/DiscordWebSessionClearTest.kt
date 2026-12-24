package com.music.bitchord.auth

import android.os.SystemClock
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * Signing out of Discord must forget the token its web page keeps in localStorage,
 * which the next sign-in reads back. The page is a local blank one under Discord's
 * origin; nothing is fetched. Expected to FAIL at 26becfe75:
 * WebStorage.deleteOrigin is documented to clear Web SQL data only.
 */
@RunWith(AndroidJUnit4::class)
class DiscordWebSessionClearTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private lateinit var web: WebView

    @Test
    fun signOutForgetsTheTokenTheWebViewKept() {
        instrumentation.runOnMainSync {
            web = WebView(instrumentation.targetContext).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
            }
        }
        try {
            openBlankDiscordPage()
            js("localStorage.setItem('token', 'qa-revoked')")
            assertEquals("\"qa-revoked\"", js("localStorage.getItem('token')"))

            instrumentation.runOnMainSync { clearDiscordWebSession() }
            SystemClock.sleep(2_000) // deletion is asynchronous
            openBlankDiscordPage()

            assertEquals("null", js("localStorage.getItem('token')"))
        } finally {
            js("localStorage.removeItem('token')")
            instrumentation.runOnMainSync { web.destroy() }
        }
    }

    private fun openBlankDiscordPage() {
        val loaded = CountDownLatch(1)
        instrumentation.runOnMainSync {
            web.webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView, url: String) = loaded.countDown()
            }
            web.loadDataWithBaseURL("https://discord.com/qa", "<html></html>", "text/html", "utf-8", null)
        }
        assertTrue("page did not load", loaded.await(30, TimeUnit.SECONDS))
    }

    private fun js(script: String): String {
        val done = CountDownLatch(1)
        val result = AtomicReference("")
        instrumentation.runOnMainSync {
            web.evaluateJavascript(script) {
                result.set(it)
                done.countDown()
            }
        }
        assertTrue("script did not return", done.await(10, TimeUnit.SECONDS))
        return result.get()
    }
}
