package com.music.bitchord.playback.smart

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** A trimmed analysis reloaded from disk must give Automix the same mix as the one dropped. */
class TrimmedAnalysisMixTest {
    @get:Rule val folder = TemporaryFolder()

    private fun analysis(id: String) = TrackAnalysis(
        trackId = id,
        status = TrackAnalysis.STATUS_READY,
        duration = 240.0,
        bpm = 120.0,
        beatInterval = 0.5,
        beatConfidence = 0.9,
        downbeats = listOf(0.5),
        firstBeat = 0.5,
        key = "A minor",
        keyConfidence = 0.9,
        introEndTime = 16.0,
        outroStartTime = 216.0,
        energyCurve = List(240) { EnergySample(it.toDouble(), 0.5) },
        vocalWindows = listOf(CurveWindow(180.0, 10.0, FloatArray(600))),
        levelWindows = listOf(CurveWindow(180.0, 10.0, FloatArray(600) { 0.5f })),
    )

    private fun plan(out: TrackAnalysis, into: TrackAnalysis) = MixPlanner.plan(
        MixPlanInput(
            out = out, into = into, outId = out.trackId, inId = into.trackId,
            outDurationSec = out.duration, inDurationSec = into.duration,
            earliestOutSec = 0.0,
        ),
    )

    @Test fun reloadedAnalysesPlanTheSameMix() {
        val cache = MixResultCache<TrackAnalysis>(1)
        val store = AnalysisStore { folder.root }
        val songs = listOf(analysis("a"), analysis("b"))
        val before = plan(songs[0], songs[1])
        assertTrue(before.facts.haveAnalysis)
        for (song in songs) {
            cache[song.trackId] = song
            assertTrue(store.save(song.trackId, song))
            cache.markSaved(song.trackId, song)
        }
        cache.complete("other", analysis("other"))
        cache.trim(emptyList())
        assertNull(cache["a"])
        assertNull(cache["b"])

        val after = plan(checkNotNull(store.load("a")), checkNotNull(store.load("b")))

        assertEquals(before.style.id, after.style.id)
        assertEquals(before.mixOutSec, after.mixOutSec, 0.001)
        assertEquals(before.mixInSec, after.mixInSec, 0.001)
        assertEquals(before.durationSec, after.durationSec, 0.001)
        assertEquals(before.rate, after.rate, 0.001)
    }
}
