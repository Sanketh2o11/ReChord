package com.music.bitchord.playback.audio.sound

import com.music.bitchord.playback.audio.AudioBlock

/** A clock read on the audio thread: an interface of its own, so the Long is never boxed. */
fun interface NanoClock {
    fun nanos(): Long
}

/**
 * One sink's side of the vinyl player's sound reading.
 *
 * Three threads meet here, none of which ever waits for another:
 *
 * - the **audio thread** copies a mono mix of each block into a ring ([write]),
 *   and notes how far the speaker has got ([position]);
 * - the **analysis thread** turns the ring into levels ([SoundAnalyzer]);
 * - the **draw thread** looks up the levels for the moment being heard.
 *
 * The audio thread only ever reads the block, allocates nothing and takes no
 * lock: everything it touches is allocated by [watch] beforehand and published
 * through volatile counters. If the analysis falls a whole ring behind, the
 * audio thread overwrites and the analysis skips ahead.
 *
 * Times are the renderer's presentation timebase, the one the sink's position
 * is answered in, so the delegate's own latency estimate (Bluetooth included,
 * as far as the device reports it), seeks, speed and skipped silence are all
 * accounted for without a clock of our own.
 */
class SoundTap internal constructor(
    private val clock: NanoClock,
    private val onClose: (SoundTap) -> Unit,
) {
    internal class Buffers {
        val samples = FloatArray(SAMPLES)

        // One mark per block written.
        val markStart = LongArray(MARKS)
        val markFrames = IntArray(MARKS)
        val markTimeUs = LongArray(MARKS)
        val markRate = IntArray(MARKS)
        val markGeneration = IntArray(MARKS)
        val markNewSong = BooleanArray(MARKS)

        // One entry per analysis hop.
        val timeUs = LongArray(RESULTS)
        val generation = IntArray(RESULTS)
        val bass = FloatArray(RESULTS)
        val melody = FloatArray(RESULTS)
        val highs = FloatArray(RESULTS)
        val roughness = FloatArray(RESULTS)
        val bassHits = IntArray(RESULTS)
        val melodyHits = IntArray(RESULTS)
    }

    @Volatile internal var buffers: Buffers? = null
        private set

    @Volatile private var watched = false

    /** Moves on at every flush; anything stamped with an older one is gone. */
    @Volatile internal var generation = 0
        private set

    /** Samples the audio thread has claimed, ever. Raised before they are overwritten. */
    @Volatile internal var claimed = 0L
        private set

    @Volatile internal var marks = 0L
        private set

    @Volatile internal var results = 0L

    @Volatile internal var volume = 1f
        private set

    @Volatile internal var playing = false
        private set

    @Volatile private var speed = 1f

    // Audio thread only: the next block is the first of another song.
    private var newSong = false

    // A sequence lock around the clock: odd while the audio thread is writing.
    @Volatile private var clockSequence = 0
    @Volatile private var clockPositionUs = 0L
    @Volatile private var clockNanos = 0L
    @Volatile private var clockGeneration = -1

    /** Called off the audio thread. The buffers are allocated the first time anyone watches. */
    internal fun watch(on: Boolean) {
        if (on && buffers == null) buffers = Buffers()
        watched = on
    }

    /** Audio thread. Reads [block], never writes to it. */
    fun write(block: AudioBlock, presentationTimeUs: Long, sampleRate: Int) {
        if (!watched) return
        val into = buffers ?: return
        val frames = block.frameCount
        if (frames <= 0 || frames > SAMPLES || sampleRate <= 0) return
        // C.TIME_UNSET: nothing to line the sound up against.
        if (presentationTimeUs == Long.MIN_VALUE + 1) return

        val start = claimed
        claimed = start + frames
        val channels = block.channelCount
        val source = block.samples
        var index = 0
        for (frame in 0 until frames) {
            var sum = 0f
            for (channel in 0 until channels) sum += source[index++]
            into.samples[((start + frame) and SAMPLE_MASK).toInt()] = sum / channels
        }

        val count = marks
        val slot = (count and MARK_MASK).toInt()
        into.markStart[slot] = start
        into.markFrames[slot] = frames
        into.markTimeUs[slot] = presentationTimeUs
        into.markRate[slot] = sampleRate
        into.markGeneration[slot] = generation
        into.markNewSong[slot] = newSong
        newSong = false
        marks = count + 1
    }

    /** Audio thread: the sink's position, as it answers the renderer. */
    fun position(positionUs: Long) {
        if (!watched) return
        val sequence = clockSequence
        clockSequence = sequence + 1
        clockPositionUs = positionUs
        clockNanos = clock.nanos()
        clockGeneration = generation
        clockSequence = sequence + 2
    }

    /** The presentation time being heard now, or [UNKNOWN]. */
    internal fun heardUs(): Long {
        repeat(CLOCK_TRIES) {
            val before = clockSequence
            val positionUs = clockPositionUs
            val nanos = clockNanos
            val of = clockGeneration
            if (before and 1 == 0 && before == clockSequence) {
                if (of != generation) return UNKNOWN
                // Carried on between the renderer's polls, but not past one that has stopped coming.
                val sinceUs = if (playing) ((clock.nanos() - nanos) / 1_000).coerceIn(0L, MAX_CARRY_US) else 0L
                return positionUs + (sinceUs * speed).toLong()
            }
        }
        return UNKNOWN
    }

    /** Audio thread: one song has run into the next without a flush. */
    fun newSong() {
        newSong = true
    }

    fun flush() {
        generation = generation + 1
    }

    fun setPlaying(value: Boolean) {
        playing = value
    }

    fun setVolume(value: Float) {
        volume = value
    }

    fun setSpeed(value: Float) {
        speed = value
    }

    fun close() = onClose(this)

    internal companion object {
        const val UNKNOWN = Long.MIN_VALUE

        /** About 2.7 s at 192 kHz, more than a sink holds ahead of the speaker. */
        const val SAMPLES = 1 shl 19
        const val SAMPLE_MASK = (SAMPLES - 1).toLong()
        const val MARKS = 1 shl 10
        const val MARK_MASK = (MARKS - 1).toLong()

        /** 5 s of 10 ms hops. */
        const val RESULTS = 512
        const val RESULT_MASK = (RESULTS - 1).toLong()

        private const val MAX_CARRY_US = 250_000L
        private const val CLOCK_TRIES = 3
    }
}
