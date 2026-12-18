package com.music.bitchord.ui.components

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.core.graphics.ColorUtils
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.music.bitchord.OfflineEmulatorFixtures
import com.music.bitchord.R
import com.music.bitchord.data.OfflinePlaylists
import com.music.bitchord.data.model.Song
import com.music.bitchord.ui.MainViewModel
import com.music.bitchord.ui.components.backdrop.Backdrop
import com.music.bitchord.ui.components.backdrop.backdrops.rememberSnapshotBackdrop
import com.music.bitchord.ui.components.backdrop.backdrops.snapshotBackdropSource
import com.music.bitchord.ui.theme.BitChordTheme
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.OutputStream
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Instrumentation regression coverage for [LikePlaylistPicker] text and icon readability across
 * dark (frosted backdrop and opaque surface) and light themes using deterministic offline data.
 *
 * Captures `playlist-contrast-dark.png` and `playlist-contrast-light.png` to the Android test
 * additional output directory before asserting contrast so failing runs keep visual evidence.
 */
@RunWith(AndroidJUnit4::class)
class LikePlaylistPickerContrastTest {

    @get:Rule
    val ui = createComposeRule()

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val viewModelStore = ViewModelStore()
    private val createdPlaylistIds = mutableListOf<String>()

    private lateinit var viewModel: MainViewModel
    private lateinit var fixtureDir: File
    private lateinit var fixtureSong: Song

    @Before
    fun setUp() {
        OfflinePlaylists.init(context, context.getString(R.string.auto_liked))
        fixtureDir = File(context.cacheDir, "qa-playlist-contrast-${System.nanoTime()}").apply { mkdirs() }

        val slowCover = File(fixtureDir, "slow-melodious.png")
        val tripCover = File(fixtureDir, "long-road-trip.png")
        OfflineEmulatorFixtures.writeSquareCoverPng(slowCover, AndroidColor.rgb(0x1E, 0x88, 0xE5), sizePx = 200)
        OfflineEmulatorFixtures.writeSquareCoverPng(tripCover, AndroidColor.rgb(0xD8, 0x43, 0x15), sizePx = 200)

        val baseUri = Uri.fromFile(File(fixtureDir, "tulasi.wav")).toString()
        fixtureSong = Song(
            videoId = "qa-contrast-song",
            title = "Tulasi (feat. Sumant Shridhar)",
            artist = "Sumedh K",
            thumbnailUrl = null,
            localUri = baseUri,
        )

        createdPlaylistIds += createUniqueOfflinePlaylist(
            title = PLAYLIST_WITH_ART,
            songs = listOf(
                Song(
                    videoId = "qa-row-1",
                    title = "Track One",
                    artist = "Artist One",
                    thumbnailUrl = Uri.fromFile(slowCover).toString(),
                    localUri = Uri.fromFile(File(fixtureDir, "row1.wav")).toString(),
                ),
            ),
        )
        createdPlaylistIds += createUniqueOfflinePlaylist(
            title = PLAYLIST_WITHOUT_ART,
            songs = emptyList(),
        )
        createdPlaylistIds += createUniqueOfflinePlaylist(
            title = PLAYLIST_SECOND_ART,
            songs = listOf(
                Song(
                    videoId = "qa-row-3",
                    title = "Track Three",
                    artist = "Artist Three",
                    thumbnailUrl = Uri.fromFile(tripCover).toString(),
                    localUri = Uri.fromFile(File(fixtureDir, "row3.wav")).toString(),
                ),
            ),
        )

        val app = context.applicationContext as Application
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            viewModel = ViewModelProvider(
                viewModelStore,
                ViewModelProvider.AndroidViewModelFactory.getInstance(app),
            )[MainViewModel::class.java]
        }
    }

    @After
    fun tearDown() {
        createdPlaylistIds.forEach { id ->
            OfflinePlaylists.delete(OfflinePlaylists.PREFIX + id)
        }
        createdPlaylistIds.clear()
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            viewModelStore.clear()
        }
        fixtureDir.deleteRecursively()
    }

    @Test
    fun darkThemeFrostedSheetHasReadableContrastAndSavesScreenshot() {
        val showPicker = mutableStateOf(false)
        lateinit var density: Density
        var captureTrigger: (() -> Unit)? = null
        var backdropReady: (() -> Boolean)? = null

        ui.setContent {
            density = LocalDensity.current
            val backdrop = rememberSnapshotBackdrop()
            captureTrigger = backdrop::capture
            backdropReady = backdrop::hasStill
            BitChordTheme(darkTheme = true) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(DARK_PLAYER_GREEN)
                        .snapshotBackdropSource(backdrop, floor = DARK_PLAYER_GREEN),
                )
                if (showPicker.value) {
                    PickerUnderTest(backdrop = backdrop)
                }
            }
        }

        ui.waitForIdle()
        ui.runOnUiThread { captureTrigger!!.invoke() }
        ui.waitUntil(5_000) { backdropReady?.invoke() == true }
        ui.runOnUiThread { showPicker.value = true }

        waitForPickerReady()
        saveSheetScreenshot("playlist-contrast-dark.png")
        assertPickerElementsReadable(density)
    }

    @Test
    fun darkThemeOpaqueSheetHasReadableContrast() {
        lateinit var density: Density
        ui.setContent {
            density = LocalDensity.current
            BitChordTheme(darkTheme = true) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Color.Black),
                )
                PickerUnderTest(backdrop = null)
            }
        }

        waitForPickerReady()
        assertPickerElementsReadable(density)
    }

    @Test
    fun lightThemeSheetHasReadableContrastAndSavesScreenshot() {
        lateinit var density: Density
        ui.setContent {
            density = LocalDensity.current
            BitChordTheme(darkTheme = false) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Color.White),
                )
                PickerUnderTest(backdrop = null)
            }
        }

        waitForPickerReady()
        saveSheetScreenshot("playlist-contrast-light.png")
        assertPickerElementsReadable(density)
    }

    @Composable
    private fun PickerUnderTest(backdrop: Backdrop?) {
        LikePlaylistPicker(
            song = fixtureSong,
            device = true,
            liked = true,
            viewModel = viewModel,
            backdrop = backdrop,
            onFailure = {},
            onDismiss = {},
        )
    }

    private fun waitForPickerReady() {
        val labels = listOf(
            context.getString(R.string.player_add_to_playlists),
            context.getString(R.string.new_playlist),
            context.getString(R.string.player_liked_music),
            PLAYLIST_WITH_ART,
            PLAYLIST_WITHOUT_ART,
            PLAYLIST_SECOND_ART,
            context.getString(R.string.done),
        )
        ui.waitForIdle()
        ui.waitUntil(5_000) {
            runCatching {
                labels.all { label ->
                    ui.onNodeWithText(label, useUnmergedTree = true).fetchSemanticsNode().size.height > 0
                }
            }.getOrDefault(false)
        }
        ui.waitForIdle()
        labels.forEach { label ->
            ui.onNodeWithText(label, useUnmergedTree = true).assertIsDisplayed()
        }
    }

    private fun assertPickerElementsReadable(density: Density) {
        val addToPlaylists = context.getString(R.string.player_add_to_playlists)
        val newPlaylist = context.getString(R.string.new_playlist)
        val likedMusic = context.getString(R.string.player_liked_music)

        val measurements = buildList {
            add(measureTextContrast("Title ($addToPlaylists)", addToPlaylists))
            add(measureLeadingIconContrast("New playlist plus icon", newPlaylist, edgeAligned = true, density))
            add(measureTextContrast("New playlist label", newPlaylist))
            add(measureLeadingIconContrast("Row icon ($likedMusic)", likedMusic, edgeAligned = false, density))
            add(measureTextContrast("Row title ($likedMusic)", likedMusic))
            add(measureTextContrast("Row title ($PLAYLIST_WITH_ART)", PLAYLIST_WITH_ART))
            add(measureLeadingIconContrast("Row icon ($PLAYLIST_WITHOUT_ART)", PLAYLIST_WITHOUT_ART, edgeAligned = false, density))
            add(measureTextContrast("Row title ($PLAYLIST_WITHOUT_ART)", PLAYLIST_WITHOUT_ART))
            add(measureTextContrast("Row title ($PLAYLIST_SECOND_ART)", PLAYLIST_SECOND_ART))
        }

        val failures = measurements.filter { it.ratio < MIN_CONTRAST_RATIO }
        assertTrue(
            "Expected contrast >= $MIN_CONTRAST_RATIO:1 for LikePlaylistPicker elements, failed: " +
                failures.joinToString("; ") { it.describe() },
            failures.isEmpty(),
        )
    }

    private fun measureTextContrast(name: String, text: String): ContrastMeasurement {
        val bitmap = ui.onNodeWithText(text, useUnmergedTree = true).captureToImage().asAndroidBitmap()
        return computeContrast(name, bitmap)
    }

    private fun measureLeadingIconContrast(
        name: String,
        rowText: String,
        edgeAligned: Boolean,
        density: Density,
    ): ContrastMeasurement {
        val rowNode = ui.onNodeWithText(rowText)
        val rowBounds = rowNode.fetchSemanticsNode().boundsInRoot
        val labelBounds = ui.onNodeWithText(rowText, useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        val rowBitmap = rowNode.captureToImage().asAndroidBitmap()

        val boxPx = with(density) { ICON_BOX_DP.dp.toPx() }
        val insetPx = with(density) { ICON_CROP_INSET_DP.dp.toPx() }
        val boxLeft = if (edgeAligned) {
            if (labelBounds.left >= rowBounds.left + boxPx * 0.8f) 0f else rowBitmap.width - boxPx
        } else {
            if (labelBounds.left >= rowBounds.left + boxPx) {
                (labelBounds.left - rowBounds.left) - boxPx
            } else {
                labelBounds.right - rowBounds.left
            }
        }
        val boxTop = (rowBitmap.height - boxPx) / 2f
        val crop = cropBitmap(
            bitmap = rowBitmap,
            left = boxLeft + insetPx,
            top = boxTop + insetPx,
            width = boxPx - insetPx * 2f,
            height = boxPx - insetPx * 2f,
        )
        return computeContrast(name, crop)
    }

    private fun cropBitmap(
        bitmap: Bitmap,
        left: Float,
        top: Float,
        width: Float,
        height: Float,
    ): Bitmap {
        val x = left.roundToInt().coerceIn(0, max(0, bitmap.width - 1))
        val y = top.roundToInt().coerceIn(0, max(0, bitmap.height - 1))
        val w = width.roundToInt().coerceIn(1, bitmap.width - x)
        val h = height.roundToInt().coerceIn(1, bitmap.height - y)
        return Bitmap.createBitmap(bitmap, x, y, w, h)
    }

    private fun computeContrast(name: String, bitmap: Bitmap): ContrastMeasurement {
        val software = if (bitmap.config == Bitmap.Config.HARDWARE) {
            bitmap.copy(Bitmap.Config.ARGB_8888, false)
        } else {
            bitmap
        }
        val pixels = IntArray(software.width * software.height)
        software.getPixels(pixels, 0, software.width, 0, 0, software.width, software.height)
        check(pixels.isNotEmpty()) { "Empty bitmap captured for $name" }

        val luminances = DoubleArray(pixels.size) { index ->
            ColorUtils.calculateLuminance(pixels[index])
        }
        val sortedLuminances = luminances.sortedArray()
        val backgroundLuminance = sortedLuminances[sortedLuminances.size / 2]

        val ratios = DoubleArray(luminances.size) { index ->
            val lum = luminances[index]
            (max(lum, backgroundLuminance) + 0.05) / (min(lum, backgroundLuminance) + 0.05)
        }
        ratios.sort()
        // 99.5th percentile targets solid glyph/icon stroke interiors while ignoring 1px border noise.
        val sampleIndex = ((ratios.size - 1) * 0.995).roundToInt().coerceIn(0, ratios.lastIndex)
        var bestRatio = -1.0
        var foregroundLum = backgroundLuminance
        for (lum in luminances) {
            val ratio = (max(lum, backgroundLuminance) + 0.05) / (min(lum, backgroundLuminance) + 0.05)
            if (ratio > bestRatio) {
                bestRatio = ratio
                foregroundLum = lum
            }
        }
        return ContrastMeasurement(
            name = name,
            ratio = ratios[sampleIndex],
            backgroundLuminance = backgroundLuminance,
            peakForegroundLuminance = foregroundLum,
        )
    }

    private fun saveSheetScreenshot(fileName: String) {
        val dialogMatches = ui.onAllNodes(isDialog())
        val sheetNode = if (dialogMatches.fetchSemanticsNodes().isNotEmpty()) {
            dialogMatches[0]
        } else {
            val roots = ui.onAllNodes(isRoot())
            roots[roots.fetchSemanticsNodes().lastIndex]
        }
        val bitmap = sheetNode.captureToImage().asAndroidBitmap()
        val additionalDir = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")
        if (!additionalDir.isNullOrBlank()) {
            val dir = File(additionalDir).apply { mkdirs() }
            File(dir, fileName).outputStream().use { writePng(it, bitmap, fileName) }
            return
        }
        error("Missing additionalTestOutputDir for $fileName")
    }

    private fun writePng(out: OutputStream, bitmap: Bitmap, fileName: String) {
        check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) {
            "Failed to encode $fileName"
        }
    }

    private fun createUniqueOfflinePlaylist(title: String, songs: List<Song>): String {
        val existingIds = OfflinePlaylists.playlists.value.mapTo(HashSet()) { it.id }
        var created = OfflinePlaylists.create(title, songs)
        while (created.id in existingIds) {
            // OfflinePlaylists derives IDs from currentTimeMillis; wait one tick to keep LazyColumn keys unique.
            OfflinePlaylists.delete(OfflinePlaylists.PREFIX + created.id)
            Thread.sleep(2)
            created = OfflinePlaylists.create(title, songs)
        }
        Thread.sleep(2)
        return created.id
    }

    private data class ContrastMeasurement(
        val name: String,
        val ratio: Double,
        val backgroundLuminance: Double,
        val peakForegroundLuminance: Double,
    ) {
        fun describe(): String = String.format(
            Locale.US,
            "%s=%.2f:1 (bgLum=%.4f, peakLum=%.4f)",
            name,
            ratio,
            backgroundLuminance,
            peakForegroundLuminance,
        )
    }

    companion object {
        private const val MIN_CONTRAST_RATIO = 4.5
        private const val ICON_BOX_DP = 44f
        private const val ICON_CROP_INSET_DP = 8f
        private const val PLAYLIST_WITH_ART = "Slow Melodious"
        private const val PLAYLIST_WITHOUT_ART = "Evening Acoustic"
        private const val PLAYLIST_SECOND_ART = "Long Road Trip"
        private val DARK_PLAYER_GREEN = Color(0xFF0E3B1D)
    }
}
