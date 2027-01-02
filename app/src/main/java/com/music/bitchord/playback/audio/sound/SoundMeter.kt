package com.music.bitchord.playback.audio.sound

import com.music.bitchord.playback.SoundFrame
import com.music.bitchord.playback.SoundLevels
import java.util.concurrent.atomic.AtomicReference

/**
 * The taps of every live sink, and what the vinyl player reads from them.
 *
 * **Crossfades.** Two players are audible at once, each through its own sink.
 * Both are read and weighted by the volume the sink was given, relative to the
 * louder one; each band takes the larger, and hits come only from the louder
 * song, so two tempos never make a double beat.
 *
 * **Nothing to read** ([read] is false): nobody watching, the music playing on
 * another device, or no decoded PCM passing through a tapped sink (bit-perfect
 * and direct USB output, passthrough, offload, buffering).
 */
class SoundMeter internal constructor(
    private val clock: NanoClock = NanoClock { System.nanoTime() },
    private val startsThread: Boolean = true,
) {
    private class Entry(val tap: SoundTap) {
        val analyzer = SoundAnalyzer(tap)

        // Draw thread only.
        var index = -1L
        var weight = 0f
    }

    private val entries = AtomicReference(emptyArray<Entry>())

    @Volatile private var watched = false
    @Volatile private var worker: Thread? = null

    // Draw thread only.
    private var hitsFrom: SoundTap? = null
    private var hitsGeneration = 0
    private var seenBass = 0
    private var seenMelody = 0
    private var bassHits = 0
    private var melodyHits = 0

    /** A tap for a new sink. */
    fun newTap(): SoundTap {
        val tap = SoundTap(clock, ::remove)
        val entry = Entry(tap)
        do {
            val old = entries.get()
        } while (!entries.compareAndSet(old, old + entry))
        if (watched) tap.watch(true)
        return tap
    }

    private fun remove(tap: SoundTap) {
        do {
            val old = entries.get()
        } while (!entries.compareAndSet(old, old.filter { it.tap !== tap }.toTypedArray()))
    }

    @Synchronized
    fun setWatched(value: Boolean) {
        if (value == watched) return
        watched = value
        for (entry in entries.get()) entry.tap.watch(value)
        if (!value) {
            worker = null
        } else if (startsThread) {
            worker = Thread(::run, "vinyl-sound").apply {
                isDaemon = true
                start()
            }
        }
    }

    private fun run() {
        val self = Thread.currentThread()
        while (worker === self) {
            drain()
            try {
                Thread.sleep(POLL_MS)
            } catch (_: InterruptedException) {
                return
            }
        }
    }

    /** One pass of the analysis thread. */
    internal fun drain() {
        for (entry in entries.get()) synchronized(entry.analyzer) { entry.analyzer.drain() }
    }

    fun read(frame: SoundFrame): Boolean {
        if (!watched) return false
        val live = entries.get()
        var loudest: Entry? = null
        for (i in live.indices) {
            val entry = live[i]
            entry.weight = 0f
            val tap = entry.tap
            if (!tap.playing || tap.volume <= AUDIBLE) continue
            entry.index = heard(tap)
            if (entry.index < 0) continue
            entry.weight = tap.volume
            if (loudest == null || entry.weight > loudest.weight) loudest = entry
        }
        if (loudest == null) return false

        var bass = 0f
        var melody = 0f
        var highs = 0f
        var roughness = 0f
        for (i in live.indices) {
            val entry = live[i]
            if (entry.weight <= 0f) continue
            val from = entry.tap.buffers ?: continue
            val slot = (entry.index and SoundTap.RESULT_MASK).toInt()
            val share = entry.weight / loudest.weight
            bass = maxOf(bass, from.bass[slot] * share)
            melody = maxOf(melody, from.melody[slot] * share)
            highs = maxOf(highs, from.highs[slot] * share)
            roughness = maxOf(roughness, from.roughness[slot] * share)
        }
        frame.bass = bass
        frame.melody = melody
        frame.highs = highs
        frame.roughness = roughness
        countHits(loudest)
        frame.bassHits = bassHits
        frame.melodyHits = melodyHits
        return true
    }

    /** The reading for the moment [tap] is playing, as a result number, or -1. */
    private fun heard(tap: SoundTap): Long {
        val from = tap.buffers ?: return -1
        val heardUs = tap.heardUs()
        if (heardUs == SoundTap.UNKNOWN) return -1
        val wantedUs = heardUs + DISPLAY_LEAD_US
        val generation = tap.generation
        val end = tap.results
        var index = end - 1
        // The oldest slots are left to the writer.
        while (index >= 0 && end - index < SoundTap.RESULTS - 16) {
            val slot = (index and SoundTap.RESULT_MASK).toInt()
            if (from.generation[slot] != generation) return -1
            val timeUs = from.timeUs[slot]
            if (timeUs <= wantedUs) return if (wantedUs - timeUs <= STALE_US) index else -1
            index--
        }
        return -1
    }

    private fun countHits(entry: Entry) {
        val from = entry.tap.buffers ?: return
        val slot = (entry.index and SoundTap.RESULT_MASK).toInt()
        val bass = from.bassHits[slot]
        val melody = from.melodyHits[slot]
        // Another song, or the other side of a seek: take up its count without firing.
        if (hitsFrom === entry.tap && hitsGeneration == entry.tap.generation) {
            bassHits += maxOf(0, bass - seenBass)
            melodyHits += maxOf(0, melody - seenMelody)
        }
        hitsFrom = entry.tap
        hitsGeneration = entry.tap.generation
        seenBass = bass
        seenMelody = melody
    }

    /** [SoundLevels] over these taps. [elsewhere] says the music is playing on another device. */
    fun levels(elsewhere: () -> Boolean): SoundLevels = object : SoundLevels {
        override fun setWatched(watched: Boolean) = this@SoundMeter.setWatched(watched)

        override fun read(frame: SoundFrame): Boolean = !elsewhere() && this@SoundMeter.read(frame)
    }

    companion object {
        /** The player's sinks and the screen share one process. */
        val shared = SoundMeter()

        private const val POLL_MS = 30L
        private const val AUDIBLE = 0.01f

        /** A drawn frame reaches the glass about this long after it is read. */
        private const val DISPLAY_LEAD_US = 20_000L
        private const val STALE_US = 100_000L
    }
}
