package com.music.bitchord

import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.music.bitchord.data.sources.SourceConfig
import com.music.bitchord.data.sources.SourceKind
import com.music.bitchord.data.sources.SourceRegistry
import com.music.bitchord.ui.components.ChoiceAlert
import com.music.bitchord.ui.components.ConfirmationAlert
import com.music.bitchord.ui.screens.SourceEditorAlert
import com.music.bitchord.ui.screens.SourcesScreen
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Failing-first instrumented Compose regression tests for the `1.11` add-on UI
 * & alert audit (`SourcesScreen`, `SourceEditorAlert`, `ChoiceAlert`, and
 * `AlertScaffold` Back handling).
 */
class AddonUiAuditTest {
    @get:Rule val ui = createComposeRule()
    private val server = MockWebServer()
    private var cleanStart = false
    private var serverRoot = ""
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val fixtureNames = mapOf(
        "1" to "Alpha",
        "2" to "Beta",
        "3" to "Gamma",
    )
    private fun addons() = SourceRegistry.configs.value.filter { it.kind.isUserAdded }

    @Volatile
    private var delayedRequested = CountDownLatch(1)

    @Volatile
    private var delayedRelease = CountDownLatch(1)

    @Before
    fun start() {
        delayedRequested = CountDownLatch(1)
        delayedRelease = CountDownLatch(1)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.requestUrl?.encodedPath.orEmpty()
                if (path == "/delayed/manifest.json") {
                    delayedRequested.countDown()
                    delayedRelease.await(5, TimeUnit.SECONDS)
                    return MockResponse()
                        .setHeader("Content-Type", "application/json")
                        .setBody("""{"id":"delayed","name":"Delayed Addon","resources":["search","stream"]}""")
                }
                val match = Regex("""^/addon(\d+)/manifest\.json$""").matchEntire(path)
                if (match != null) {
                    val idx = match.groupValues[1]
                    val name = fixtureNames[idx] ?: "Fixture $idx"
                    return MockResponse()
                        .setHeader("Content-Type", "application/json")
                        .setBody("""{"id":"addon$idx","name":"$name","resources":["search","stream"]}""")
                }
                return MockResponse().setResponseCode(404)
            }
        }
        server.start()
        serverRoot = server.url("/").toString()
        check(addons().isEmpty()) { "Use a clean dev emulator with no saved addons" }
        cleanStart = true
    }

    @After
    fun stop() {
        delayedRelease.countDown()
        try {
            if (cleanStart) {
                ui.runOnUiThread {
                    addons().filter { it.baseUrl.startsWith(serverRoot) }
                        .forEach { SourceRegistry.remove(it.id) }
                }
            }
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun dismissingEditorMidSaveCancelsCoroutineAndDoesNotAddAddon() {
        lateinit var editingState: MutableState<SourceConfig?>
        ui.setContent {
            val haze = remember { HazeState() }
            val scope = rememberCoroutineScope()
            val editing = remember { mutableStateOf<SourceConfig?>(null) }
            editingState = editing
            MaterialTheme {
                Box(Modifier.fillMaxSize()) {
                    Box(Modifier.fillMaxSize().hazeSource(haze)) {
                        SourcesScreen(
                            contentPadding = PaddingValues(0.dp),
                            onEditSource = { editing.value = it },
                            onChooseSourceQuality = {},
                            onEditSourceProxy = {},
                            onEditWebDav = {},
                            onEditSmb = {},
                            onConfirmJioSaavn = {},
                        )
                    }
                    editing.value?.let { config ->
                        SourceEditorAlert(
                            hazeState = haze,
                            config = config,
                            onDismiss = { editing.value = null },
                            onSaved = { editing.value = null },
                            onDelete = {
                                SourceRegistry.remove(config.id)
                                editing.value = null
                            },
                            scope = scope,
                        )
                    }
                }
            }
        }

        ui.onNodeWithText(context.getString(R.string.add_addon)).performScrollTo().performClick()
        ui.onNode(hasSetTextAction()).performTextInput(server.url("/delayed").toString())
        ui.onNodeWithText(context.getString(R.string.save)).performClick()

        assertTrue("Manifest request did not start", delayedRequested.await(5, TimeUnit.SECONDS))

        // Mirror external/Back dismissal while the in-flight save is suspended.
        ui.runOnUiThread { editingState.value = null }
        ui.waitForIdle()
        delayedRelease.countDown()

        Thread.sleep(500)
        ui.waitForIdle()
        assertEquals(emptyList<String>(), addons().map { it.label })
    }

    @Test
    fun dragCancelAfterAddonAddedPreservesNewlyAddedRow() {
        ui.runOnUiThread {
            SourceRegistry.add(SourceConfig(kind = SourceKind.ADDON, label = "Alpha", baseUrl = server.url("/addon1").toString()))
            SourceRegistry.add(SourceConfig(kind = SourceKind.ADDON, label = "Beta", baseUrl = server.url("/addon2").toString()))
        }
        ui.setContent {
            val haze = remember { HazeState() }
            MaterialTheme {
                Box(Modifier.fillMaxSize().hazeSource(haze)) {
                    SourcesScreen(
                        contentPadding = PaddingValues(0.dp),
                        onEditSource = {},
                        onChooseSourceQuality = {},
                        onEditSourceProxy = {},
                        onEditWebDav = {},
                        onEditSmb = {},
                        onConfirmJioSaavn = {},
                    )
                }
            }
        }

        val handleDesc = context.getString(R.string.drag_to_reorder)
        ui.waitUntil(5_000) { addons().size == 2 }
        ui.onAllNodesWithContentDescription(handleDesc).assertCountEquals(2)

        // Add a third addon while existing key(config.id) pointerInput slots stay active.
        ui.runOnUiThread {
            SourceRegistry.add(SourceConfig(kind = SourceKind.ADDON, label = "Gamma", baseUrl = server.url("/addon3").toString()))
        }
        ui.waitUntil(5_000) { addons().size == 3 }
        ui.onAllNodesWithContentDescription(handleDesc).assertCountEquals(3)

        // Cancel a drag on the first row; synced liveOrder must not drop Gamma.
        val handle = ui.onAllNodesWithContentDescription(handleDesc)[0]
        handle.performScrollTo()
        handle.performTouchInput {
            down(center)
            moveBy(Offset(0f, viewConfiguration.touchSlop + 4f))
            moveBy(Offset(0f, 80f))
            cancel()
        }
        ui.waitForIdle()

        ui.onNodeWithText("Alpha").assertExists()
        ui.onNodeWithText("Beta").assertExists()
        ui.onNodeWithText("Gamma").assertExists()
        ui.onAllNodesWithContentDescription(handleDesc).assertCountEquals(3)
    }

    @Test
    fun dragExistingRowAfterAddonAddedReordersAllThreeRows() {
        ui.runOnUiThread {
            SourceRegistry.add(SourceConfig(kind = SourceKind.ADDON, label = "Alpha", baseUrl = server.url("/addon1").toString()))
            SourceRegistry.add(SourceConfig(kind = SourceKind.ADDON, label = "Beta", baseUrl = server.url("/addon2").toString()))
        }
        ui.setContent {
            val haze = remember { HazeState() }
            MaterialTheme {
                Box(Modifier.fillMaxSize().hazeSource(haze)) {
                    SourcesScreen(
                        contentPadding = PaddingValues(0.dp),
                        onEditSource = {},
                        onChooseSourceQuality = {},
                        onEditSourceProxy = {},
                        onEditWebDav = {},
                        onEditSmb = {},
                        onConfirmJioSaavn = {},
                    )
                }
            }
        }

        val handleDesc = context.getString(R.string.drag_to_reorder)
        ui.waitUntil(5_000) { addons().size == 2 }
        ui.onAllNodesWithContentDescription(handleDesc).assertCountEquals(2)

        ui.runOnUiThread {
            SourceRegistry.add(SourceConfig(kind = SourceKind.ADDON, label = "Gamma", baseUrl = server.url("/addon3").toString()))
        }
        ui.waitUntil(5_000) { addons().size == 3 }
        ui.onAllNodesWithContentDescription(handleDesc).assertCountEquals(3)

        ui.onNodeWithText("Beta").performScrollTo()
        ui.onNodeWithText("Alpha").performScrollTo()
        ui.waitForIdle()

        val alphaY = ui.onNodeWithText("Alpha").fetchSemanticsNode().boundsInRoot.center.y
        val betaY = ui.onNodeWithText("Beta").fetchSemanticsNode().boundsInRoot.center.y
        val stepPx = betaY - alphaY
        assertTrue("Expected Beta below Alpha (stepPx=$stepPx)", stepPx > 0f)

        ui.onAllNodesWithContentDescription(handleDesc)[0].performTouchInput {
            down(center)
            moveBy(Offset(0f, viewConfiguration.touchSlop + 4f))
            moveBy(Offset(0f, stepPx))
            up()
        }

        ui.waitUntil(5_000) { addons().map { it.label } == listOf("Beta", "Alpha", "Gamma") }
        ui.onNodeWithText("Alpha").assertExists()
        ui.onNodeWithText("Beta").assertExists()
        ui.onNodeWithText("Gamma").assertExists()
        ui.onAllNodesWithContentDescription(handleDesc).assertCountEquals(3)
    }

    @Test
    fun choiceAlertLongListKeepsCancelDisplayedAndScrolls() {
        val options = (1..40).map { "Quality Option $it" }
        ui.setContent {
            val haze = remember { HazeState() }
            MaterialTheme {
                Box(Modifier.fillMaxSize()) {
                    Box(Modifier.fillMaxSize().hazeSource(haze))
                    ChoiceAlert(
                        hazeState = haze,
                        title = "Quality",
                        message = null,
                        options = options,
                        selected = options.first(),
                        label = { it },
                        onSelect = {},
                        onDismiss = {},
                    )
                }
            }
        }

        ui.waitForIdle()
        ui.onNodeWithText(context.getString(R.string.cancel)).assertIsDisplayed()
        ui.onNode(hasScrollAction()).performScrollToNode(hasText("Quality Option 40"))
        ui.onNodeWithText("Quality Option 40").assertIsDisplayed()
    }

    @Test
    fun alertScaffoldBackPressDismissesRootOverlay() {
        var dispatcher: OnBackPressedDispatcher? = null
        var dismissed = false
        ui.setContent {
            val haze = remember { HazeState() }
            var open by remember { mutableStateOf(true) }
            dispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
            MaterialTheme {
                Box(Modifier.fillMaxSize()) {
                    Box(Modifier.fillMaxSize().hazeSource(haze))
                    if (open) {
                        ConfirmationAlert(
                            hazeState = haze,
                            title = "Confirm",
                            description = "Proceed",
                            confirmLabel = "OK",
                            onConfirm = {},
                            onDismiss = {
                                dismissed = true
                                open = false
                            },
                        )
                    }
                }
            }
        }

        ui.waitForIdle()
        assertNotNull("Expected OnBackPressedDispatcherOwner in Compose host", dispatcher)
        ui.runOnUiThread { dispatcher!!.onBackPressed() }
        ui.waitForIdle()
        assertTrue("Expected Back press to dismiss AlertScaffold overlay", dismissed)
    }
}
