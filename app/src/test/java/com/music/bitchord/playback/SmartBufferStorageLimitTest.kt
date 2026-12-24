package com.music.bitchord.playback

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import java.io.File
import java.io.IOException
import java.nio.file.Files

/** A full phone, or a segmented track at its ceiling, is given up on at once. */
class SmartBufferStorageLimitTest {

    private lateinit var directory: File
    private var free = Long.MAX_VALUE
    private var fetches = 0

    @Before
    fun setUp() {
        directory = Files.createTempDirectory("smart-buffer-limits").toFile()
        SmartTrackBuffer.prepare(directory)
        SmartTrackBuffer.usableSpaceOf = { free }
    }

    @After
    fun tearDown() {
        SmartTrackBuffer.release()
        SmartTrackBuffer.usableSpaceOf = { it.usableSpace }
        SmartTrackBuffer.maxSegmentedTrackBytes = SmartTrackBuffer.MAX_TRACK_BYTES
        directory.deleteRecursively()
    }

    /** Writes [size] bytes; [fillsPhone] leaves no space behind and drops the connection. */
    private fun fetcher(size: Int, fillsPhone: Boolean = false) =
        object : SmartBufferFetcher(OkHttpClient()) {
            override suspend fun fetch(
                url: String,
                headers: Map<String, String>,
                destination: File,
                totalHint: Long?,
                onRefusal: (Int) -> Unit,
                onProgress: (written: Long, total: Long) -> Unit,
                isHolding: () -> Boolean,
            ): Long {
                fetches++
                destination.writeBytes(ByteArray(size).also { "fLaC".encodeToByteArray().copyInto(it) })
                if (fillsPhone) {
                    free = 0L
                    throw IOException("connection reset")
                }
                onProgress(size.toLong(), size.toLong())
                return size.toLong()
            }
        }

    private suspend fun segment(name: String, fetcher: SmartBufferFetcher): File? =
        withTimeout(5_000) {
            val url = "https://cdn.example/dash/$name"
            SmartTrackBuffer.downloadSegment(url, "dash", SmartTrackBuffer.Stream(url), fetcher, "flac")
        }

    private fun files() = directory.walk().filter { it.isFile }.count()

    @Test
    fun `a nearly full phone drops the partial copy instead of retrying it`() = runBlocking {
        val url = "https://cdn.example/full"

        val file = withTimeout(5_000) {
            SmartTrackBuffer.download(
                "full", "bitchord://watch?v=full", SmartTrackBuffer.Stream(url),
                fetcher(4_096, fillsPhone = true), retryDelayMs = 1L,
            )
        }

        assertNull(file)
        assertEquals(1, fetches)
        assertEquals(0, files())
    }

    @Test
    fun `segments stop at the track's ceiling without retries`() = runBlocking {
        SmartTrackBuffer.maxSegmentedTrackBytes = 10_000L

        assertNotNull(segment("1.mp4", fetcher(6_000)))
        assertNull(segment("2.mp4", fetcher(6_000)))

        assertEquals(2, fetches)
        assertEquals(1, files())
    }

    @Test
    fun `no segment is started on a nearly full phone`() = runBlocking {
        free = 0L

        assertNull(segment("1.mp4", fetcher(6_000)))

        assertEquals(0, fetches)
        assertEquals(0, files())
    }
}
