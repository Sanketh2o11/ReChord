package com.music.bitchord.playback.smart

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class MixResultCacheTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun recentTracksSurviveAndTheLimitHolds() {
        val cache = MixResultCache<Any>()
        repeat(24) { cache.complete("$it", Any()) }
        cache.trim(listOf("0"))
        cache.complete("24", Any())
        cache.trim(emptyList())
        assertNull(cache["1"])
        assertEquals(24, (0..24).count { cache.containsKey("$it") })
    }

    @Test fun activeDecksAndBusyTracksKeepTheirIdentity() {
        val cache = MixResultCache<Any>(1)
        val active = listOf("current", "next", "outgoing", "incoming")
        val protectedTracks = (active + listOf("running", "provisional")).associateWith { Any() }
        protectedTracks.forEach { (id, value) -> cache.complete(id, value) }
        cache.complete("other", Any())
        cache.trim(active) { it == "running" || it == "provisional" }
        protectedTracks.forEach { (id, value) -> assertSame(value, cache[id]) }
        assertNull(cache["other"])
        cache.trim(emptyList())
        assertEquals(1, protectedTracks.keys.count(cache::containsKey))
    }

    @Test fun onlySavedResultsCanBeDroppedAndRestored() {
        val cache = MixResultCache<TrackAnalysis>(1)
        val store = AnalysisStore { folder.root }
        val broken = AnalysisStore { folder.newFile() }
        val song = TrackAnalysis(trackId = "saved", status = TrackAnalysis.STATUS_READY, bpm = 120.0)
        val failed = TrackAnalysis(trackId = "failed")
        assertFalse(store.save("failed", failed))
        assertFalse(broken.save("unsaved", song))
        cache["failed"] = failed
        cache["unsaved"] = song
        assertTrue(cache.begin("saved"))
        cache["saved"] = song
        assertTrue(store.save("saved", song))
        cache.markSaved("saved", song)
        cache.complete("another", song)
        cache.trim(emptyList())
        assertSame(song, cache["unsaved"])
        assertSame(failed, cache["failed"])
        assertNull(cache["saved"])
        assertTrue(cache.begin("saved"))
        cache.complete("saved", checkNotNull(store.load("saved")))
        assertTrue(checkNotNull(cache["saved"]).isUsable)
        assertFalse(cache.begin("saved"))
    }

    @Test fun pendingLookupFinishesAndEvictionAllowsAnotherLookup() {
        val cache = MixResultCache<Any>(1)
        assertTrue(cache.begin("pending"))
        cache.complete("old", Any())
        cache.trim(emptyList())
        assertFalse(cache.begin("pending"))
        val answer = Any()
        cache.complete("pending", answer)
        cache.trim(listOf("pending"))
        assertSame(answer, cache["pending"])
        cache.complete("new", Any())
        cache.trim(emptyList())
        assertTrue(cache.begin("pending"))
    }

    @Test fun releaseClearsAndRejectsLateWrites() {
        val cache = MixResultCache<Any>()
        cache.complete("stored", Any())
        cache["head"] = Any()
        cache.release()
        cache["head"] = Any()
        cache.complete("stored", Any())
        assertNull(cache["stored"])
        assertNull(cache["head"])
        assertFalse(cache.begin("stored"))
    }
}
