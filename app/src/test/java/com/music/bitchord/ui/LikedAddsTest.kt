package com.music.bitchord.ui

import com.music.bitchord.data.model.DetailPage
import com.music.bitchord.data.model.LikeStatus
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.UiState
import com.music.bitchord.ui.screens.PlaylistAction
import com.music.bitchord.ui.screens.showEmptyAdd
import org.junit.Assert.assertEquals
import org.junit.Test

class LikedAddsTest {
    private val song = Song("new", "Title", "Artist", null)
    private val old = song.copy(videoId = "old")
    private val noTracks = "No tracks here"
    private val empty = DetailPage("LM", "", "", null, UiState.Error(noTracks))

    @Test fun confirmedLikeReplacesEmptyMessage() {
        var page = empty
        changeRating(true, LikeStatus.INDIFFERENT, LikeStatus.LIKE, {},
            request = { finish ->
                assertEquals(empty, page)
                finish(true)
            },
            result = { if (it == RatingResult.Changed) page = page.prependLiked(song, noTracks) },
        )
        assertEquals(UiState.Success(listOf(song)), page.songs)
    }

    @Test fun successfulRatingDoesNotReplaceLoadFailure() {
        val failed = empty.copy(songs = UiState.Error("No signal"))
        var page = failed
        var result: RatingResult? = null
        changeRating(true, LikeStatus.INDIFFERENT, LikeStatus.LIKE, {},
            request = { it(true) },
            result = {
                result = it
                if (it == RatingResult.Changed) page = page.prependLiked(song, noTracks)
            },
        )
        assertEquals(RatingResult.Changed, result)
        assertEquals(failed, page)
    }

    @Test fun onlyConfirmedEmptyPagesOfferTheEmptyAction() {
        for (action in listOf(PlaylistAction.Liked, PlaylistAction.AddSongs)) {
            assertEquals(true, action.showEmptyAdd(empty, noTracks))
            assertEquals(true, action.showEmptyAdd(empty.copy(songs = UiState.Success(emptyList())), noTracks))
            assertEquals(false, action.showEmptyAdd(empty.copy(songs = UiState.Error("No signal")), noTracks))
            assertEquals(false, action.showEmptyAdd(empty.copy(songs = UiState.Loading), noTracks))
            assertEquals(false, action.showEmptyAdd(empty.copy(songs = UiState.Success(listOf(old))), noTracks))
        }
        assertEquals(false, PlaylistAction.Disabled.showEmptyAdd(empty, noTracks))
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
            result = { if (it == RatingResult.Changed) page = page.prependLiked(song, noTracks) },
        )
        assertEquals(listOf(LikeStatus.LIKE, LikeStatus.INDIFFERENT), statuses)
        assertEquals(empty, page)
    }

    @Test fun olderSnapshotKeepsHeadAndLaterPagesAdvance() {
        val page = empty.copy(browseId = "VLLM", songs = UiState.Success(listOf(old)), continuation = "next")
            .prependLiked(song, noTracks).prependLiked(song, noTracks)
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
