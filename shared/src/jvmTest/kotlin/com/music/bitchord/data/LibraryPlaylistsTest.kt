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

    @Test fun retainsLikedAndSavedAcrossPages() = runBlocking {
        val cards = YtMusicRepository.libraryPlaylists(null, { first }) { token ->
            assertEquals("next", token)
            Json.parseToJsonElement(card("VLsaved2"))
        }
        assertEquals(listOf("VLLM", "VLsaved", "VLsaved2"), cards.getOrThrow().map { it.browseId })
    }

    @Test fun failedContinuationKeepsFirstPage() = runBlocking {
        var completed = emptyList<String?>()
        val cards = YtMusicRepository.libraryPlaylists({ rows -> completed = rows.map { it.browseId } }, { first }) {
            error("offline")
        }
        assertEquals(listOf("VLLM", "VLsaved"), completed)
        assertEquals(listOf("VLLM", "VLsaved"), cards.getOrThrow().map { it.browseId })
    }

    @Test fun cancellationPropagates() {
        assertFailsWith<CancellationException> {
            runBlocking { YtMusicRepository.libraryPlaylists(null, { first }) { throw CancellationException() } }
        }
    }
}
