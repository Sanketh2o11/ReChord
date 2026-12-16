package com.music.bitchord

import android.content.ComponentName
import android.media.MediaMetadata
import android.media.browse.MediaBrowser
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.music.bitchord.playback.PlaybackService
import com.music.bitchord.playback.QueueShuffle
import org.junit.After
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/**
 * Android Auto's queue list is fed by the platform session's queue, and a resent queue
 * redraws that list from the top. A driver reported the queue jumping back to the top
 * after scrolling, during ordinary playback, so this connects the way the car does
 * (the framework's legacy browser and controller), plays a queue, and counts what the
 * car would be sent while nobody touches anything.
 */
@RunWith(AndroidJUnit4::class)
class AutoQueueChurnTest {

    private var browser: MediaBrowser? = null
    private var controller: MediaController? = null
    private var activeCallback: MediaController.Callback? = null
    private var fixtureScope: OfflineEmulatorFixtures.DownloadedFixtureScope? = null
    private val main = Handler(Looper.getMainLooper())

    @After
    fun tearDown() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            activeCallback?.let { controller?.unregisterCallback(it) }
            activeCallback = null
            controller?.transportControls?.pause()
            controller?.transportControls?.stop()
            browser?.disconnect()
        }
        QueueShuffle.disableForNextQueue()
        fixtureScope?.close()
        fixtureScope = null
    }

    @Test
    fun steadyPlaybackDoesNotResendTheQueue() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        QueueShuffle.disableForNextQueue()
        // Seed 60s local WAV downloads so playback stays steady across the 5s settle + 30s watch
        // window without requiring live YouTube home/stream resolution on a clean emulator.
        fixtureScope = OfflineEmulatorFixtures.installDownloadedTracks(
            context = context,
            count = 3,
            durationSeconds = 60,
        )
        val connected = CountDownLatch(1)
        main.post {
            browser = MediaBrowser(
                context,
                ComponentName(context, PlaybackService::class.java),
                object : MediaBrowser.ConnectionCallback() {
                    override fun onConnected() = connected.countDown()
                },
                null,
            ).also { it.connect() }
        }
        assertTrue("browser never connected", connected.await(15, TimeUnit.SECONDS))

        // Clear any playback state left by an earlier instrumentation test in the same process.
        val stopped = CountDownLatch(1)
        var resetCallback: MediaController.Callback? = null
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            controller = MediaController(context, browser!!.sessionToken)
            val priorState = controller!!.playbackState?.state
            if (priorState == null || priorState == PlaybackState.STATE_NONE || priorState == PlaybackState.STATE_STOPPED) {
                stopped.countDown()
            } else {
                resetCallback = object : MediaController.Callback() {
                    override fun onPlaybackStateChanged(state: PlaybackState?) {
                        val s = state?.state
                        if (s == null || s == PlaybackState.STATE_NONE || s == PlaybackState.STATE_STOPPED) {
                            stopped.countDown()
                        }
                    }
                }.also {
                    controller!!.registerCallback(it, main)
                    controller!!.transportControls.stop()
                }
            }
        }
        stopped.await(5, TimeUnit.SECONDS)
        resetCallback?.let { cb ->
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                controller?.unregisterCallback(cb)
            }
        }

        // The "downloads" folder itself is browsable-only (isPlayable = false); browse it like
        // Android Auto does to obtain an actual playable offline song row (auto-browse:...).
        val browsedSongId = AtomicReference<String?>(null)
        val browsed = CountDownLatch(1)
        val subscriptionCallback = object : MediaBrowser.SubscriptionCallback() {
            override fun onChildrenLoaded(
                parentId: String,
                children: MutableList<MediaBrowser.MediaItem>,
            ) {
                val songId = children.firstOrNull { item ->
                    item.isPlayable && item.mediaId?.startsWith("auto-browse:") == true
                }?.mediaId
                if (songId != null && browsedSongId.compareAndSet(null, songId)) {
                    browsed.countDown()
                }
            }

            override fun onError(parentId: String) {
                browsed.countDown()
            }
        }
        main.post {
            browser!!.subscribe("downloads", subscriptionCallback)
        }
        assertTrue("downloads never loaded browsed children", browsed.await(15, TimeUnit.SECONDS))
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            browser?.unsubscribe("downloads", subscriptionCallback)
        }
        val targetMediaId = browsedSongId.get()
        assertNotNull("downloads returned no playable browsed song", targetMediaId)

        val queueChanges = AtomicInteger()
        // A resend whose rows match the last one: nothing for the car to show, but it still
        // redraws the list from the top. Counted from the start, not only once playback settles.
        val identicalResends = AtomicInteger()
        val metadataChanges = AtomicInteger()
        val playing = CountDownLatch(1)
        val callback = object : MediaController.Callback() {
            private var last: List<String> = emptyList()

            override fun onQueueChanged(queue: MutableList<MediaSession.QueueItem>?) {
                // What the car's list draws for each row, so a resend says which rows moved.
                val rows = queue.orEmpty().map { item ->
                    val d = item.description
                    "#${item.queueId} ${d.mediaId} | ${d.title} | ${d.subtitle} | ${d.iconUri}"
                }
                val changed = rows.indices.filter { it >= last.size || rows[it] != last[it] }
                Log.i(TAG, "queue resent: ${rows.size} items, ${changed.size} rows differ")
                if (changed.isEmpty() && rows.isNotEmpty()) identicalResends.incrementAndGet()
                changed.take(4).forEach { Log.i(TAG, "  now  ${rows[it]}"); if (it < last.size) Log.i(TAG, "  was  ${last[it]}") }
                last = rows
                queueChanges.incrementAndGet()
            }

            override fun onMetadataChanged(metadata: MediaMetadata?) {
                val fields = metadata?.keySet()?.sorted()?.joinToString { key ->
                    "$key=${metadata.getText(key) ?: metadata.getLong(key)}"
                }
                Log.i(TAG, "metadata: $fields")
                metadataChanges.incrementAndGet()
            }

            override fun onPlaybackStateChanged(state: PlaybackState?) {
                Log.i(TAG, "playback state=${state?.state} position=${state?.position} error=${state?.errorMessage}")
                if (state?.state == PlaybackState.STATE_PLAYING) playing.countDown()
            }
        }
        main.post {
            activeCallback = callback
            controller!!.registerCallback(callback, main)
            // What a car row tap sends: a browsed offline song from Downloads, building its queue.
            controller!!.transportControls.playFromMediaId(targetMediaId!!, null)
        }
        assertTrue("playback never started", playing.await(30, TimeUnit.SECONDS))

        // Let the queue settle (the first resend after starting is expected), then watch.
        Thread.sleep(5_000)
        val expected = checkNotNull(fixtureScope).videoIds
        val actual = controller?.queue.orEmpty().map { it.description.mediaId }
        assertTrue("expected only $expected after replacement, got $actual",
            actual.size == expected.size && actual.toSet() == expected.toSet())
        queueChanges.set(0)
        metadataChanges.set(0)
        Thread.sleep(30_000)

        Log.i(TAG, "in 30 s of steady playback: ${queueChanges.get()} queue resends, ${metadataChanges.get()} metadata updates; ${identicalResends.get()} identical resends in all")
        // One is the playing track's duration arriving, which the seek bar needs; no other track
        // started, so anything more is a track loading ahead or settling.
        assertTrue(
            "the queue was resent ${identicalResends.get()} times with every row unchanged; one is the playing track's duration",
            identicalResends.get() <= 1,
        )
        assertTrue(
            "the queue was resent ${queueChanges.get()} times with nothing changed; Android Auto redraws its list from the top each time",
            queueChanges.get() == 0,
        )
    }

    private companion object {
        const val TAG = "AutoQueueChurn"
    }
}
