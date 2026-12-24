package com.music.bitchord.playback.smart

import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest

/** A failed model download ends Failed, leaves nothing behind and can be asked for again. */
class AutomixModelDownloadTest {

    private val bytes = ByteArray(300_000) { (it % 251).toByte() }
    private val model = AutomixModels.Model(
        "qa-model.onnx",
        bytes.size.toLong(),
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) },
    )

    private lateinit var server: MockWebServer
    private lateinit var directory: File
    private var filesDirWas: File? = null
    private lateinit var urlWas: String

    @Before
    fun setUp() {
        server = MockWebServer().apply { start() }
        directory = Files.createTempDirectory("automix-models").toFile()
        filesDirWas = AutomixModels.filesDir
        urlWas = AutomixModels.releaseUrl
        AutomixModels.filesDir = directory
        AutomixModels.releaseUrl = server.url("/model_").toString()
    }

    @After
    fun tearDown() {
        AutomixModels.filesDir = filesDirWas
        AutomixModels.releaseUrl = urlWas
        runCatching { server.shutdown() }
        directory.deleteRecursively()
    }

    private fun body(content: ByteArray) = MockResponse().setBody(Buffer().write(content))

    private fun fetch() = AutomixModels.fetchMissing(listOf(model))

    private fun assertFailedCleanly() {
        assertEquals(AutomixModels.State.Failed, AutomixModels.state.value)
        assertEquals(emptyList<String>(), directory.list().orEmpty().toList())
    }

    private fun failThenRetry(failure: MockResponse) {
        server.enqueue(failure)
        fetch()
        assertFailedCleanly()

        server.enqueue(body(bytes))
        fetch()

        assertNotEquals(AutomixModels.State.Failed, AutomixModels.state.value)
        assertArrayEquals(bytes, File(directory, model.fileName).readBytes())
        assertFalse(File(directory, "${model.fileName}.part").exists())
    }

    @Test
    fun offline() {
        AutomixModels.releaseUrl = "http://127.0.0.1:1/model_"

        fetch()

        assertFailedCleanly()
    }

    @Test
    fun `not found`() = failThenRetry(MockResponse().setResponseCode(404))

    @Test
    fun `short file`() = failThenRetry(body(bytes.copyOf(bytes.size / 2)))

    @Test
    fun `wrong hash`() = failThenRetry(body(ByteArray(bytes.size)))

    @Test
    fun `larger than expected`() = failThenRetry(body(bytes + bytes))

    @Test
    fun `connection dropped part way`() = failThenRetry(
        body(bytes).setSocketPolicy(SocketPolicy.DISCONNECT_DURING_RESPONSE_BODY),
    )
}
