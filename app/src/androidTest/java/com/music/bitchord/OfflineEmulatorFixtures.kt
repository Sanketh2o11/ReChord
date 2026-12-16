package com.music.bitchord

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import androidx.test.platform.app.InstrumentationRegistry
import com.music.bitchord.download.Downloads
import com.music.bitchord.download.SavedSongMetadata
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.io.Closeable
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import kotlin.math.PI
import kotlin.math.sin

/**
 * Deterministic offline media and Downloads fixtures for instrumentation tests on a clean
 * emulator without account credentials, pre-pushed songs, or network access.
 */
internal object OfflineEmulatorFixtures {

    private const val SETTINGS_PREFS = "bitchord_settings"
    private const val KEY_SAVED = "downloaded_tracks"
    private const val KEY_SAVED_METADATA = "downloaded_tracks_metadata"

    private val json = Json { ignoreUnknownKeys = true }
    private val savedSerializer = MapSerializer(String.serializer(), String.serializer())
    private val metadataSerializer = MapSerializer(String.serializer(), SavedSongMetadata.serializer())

    class DownloadedFixtureScope(
        val videoIds: List<String>,
        private val restore: () -> Unit,
    ) : Closeable {
        override fun close() = restore()
    }

    /**
     * Seeds [count] deterministic WAV tracks and 400x400 PNG covers into [Downloads], restoring
     * the previous `bitchord_settings` download records and deleting temporary files on [close].
     */
    fun installDownloadedTracks(
        context: Context,
        count: Int,
        durationSeconds: Int,
    ): DownloadedFixtureScope {
        val prefs = context.getSharedPreferences(SETTINGS_PREFS, Context.MODE_PRIVATE)
        val previousSaved = prefs.getString(KEY_SAVED, null)
        val previousMetadata = prefs.getString(KEY_SAVED_METADATA, null)
        val dir = File(context.cacheDir, "qa-offline-fixtures-${System.nanoTime()}").apply { mkdirs() }

        val savedMap = LinkedHashMap<String, String>(count)
        val metaMap = LinkedHashMap<String, SavedSongMetadata>(count)
        val videoIds = ArrayList<String>(count)
        val palette = intArrayOf(
            Color.rgb(0xC6, 0x28, 0x28),
            Color.rgb(0x15, 0x65, 0xC0),
            Color.rgb(0x2E, 0x7D, 0x32),
            Color.rgb(0x6A, 0x1B, 0x9A),
            Color.rgb(0xEF, 0x6C, 0x00),
            Color.rgb(0x00, 0x83, 0x8F),
        )

        val durationText = String.format(Locale.US, "%d:%02d", durationSeconds / 60, durationSeconds % 60)
        for (index in 0 until count) {
            // Each temporary library owns its media IDs as well as its files.
            val videoId = "${dir.name}-$index"
            val audioFile = File(dir, "track-$index.wav")
            val coverFile = File(dir, "cover-$index.png")
            writeToneWav(audioFile, durationSeconds = durationSeconds, freqHz = 330.0 + index * 55.0)
            writeSquareCoverPng(coverFile, color = palette[index % palette.size], sizePx = 400)

            val audioUri = Uri.fromFile(audioFile).toString()
            val coverUri = Uri.fromFile(coverFile).toString()
            val title = if (index == 0) "Offline Adele Sample" else "Offline Test Track $index"
            val artist = if (index == 0) "Adele" else "ReChord QA Artist $index"

            videoIds += videoId
            savedMap[videoId] = audioUri
            metaMap[videoId] = SavedSongMetadata(
                videoId = videoId,
                title = title,
                artist = artist,
                thumbnailUrl = coverUri,
                durationText = durationText,
                albumName = "Offline QA Suite",
                uri = audioUri,
                downloadFormat = "WAV",
                dateAddedSeconds = 1_700_000_000L + index,
            )
        }

        prefs.edit()
            .putString(KEY_SAVED, json.encodeToString(savedSerializer, savedMap))
            .putString(KEY_SAVED_METADATA, json.encodeToString(metadataSerializer, metaMap))
            .commit()
        Downloads.init(context)

        return DownloadedFixtureScope(videoIds) {
            prefs.edit().apply {
                if (previousSaved == null) remove(KEY_SAVED) else putString(KEY_SAVED, previousSaved)
                if (previousMetadata == null) remove(KEY_SAVED_METADATA) else putString(KEY_SAVED_METADATA, previousMetadata)
            }.commit()
            Downloads.init(context)
            dir.deleteRecursively()
        }
    }

    fun writeSquareCoverPng(file: File, color: Int, sizePx: Int = 400) {
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(color)
        file.outputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        bitmap.recycle()
    }

    fun writeToneWav(
        file: File,
        durationSeconds: Int,
        sampleRate: Int = 22_050,
        channels: Int = 2,
        freqHz: Double = 440.0,
    ) {
        val totalFrames = durationSeconds * sampleRate
        val dataBytes = totalFrames * channels * 2
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII))
            putInt(36 + dataBytes)
            put("WAVE".toByteArray(Charsets.US_ASCII))
            put("fmt ".toByteArray(Charsets.US_ASCII))
            putInt(16)
            putShort(1)
            putShort(channels.toShort())
            putInt(sampleRate)
            putInt(sampleRate * channels * 2)
            putShort((channels * 2).toShort())
            putShort(16)
            put("data".toByteArray(Charsets.US_ASCII))
            putInt(dataBytes)
        }
        val chunkFrames = 2048
        val chunk = ByteBuffer.allocate(chunkFrames * channels * 2).order(ByteOrder.LITTLE_ENDIAN)
        file.outputStream().use { out ->
            out.write(header.array())
            var writtenFrames = 0
            while (writtenFrames < totalFrames) {
                val batch = minOf(chunkFrames, totalFrames - writtenFrames)
                chunk.clear()
                for (i in 0 until batch) {
                    val sample = (sin(2.0 * PI * freqHz * (writtenFrames + i) / sampleRate) * 0.25 * 32767.0)
                        .toInt()
                        .toShort()
                    repeat(channels) { chunk.putShort(sample) }
                }
                out.write(chunk.array(), 0, batch * channels * 2)
                writtenFrames += batch
            }
        }
    }

    /** Encodes a deterministic AAC-LC `.m4a` stereo fixture using the platform MediaCodec/MediaMuxer. */
    fun writeSineM4a(
        file: File,
        durationSeconds: Int,
        sampleRate: Int = 44_100,
        channels: Int = 2,
        leftFreqHz: Double = 440.0,
        rightFreqHz: Double = 554.37,
    ) {
        val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, channels).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, 128_000)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16_384)
        }
        val encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        val muxer = MediaMuxer(file.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var muxerStarted = false
        var trackIndex = -1
        try {
            encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            encoder.start()

            val totalFrames = durationSeconds * sampleRate
            val frameBatch = 1024
            var fedFrames = 0
            var inputDone = false
            var outputDone = false
            val info = MediaCodec.BufferInfo()

            while (!outputDone) {
                if (!inputDone) {
                    val inputIndex = encoder.dequeueInputBuffer(5_000L)
                    if (inputIndex >= 0) {
                        val buf = encoder.getInputBuffer(inputIndex)!!
                        buf.clear()
                        if (fedFrames >= totalFrames) {
                            encoder.queueInputBuffer(
                                inputIndex,
                                0,
                                0,
                                fedFrames * 1_000_000L / sampleRate,
                                MediaCodec.BUFFER_FLAG_END_OF_STREAM,
                            )
                            inputDone = true
                        } else {
                            val maxFramesInBuf = buf.remaining() / (channels * 2)
                            val count = minOf(frameBatch, maxFramesInBuf, totalFrames - fedFrames)
                            buf.order(ByteOrder.LITTLE_ENDIAN)
                            for (i in 0 until count) {
                                val t = (fedFrames + i).toDouble() / sampleRate
                                val l = (sin(2.0 * PI * leftFreqHz * t) * 0.25 * 32767.0).toInt().toShort()
                                val r = (sin(2.0 * PI * rightFreqHz * t) * 0.25 * 32767.0).toInt().toShort()
                                buf.putShort(l)
                                if (channels > 1) buf.putShort(r)
                            }
                            val ptsUs = fedFrames * 1_000_000L / sampleRate
                            encoder.queueInputBuffer(inputIndex, 0, count * channels * 2, ptsUs, 0)
                            fedFrames += count
                        }
                    }
                }

                while (true) {
                    val outputIndex = encoder.dequeueOutputBuffer(info, 5_000L)
                    when {
                        outputIndex == MediaCodec.INFO_TRY_AGAIN_LATER -> break
                        outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            check(!muxerStarted)
                            trackIndex = muxer.addTrack(encoder.outputFormat)
                            muxer.start()
                            muxerStarted = true
                        }
                        outputIndex >= 0 -> {
                            val outBuf = encoder.getOutputBuffer(outputIndex)!!
                            if ((info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 && info.size > 0 && muxerStarted) {
                                outBuf.position(info.offset)
                                outBuf.limit(info.offset + info.size)
                                muxer.writeSampleData(trackIndex, outBuf, info)
                            }
                            encoder.releaseOutputBuffer(outputIndex, false)
                            if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                                outputDone = true
                                break
                            }
                        }
                    }
                }
            }
        } finally {
            runCatching { encoder.stop() }
            runCatching { encoder.release() }
            if (muxerStarted) runCatching { muxer.stop() }
            runCatching { muxer.release() }
        }
    }
}

/**
 * Separates prerequisite-gated device/account benchmarks from the default offline instrumentation
 * suite while keeping them runnable with full assertions via `-e class <ClassName>` or `-e <optInArg> true`.
 */
internal object BenchmarkGate {
    fun isExplicitlyRequested(classSimpleName: String, optInArg: String): Boolean {
        val args = InstrumentationRegistry.getArguments()
        if (args.getString(optInArg).equals("true", ignoreCase = true)) return true
        if (args.getString("runDeviceBenchmarks").equals("true", ignoreCase = true)) return true
        val requestedClass = args.getString("class").orEmpty()
        return requestedClass.split(',').any { entry ->
            val target = entry.substringBefore('#').trim()
            target == classSimpleName || target.endsWith(".$classSimpleName")
        }
    }
}
