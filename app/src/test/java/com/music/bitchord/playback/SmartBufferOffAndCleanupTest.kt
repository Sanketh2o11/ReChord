package com.music.bitchord.playback

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

/** Nothing is kept while the switch is off, and nothing outlives its track or the service. */
class SmartBufferOffAndCleanupTest {

    private lateinit var directory: File

    @Before
    fun setUp() {
        directory = Files.createTempDirectory("smart-buffer-cleanup").toFile()
        SmartTrackBuffer.prepare(directory)
    }

    @After
    fun tearDown() {
        SmartTrackBuffer.release()
        directory.deleteRecursively()
    }

    private val whole = object : SmartBufferFetcher(OkHttpClient()) {
        override suspend fun fetch(
            url: String,
            headers: Map<String, String>,
            destination: File,
            totalHint: Long?,
            onRefusal: (Int) -> Unit,
            onProgress: (written: Long, total: Long) -> Unit,
            isHolding: () -> Boolean,
        ): Long {
            val bytes = ByteArray(4_096).also { "fLaC".encodeToByteArray().copyInto(it) }
            destination.writeBytes(bytes)
            onProgress(bytes.size.toLong(), bytes.size.toLong())
            return bytes.size.toLong()
        }
    }

    private suspend fun buffer(mediaId: String): File {
        val uri = "bitchord://watch?v=$mediaId"
        val url = "https://cdn.example/$mediaId"
        SmartTrackBuffer.recordResolvedStream(uri, url, emptyMap())
        return SmartTrackBuffer.download(mediaId, uri, SmartTrackBuffer.Stream(url), whole)!!
    }

    private fun files() = directory.walk().filter { it.isFile }.count()

    @Test
    fun `while off a resolved address and its headers are not recorded`() {
        val uri = "bitchord://watch?v=off"

        SmartTrackBuffer.recordResolvedStream(
            uri, "https://cdn.example/off", mapOf("Authorization" to "x"), enabled = false,
        )

        assertNull(SmartTrackBuffer.resolvedStreamOf(uri))
        assertEquals(0, files())
    }

    @Test
    fun `a track that changes or ends takes its file with it`() = runBlocking {
        val file = buffer("ended")
        assertTrue(file.exists())

        SmartTrackBuffer.forget("ended")

        assertEquals(0, files())
        assertNull(SmartTrackBuffer.resolvedStreamOf("bitchord://watch?v=ended"))
    }

    @Test
    fun `stopping the service removes every copy`() = runBlocking {
        buffer("one")
        buffer("two")
        assertTrue(files() > 0)

        SmartTrackBuffer.release()

        assertEquals(0, files())
        assertNull(SmartTrackBuffer.resolvedStreamOf("bitchord://watch?v=two"))
    }

    @Test
    fun `the next start clears what a killed process left behind`() {
        File(directory, "old.part").writeText("half a track")

        SmartTrackBuffer.prepare(directory)

        assertEquals(0, files())
    }
}
