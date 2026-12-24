package com.music.bitchord.playback

import android.net.Uri
import android.os.SystemClock
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.music.bitchord.data.sources.SourceStream
import com.music.bitchord.data.sources.TrackMatcher
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Read-ahead must not pull a DASH or HLS manifest into the cache as if it were
 * audio. The progressive case is the control: without it, "nothing was opened"
 * would also pass when read-ahead never ran at all.
 */
@RunWith(AndroidJUnit4::class)
class ManifestReadAheadTest {
    private val opened = CopyOnWriteArrayList<String>()

    private val recording = DataSource.Factory {
        object : DataSource {
            override fun addTransferListener(transferListener: TransferListener) = Unit
            override fun open(dataSpec: DataSpec): Long {
                opened += dataSpec.uri.toString()
                throw IOException("recorded")
            }
            override fun read(buffer: ByteArray, offset: Int, length: Int): Int = -1
            override fun getUri(): Uri? = null
            override fun close() = Unit
        }
    }

    private fun readAhead(extension: String): String {
        val id = "qa" + UUID.randomUUID().toString().take(9)
        StreamChoice.remember(id, SourceStream("https://example.invalid/$id.$extension"), substituted = true)
        AudioCache.prefetchDirect(AudioCache.Upcoming(id, TrackMatcher.Target(title = "qa")))
        return id
    }

    private fun openedFor(id: String, withinMs: Long): Boolean {
        val end = SystemClock.uptimeMillis() + withinMs
        while (SystemClock.uptimeMillis() < end) {
            if (opened.any { id in it }) return true
            SystemClock.sleep(50)
        }
        return false
    }

    @Test fun manifestsAreNotReadAsAudio() {
        AudioCache.setUpstream(recording)
        try {
            assertTrue("control never opened", openedFor(readAhead("flac"), 10_000))
            for (extension in listOf("mpd", "m3u8")) {
                val id = readAhead(extension)
                assertTrue("$extension manifest was read ahead", !openedFor(id, 3_000))
            }
            assertTrue("control stopped opening", openedFor(readAhead("flac"), 10_000))
        } finally {
            AudioCache.cancelDirect()
        }
    }
}
