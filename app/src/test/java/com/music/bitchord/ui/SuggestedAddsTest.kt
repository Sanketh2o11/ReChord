package com.music.bitchord.ui

import com.music.bitchord.ui.screens.AddRow
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class SuggestedAddsTest {
    private val adds = SuggestedAdds()
    private val key = "playlist" to "song"

    @Test fun doubleTapWhileWaitingSendsAndMovesOnce() = runTest {
        val gate = CompletableDeferred<Unit>()
        var requests = 0
        val moves = mutableListOf<String?>()
        repeat(2) {
            adds.start(this, key, send = {
                requests++
                gate.await()
                Result.success("entry")
            }, move = { moves.add(it) }, fail = { error("unexpected failure") })
        }
        assertEquals(AddRow.Adding, adds.state(key))
        gate.complete(Unit)
        testScheduler.advanceUntilIdle()
        assertEquals(1, requests)
        assertEquals(listOf("entry"), moves)
    }

    @Test fun failureRestoresPlusAndReportsOnce() = runTest {
        var failures = 0
        adds.start(this, key, send = { Result.failure(IllegalStateException()) },
            move = { error("moved on failure") }, fail = { failures++ })
        testScheduler.advanceUntilIdle()
        assertEquals(AddRow.Ready, adds.state(key))
        assertEquals(1, failures)
    }

    @Test fun independentSongsCanOverlap() = runTest {
        val gate = CompletableDeferred<Unit>()
        val moved = mutableListOf<String>()
        for (id in listOf("slow", "fast")) {
            adds.start(this, "playlist" to id, send = {
                if (id == "slow") gate.await()
                Result.success(null)
            }, move = { moved.add(id) }, fail = { error("failed") })
        }
        testScheduler.advanceUntilIdle()
        assertEquals(listOf("fast"), moved)
        gate.complete(Unit)
        testScheduler.advanceUntilIdle()
        assertEquals(listOf("fast", "slow"), moved)
    }

    @Test fun localWriteShowsCheckBeforeMoveWithoutNetwork() = runTest {
        var writes = 0
        var moves = 0
        adds.start(this, key, local = { writes++ }, send = { error("network") },
            move = { moves++ }, fail = { error("failed") })
        testScheduler.runCurrent()
        assertEquals(AddRow.Added, adds.state(key))
        assertEquals(0, moves)
        testScheduler.advanceUntilIdle()
        assertEquals(1, writes)
        assertEquals(1, moves)
    }
}
