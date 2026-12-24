package com.music.bitchord.ui.components

import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.MotionDurationScale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * Runs [block] with whether system animations are on, and again from the top
 * each time that changes, cancelling the run before.
 *
 * At an animator duration scale of 0 an `animateTo` ends on the next frame, so
 * a loop of them has to stop here rather than spin once per frame.
 */
suspend fun withSystemMotion(block: suspend CoroutineScope.(moving: Boolean) -> Unit) {
    val scale = currentCoroutineContext()[MotionDurationScale]
    snapshotFlow { scale?.scaleFactor != 0f }
        .distinctUntilChanged()
        .collectLatest { moving -> coroutineScope { block(moving) } }
}
