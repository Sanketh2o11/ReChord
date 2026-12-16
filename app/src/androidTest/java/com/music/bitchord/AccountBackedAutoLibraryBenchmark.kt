package com.music.bitchord

import android.content.ComponentName
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaBrowser
import androidx.media3.session.SessionToken
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.music.bitchord.data.innertube.Innertube
import com.music.bitchord.playback.PlaybackService
import com.music.bitchord.playback.autoBrowseRowId
import com.music.bitchord.playback.autoShuffleId
import com.music.bitchord.playback.parseAutoBrowseRowId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Genuine signed-in YouTube Music account and live-network Android Auto benchmarks.
 *
 * Prerequisites:
 * - Signed-in tests (`recents`, `liked`): an active YouTube Music session (`Innertube.identity != null`)
 *   with non-empty Recents, >= 2 Liked songs, and live network connectivity.
 * - Live Quick Picks churn test: live network connectivity able to resolve YouTube Music `quick_picks`
 *   and stream playback.
 *
 * Run explicitly on a provisioned device/emulator with:
 *     adb shell am instrument -w -e class com.music.bitchord.AccountBackedAutoLibraryBenchmark \
 *         io.github.sanketh2o11.rechord.test/androidx.test.runner.AndroidJUnitRunner
 */
@OptIn(UnstableApi::class)
@RunWith(AndroidJUnit4::class)
class AccountBackedAutoLibraryBenchmark {

    private lateinit var mediaBrowser: MediaBrowser

    @Before
    fun setup() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val latch = CountDownLatch(1)
        var browserInstance: MediaBrowser? = null

        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val future = MediaBrowser.Builder(context, token).buildAsync()
            future.addListener(
                {
                    browserInstance = future.get()
                    latch.countDown()
                },
                { command -> command.run() },
            )
        }

        assertTrue("MediaBrowser connection timed out", latch.await(10, TimeUnit.SECONDS))
        mediaBrowser = browserInstance!!
    }

    @After
    fun tearDown() {
        if (::mediaBrowser.isInitialized) {
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                mediaBrowser.release()
            }
        }
    }

    private fun requireSignedInOrSkip() {
        if (!BenchmarkGate.isExplicitlyRequested("AccountBackedAutoLibraryBenchmark", "runAccountBenchmarks")) {
            Assume.assumeTrue(
                "Requires signed-in YouTube Music account (Innertube.identity != null) and network. " +
                    "Run directly with -e class com.music.bitchord.AccountBackedAutoLibraryBenchmark.",
                Innertube.identity != null,
            )
        }
    }

    private suspend fun playFromId(mediaId: String): List<String> {
        withContext(Dispatchers.Main) {
            mediaBrowser.setMediaItem(MediaItem.Builder().setMediaId(mediaId).build())
            mediaBrowser.prepare()
        }
        repeat(60) {
            val ids = withContext(Dispatchers.Main) {
                (0 until mediaBrowser.mediaItemCount).map { mediaBrowser.getMediaItemAt(it).mediaId }
            }
            if (ids.isNotEmpty() && ids.none { it == mediaId }) return ids
            Thread.sleep(250)
        }
        return emptyList()
    }

    @Test
    fun signedInEarlierRecentsRowStillPlaysItsSong() = runBlocking {
        requireSignedInOrSkip()
        val recents = withContext(Dispatchers.Main) {
            mediaBrowser.getChildren("recents", 0, 50, null).get(15, TimeUnit.SECONDS)
        }.value.orEmpty()
        val song = recents.firstNotNullOfOrNull { parseAutoBrowseRowId(it.mediaId)?.videoId }
        assertNotNull("Recents has no song rows to test with: ${recents.map { it.mediaId }}", song)
        val stale = autoBrowseRowId("from-an-earlier-run", 0, song!!, "recents")
        val queue = playFromId(stale)
        assertTrue("a stale row should play its song, queue was $queue", song in queue)
    }

    @Test
    fun signedInEarlierLikedShuffleRowStillShufflesItsList() = runBlocking {
        requireSignedInOrSkip()
        val liked = mutableSetOf<String>()
        for (page in 0 until 20) {
            val rows = withContext(Dispatchers.Main) {
                mediaBrowser.getChildren("liked", page, 50, null).get(15, TimeUnit.SECONDS)
            }.value.orEmpty().mapNotNull { parseAutoBrowseRowId(it.mediaId)?.videoId }
            if (!liked.addAll(rows)) break
        }
        assertTrue("Liked songs has too few songs to test with", liked.size >= 2)
        val before = withContext(Dispatchers.Main) {
            (0 until mediaBrowser.mediaItemCount).map { mediaBrowser.getMediaItemAt(it).mediaId }
        }
        val stale = autoShuffleId("from-an-earlier-run", "liked")
        val queue = playFromId(stale)
        assertTrue("a stale Shuffle row left the queue unchanged: $queue", queue != before)
        val playing = withContext(Dispatchers.Main) { mediaBrowser.currentMediaItem?.mediaId }
        assertTrue("a stale Shuffle row should start on a Liked song, played $playing from $queue", queue.size >= 2 && playing in liked)
        assertTrue("a Shuffle row plays with shuffle on", withContext(Dispatchers.Main) { mediaBrowser.shuffleModeEnabled })
    }

    @Test
    fun signedInRecentsSongsCarryTheirCoverInline() = runBlocking {
        requireSignedInOrSkip()
        val recents = withContext(Dispatchers.Main) {
            mediaBrowser.getChildren("recents", 0, 50, null).get(20, TimeUnit.SECONDS)
        }.value.orEmpty()
        val covers = recents.take(5).mapNotNull { it.mediaMetadata.artworkData }
        assertTrue("no song row carried its cover inline: ${recents.take(5).map { it.mediaId }}", covers.isNotEmpty())
        val bitmap = android.graphics.BitmapFactory.decodeByteArray(covers.first(), 0, covers.first().size)
        assertNotNull("an inline cover must decode", bitmap)
        assertTrue("an inline cover should be at least 320px square, was ${bitmap.width}x${bitmap.height}", bitmap.width >= 320 && bitmap.width == bitmap.height)
    }

    @Test
    fun liveQuickPicksSteadyPlaybackDoesNotResendTheQueue() {
        if (!BenchmarkGate.isExplicitlyRequested("AccountBackedAutoLibraryBenchmark", "runNetworkBenchmarks")) {
            Assume.assumeTrue(
                "Requires live YouTube Music network access for quick_picks stream resolution. " +
                    "Run directly with -e class com.music.bitchord.AccountBackedAutoLibraryBenchmark.",
                false,
            )
        }
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val main = Handler(Looper.getMainLooper())
        val connected = CountDownLatch(1)
        var legacyBrowser: android.media.browse.MediaBrowser? = null
        var legacyController: android.media.session.MediaController? = null

        try {
            main.post {
                legacyBrowser = android.media.browse.MediaBrowser(
                    context,
                    ComponentName(context, PlaybackService::class.java),
                    object : android.media.browse.MediaBrowser.ConnectionCallback() {
                        override fun onConnected() = connected.countDown()
                    },
                    null,
                ).also { it.connect() }
            }
            assertTrue("browser never connected", connected.await(15, TimeUnit.SECONDS))

            val queueChanges = AtomicInteger()
            val identicalResends = AtomicInteger()
            val playing = CountDownLatch(1)
            val callback = object : android.media.session.MediaController.Callback() {
                private var last: List<String> = emptyList()

                override fun onQueueChanged(queue: MutableList<MediaSession.QueueItem>?) {
                    val rows = queue.orEmpty().map { item ->
                        val d = item.description
                        "#${item.queueId} ${d.mediaId} | ${d.title} | ${d.subtitle} | ${d.iconUri}"
                    }
                    val changed = rows.indices.filter { it >= last.size || rows[it] != last[it] }
                    if (changed.isEmpty() && rows.isNotEmpty()) identicalResends.incrementAndGet()
                    last = rows
                    queueChanges.incrementAndGet()
                }

                override fun onMetadataChanged(metadata: MediaMetadata?) = Unit

                override fun onPlaybackStateChanged(state: PlaybackState?) {
                    if (state?.state == PlaybackState.STATE_PLAYING) playing.countDown()
                }
            }
            main.post {
                legacyController = android.media.session.MediaController(context, legacyBrowser!!.sessionToken).also {
                    it.registerCallback(callback, main)
                    it.transportControls.playFromMediaId("quick_picks", null)
                }
            }
            assertTrue("playback never started", playing.await(30, TimeUnit.SECONDS))

            Thread.sleep(5_000)
            queueChanges.set(0)
            Thread.sleep(30_000)

            assertTrue(
                "the queue was resent ${identicalResends.get()} times with every row unchanged; one is the playing track's duration",
                identicalResends.get() <= 1,
            )
            assertTrue(
                "the queue was resent ${queueChanges.get()} times with nothing changed; Android Auto redraws its list from the top each time",
                queueChanges.get() == 0,
            )
        } finally {
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                legacyController?.transportControls?.pause()
                legacyController?.transportControls?.stop()
                legacyBrowser?.disconnect()
            }
        }
    }
}
