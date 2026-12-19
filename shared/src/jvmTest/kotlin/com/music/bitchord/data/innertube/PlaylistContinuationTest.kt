package com.music.bitchord.data.innertube

import com.music.bitchord.data.YtMusicRepository
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull

/**
 * A playlist's second page as YouTube Music sends it now: rows appended by an
 * `onResponseReceivedActions` action rather than under `continuationContents`.
 * Shape trimmed from a live response for a 200-song playlist (#947).
 */
class PlaylistContinuationTest {

    private fun row(videoId: String, setVideoId: String) = """
        { "musicResponsiveListItemRenderer": {
          "playlistItemData": { "videoId": "$videoId", "playlistSetVideoId": "$setVideoId" },
          "flexColumns": [
            { "musicResponsiveListItemFlexColumnRenderer": { "text": { "runs": [ { "text": "Song $videoId" } ] } } },
            { "musicResponsiveListItemFlexColumnRenderer": { "text": { "runs": [ { "text": "Artist" } ] } } }
          ]
        } }"""

    private val appendedPage = Json.parseToJsonElement(
        """
        { "onResponseReceivedActions": [ { "appendContinuationItemsAction": { "continuationItems": [
          ${row("aaaaaaaaaaa", "SET1")},
          ${row("bbbbbbbbbbb", "SET2")},
          { "continuationItemRenderer": { "continuationEndpoint": { "continuationCommand": { "token": "PAGE3" } } } }
        ] } } ] }
        """,
    )

    @Test
    fun `an appended continuation page reads as the playlist's next rows`() {
        val page = assertNotNull(InnertubeParser.parsePlaylistShelf(appendedPage))
        assertEquals(listOf("SET1", "SET2"), page.songs.map { it.setVideoId })
        assertEquals("PAGE3", page.continuation)
    }

    private fun firstPage(items: String) = Json.parseToJsonElement(
        """{"contents":{"twoColumnBrowseResultsRenderer":{"secondaryContents":{
            "musicPlaylistShelfRenderer":{"contents":[$items]}
        }}}}""",
    )

    @Test
    fun `unknown pages cannot return empty or partial edit lists`() {
        val unknown = Json.parseToJsonElement("{}")
        assertFailsWith<IllegalStateException> {
            runBlocking { YtMusicRepository.readPlaylistEntries(unknown) { throw AssertionError("unexpected request") } }
        }
        val first = firstPage(
            """${row("aaaaaaaaaaa", "SET1")},
                {"continuationItemRenderer":{"continuationEndpoint":{"continuationCommand":{"token":"NEXT"}}}}""",
        )
        var requested = false
        assertFailsWith<IllegalStateException> {
            runBlocking {
                YtMusicRepository.readPlaylistEntries(first) { token ->
                    assertEquals("NEXT", token)
                    requested = true
                    unknown
                }
            }
        }
        assertEquals(true, requested)
    }

    @Test
    fun `an explicit empty playlist is editable`() = runBlocking {
        val entries = YtMusicRepository.readPlaylistEntries(firstPage("")) { error("unexpected request") }
        assertEquals(0, entries.size)
    }

    @Test
    fun `edits retain repeated videos by entry id while browsing collapses them`() = runBlocking {
        val first = firstPage(listOf("SET1", "SET2", "SET1").joinToString { row("aaaaaaaaaaa", it) })
        val entries = YtMusicRepository.readPlaylistEntries(first) { error("unexpected request") }
        assertEquals(listOf("SET1", "SET2"), entries.map { it.setVideoId })
        assertEquals(1, assertNotNull(InnertubeParser.parsePlaylistShelf(first)).songs.size)
    }
}
