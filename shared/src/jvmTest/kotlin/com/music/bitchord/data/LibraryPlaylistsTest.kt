package com.music.bitchord.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class LibraryPlaylistsTest {
    private fun card(id: String) = """
        {"musicTwoRowItemRenderer":{"title":{"runs":[{"text":"$id"}]},
        "navigationEndpoint":{"browseEndpoint":{"browseId":"$id"}}}}
    """

    private val first = Json.parseToJsonElement("""
        [${card("VLLM")},${card("VLsaved")},
         {"continuationItemRenderer":{"continuationEndpoint":{"continuationCommand":{"token":"next"}}}}]
    """)

    @Test fun emptyFirstPageIsIncomplete() = runBlocking {
        val result = YtMusicRepository.libraryPlaylists(null, { Json.parseToJsonElement("{}") }) {
            error("Unexpected continuation")
        }.getOrThrow()
        assertEquals(YtMusicRepository.LibraryCards(emptyList(), complete = false), result)
    }

    @Test fun retainsLikedAndSavedAcrossPages() = runBlocking {
        val cards = YtMusicRepository.libraryPlaylists(null, { first }) { token ->
            assertEquals("next", token)
            Json.parseToJsonElement(card("VLsaved2"))
        }
        assertEquals(true, cards.getOrThrow().complete)
        assertEquals(listOf("VLLM", "VLsaved", "VLsaved2"), cards.getOrThrow().cards.map { it.browseId })
    }

    @Test fun failedContinuationKeepsFirstPage() = runBlocking {
        var completed = emptyList<String?>()
        val cards = YtMusicRepository.libraryPlaylists({ rows -> completed = rows.map { it.browseId } }, { first }) {
            error("offline")
        }
        assertEquals(false, cards.getOrThrow().complete)
        assertEquals(listOf("VLLM", "VLsaved"), completed)
        assertEquals(listOf("VLLM", "VLsaved"), cards.getOrThrow().cards.map { it.browseId })
    }

    @Test fun unknownContinuationIsPartial() = runBlocking {
        val cards = YtMusicRepository.libraryPlaylists(null, { first }) { Json.parseToJsonElement("{}") }
        assertEquals(false, cards.getOrThrow().complete)
    }

    @Test fun pageLimitCountsAsComplete() = runBlocking {
        var pages = 1
        val cards = YtMusicRepository.libraryPlaylists(null, { first }) { pages++; first }
        assertEquals(YtMusicRepository.MAX_PAGES, pages)
        assertEquals(true, cards.getOrThrow().complete)
    }

    @Test fun cancellationPropagates() {
        assertFailsWith<CancellationException> {
            runBlocking { YtMusicRepository.libraryPlaylists(null, { first }) { throw CancellationException() } }
        }
    }
}
