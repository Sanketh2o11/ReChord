package com.music.bitchord.playback

import com.music.bitchord.data.TrackLog
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.io.IOException
import java.nio.file.Files

/** No signature, token or password reaches Copy Log from Smart Track Buffering. */
class SmartBufferLogRedactionTest {

    private val secrets = listOf("PASSWORD1", "PATHSECRET2", "QUERYSECRET3", "POLICYSECRET4")
    private val url = "https://user:PASSWORD1@cdn.example/hdnts=PATHSECRET2/it's(1).flac" +
        "?X-Custom=QUERYSECRET3&Policy=POLICYSECRET4"

    private lateinit var directory: File
    private val logged = mutableListOf<String>()
    private var echoWas: ((Char, String, String, Throwable?) -> Unit)? = null

    @Before
    fun setUp() {
        directory = Files.createTempDirectory("smart-buffer-logs").toFile()
        SmartTrackBuffer.prepare(directory)
        echoWas = TrackLog.echo
        TrackLog.echo = { _, _, message, _ -> synchronized(logged) { logged.add(message) } }
    }

    @After
    fun tearDown() {
        TrackLog.echo = echoWas
        SmartTrackBuffer.release()
        directory.deleteRecursively()
    }

    private fun assertNoSecrets(lines: List<String>) {
        for (line in lines) {
            for (secret in secrets) assertFalse("$secret in: $line", line.contains(secret))
        }
    }

    @Test
    fun `urls quoted in an error message lose their secrets`() {
        val described = SmartBufferProtocol.describeError("failed to connect to $url after 10000ms")

        assertNoSecrets(listOf(described))
        assertTrue(described.startsWith("failed to connect to https://cdn.example/"))
        assertTrue(described.endsWith(" after 10000ms"))
    }

    @Test
    fun `a failing copy logs no signed address`() = runBlocking {
        val failing = object : SmartBufferFetcher(OkHttpClient()) {
            override suspend fun fetch(
                url: String,
                headers: Map<String, String>,
                destination: File,
                totalHint: Long?,
                onRefusal: (Int) -> Unit,
                onProgress: (written: Long, total: Long) -> Unit,
                isHolding: () -> Boolean,
            ): Long = throw IOException("unexpected end of stream on $url")
        }

        val file = withTimeout(5_000) {
            SmartTrackBuffer.download(
                "secret", url, SmartTrackBuffer.Stream(url), failing, retryDelayMs = 1L,
            )
        }

        assertNull(file)
        val lines = synchronized(logged) { logged.toList() }
        assertTrue(lines.any { "unexpected end of stream" in it })
        assertNoSecrets(lines)
    }

    /** The switch from the network to the local copy names the track it switched. */
    @Test
    fun `handing over to the local copy logs no signed playback address`() {
        var ready = false
        val local = object : BufferedPlayback {
            override val totalBytes = 64L
            override val availablePrefix: Long get() = if (ready) 64L else 0L
            override val complete: Boolean get() = ready
            override fun availableFrom(position: Long) = (availablePrefix - position).coerceAtLeast(0L)
            override fun readAt(position: Long, buffer: ByteArray, offset: Int, length: Int) = length
            override fun requestRange(position: Long, length: Long) = Unit
            override fun close() = Unit
        }
        val upstream = object : HandoverChannel<Unit> {
            override fun open(payload: Unit, position: Long, length: Long) = 64L
            override fun read(buffer: ByteArray, offset: Int, length: Int) = minOf(length, 8)
            override fun close() = Unit
        }
        val events = mutableListOf<String>()
        val engine = HandoverEngine<Unit>(
            createUpstream = { upstream },
            acquirePlayback = { local },
            onEvent = { message, _ -> events.add(message) },
            checkBytesFor = { 1L },
        )

        engine.open(HandoverRequest(url, 0L, -1L, Unit))
        engine.read(ByteArray(8), 0, 8)
        ready = true
        engine.read(ByteArray(8), 0, 8)

        assertTrue(events.any { "from local buffer" in it })
        assertNoSecrets(events)
    }

    @Test
    fun `the log itself hides passwords and signed-link parameters`() {
        TrackLog.d("test", "GET https://user:PASSWORD1@cdn.example/a?Policy=POLICYSECRET4&hdnts=QUERYSECRET3")

        assertNoSecrets(synchronized(logged) { logged.toList() })
    }
}
