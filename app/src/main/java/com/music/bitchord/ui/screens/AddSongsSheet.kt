package com.music.bitchord.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.music.bitchord.R
import com.music.bitchord.data.YtMusicRepository
import com.music.bitchord.data.model.BrowseType
import com.music.bitchord.data.model.ROW_ART_PX
import com.music.bitchord.data.model.artworkAt
import com.music.bitchord.ui.components.thumbnailBorder
import com.music.bitchord.data.model.SearchFilter
import com.music.bitchord.data.model.SearchResult
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.LikeStatus
import com.music.bitchord.data.model.LibraryState
import com.music.bitchord.ui.isLikedPage
import com.music.bitchord.ui.editableRows
import com.music.bitchord.data.model.DetailPage
import com.music.bitchord.ui.icons.BitChordIcons
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive

enum class PlaylistAction {
    Local, Disabled, Liked, Library, AddSongs;

    val opensSheet get() = this == Liked || this == AddSongs

    internal fun dispatchAdd(like: () -> Unit, edit: () -> Unit) {
        when (this) {
            Liked -> like()
            AddSongs -> edit()
            else -> error("No add action for $this")
        }
    }
}

internal fun playlistAction(
    id: String,
    type: BrowseType,
    signedIn: Boolean,
    owned: Boolean?,
    listed: Boolean,
    library: LibraryState?,
): PlaylistAction = when {
    id.startsWith("local:") -> PlaylistAction.Local
    !signedIn -> PlaylistAction.Disabled
    isLikedPage(id) -> PlaylistAction.Liked
    library != null -> PlaylistAction.Library
    type == BrowseType.PLAYLIST && owned == true && listed -> PlaylistAction.AddSongs
    else -> PlaylistAction.Disabled
}

internal fun PlaylistAction.showEmptyAdd(page: DetailPage, noTracks: String): Boolean =
    opensSheet && page.editableRows(noTracks)?.isEmpty() == true

internal fun shouldReloadPlaylists(
    page: DetailPage,
    signedIn: Boolean,
    owned: Boolean?,
    listed: Boolean,
    noTracks: String,
): Boolean = signedIn && !listed && owned != false && page.type == BrowseType.PLAYLIST &&
    page.library == null && !isLikedPage(page.browseId) && !page.browseId.startsWith("local:") &&
    page.editableRows(noTracks) != null

internal enum class AddRow { Ready, Adding, Added }

internal fun addRow(existing: Boolean, pending: AddRow?, rating: LikeStatus? = null) = when {
    pending == AddRow.Adding -> AddRow.Adding
    rating == LikeStatus.LIKE -> AddRow.Added
    rating != null -> AddRow.Ready
    existing -> AddRow.Added
    else -> pending ?: AddRow.Ready
}

internal fun addResult(added: Int, duplicate: Int, failed: Int) =
    if (failed == 0 && (added > 0 || duplicate > 0)) AddRow.Added else AddRow.Ready

private suspend fun searchSongs(query: String) =
    YtMusicRepository.search(query, SearchFilter.SONGS).map { results ->
        results.mapNotNull {
            when (it) {
                is SearchResult.Track -> it.song
                is SearchResult.TopTrack -> it.song
                is SearchResult.Browse -> null
            }
        }.distinctBy { it.videoId }
    }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AddSongsSheet(
    existing: List<Song>,
    onAdd: (Song, (Int, Int, Int) -> Unit) -> Unit,
    onDismiss: () -> Unit,
    visible: Boolean = true,
    ratings: Map<String, LikeStatus> = emptyMap(),
    search: suspend (String) -> Result<List<Song>> = ::searchSongs,
) {
    // A write can finish after dismissal. Keep it guarded across quick reopens.
    val pending = remember { mutableStateMapOf<String, AddRow>() }
    if (!visible) return

    val confirmed = remember { mutableStateMapOf<String, AddRow>() }
    var input by remember { mutableStateOf("") }
    val query = input.trim()
    var retry by remember { mutableIntStateOf(0) }
    var results by remember(query, retry) { mutableStateOf<Result<List<Song>>?>(null) }
    val ids = remember(existing) { existing.mapTo(hashSetOf()) { it.videoId } }
    var failure by remember { mutableStateOf<Song?>(null) }

    LaunchedEffect(query, retry) {
        if (query.isBlank()) return@LaunchedEffect
        delay(300)
        val response = search(query)
        ensureActive()
        results = response
    }
    LaunchedEffect(failure) {
        if (failure != null) {
            delay(3000)
            failure = null
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
    ) {
        Column(
            Modifier.fillMaxWidth().imePadding().fillMaxHeight(0.85f).padding(horizontal = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.add_songs), style = MaterialTheme.typography.titleLarge)
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                label = { Text(stringResource(R.string.search)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            failure?.let {
                Text(stringResource(R.string.playlist_song_failed, it.title), color = MaterialTheme.colorScheme.error)
            }
            val response = results
            when {
                query.isEmpty() -> Unit
                response == null -> CircularProgressIndicator()
                response.isFailure -> {
                    Text(stringResource(R.string.playlist_search_failed))
                    TextButton(onClick = { retry++ }) { Text(stringResource(R.string.retry)) }
                }
                response.getOrThrow().isEmpty() -> Text(stringResource(R.string.no_results))
                else -> LazyColumn(Modifier.weight(1f)) {
                    items(response.getOrThrow(), key = { it.videoId }) { song ->
                        val id = song.videoId
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val shape = RoundedCornerShape(7.dp)
                            AsyncImage(
                                model = song.thumbnailUrl.artworkAt(ROW_ART_PX),
                                contentDescription = null,
                                modifier = Modifier.size(44.dp)
                                    .clip(shape)
                                    .thumbnailBorder(shape)
                                    .background(MaterialTheme.colorScheme.surfaceVariant),
                            )
                            Spacer(Modifier.width(16.dp))
                            Column(Modifier.weight(1f)) {
                                Text(song.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    song.artist, style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            when (addRow(id in ids, pending[id] ?: confirmed[id], ratings[id])) {
                                AddRow.Adding -> CircularProgressIndicator(Modifier.padding(12.dp).size(24.dp))
                                AddRow.Added -> Icon(
                                    BitChordIcons.Check, stringResource(R.string.song_added_to_playlist),
                                    Modifier.padding(12.dp),
                                )
                                AddRow.Ready -> IconButton(onClick = {
                                    if (addRow(id in ids, pending[id] ?: confirmed[id], ratings[id]) != AddRow.Ready) return@IconButton
                                    pending[id] = AddRow.Adding
                                    if (failure == song) failure = null
                                    onAdd(song) { added, duplicate, failed ->
                                        val state = addResult(added, duplicate, failed)
                                        pending.remove(id)
                                        confirmed[id] = state
                                        if (state == AddRow.Ready) failure = song
                                    }
                                }) {
                                    Icon(BitChordIcons.Plus, stringResource(R.string.add_to_playlist))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
