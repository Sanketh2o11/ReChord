package com.music.bitchord.ui.player

import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.MotionDurationScale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The background with Android's "Remove animations" on: an animator duration scale of 0. */
class MeshGradientMotionTest {
    private class SystemScale(initial: Float) : MotionDurationScale {
        override var scaleFactor by mutableFloatStateOf(initial)

        fun set(value: Float) {
            scaleFactor = value
            Snapshot.sendApplyNotifications()
        }
    }

    private var frameNanos = 0L

    private suspend fun frames(clock: BroadcastFrameClock, count: Int) {
        repeat(count) {
            repeat(10) { yield() }
            frameNanos += 16_000_000L
            clock.sendFrame(frameNanos)
        }
        repeat(10) { yield() }
    }

    @Test
    fun `blobs stand still with system animations off and move once they are back`() = runBlocking {
        val scale = SystemScale(0f)
        val clock = BroadcastFrameClock()
        val phase = Animatable(0f)
        val drift = launch(clock + scale) { driftMeshPhase(phase, continuous = true, driftMillis = 1_000) }
        try {
            frames(clock, 30)
            assertEquals(0f, phase.value, 0f)
            assertFalse("still asking for frames", clock.hasAwaiters)

            scale.set(1f)
            frames(clock, 30)
            assertTrue(phase.value > 0f)

            scale.set(0f)
            frames(clock, 5)
            val held = phase.value
            frames(clock, 30)
            assertEquals(held, phase.value, 0f)
            assertFalse("still asking for frames", clock.hasAwaiters)
        } finally {
            drift.cancel()
        }
    }

    @Test
    fun `palette holds with system animations off and steps once they are back`() = runBlocking {
        val scale = SystemScale(0f)
        var steps = 0
        val cycle = launch(scale) { cycleMeshSteps(stepMillis = 1) { steps++ } }
        try {
            delay(50)
            assertEquals(0, steps)

            scale.set(1f)
            withTimeout(5_000) { while (steps == 0) delay(1) }
        } finally {
            cycle.cancel()
        }
    }
}
