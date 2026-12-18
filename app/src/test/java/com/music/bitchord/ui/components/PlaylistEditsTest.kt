package com.music.bitchord.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlaylistEditsTest {
    @Test fun changingPlaylistsLeavesTheHeartAlone() {
        val edits = PlaylistEdits().toggle("new", false).toggle("existing", true)
        assertEquals(mapOf("new" to true, "existing" to false), edits.changes)
        assertNull(edits.like)
    }

    @Test fun undoingBothChangesLeavesNothingToWrite() {
        val edits = PlaylistEdits().toggleLike(true).toggle("a", false)
        assertEquals(PlaylistEdits(), edits.toggle("a", false).toggleLike(true))
    }

    @Test fun uncheckingLikedMusicKeepsOtherSelections() {
        val edits = PlaylistEdits().toggle("a", false).toggleLike(true)
        assertEquals(false, edits.like)
        assertEquals(mapOf("a" to true), edits.changes)
    }
}
