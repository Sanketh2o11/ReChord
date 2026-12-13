package com.music.bitchord.capture

import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.util.Log
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.music.bitchord.data.lyrics.LyricLine
import com.music.bitchord.data.lyrics.LyricWord
import com.music.bitchord.data.lyrics.LyricsSource
import com.music.bitchord.data.model.HomeShelf
import com.music.bitchord.data.model.LibraryPage
import com.music.bitchord.data.model.LikeStatus
import com.music.bitchord.data.stats.RankedEntry
import com.music.bitchord.data.stats.RankedSong
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.ShelfLayout
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.UiState
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.settings.ThemeMode
import com.music.bitchord.data.stats.ReplayPeriod as StatsReplayPeriod
import com.music.bitchord.data.stats.ReplaySummary as StatsReplaySummary
import com.music.bitchord.playback.PlaybackPosition
import com.music.bitchord.ui.LyricsProviderState
import com.music.bitchord.ui.player.LyricsSidePanel
import com.music.bitchord.ui.player.NowPlayingScreen
import com.music.bitchord.ui.replay.ReplayScreen
import com.music.bitchord.ui.replay.ReplayState
import com.music.bitchord.ui.replay.ReplayStoryPage
import com.music.bitchord.ui.replay.cards
import com.music.bitchord.ui.screens.HomeScreen
import com.music.bitchord.ui.screens.LibraryReplayEntry
import com.music.bitchord.ui.screens.LibraryScreen
import com.music.bitchord.ui.theme.BitChordTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.runtime.withFrameNanos
import java.io.File
import java.io.IOException

/**
 * Debug-only screenshot entry point. Each route calls the app's real screen
 * composables with in-memory fictional data; it never writes sample records or
 * starts playback.
 */
class CaptureActivity : AppCompatActivity() {
    private var coverUris by mutableStateOf<List<String?>>(emptyList())
    private var restoreAnimatedCanvas: Boolean? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val screen = CaptureScreen.parse(intent.getStringExtra(EXTRA_SCREEN))
        if (screen == null) {
            Log.w(TAG, "Unknown or missing screen='${intent.getStringExtra(EXTRA_SCREEN)}'; using home")
        }
        val selectedScreen = screen ?: CaptureScreen.HOME
        if (selectedScreen == CaptureScreen.NOW_PLAYING) {
            // A fictional song must not trigger the real Canvas catalogue lookup.
            // This changes only the in-memory flow for this activity; no preference is written.
            restoreAnimatedCanvas = AppSettings.animatedCanvas.value
            AppSettings.animatedCanvas.value = false
        }

        lifecycleScope.launch {
            coverUris = withContext(Dispatchers.IO) { copyCoverAssets(this@CaptureActivity) }
        }

        setContent {
            val themeMode by AppSettings.themeMode.collectAsStateWithLifecycle()
            val appFont by AppSettings.appFont.collectAsStateWithLifecycle()
            val darkTheme = when (themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            BitChordTheme(darkTheme = darkTheme, font = appFont) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    CaptureScreenContent(
                        screen = selectedScreen,
                        coverUris = coverUris,
                    )
                }
            }
        }
    }

    override fun onDestroy() {
        restoreAnimatedCanvas?.let { AppSettings.animatedCanvas.value = it }
        restoreAnimatedCanvas = null
        super.onDestroy()
    }

    private fun copyCoverAssets(context: Context): List<String?> {
        val destination = File(context.cacheDir, "rechord-capture-covers").apply { mkdirs() }
        return (0..9).map { index ->
            val name = "cover$index.jpg"
            val file = File(destination, name)
            try {
                context.assets.open(name).use { input ->
                    file.outputStream().use { output -> input.copyTo(output) }
                }
                Uri.fromFile(file).toString()
            } catch (_: IOException) {
                file.delete()
                null
            }
        }
    }

    private companion object {
        const val EXTRA_SCREEN = "screen"
        const val TAG = "ReChordCaptures"
    }
}

private enum class CaptureScreen(val key: String) {
    HOME("home"),
    LIBRARY("library"),
    NOW_PLAYING("now-playing"),
    LYRICS("lyrics"),
    REPLAY("replay");

    companion object {
        fun parse(value: String?): CaptureScreen? = entries.firstOrNull { it.key == value }
    }
}

private data class CaptureSamples(
    val songs: List<Song>,
    val homeShelves: List<HomeShelf>,
    val libraryPage: LibraryPage,
    val replaySummary: StatsReplaySummary,
    val lyrics: List<LyricLine>,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CaptureScreenContent(screen: CaptureScreen, coverUris: List<String?>) {
    val context = LocalContext.current
    val samples = remember(coverUris) { captureSamples(coverUris) }
    val replayCards = remember(context, samples.replaySummary) {
        samples.replaySummary.cards(context)
    }
    val padding = captureContentPadding()

    LaunchedEffect(screen, coverUris) {
        if (coverUris.size == 10) {
            withFrameNanos { }
            delay(1_200L)
            val loaded = coverUris.count { it != null }
            Log.i(
                "ReChordCaptures",
                "READY screen=${screen.key} sample=fictional lyrics=original covers=$loaded/10",
            )
            Log.i(
                "ReChordCaptures",
                "Capture after READY. Launch: adb shell am start -n " +
                    "io.github.sanketh2o11.rechord/com.music.bitchord.capture.CaptureActivity " +
                    "--es screen ${screen.key}",
            )
            Log.i(
                "ReChordCaptures",
                "Save: adb shell screencap -p /sdcard/rechord-${screen.key}.png && " +
                    "adb pull /sdcard/rechord-${screen.key}.png ./rechord-${screen.key}.png",
            )
            if (loaded != 10) {
                Log.w("ReChordCaptures", "Add cover0.jpg through cover9.jpg under app/src/main/assets/ for full artwork")
            }
        }
    }

    when (screen) {
        CaptureScreen.HOME -> HomeScreen(
            state = UiState.Success(samples.homeShelves),
            listState = androidx.compose.foundation.lazy.rememberLazyListState(),
            onItemClick = { _, _ -> },
            onRetry = {},
            refreshing = false,
            onRefresh = {},
            pullState = rememberPullToRefreshState(),
            modifier = Modifier.fillMaxSize(),
            contentPadding = padding,
            title = "Listen now",
            signedIn = true,
            currentSong = samples.songs.first(),
            isPlaying = true,
            artworkMotion = false,
        )

        CaptureScreen.LIBRARY -> LibraryScreen(
            signedIn = true,
            state = UiState.Success(samples.libraryPage),
            listState = androidx.compose.foundation.lazy.rememberLazyListState(),
            onShelfItemClick = {},
            onShelfItemLongPress = {},
            onNewPlaylist = {},
            onShowAll = {},
            replay = {
                LibraryReplayEntry(
                    cards = replayCards,
                    loading = false,
                    holder = "Casey Rowan",
                    memberSince = "11/24",
                    onOpenReplay = {},
                )
            },
            onSignIn = {},
            onRetry = {},
            refreshing = false,
            onRefresh = {},
            pullState = rememberPullToRefreshState(),
            modifier = Modifier.fillMaxSize(),
            contentPadding = padding,
            links = emptyList(),
            deviceItems = emptyList(),
            showTitle = true,
        )

        CaptureScreen.NOW_PLAYING -> BoxWithConstraints(Modifier.fillMaxSize()) {
            val position = remember {
                PlaybackPosition().apply { report(68_000L, isPlaying = true) }
            }
            NowPlayingScreen(
                song = samples.songs.first(),
                isPlaying = true,
                isLoading = false,
                position = position,
                durationMs = 214_000L,
                audioVersionSwitching = false,
                qualityUpgraded = false,
                queue = samples.songs,
                queueIndex = 0,
                hasPrevious = false,
                hasNext = true,
                repeatMode = 0,
                shuffleEnabled = false,
                autoplayEnabled = false,
                signedIn = true,
                accountName = "Casey Rowan",
                likeStatus = LikeStatus.LIKE,
                onToggleLike = {},
                onPlayPause = {},
                onNext = {},
                onPrevious = {},
                previousRestarts = { false },
                currentPlaybackSong = { samples.songs.first() },
                onBlockedControl = {},
                onSeek = {},
                onSeekFraction = {},
                onToggleShuffle = {},
                onCycleRepeat = {},
                onToggleAutoplay = {},
                onJumpTo = {},
                onRemoveFromQueue = {},
                onMoveInQueue = { _, _ -> },
                onClearQueue = {},
                onOpenMenu = {},
                onOpenAlbum = {},
                onOpenArtist = { _, _ -> },
                onOpenPlaybackSource = {},
                onListenTogether = {},
                lyrics = samples.lyrics,
                lyricsSource = LyricsSource.LRC_RED,
                lyricsProviderStates = mapOf(LyricsSource.LRC_RED to LyricsProviderState.FOUND),
                onSelectLyricsProvider = {},
                lyricsUnavailable = false,
                lyricsOffsetOpen = false,
                onDismissLyricsOffset = {},
                windowWidth = maxWidth,
                windowHeight = maxHeight,
                modifier = Modifier.fillMaxSize(),
            )
        }

        CaptureScreen.LYRICS -> {
            val position = remember {
                PlaybackPosition().apply { report(18_400L, isPlaying = true) }
            }
            LyricsSidePanel(
                song = samples.songs.first(),
                isPlaying = true,
                position = position,
                lyrics = samples.lyrics,
                lyricsSource = LyricsSource.LRC_RED,
                lyricsProviderStates = mapOf(LyricsSource.LRC_RED to LyricsProviderState.FOUND),
                onSelectLyricsProvider = {},
                lyricsUnavailable = false,
                onSeek = {},
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding())
                    .padding(bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()),
            )
        }

        CaptureScreen.REPLAY -> ReplayScreen(
            state = ReplayState(
                period = StatsReplayPeriod.ALL_TIME,
                summary = samples.replaySummary,
                loading = false,
                memberSince = "11/24",
            ),
            holder = "Casey Rowan",
            onPeriodChange = {},
            onOpenStory = {},
            onPlaySong = {},
            onOpenArtist = { _, _ -> },
            onOpenAlbum = { _, _, _, _ -> },
            onShare = {},
            contentPadding = padding,
            landingPage = ReplayStoryPage.INTRO,
        )
    }
}

@Composable
private fun captureContentPadding(): PaddingValues {
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    return PaddingValues(top = top + 20.dp, bottom = bottom + 28.dp)
}

private fun captureSamples(coverUris: List<String?>): CaptureSamples {
    fun song(index: Int, title: String, artist: String, album: String): Song = Song(
        videoId = "capture-track-${index + 1}",
        title = title,
        artist = artist,
        thumbnailUrl = coverUris.getOrNull(index),
        durationText = "3:34",
        albumId = "capture-album-${index + 1}",
        albumName = album,
    )

    val songs = listOf(
        song(0, "Afterglow", "Mira Vale", "The Hours Between"),
        song(1, "Paper Moons", "Theo Jun", "Small Satellites"),
        song(2, "Blue Hour", "Elian North", "The Hours Between"),
        song(3, "Small Constellations", "Iris Lennox", "A Map of Quiet"),
        song(4, "Slow Orbit", "Niko Lane", "Soft Geometry"),
        song(5, "Sunday Static", "June Arden", "Room for Weather"),
        song(6, "Warm Weather", "Ellis Rowe", "Room for Weather"),
        song(7, "Windowlight", "Aster Quinn", "A Map of Quiet"),
        song(8, "Borrowed Sky", "Sol March", "Soft Geometry"),
        song(9, "Last Train Home", "Rowan Bell", "Small Satellites"),
    )

    fun trackItem(song: Song) = ShelfItem(
        title = song.title,
        subtitle = song.artist,
        thumbnailUrl = song.thumbnailUrl,
        videoId = song.videoId,
        browseId = null,
    )

    fun collection(title: String, subtitle: String, artIndex: Int, browseId: String) = ShelfItem(
        title = title,
        subtitle = subtitle,
        thumbnailUrl = coverUris.getOrNull(artIndex),
        videoId = null,
        browseId = browseId,
    )

    val homeShelves = listOf(
        HomeShelf(
            title = "Recents",
            subtitle = "Pick up where you left off",
            items = songs.take(4).map(::trackItem),
            layout = ShelfLayout.LIST,
        ),
        HomeShelf(
            title = "Late-night glow",
            subtitle = "A little room to breathe",
            items = songs.drop(2).take(5).map(::trackItem),
        ),
        HomeShelf(
            title = "Made for the long way home",
            items = listOf(
                collection("The Hours Between", "Mira Vale · Album", 0, "capture-album-hours"),
                collection("Small Satellites", "Theo Jun · Album", 1, "capture-album-satellites"),
                collection("A Map of Quiet", "Iris Lennox · Album", 3, "capture-album-map"),
                collection("Soft Geometry", "Niko Lane · Album", 4, "capture-album-geometry"),
            ),
        ),
    )

    val libraryPage = LibraryPage(
        likedSongs = songs.take(6),
        librarySongs = songs.drop(2).take(5),
        shelves = listOf(
            HomeShelf(
                title = "Playlists",
                items = listOf(
                    collection("Night Drive", "Playlist · Casey Rowan", 0, "capture-playlist-night-drive"),
                    collection("Soft Focus", "Playlist · Casey Rowan", 1, "capture-playlist-soft-focus"),
                    collection("Greenhouse Songs", "Playlist · Casey Rowan", 3, "capture-playlist-greenhouse"),
                    collection("Margins & Maps", "Playlist · Casey Rowan", 5, "capture-playlist-margins"),
                    collection("First Light", "Playlist · Casey Rowan", 7, "capture-playlist-first-light"),
                ),
            ),
            HomeShelf(
                title = "Albums",
                items = listOf(
                    collection("The Hours Between", "Mira Vale", 0, "capture-album-hours"),
                    collection("Small Satellites", "Theo Jun", 1, "capture-album-satellites"),
                    collection("A Map of Quiet", "Iris Lennox", 3, "capture-album-map"),
                    collection("Soft Geometry", "Niko Lane", 4, "capture-album-geometry"),
                    collection("Room for Weather", "June Arden", 5, "capture-album-weather"),
                ),
            ),
        ),
    )

    val rankedSongs = songs.take(6).mapIndexed { index, song ->
        RankedSong(song = song, ms = 2_400_000L / (index + 1), plays = 38 - index * 5)
    }
    val artists = listOf(
        RankedEntry("Mira Vale", "Dream pop", coverUris.getOrNull(0), "capture-artist-mira", 3_880_000L, 52),
        RankedEntry("Theo Jun", "Indie pop", coverUris.getOrNull(1), "capture-artist-theo", 2_240_000L, 31),
        RankedEntry("Iris Lennox", "Indie folk", coverUris.getOrNull(3), "capture-artist-iris", 1_620_000L, 24),
        RankedEntry("Elian North", "Alternative", coverUris.getOrNull(2), "capture-artist-elian", 1_100_000L, 17),
    )
    val albums = listOf(
        RankedEntry("The Hours Between", "Mira Vale", coverUris.getOrNull(0), "capture-album-hours", 2_880_000L, 40),
        RankedEntry("Small Satellites", "Theo Jun", coverUris.getOrNull(1), "capture-album-satellites", 2_150_000L, 32),
        RankedEntry("A Map of Quiet", "Iris Lennox", coverUris.getOrNull(3), "capture-album-map", 1_540_000L, 23),
        RankedEntry("Soft Geometry", "Niko Lane", coverUris.getOrNull(4), "capture-album-geometry", 970_000L, 14),
    )
    val genres = listOf(
        RankedEntry("Dream pop", "", coverUris.getOrNull(0), null, 4_620_000L, 61),
        RankedEntry("Indie pop", "", coverUris.getOrNull(1), null, 3_240_000L, 43),
        RankedEntry("Indie folk", "", coverUris.getOrNull(3), null, 1_890_000L, 26),
        RankedEntry("Alternative", "", coverUris.getOrNull(2), null, 1_110_000L, 16),
    )
    val replaySummary = StatsReplaySummary(
        period = StatsReplayPeriod.ALL_TIME,
        label = "All time",
        totalMs = 14_782_000L,
        totalPlays = 128,
        songs = rankedSongs,
        artists = artists,
        albums = albums,
        genres = genres,
        hourOfDay = List(24) { hour ->
            when (hour) {
                7 -> 420_000L
                12 -> 680_000L
                18 -> 1_260_000L
                21 -> 2_040_000L
                else -> 0L
            }
        },
        busiestDay = "2026-08-14",
        busiestDayMs = 1_842_000L,
        distinctSongs = 42,
        distinctArtists = 18,
        distinctAlbums = 23,
        since = "2024-11",
    )

    val lyricLines = listOf(
        0L to "Streetlights bloom on the quiet road",
        8_000L to "Your laugh leaves gold in the rain",
        16_000L to "We keep the dawn in our pockets",
        24_000L to "Then let the blue sky call us home",
        32_000L to "No map can name this kind of light",
        40_000L to "We find the morning side by side",
    ).map { (lineStart, text) ->
        val words = text.split(' ').mapIndexed { index, word ->
            val wordStart = lineStart + index * 720L
            LyricWord(startMs = wordStart, endMs = wordStart + 720L, text = word)
        }
        LyricLine(
            timeMs = lineStart,
            text = text,
            words = words,
            sungUntilMs = lineStart + words.size * 720L,
        )
    }

    return CaptureSamples(
        songs = songs,
        homeShelves = homeShelves,
        libraryPage = libraryPage,
        replaySummary = replaySummary,
        lyrics = lyricLines,
    )
}
