package com.music.bitchord

import android.media.MediaDataSource
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.music.bitchord.playback.karaoke.StemCut
import com.music.bitchord.playback.karaoke.StemSeparator
import com.music.bitchord.playback.karaoke.VocalCut
import com.music.bitchord.playback.smart.AudioDecoder
import com.music.bitchord.playback.smart.MelSpectrogram
import com.music.bitchord.playback.smart.VocalSpectrogram
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.RandomAccessFile
import kotlin.math.abs

/**
 * Deterministic offline verification of the Karaoke audio decode -> native STFT -> stem/vocal cut
 * DSP pipeline on Android without requiring downloaded ONNX weights or pushed external tracks.
 */
@RunWith(AndroidJUnit4::class)
class KaraokeOfflinePipelineTest {

    @Test
    fun decodesM4aComputesNativeSpectrogramAndAttenuatesVocalCutOffline() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val m4a = File(context.cacheDir, "qa-karaoke-offline-${System.nanoTime()}.m4a")
        try {
            OfflineEmulatorFixtures.writeSineM4a(m4a, durationSeconds = 6)
            assertTrue("Generated M4A fixture must be non-empty", m4a.length() > 0L)

            val decoded = FileSource(m4a).use { AudioDecoder.decodeRegionStereo(it, 0.5, 4.5) }
            assertNotNull("AudioDecoder must decode synthetic M4A region", decoded)
            val (pcm, realStart) = decoded!!
            assertTrue("Decoded stereo PCM must not be empty", pcm.left.isNotEmpty())
            assertEquals("Stereo channels must match length", pcm.left.size, pcm.right.size)
            assertTrue("Decoded start $realStart should be near 0.5s", realStart in 0.0..0.7)

            assertTrue("Native spectrogram JNI library must be available", VocalSpectrogram.available)
            val rate = VocalSpectrogram.sampleRate
            val left = MelSpectrogram.resample(pcm.left, pcm.sampleRate, rate)
            val right = MelSpectrogram.resample(pcm.right, pcm.sampleRate, rate)
            assertNotNull("Resampled left channel must not be null", left)
            assertNotNull("Resampled right channel must not be null", right)

            val spec = VocalSpectrogram.compute(left!!, right!!, rate)
            assertNotNull("Native VocalSpectrogram must compute frames offline", spec)
            assertTrue("Spectrogram must have positive frames", spec!!.frames > 0)
            assertEquals(VocalSpectrogram.bins, spec.bins)

            val frames = minOf(left.size, (rate * 2).toInt())
            val maxLatency = maxOf(StemCut.LATENCY, VocalCut.LATENCY)
            val interleaved = FloatArray((frames + maxLatency) * 2)
            for (i in 0 until frames) {
                interleaved[i * 2] = left[i]
                interleaved[i * 2 + 1] = right[i]
            }

            // Verify 1.11 StemCut path attenuates when all bin shares belong to VOCALS and vocal slider = 0.
            val stemFrames = frames + StemCut.LATENCY
            val stemOut = FloatArray(stemFrames * 2)
            val stemCut = StemCut().apply {
                levels[StemSeparator.VOCALS] = 0f
                reset()
            }
            stemCut.process(interleaved, stemFrames, stemOut) { _, _, into ->
                into.fill(0f)
                val vocalOffset = StemSeparator.VOCALS * StemSeparator.BINS
                for (bin in 0 until StemSeparator.BINS) into[vocalOffset + bin] = 1f
                true
            }
            val stemTail = stemOut.copyOfRange(stemOut.size / 2, stemOut.size - StemCut.LATENCY * 2)
            val stemTailPeak = stemTail.maxOfOrNull { abs(it) } ?: 1f
            assertTrue("StemCut with 100% vocal share at 0% level should silence tail, peak=$stemTailPeak", stemTailPeak < 0.01f)

            // Verify VocalCut path used by KaraokeInferenceBenchmark also attenuates offline.
            val vocalFrames = frames + VocalCut.LATENCY
            val vocalOut = FloatArray(vocalFrames * 2)
            val vocalCut = VocalCut().apply {
                level = 0f
                reset()
            }
            vocalCut.process(interleaved, vocalFrames, vocalOut) { _, _, into ->
                into.fill(1f)
                true
            }
            val vocalTail = vocalOut.copyOfRange(vocalOut.size / 2, vocalOut.size - VocalCut.LATENCY * 2)
            val vocalTailPeak = vocalTail.maxOfOrNull { abs(it) } ?: 1f
            assertTrue("VocalCut with full vocal mask at 0% level should silence tail, peak=$vocalTailPeak", vocalTailPeak < 0.01f)
        } finally {
            m4a.delete()
        }
    }

    private class FileSource(file: File) : MediaDataSource() {
        private val raf = RandomAccessFile(file, "r")
        override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
            if (position >= raf.length()) return -1
            raf.seek(position)
            return raf.read(buffer, offset, size)
        }
        override fun getSize(): Long = raf.length()
        override fun close() = raf.close()
    }
}
