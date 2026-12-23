package com.music.bitchord.auth

import android.webkit.WebView

/** Main-thread owner. A callback belongs only to the view that started it. */
internal class LoginPage {
    var view: WebView? = null
        private set
    private var retry: Runnable? = null

    fun attach(view: WebView, retryAction: (() -> Unit)? = null) {
        this.view = view
        retry = retryAction?.let { action -> Runnable { if (isCurrent(view)) action() } }
    }

    fun isCurrent(source: WebView?) = source != null && source === view

    fun retryAfter(delayMs: Long) {
        retry?.let { view?.postDelayed(it, delayMs) }
    }

    fun release(source: WebView) {
        if (isCurrent(source)) {
            view = null
            retry?.let { source.removeCallbacks(it) }
            retry = null
        }
        source.destroy()
    }
}
