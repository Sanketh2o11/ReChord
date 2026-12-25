package com.music.bitchord.ui.screens

import androidx.compose.runtime.mutableStateMapOf
import com.music.bitchord.R
import com.music.bitchord.data.PlaylistSuggestions
import com.music.bitchord.data.YtMusicRepository
import com.music.bitchord.data.model.ArtistPage
import com.music.bitchord.data.model.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

internal sealed class AddTab(val label: Int, val emptyMessage: Int, val labelArg: String? = null) {
    data object Suggested : AddTab(R.string.suggested, R.string.no_suggestions)
    data object Recent : AddTab(R.string.recently_played, R.string.history_empty)
    data object Liked : AddTab(R.string.liked_tab, R.string.auto_empty_liked_title)

    // The tabs a song added from search brings. Each carries that song's id, so
    // a late answer for an earlier song can't fill a later song's tab.
    data class Similar(val videoId: String, val title: String) :
        AddTab(R.string.shelf_similar_to, R.string.no_results, title)

    data class Album(val videoId: String, val albumId: String, val name: String) :
        AddTab(R.string.more_from, R.string.no_results, name)

    data class Artist(val videoId: String, val artistId: String, val name: String) :
        AddTab(R.string.more_from, R.string.no_results, name)
}

private val usualTabs get() = listOf(AddTab.Suggested, AddTab.Recent, AddTab.Liked)

/** Liked Music has no "Liked" tab: everything in it is there already. */
internal fun addTabs(likedPage: Boolean, newTabs: List<AddTab> = emptyList()): List<AddTab> =
    newTabs + if (likedPage) usualTabs - AddTab.Liked else usualTabs

/** What adding [song] from search offers next, going by what its row already says. */
internal fun afterAddTabs(song: Song): List<AddTab> = buildList {
    add(AddTab.Similar(song.videoId, song.title))
    val albumId = song.albumId
    val albumName = song.albumName
    // An album named after its only song is a single: nothing more to offer.
    if (!albumId.isNullOrBlank() && !albumName.isNullOrBlank() &&
        !albumName.trim().equals(song.title.trim(), ignoreCase = true)
    ) {
        add(AddTab.Album(song.videoId, albumId, albumName))
    }
    tabArtist(song)?.let { (name, id) -> add(AddTab.Artist(song.videoId, id, name)) }
}

private val SEVERAL_NAMES =
    Regex("""[,&;/|•·]|\s(and|x|with|feat\.?|ft\.?)\s""", RegexOption.IGNORE_CASE)

/** A name and the artist page it belongs to, never one singer's name on another's page. */
private fun tabArtist(song: Song): Pair<String, String>? {
    if (song.artists.isNotEmpty()) {
        val credit = song.artists.firstOrNull { !it.browseId.isNullOrBlank() } ?: return null
        return credit.name to credit.browseId!!
    }
    val id = song.artistId?.takeIf { it.isNotBlank() } ?: return null
    val name = song.artist.takeIf { it.isNotBlank() && !SEVERAL_NAMES.containsMatchIn(it) } ?: return null
    return name to id
}

internal data class SongBatch(val songs: List<Song>, val next: String? = null)

/** What a tab has so far. After a failure [next] is the page still to be asked for. */
internal data class TabSongs(val songs: List<Song>, val next: String? = null, val failed: Boolean = false)

/** Each tab's songs, loaded when first shown and kept for as long as [scope] lives. */
internal class AddTabs(
    private val scope: CoroutineScope,
    private val load: suspend (AddTab, token: String?) -> Result<SongBatch>,
) {
    private val loaded = mutableStateMapOf<AddTab, TabSongs>()
    private val running = HashMap<AddTab, Job>()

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

    /** Forgets [tabs] and cancels whatever they are still loading. */
    fun drop(tabs: Collection<AddTab>) {
        tabs.forEach {
            running.remove(it)?.cancel()
            loaded.remove(it)
        }
    }

    private fun fetch(tab: AddTab, token: String?) {
        if (tab in running) return
        val job = scope.launch(start = CoroutineStart.LAZY) {
            try {
                val result = load(tab, token)
                ensureActive()
                val before = loaded[tab]?.songs.orEmpty()
                loaded[tab] = result.fold(
                    onSuccess = { TabSongs((before + it.songs).distinctBy(Song::videoId), it.next) },
                    onFailure = { TabSongs(before, token, failed = true) },
                )
            } finally {
                // Not if this load was dropped and another has its place.
                if (running[tab] === coroutineContext[Job]) running.remove(tab)
            }
        }
        running[tab] = job
        job.start()
    }
}

/** An album whose whole list turned out to be the song just added. */
internal fun albumHasNoOtherSong(loaded: TabSongs?, videoId: String): Boolean =
    loaded != null && !loaded.failed && loaded.next == null &&
        (loaded.songs.size <= 1 || loaded.songs.all { it.videoId == videoId })

/** Marks a token that is the artist's full song list rather than a next page. */
private const val FULL_LIST = "browse:"

/** A page of one of the tabs a song added from search brings. */
internal suspend fun afterAddBatch(
    tab: AddTab,
    token: String?,
    radio: suspend (String) -> Result<List<Song>> = { YtMusicRepository.radio(it) },
    browse: suspend (String) -> Result<YtMusicRepository.SongPage> = YtMusicRepository::browseSongs,
    moreSongs: suspend (String) -> Result<YtMusicRepository.SongPage> = YtMusicRepository::moreSongs,
    landing: suspend (String) -> Result<ArtistPage> = YtMusicRepository::artistLanding,
): Result<SongBatch> {
    fun Result<YtMusicRepository.SongPage>.batch() = map { SongBatch(it.songs, it.continuation) }
    return when {
        tab is AddTab.Similar -> radio(tab.videoId).map { SongBatch(songsOnly(it)) }
        token?.startsWith(FULL_LIST) == true -> browse(token.removePrefix(FULL_LIST)).batch()
        token != null -> moreSongs(token).batch()
        tab is AddTab.Album -> browse(tab.albumId).batch()
        tab is AddTab.Artist -> landing(tab.artistId).map { page ->
            SongBatch(page.songs, page.moreSongsBrowseId?.let { FULL_LIST + it })
        }
        else -> error("$tab is not loaded from the added song")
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
