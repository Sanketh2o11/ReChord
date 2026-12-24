package com.music.bitchord.connect

import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.atomic.AtomicReference

/**
 * Connect switched on while something else holds its usual port, such as a second
 * BitChord install. Uses only what already existed at cd842a13c, so this same file
 * runs against the old code and shows it crashing.
 */
@RunWith(AndroidJUnit4::class)
class ConnectPortInUseTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @Test
    fun takenDefaultPortFallsBackInsteadOfCrashing() {
        val wasEnabled = LanConnect.enabled.value
        // The server started with the app binds in the background; let it land before stopping it.
        if (wasEnabled) waitFor("the startup server") { field("server") != null }
        try {
            // Control run: with the port free, Connect really does start on it.
            setEnabled(false)
            awaitDefaultPortFree()
            setPort(0)
            setEnabled(true)
            assertTrue("Connect did not switch on (no secure storage?)", LanConnect.enabled.value)
            waitFor("a server on the default port") {
                field("server") != null && port() == ConnectProtocol.DEFAULT_PORT
            }
            setEnabled(false)
            awaitDefaultPortFree()
            setPort(0)

            val blocker = ServerSocket().apply {
                bind(InetSocketAddress("0.0.0.0", ConnectProtocol.DEFAULT_PORT))
            }
            // The old code's bind failure is uncaught. Record it rather than let it end the run.
            val crash = AtomicReference<Throwable?>()
            val previous = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { _, e -> crash.compareAndSet(null, e) }
            try {
                setEnabled(true)
                val deadline = SystemClock.elapsedRealtime() + TIMEOUT_MS
                while (crash.get() == null && !onAnotherPort() && SystemClock.elapsedRealtime() < deadline) {
                    SystemClock.sleep(100)
                }
                SystemClock.sleep(2_000) // a late bind failure still has to show up
                assertNull("Connect crashed with its port taken: ${crash.get()}", crash.get())
                assertTrue("no fallback port, port=${port()}", onAnotherPort())
                assertTrue(LanConnect.enabled.value)
                Socket().use { it.connect(InetSocketAddress("127.0.0.1", port()), 5_000) }
            } finally {
                setEnabled(false)
                blocker.close()
                Thread.setDefaultUncaughtExceptionHandler(previous)
            }
        } finally {
            setEnabled(wasEnabled)
        }
    }

    private fun setEnabled(on: Boolean) = instrumentation.runOnMainSync { LanConnect.setEnabled(on) }

    private fun onAnotherPort() = port() > 0 && port() != ConnectProtocol.DEFAULT_PORT

    private fun privateField(name: String) =
        LanConnect::class.java.getDeclaredField(name).apply { isAccessible = true }

    private fun field(name: String): Any? = privateField(name).get(LanConnect)

    private fun port() = field("port") as Int

    private fun setPort(value: Int) = privateField("port").set(LanConnect, value)

    private fun awaitDefaultPortFree() = waitFor("the default port to be free") {
        runCatching {
            ServerSocket().use { it.bind(InetSocketAddress(ConnectProtocol.DEFAULT_PORT)) }
        }.isSuccess
    }

    private fun waitFor(what: String, condition: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + TIMEOUT_MS
        while (!condition()) {
            assertTrue("timed out waiting for $what", SystemClock.elapsedRealtime() < deadline)
            SystemClock.sleep(100)
        }
    }

    private companion object {
        const val TIMEOUT_MS = 15_000L
    }
}
