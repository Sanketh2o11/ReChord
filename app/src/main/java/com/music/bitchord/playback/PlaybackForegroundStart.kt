package com.music.bitchord.playback

/**
 * Coordinates synchronous pre-play foreground promotion for [PlaybackService]
 * before ExoPlayer dispatches `play()` / `setPlayWhenReady(true)`.
 *
 * On Android 15+ (`targetSdk >= 35`), a bound media service started from the
 * background (for example Android Auto via `playFromMediaId`) lacks
 * `PROCESS_CAPABILITY_FOREGROUND_AUDIO_CONTROL` until it enters a
 * `mediaPlayback` foreground service state. Relying solely on Media3's
 * asynchronous `MediaNotificationManager` notification update lets
 * `ExoPlayerImplInternal` request audio focus first on its playback thread,
 * which Android rejects with `AUDIOFOCUS_REQUEST_FAILED` and resets
 * `playWhenReady` back to `false`.
 */
internal object PlaybackForegroundStart {

    /**
     * Returns whether [PlaybackService] should promote itself to a
     * `mediaPlayback` foreground service before forwarding playback to ExoPlayer.
     */
    fun shouldPromoteBeforePlay(
        isForegroundActive: Boolean,
        castActive: Boolean,
        hasPlayableItems: Boolean,
    ): Boolean = !isForegroundActive && !castActive && hasPlayableItems

    /**
     * Promotes the service synchronously via [promoteForeground] when needed,
     * swallowing [RuntimeException]s (such as `ForegroundServiceStartNotAllowedException`)
     * so normal playback/fallback handling continues without crashing the session binder.
     */
    fun prepareBeforePlay(
        isForegroundActive: Boolean,
        castActive: Boolean,
        hasPlayableItems: Boolean,
        promoteForeground: () -> Unit,
    ): Boolean {
        if (!shouldPromoteBeforePlay(isForegroundActive, castActive, hasPlayableItems)) {
            return false
        }
        return try {
            promoteForeground()
            true
        } catch (_: RuntimeException) {
            false
        }
    }

    /**
     * Skips a queued `startInForegroundRequired = false` notification demotion
     * when a newer notification update or active playback has superseded it.
     */
    fun shouldSkipStaleBackgroundDemotion(
        updateSequence: Long,
        latestSequence: Long,
        playWhenReady: Boolean,
        isReadyOrBuffering: Boolean,
    ): Boolean = updateSequence != latestSequence || (playWhenReady && isReadyOrBuffering)
}
