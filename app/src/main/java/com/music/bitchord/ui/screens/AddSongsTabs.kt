package com.music.bitchord.ui.screens

import androidx.compose.runtime.mutableStateMapOf
import com.music.bitchord.R
import com.music.bitchord.data.PlaylistSuggestions
import com.music.bitchord.data.YtMusicRepository
import com.music.bitchord.data.model.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

internal enum class AddTab(val label: Int, val emptyMessage: Int) {
    Suggested(R.string.suggested, R.string.no_suggestions),
    Recent(R.string.recently_played, R.string.history_empty),
    Liked(R.string.liked_tab, R.string.auto_empty_liked_title),
}

/** Liked Music has no "Liked" tab: everything in it is there already. */
internal fun addTabs(likedPage: Boolean): List<AddTab> =
    if (likedPage) listOf(AddTab.Suggested, AddTab.Recent) else AddTab.entries

internal data class SongBatch(val songs: List<Song>, val next: String? = null)

/** What a tab has so far. After a failure [next] is the page still to be asked for. */
internal data class TabSongs(val songs: List<Song>, val next: String? = null, val failed: Boolean = false)

/** Each tab's songs, loaded when first shown and kept for as long as [scope] lives. */
internal class AddTabs(
    private val scope: CoroutineScope,
    private val load: suspend (AddTab, token: String?) -> Result<SongBatch>,
) {
    private val loaded = mutableStateMapOf<AddTab, TabSongs>()
    private val running = HashSet<AddTab>()

    /** Null while the first load is out. */
    operator fun get(tab: AddTab): TabSongs? = loaded[tab]

    fun show(tab: AddTab) {
        if (loaded[tab] == null) fetch(tab, null)
    }

    fun more(tab: AddTab) {
        val current = loaded[tab] ?: return
        if (!current.failed) current.next?.let { fetch(tab, it) }
    }

    fun retry(tab: AddTab) {
        val current = loaded[tab]?.takeIf { it.failed } ?: return
        if (current.next == null) loaded.remove(tab) else loaded[tab] = current.copy(failed = false)
        fetch(tab, current.next)
    }

    private fun fetch(tab: AddTab, token: String?) {
        if (!running.add(tab)) return
        scope.launch {
            try {
                val result = load(tab, token)
                ensureActive()
                val before = loaded[tab]?.songs.orEmpty()
                loaded[tab] = result.fold(
                    onSuccess = { TabSongs((before + it.songs).distinctBy(Song::videoId), it.next) },
                    onFailure = { TabSongs(before, token, failed = true) },
                )
            } finally {
                running.remove(tab)
            }
        }
    }
}

/**
 * The ids the tabs leave out: the playlist as it was on opening, plus rows that
 * arrive later from a page still loading. A song added from this screen is not
 * one of those, so it stays where it was tapped.
 */
internal fun heldSongs(previous: Set<String>?, existing: List<Song>, addedHere: Set<String>): Set<String> {
    val ids = existing.mapTo(HashSet()) { it.videoId }
    return if (previous == null) ids else previous + (ids - addedHere)
}

internal fun offeredSongs(songs: List<Song>, held: Set<String>): List<Song> =
    songs.filterNot { it.videoId in held }.distinctBy { it.videoId }

internal fun songsOnly(songs: List<Song>): List<Song> = songs.filterNot { it.isVideo || it.isPodcast }

internal suspend fun suggestSongs(playlist: List<Song>, liked: Set<String>): Result<List<Song>> =
    PlaylistSuggestions.forAdd(
        playlist,
        liked,
        radio = { YtMusicRepository.radio(it) },
        history = { YtMusicRepository.recentHistory() },
    )

internal suspend fun recentSongs(): Result<List<Song>> = YtMusicRepository.recentHistory().map(::songsOnly)

/** Liked Music a page at a time, as the list is scrolled. */
internal suspend fun likedBatch(token: String?): Result<SongBatch> {
    val page = if (token == null) {
        YtMusicRepository.browseSongs(YtMusicRepository.LIKED_MUSIC)
    } else {
        YtMusicRepository.moreSongs(token)
    }
    return page.map { SongBatch(it.songs, it.continuation) }
}
