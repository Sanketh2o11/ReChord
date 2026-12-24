package com.music.bitchord

import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.music.bitchord.data.sources.SourceConfig
import com.music.bitchord.data.sources.SourceKind
import com.music.bitchord.data.sources.SourceRegistry
import com.music.bitchord.ui.screens.SourceEditorAlert
import com.music.bitchord.ui.screens.SourcesScreen
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** Run on a clean dev emulator. Only dev permits the loopback HTTP fixture. */
class AddonTransitionsTest {
    // The default test dispatcher resumes a coroutine on whichever thread finished its work, so code
    // after withContext(Dispatchers.IO) ran on an IO thread beside the main thread's composition.
    // This one queues it for the main thread, as the app's own UI dispatcher does.
    @OptIn(ExperimentalCoroutinesApi::class)
    @get:Rule val ui = createComposeRule(StandardTestDispatcher())
    private val server = MockWebServer()
    private var cleanStart = false
    private val savesOffMain = mutableListOf<String>()
    private val names = listOf("Fixture Alpha", "Fixture Beta")
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun addons() = SourceRegistry.configs.value.filter { it.kind.isUserAdded }
    private fun url(index: Int) = server.url("/fixture$index").toString()

    @Before
    fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.requestUrl?.encodedPath
                val index = names.indices.firstOrNull { path == "/fixture$it/manifest.json" }
                    ?: return MockResponse().setResponseCode(404)
                return MockResponse().setHeader("Content-Type", "application/json").setBody(
                    """{"id":"fixture$index","name":"${names[index]}","resources":["search","stream"]}""",
                )
            }
        }
        server.start()
        check(addons().isEmpty()) { "Use a clean dev emulator with no saved addons" }
        cleanStart = true
    }

    @After
    fun stop() {
        try {
            if (cleanStart) ui.runOnUiThread {
                addons().filter { it.baseUrl in names.indices.map(::url) }
                    .forEach { SourceRegistry.remove(it.id) }
            }
        } finally {
            server.shutdown()
        }
    }

    // Mirror MainActivity's sibling dialog and deletion callback without starting playback.
    private fun showSources() {
        ui.setContent { Sources() }
    }

    @Composable
    private fun Sources() {
        val haze = remember { HazeState() }
        val scope = rememberCoroutineScope()
        var editing by remember { mutableStateOf<SourceConfig?>(null) }
        MaterialTheme {
            Box(Modifier.hazeSource(haze)) {
                SourcesScreen(
                    contentPadding = PaddingValues(0.dp),
                    onEditSource = { editing = it },
                    onChooseSourceQuality = {},
                    onEditSourceProxy = {},
                    onEditWebDav = {},
                    onEditSmb = {},
                    onConfirmJioSaavn = {},
                )
            }
            editing?.let { config ->
                SourceEditorAlert(
                    hazeState = haze,
                    config = config,
                    onDismiss = { editing = null },
                    onSaved = {
                        if (Looper.myLooper() != Looper.getMainLooper()) {
                            val thread = Thread.currentThread().name
                            Log.w("AddonTransitions", "Save finished off the main thread: $thread")
                            synchronized(savesOffMain) { savesOffMain.add(thread) }
                        }
                        editing = null
                    },
                    onDelete = {
                        SourceRegistry.remove(config.id)
                        editing = null
                    },
                    scope = scope,
                )
            }
        }
    }

    private fun assertRows(count: Int) {
        ui.waitUntil(timeoutMillis = 15_000) { addons().map { it.label } == names.take(count) }
        ui.waitForIdle()
        ui.onNode(hasSetTextAction()).assertDoesNotExist()
        names.forEachIndexed { index, name ->
            val row = ui.onNodeWithText(name)
            if (index < count) row.assertExists() else row.assertDoesNotExist()
        }
        ui.onAllNodesWithContentDescription(context.getString(R.string.drag_to_reorder))
            .assertCountEquals(if (count > 1) count else 0)
    }

    @Test
    fun saveTwoThenRemoveBoth() {
        showSources()
        saveTwo()
        removeBoth()
    }

    /** The app's UI dispatcher always resumes a save on the main thread. The test must too. */
    @Test
    fun saveFinishesOnTheMainThread() {
        showSources()
        saveTwo()
        assertEquals(emptyList<String>(), synchronized(savesOffMain) { savesOffMain.toList() })
    }

    /**
     * Repeats the intermittent teardown crash's flow. Replacing the key disposes the whole screen's
     * slot groups after each round, instead of only once when the activity is destroyed.
     */
    @Test
    fun saveTwoThenRemoveBothRepeatedly() {
        var generation by mutableStateOf(0)
        ui.setContent { key(generation) { Sources() } }
        val deadline = SystemClock.elapsedRealtime() + 150_000
        var rounds = 0
        while (rounds < 60 && SystemClock.elapsedRealtime() < deadline) {
            saveTwo()
            removeBoth()
            ui.runOnUiThread { generation++ }
            ui.waitForIdle()
            rounds++
            Log.i("AddonTransitions", "Finished round $rounds")
        }
    }

    private fun saveTwo() {
        assertRows(0)
        for (index in names.indices) {
            ui.onNodeWithText(context.getString(R.string.add_addon)).performScrollTo().performClick()
            ui.onNode(hasSetTextAction()).performTextInput(url(index))
            ui.onNodeWithText(context.getString(R.string.save)).performClick()
            assertRows(index + 1)
        }
    }

    @Test
    fun removeWithoutOpeningAddDialog() {
        ui.runOnUiThread {
            names.forEachIndexed { index, name ->
                SourceRegistry.add(SourceConfig(kind = SourceKind.ADDON, label = name, baseUrl = url(index)))
            }
        }
        showSources()
        assertRows(2)
        removeBoth()
    }

    private fun removeBoth() {
        for (index in names.indices.reversed()) {
            ui.onNodeWithText(names[index]).performScrollTo().performClick()
            ui.onNodeWithText(context.getString(R.string.remove_source)).performClick()
            assertRows(index)
        }
    }
}
