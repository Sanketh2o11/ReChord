package com.music.bitchord.playback.audio.sound

import com.music.bitchord.playback.SoundFrame
import com.music.bitchord.playback.audio.AudioBlock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

class SoundMeterTest {

    /** A meter with no thread and a clock that stands still, fed and drained by hand. */
    private class Rig(val rate: Int = 48_000) {
        val meter = SoundMeter(clock = { 0L }, startsThread = false)
        val tap = meter.newTap().also { it.setPlaying(true) }
        private val block = AudioBlock(channelCount = 2, capacityFrames = 1024)
        private var written = 0L

        fun watch() = meter.setWatched(true)

        fun write(seconds: Double, into: SoundTap = tap, signal: (Double) -> Float) {
            var left = (seconds * rate).toLong()
            while (left > 0) {
                val frames = minOf(left, 1024L).toInt()
                block.setFrameCount(frames)
                for (i in 0 until frames) {
                    val value = signal((written + i).toDouble() / rate)
                    block.samples[i * 2] = value
                    block.samples[i * 2 + 1] = value
                }
                into.write(block, written * 1_000_000L / rate, rate)
                written += frames
                left -= frames
                meter.drain()
            }
        }

        fun heardAt(seconds: Double, frame: SoundFrame = SoundFrame()): SoundFrame? {
            tap.position((seconds * 1_000_000).toLong())
            return if (meter.read(frame)) frame else null
        }
    }

    private fun tone(hz: Double, amplitude: Double = 0.5): (Double) -> Float =
        { t -> (amplitude * sin(2 * PI * hz * t)).toFloat() }

    /** A kick drum on every beat, the first a quarter of a second in. */
    private fun kicks(bpm: Double, amplitude: Double): (Double) -> Float = { t ->
        val since = (t - 0.25) % (60.0 / bpm)
        if (t < 0.25) {
            0f
        } else {
            val attack = minOf(1.0, since / 0.002)
            (amplitude * attack * exp(-since / 0.06) * sin(2 * PI * 70 * since)).toFloat()
        }
    }

    @Test
    fun `pure tones land in their own band at every rate`() {
        for (rate in intArrayOf(44_100, 48_000, 96_000, 192_000)) {
            for ((band, hz) in listOf(0 to 80.0, 1 to 1_000.0, 2 to 9_000.0)) {
                val rig = Rig(rate)
                rig.watch()
                rig.write(1.0, signal = tone(hz))
                val frame = rig.heardAt(0.5)!!
                val levels = floatArrayOf(frame.bass, frame.melody, frame.highs)
                for (other in 0..2) {
                    if (other == band) {
                        assertTrue("$hz Hz at $rate", levels[other] > 0.9f)
                    } else {
                        assertTrue("$hz Hz at $rate leaked into $other: ${levels[other]}", levels[other] < 0.1f)
                    }
                }
                assertEquals("a clean tone is not rough", 0f, frame.roughness, 0.05f)
            }
        }
    }

    @Test
    fun `beats are counted at slow, middling and fast tempos, loud or quiet`() {
        for (bpm in doubleArrayOf(90.0, 128.0, 174.0)) {
            for (amplitude in doubleArrayOf(0.8, 0.03)) {
                val rig = Rig()
                rig.watch()
                // Written and read together, as in the player: readings are only kept a few
                // seconds. The reading side stays 0.5 s behind, at a 60 Hz screen's pace.
                val frame = SoundFrame()
                var first = -1
                var t = 0.05
                repeat(130) { chunk ->
                    rig.write(0.1, signal = kicks(bpm, amplitude))
                    while (t < (chunk + 1) * 0.1 - 0.5) {
                        rig.heardAt(t, frame)
                        if (first < 0) first = frame.bassHits
                        t += 1.0 / 60
                    }
                }
                val beats = ((12.0 - 0.25) / (60.0 / bpm)).toInt() + 1
                val counted = frame.bassHits - first
                assertTrue("$bpm bpm at $amplitude: $counted of $beats", counted in beats - 1..beats)
            }
        }
    }

    /** Writes and reads together, a 60 Hz screen 0.5 s behind, handing every frame to [each]. */
    private fun Rig.play(seconds: Double, signal: (Double) -> Float, each: (SoundFrame) -> Unit) {
        val frame = SoundFrame()
        var t = 0.05
        repeat((seconds * 10).toInt()) { chunk ->
            write(0.1, signal = signal)
            while (t < (chunk + 1) * 0.1 - 0.5) {
                heardAt(t, frame)?.let(each)
                t += 1.0 / 60
            }
        }
    }

    @Test
    fun `low sample rates are read, and a band above half the rate stays empty`() {
        for (rate in intArrayOf(8_000, 16_000, 22_050, 24_000, 32_000)) {
            for ((band, hz) in listOf(0 to 80.0, 1 to 1_000.0)) {
                val rig = Rig(rate)
                rig.watch()
                rig.write(2.0, signal = tone(hz))
                val frame = rig.heardAt(1.0)!!
                val levels = floatArrayOf(frame.bass, frame.melody)
                assertTrue("$hz Hz at $rate", levels[band] > 0.9f)
                assertTrue("$hz Hz at $rate", levels[1 - band] < 0.1f)
                assertEquals("$hz Hz at $rate", 0f, frame.highs, 0.05f)
            }
        }
    }

    @Test
    fun `a soft song's low notes are neither loud bass nor beats`() {
        val melody = tone(1_000.0)
        // 20 dB under the melody: held, then struck twice a second.
        val held = tone(70.0, 0.05)
        val struck: (Double) -> Float = { t ->
            val since = t % 0.5
            (0.05 * minOf(1.0, since / 0.002) * exp(-since / 0.15) * sin(2 * PI * 70 * since)).toFloat()
        }
        for (low in listOf(held, struck)) {
            val rig = Rig()
            rig.watch()
            var loudest = 0f
            var first = -1
            var last = -1
            rig.play(5.0, { t -> melody(t) + low(t) }) { frame ->
                loudest = maxOf(loudest, frame.bass)
                if (first < 0) first = frame.bassHits
                last = frame.bassHits
            }
            assertTrue("bass read $loudest", loudest < 0.3f)
            assertEquals(first, last)
        }
    }

    @Test
    fun `a kick under a melody of similar loudness is still a beat`() {
        val melody = tone(1_000.0, 0.4)
        val kick = kicks(128.0, 0.5)
        val rig = Rig()
        rig.watch()
        var loudest = 0f
        var first = -1
        var last = -1
        rig.play(8.0, { t -> melody(t) + kick(t) }) { frame ->
            loudest = maxOf(loudest, frame.bass)
            if (first < 0) first = frame.bassHits
            last = frame.bassHits
        }
        assertTrue("bass read $loudest", loudest > 0.7f)
        assertTrue("${last - first} beats", last - first >= 14)
    }

    @Test
    fun `a soft song after a loud one, with no flush, is measured against itself`() {
        val rig = Rig()
        rig.watch()
        rig.write(3.0, signal = tone(1_000.0, 0.8))
        rig.tap.newSong()
        rig.write(1.0, signal = tone(80.0, 0.04))
        assertTrue(rig.heardAt(3.3)!!.bass > 0.9f)
    }

    @Test
    fun `a held bass note is one sound, not a run of beats`() {
        val rig = Rig()
        rig.watch()
        rig.write(4.0, signal = tone(60.0))
        val early = rig.heardAt(1.0)!!.bassHits
        assertEquals(early, rig.heardAt(3.5)!!.bassHits)
    }

    @Test
    fun `silence gives zero`() {
        val rig = Rig()
        rig.watch()
        rig.write(1.0) { 0f }
        val frame = rig.heardAt(0.5)!!
        assertEquals(0f, frame.bass, 0f)
        assertEquals(0f, frame.melody, 0f)
        assertEquals(0f, frame.highs, 0f)
        assertEquals(0f, frame.roughness, 0f)
        assertEquals(0, frame.bassHits)
    }

    @Test
    fun `a change in the sound is read when it is heard, not when it is processed`() {
        val rig = Rig()
        rig.watch()
        rig.write(2.0) { t -> if (t < 1.0) 0f else tone(1_000.0)(t) }
        assertEquals(0f, rig.heardAt(0.90)!!.melody, 0f)
        assertTrue(rig.heardAt(1.05)!!.melody > 0.8f)
    }

    @Test
    fun `flush forgets what was measured`() {
        val rig = Rig()
        rig.watch()
        rig.write(1.0, signal = tone(1_000.0))
        rig.tap.flush()
        assertTrue(rig.heardAt(0.5) == null)
    }

    @Test
    fun `nothing is measured while unwatched`() {
        val rig = Rig()
        rig.write(1.0, signal = tone(1_000.0))
        assertTrue(rig.tap.buffers == null)
        rig.watch()
        rig.meter.drain()
        assertTrue(rig.heardAt(0.5) == null)
    }

    @Test
    fun `a paused or silenced sink is not read`() {
        val rig = Rig()
        rig.watch()
        rig.write(1.0, signal = tone(1_000.0))
        rig.tap.setPlaying(false)
        assertTrue(rig.heardAt(0.5) == null)
        rig.tap.setPlaying(true)
        rig.tap.setVolume(0f)
        assertTrue(rig.heardAt(0.5) == null)
    }

    @Test
    fun `music on another device is not read`() {
        val rig = Rig()
        rig.watch()
        rig.write(1.0, signal = tone(1_000.0))
        rig.tap.position(500_000)
        assertFalse(rig.meter.levels { true }.read(SoundFrame()))
        assertTrue(rig.meter.levels { false }.read(SoundFrame()))
    }

    @Test
    fun `a crossfade weights the quieter song down`() {
        val rig = Rig()
        val incoming = rig.meter.newTap().also { it.setPlaying(true) }
        rig.watch()
        rig.write(1.0, signal = tone(80.0))
        val other = Rig()
        incoming.setVolume(0.25f)
        val block = AudioBlock(channelCount = 2, capacityFrames = 1024)
        for (n in 0 until 47) {
            block.setFrameCount(1024)
            for (i in 0 until 1024) {
                val value = tone(1_000.0)((n * 1024 + i).toDouble() / other.rate)
                block.samples[i * 2] = value
                block.samples[i * 2 + 1] = value
            }
            incoming.write(block, n * 1024 * 1_000_000L / other.rate, other.rate)
            rig.meter.drain()
        }
        incoming.position(500_000)
        val frame = rig.heardAt(0.5)!!
        assertTrue(frame.bass > 0.9f)
        assertEquals(0.25f, frame.melody, 0.03f)
    }
}
