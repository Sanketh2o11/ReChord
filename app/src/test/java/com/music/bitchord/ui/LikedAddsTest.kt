package com.music.bitchord.ui

import com.music.bitchord.data.model.DetailPage
import com.music.bitchord.data.model.LikeStatus
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.UiState
import org.junit.Assert.assertEquals
import org.junit.Test

class LikedAddsTest {
    private val song = Song("new", "Title", "Artist", null)
    private val old = song.copy(videoId = "old")
    private val empty = DetailPage("LM", "", "", null, UiState.Error("empty"))

    @Test fun confirmedLikeReplacesEmptyMessage() {
        var page = empty
        changeRating(true, LikeStatus.INDIFFERENT, LikeStatus.LIKE, {},
            request = { finish ->
                assertEquals(empty, page)
                finish(true)
            },
            result = { if (it == RatingResult.Changed) page = page.prependLiked(song) },
        )
        assertEquals(UiState.Success(listOf(song)), page.songs)
    }

    @Test fun alreadyLikedAndSignedOutNeverSend() {
        for (signedIn in listOf(true, false)) {
            var result: RatingResult? = null
            changeRating(signedIn, LikeStatus.LIKE, LikeStatus.LIKE,
                { error("Unexpected change") }, { error("Unexpected request") }, { result = it })
            assertEquals(if (signedIn) RatingResult.Unchanged else RatingResult.Failed, result)
        }
    }

    @Test fun rejectedLikeRollsBackWithoutInsertion() {
        var page = empty
        val statuses = mutableListOf<LikeStatus>()
        changeRating(true, LikeStatus.INDIFFERENT, LikeStatus.LIKE, { statuses.add(it) },
            request = { it(false) },
            result = { if (it == RatingResult.Changed) page = page.prependLiked(song) },
        )
        assertEquals(listOf(LikeStatus.LIKE, LikeStatus.INDIFFERENT), statuses)
        assertEquals(empty, page)
    }

    @Test fun olderSnapshotKeepsHeadAndLaterPagesAdvance() {
        val page = empty.copy(browseId = "VLLM", songs = UiState.Success(listOf(old)), continuation = "next")
            .prependLiked(song).prependLiked(song)
        val rows = listOf(song, old)
        assertEquals(UiState.Success(rows), page.songs)
        assertEquals("next", page.continuation)
        assertEquals(true, snapshotCaughtUp("VLLM", rows, listOf(old)))
        assertEquals(false, snapshotCaughtUp("LM", rows, listOf(song)))
        val copy = song.copy(setVideoId = "entry")
        val later = old.copy(videoId = "later")
        assertEquals(listOf(later), newPageSongs("LM", rows, listOf(copy, later)))
        assertEquals(listOf(copy, later), newPageSongs("VLPL1", rows, listOf(copy, later)))
    }
}
