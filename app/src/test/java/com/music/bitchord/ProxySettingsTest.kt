package com.music.bitchord

import android.content.SharedPreferences
import com.music.bitchord.data.Http
import com.music.bitchord.data.proxy.ProxyConfig
import com.music.bitchord.data.proxy.ProxyProtocol
import com.music.bitchord.data.proxy.ProxyRouter
import com.music.bitchord.data.settings.AppSettings
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.lang.reflect.Proxy
import java.net.InetAddress
import java.net.Proxy as JavaProxy
import java.net.Socket
import java.net.URI
import java.util.concurrent.LinkedBlockingQueue
import javax.net.SocketFactory

class ProxySettingsTest {

    private var savedPrefs: SharedPreferences? = null

    @Before
    fun setUp() {
        val editor = Proxy.newProxyInstance(
            SharedPreferences.Editor::class.java.classLoader,
            arrayOf(SharedPreferences.Editor::class.java),
        ) { proxy, method, _ ->
            if (method.returnType == SharedPreferences.Editor::class.java) proxy else null
        } as SharedPreferences.Editor
        val prefs = Proxy.newProxyInstance(
            SharedPreferences::class.java.classLoader,
            arrayOf(SharedPreferences::class.java),
        ) { _, method, _ ->
            when (method.name) {
                "edit" -> editor
                "getBoolean" -> false
                "getInt" -> 0
                else -> null
            }
        } as SharedPreferences

        val field = AppSettings::class.java.getDeclaredField("prefs")
        field.isAccessible = true
        savedPrefs = runCatching { field.get(AppSettings) as SharedPreferences }.getOrNull()
        field.set(AppSettings, prefs)
        ProxyRouter.setGlobal(ProxyConfig())
        Http.evictConnections()
    }

    @After
    fun tearDown() {
        ProxyRouter.setGlobal(ProxyConfig())
        Http.evictConnections()
        val field = AppSettings::class.java.getDeclaredField("prefs")
        field.isAccessible = true
        field.set(AppSettings, savedPrefs)
    }

    @Test
    fun `setProxyConfig and clearProxy evict sockets off the caller thread synchronously`() {
        val closes = LinkedBlockingQueue<Thread>()
        val factory = object : SocketFactory() {
            override fun createSocket() = object : Socket() {
                override fun close() {
                    if (!isClosed) closes.offer(Thread.currentThread())
                    super.close()
                }
            }

            override fun createSocket(h: String, p: Int) = error("unexpected overload")
            override fun createSocket(h: InetAddress, p: Int) = error("unexpected overload")
            override fun createSocket(h: String, p: Int, l: InetAddress, n: Int) = error("unexpected overload")
            override fun createSocket(h: InetAddress, p: Int, l: InetAddress, n: Int) = error("unexpected overload")
        }
        val client = Http.transportClient.newBuilder().socketFactory(factory).build()
        MockWebServer().use { server ->
            server.start(InetAddress.getByName("127.0.0.1"), 0)
            fun warmPool() {
                server.enqueue(MockResponse().setBody("ok"))
                client.newCall(Request.Builder().url("http://127.0.0.1:${server.port}/").build()).execute().use {
                    assertEquals("ok", it.body.string())
                }
                closes.clear()
            }

            warmPool()
            val callerThread = Thread.currentThread()
            val nextProxy = ProxyConfig(
                enabled = true,
                protocol = ProxyProtocol.HTTP,
                host = "192.0.2.44",
                port = 8080,
            )
            AppSettings.setProxyConfig(nextProxy)

            val saveThreads = generateSequence { closes.poll() }.toList()
            assertTrue(saveThreads.isNotEmpty())
            assertFalse(callerThread in saveThreads)
            assertEquals(JavaProxy.Type.HTTP, ProxyRouter.proxyFor(URI("https://music.example/track")).type())

            ProxyRouter.setGlobal(ProxyConfig())
            warmPool()
            ProxyRouter.setGlobal(nextProxy)

            AppSettings.clearProxy()
            val clearThreads = generateSequence { closes.poll() }.toList()
            assertTrue(clearThreads.isNotEmpty())
            assertFalse(callerThread in clearThreads)
            assertEquals(JavaProxy.Type.DIRECT, ProxyRouter.proxyFor(URI("https://music.example/track")).type())
        }
    }
}
