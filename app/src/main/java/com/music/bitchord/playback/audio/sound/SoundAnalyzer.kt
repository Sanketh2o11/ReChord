package com.music.bitchord.playback.audio.sound

import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.sin

/**
 * Turns one [SoundTap]'s samples into band levels and hits, every 10 ms.
 *
 * Runs on the analysis thread, ahead of the speaker: the sink holds a few
 * hundred milliseconds of audio that has been processed and not yet played, so
 * each reading is stamped with the *middle* of its window and the window costs
 * the picture no delay.
 *
 * - A 2048-point Hann window at 44.1/48 kHz (46/43 ms). Higher rates are
 *   averaged down first, so every rate gets the same window and bins.
 * - Levels are decibels below a slowly falling peak of the song itself, so a
 *   quiet master moves the dots as far as a loud one.
 * - Hits are spectral flux over log magnitudes with a ±1 bin maximum filter
 *   (SuperFlux) and the online peak picking of Böck, Krebs and Schedl
 *   (ISMIR 2012), with 30 ms of look-ahead that costs nothing here.
 */
internal class SoundAnalyzer(private val tap: SoundTap) {
    private val window = FloatArray(SIZE) { (0.5 - 0.5 * cos(2 * PI * it / SIZE)).toFloat() }
    private val cosines = FloatArray(SIZE / 2) { cos(2 * PI * it / SIZE).toFloat() }
    private val sines = FloatArray(SIZE / 2) { sin(2 * PI * it / SIZE).toFloat() }
    private val history = FloatArray(SIZE)
    private val re = FloatArray(SIZE)
    private val im = FloatArray(SIZE)
    private val power = FloatArray(SIZE / 2)

    private var readMark = 0L
    private var generation = -1
    private var rate = 0
    private var factor = 1
    private var nextTimeUs = 0L

    private var filled = 0
    private var writeAt = 0
    private var sinceHop = 0
    private var pendingSum = 0f
    private var pendingCount = 0

    private var peakDb = SILENT_DB
    private val bandPeakDb = FloatArray(3) { SILENT_DB }

    private val bassOnset = Onset(30f, 150f, minGapFrames = 20, minLevel = 0.5f)
    private val melodyOnset = Onset(250f, 2200f, minGapFrames = 10, minLevel = 0.25f)

    // Frames wait here until the hops after them have said whether they were a hit.
    private val heldTimeUs = LongArray(HELD)
    private val heldBass = FloatArray(HELD)
    private val heldMelody = FloatArray(HELD)
    private val heldHighs = FloatArray(HELD)
    private val heldRough = FloatArray(HELD)
    private var frame = 0

    // Samples still to come before the window holds only the song that has just begun.
    private var peaksDueIn = 0

    // Never reset: only a change means anything to the drawing.
    private var bassHits = 0
    private var melodyHits = 0

    /** Analyses everything written since the last call. */
    fun drain() {
        val from = tap.buffers ?: return
        val end = tap.marks
        if (end - readMark >= SoundTap.MARKS) readMark = end - SoundTap.MARKS / 2
        while (readMark < end) {
            take(from, (readMark and SoundTap.MARK_MASK).toInt())
            readMark++
        }
    }

    private fun take(from: SoundTap.Buffers, slot: Int) {
        val start = from.markStart[slot]
        val frames = from.markFrames[slot]
        val timeUs = from.markTimeUs[slot]
        val sampleRate = from.markRate[slot]
        val of = from.markGeneration[slot]
        if (of != tap.generation || tap.claimed - start > SoundTap.SAMPLES) return

        if (of != generation || sampleRate != rate || kotlin.math.abs(timeUs - nextTimeUs) > GAP_US) {
            restart(of, sampleRate)
        }
        nextTimeUs = timeUs + frames * 1_000_000L / sampleRate
        if (from.markNewSong[slot]) {
            if (filled == 0) forgetPeaks() else peaksDueIn = SIZE
        }

        val decimatedRate = sampleRate / factor
        val hop = decimatedRate / 100
        for (i in 0 until frames) {
            pendingSum += from.samples[((start + i) and SoundTap.SAMPLE_MASK).toInt()]
            if (++pendingCount < factor) continue
            history[writeAt] = pendingSum / factor
            writeAt = (writeAt + 1) % SIZE
            pendingSum = 0f
            pendingCount = 0
            if (filled < SIZE) filled++
            if (peaksDueIn > 0 && --peaksDueIn == 0) forgetPeaks()
            if (++sinceHop >= hop && filled == SIZE) {
                sinceHop = 0
                val endUs = timeUs + (i + 1) * 1_000_000L / sampleRate
                analyse(decimatedRate, endUs - SIZE * 500_000L / decimatedRate)
            }
        }
        // Overwritten while we were reading: throw the window away.
        if (tap.claimed - start > SoundTap.SAMPLES) restart(-1, sampleRate)
    }

    private fun restart(of: Int, sampleRate: Int) {
        if (of != generation || peaksDueIn > 0) forgetPeaks()
        peaksDueIn = 0
        generation = of
        rate = sampleRate
        factor = when {
            sampleRate >= 320_000 -> 8
            sampleRate >= 160_000 -> 4
            sampleRate >= 80_000 -> 2
            else -> 1
        }
        filled = 0
        writeAt = 0
        sinceHop = 0
        pendingSum = 0f
        pendingCount = 0
        frame = 0
        bassOnset.reset()
        melodyOnset.reset()
    }

    /** Levels and hits are relative to the song's own loudness; a new song starts again. */
    private fun forgetPeaks() {
        peakDb = SILENT_DB
        bandPeakDb.fill(SILENT_DB)
        bassOnset.settle()
        melodyOnset.settle()
    }

    private fun analyse(sampleRate: Int, timeUs: Long) {
        for (i in 0 until SIZE) {
            re[i] = history[(writeAt + i) % SIZE] * window[i]
            im[i] = 0f
        }
        fft()
        for (k in 0 until SIZE / 2) power[k] = (re[k] * re[k] + im[k] * im[k]) / FULL_SCALE

        val width = sampleRate.toFloat() / SIZE
        val bassDb = bandDb(45f, 120f, width)
        val melodyDb = bandDb(250f, 2200f, width)
        val highsDb = bandDb(7000f, 13000f, width)
        val roughDb = bandDb(2600f, 5200f, width)

        val fall = PEAK_FALL_DB_PER_SECOND / 100f
        peakDb = maxOf(bassDb, melodyDb, highsDb, roughDb, peakDb - fall)
        // Bass has to be close to the song's loudest band to count; highs are naturally far under it.
        val bass = level(0, bassDb, underPeakDb = 6f, rangeDb = 18f, fall)
        val melody = level(1, melodyDb, underPeakDb = 18f, rangeDb = 30f, fall)
        val highs = level(2, highsDb, underPeakDb = 30f, rangeDb = 30f, fall)

        val slot = frame % HELD
        heldTimeUs[slot] = timeUs
        heldBass[slot] = bass
        heldMelody[slot] = melody
        heldHighs[slot] = highs
        heldRough[slot] = roughness(roughDb, width)

        bassOnset.add(width, bass)
        melodyOnset.add(width, melody)
        frame++
        if (frame > AHEAD) publish(frame - 1 - AHEAD)
    }

    private fun publish(index: Int) {
        if (bassOnset.isHit(index)) bassHits++
        if (melodyOnset.isHit(index)) melodyHits++
        val into = tap.buffers ?: return
        val count = tap.results
        val slot = (count and SoundTap.RESULT_MASK).toInt()
        val held = index % HELD
        into.timeUs[slot] = heldTimeUs[held]
        into.generation[slot] = generation
        into.bass[slot] = heldBass[held]
        into.melody[slot] = heldMelody[held]
        into.highs[slot] = heldHighs[held]
        into.roughness[slot] = heldRough[held]
        into.bassHits[slot] = bassHits
        into.melodyHits[slot] = melodyHits
        tap.results = count + 1
    }

    private fun bandDb(low: Float, high: Float, width: Float): Float {
        var sum = 0f
        // Empty, and so silent, for a band wholly above half the sample rate.
        for (k in ceil(low / width).toInt()..lastBin(high, width)) sum += power[k]
        return 10f * log10(sum + 1e-12f)
    }

    private fun lastBin(high: Float, width: Float): Int = minOf(power.size - 1, floor(high / width).toInt())

    private fun level(band: Int, db: Float, underPeakDb: Float, rangeDb: Float, fall: Float): Float {
        // A band far under the rest of the song stays low instead of being turned up to fill its range.
        val top = maxOf(db, bandPeakDb[band] - fall, peakDb - underPeakDb, QUIETEST_PEAK_DB)
        bandPeakDb[band] = top
        if (db < GATE_DB) return 0f
        return ((db - (top - rangeDb)) / rangeDb).coerceIn(0f, 1f)
    }

    /** Distortion: a loud upper-middle that is noise-like rather than made of separate tones. */
    private fun roughness(db: Float, width: Float): Float {
        if (db < GATE_DB) return 0f
        val low = ceil(2600f / width).toInt()
        val high = lastBin(5200f, width)
        var logs = 0f
        var sum = 0f
        for (k in low..high) {
            logs += ln(power[k] + 1e-12f)
            sum += power[k] + 1e-12f
        }
        val bins = high - low + 1
        val flatness = exp(logs / bins) / (sum / bins)
        val amount = ((db - peakDb + 24f) / 16f).coerceIn(0f, 1f)
        return amount * ((flatness - 0.15f) / 0.35f).coerceIn(0f, 1f)
    }

    private fun fft() {
        var j = 0
        for (i in 1 until SIZE) {
            var bit = SIZE shr 1
            while (j and bit != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j or bit
            if (i < j) {
                val r = re[i]; re[i] = re[j]; re[j] = r
                val m = im[i]; im[i] = im[j]; im[j] = m
            }
        }
        var length = 2
        while (length <= SIZE) {
            val step = SIZE / length
            for (start in 0 until SIZE step length) {
                for (k in 0 until length / 2) {
                    val c = cosines[k * step]
                    val s = -sines[k * step]
                    val a = start + k
                    val b = a + length / 2
                    val r = re[b] * c - im[b] * s
                    val m = re[b] * s + im[b] * c
                    re[b] = re[a] - r
                    im[b] = im[a] - m
                    re[a] += r
                    im[a] += m
                }
            }
            length = length shl 1
        }
    }

    private inner class Onset(
        private val low: Float,
        private val high: Float,
        private val minGapFrames: Int,
        private val minLevel: Float,
    ) {
        private val now = FloatArray(MAX_BINS)
        private val one = FloatArray(MAX_BINS)
        private val two = FloatArray(MAX_BINS)
        private val flux = FloatArray(HELD)
        private val level = FloatArray(HELD)
        private var last = -1_000
        private var compared = 0

        /** The loudness floor has moved: the next two hops are not a rise over the ones before. */
        fun settle() {
            compared = 0
        }

        fun reset() {
            settle()
            one.fill(0f)
            two.fill(0f)
            flux.fill(0f)
            level.fill(0f)
            last = -1_000
        }

        /** Takes the spectrum of hop number [frame]. */
        fun add(width: Float, bandLevel: Float) {
            val first = maxOf(1, ceil(low / width).toInt())
            val bins = (lastBin(high, width) - first + 1).coerceIn(1, MAX_BINS)
            // Floored, so that digital silence before the first sound is not read as full.
            val floorDb = maxOf(peakDb, QUIETEST_PEAK_DB) - ONSET_RANGE_DB
            var rise = 0f
            for (i in 0 until bins) {
                val db = 10f * log10(power[first + i] + 1e-12f)
                now[i] = ((db - floorDb) / ONSET_RANGE_DB).coerceIn(0f, 1f)
            }
            // Against the hop two back: one hop is too short to see a 46 ms window fill.
            for (i in 0 until bins) {
                var before = two[i]
                if (i > 0) before = maxOf(before, two[i - 1])
                if (i < bins - 1) before = maxOf(before, two[i + 1])
                rise += maxOf(0f, now[i] - before)
            }
            one.copyInto(two, endIndex = bins)
            now.copyInto(one, endIndex = bins)
            // The first two hops have nothing to be compared with.
            flux[frame % HELD] = if (compared < 2) 0f else rise / bins
            compared++
            level[frame % HELD] = bandLevel
        }

        /** Whether hop [index] was a hit, given the [AHEAD] hops after it. */
        fun isHit(index: Int): Boolean {
            val value = flux[index % HELD]
            if (index - last <= minGapFrames) return false
            var loud = 0f
            for (i in index - AHEAD..index + AHEAD) {
                if (i < 0) continue
                if (flux[i % HELD] > value) return false
                loud = maxOf(loud, level[i % HELD])
            }
            var sum = 0f
            val from = maxOf(0, index - MEAN_FRAMES)
            for (i in from..index) sum += flux[i % HELD]
            if (value < sum / (index - from + 1) + ONSET_DELTA || loud < minLevel) return false
            last = index
            return true
        }
    }

    private companion object {
        const val SIZE = 2048

        /** A full-scale sine's power across its Hann main lobe, so it reads 0 dB. */
        const val FULL_SCALE = 1.5f * (SIZE / 4f) * (SIZE / 4f)

        const val SILENT_DB = -120f
        const val GATE_DB = -66f
        const val QUIETEST_PEAK_DB = -50f
        const val PEAK_FALL_DB_PER_SECOND = 2f
        const val GAP_US = 50_000L

        const val AHEAD = 3
        const val MEAN_FRAMES = 10
        const val HELD = 16
        const val MAX_BINS = 128
        const val ONSET_RANGE_DB = 48f
        const val ONSET_DELTA = 0.07f
    }
}
