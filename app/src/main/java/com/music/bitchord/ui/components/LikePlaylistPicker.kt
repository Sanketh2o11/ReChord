package com.music.bitchord.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.music.bitchord.R
import com.music.bitchord.data.OfflinePlaylists
import com.music.bitchord.data.model.LikeStatus
import com.music.bitchord.data.model.PlaylistPrivacy
import com.music.bitchord.data.model.ROW_ART_PX
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.UiState
import com.music.bitchord.data.model.UserPlaylist
import com.music.bitchord.data.model.artworkAt
import com.music.bitchord.ui.MainViewModel
import com.music.bitchord.ui.components.backdrop.Backdrop
import com.music.bitchord.ui.icons.BitChordIcons
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Bound to the song that opened Change, even if playback advances underneath. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LikePlaylistPicker(
    song: Song,
    device: Boolean,
    liked: Boolean,
    viewModel: MainViewModel,
    backdrop: Backdrop?,
    onFailure: () -> Unit,
    onDismiss: () -> Unit,
) {
    val local by OfflinePlaylists.playlists.collectAsStateWithLifecycle()
    val library by viewModel.library.collectAsStateWithLifecycle()
    val likedCover = remember(library) {
        (library as? UiState.Success)?.data?.shelves?.likedMusicCover()
    }
    val account by viewModel.playlists.collectAsStateWithLifecycle()
    val loading by viewModel.playlistsLoading.collectAsStateWithLifecycle()
    LaunchedEffect(device) { if (!device) viewModel.loadPlaylists(force = false) }
    val playlists = remember(device, local, account) {
        if (device) local.filterNot { it.isLiked }.map {
            UserPlaylist(it.id, it.title, "", it.songs.firstOrNull()?.thumbnailUrl)
        } else account
    }
    var edits by remember { mutableStateOf(PlaylistEdits()) }
    val matches = remember(song.videoId, device) {
        mutableStateMapOf<String, Pair<Int, List<Song>?>>().apply {
            if (!device) account.forEach { playlist ->
                val id = playlist.playlistId
                viewModel.cachedMatches(id, song.videoId)?.let { put(id, viewModel.playlistRevision(id) to it) }
            }
        }
    }
    val reads = remember { Mutex() }
    var creating by remember { mutableStateOf(false) }
    var drafts by remember { mutableStateOf(emptyList<Pair<String, PlaylistPrivacy>>()) }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    var closing by remember { mutableStateOf(false) }

    fun current(id: String) = matches[id]?.takeIf { it.first == viewModel.playlistRevision(id) }

    @Composable
    fun readRow(playlist: UserPlaylist) {
        val id = playlist.playlistId
        val revision = viewModel.playlistRevision(id)
        if (current(id) == null && !closing) {
            LaunchedEffect(id, song.videoId, revision) {
                reads.withLock {
                    if (current(id) == null && revision == viewModel.playlistRevision(id)) {
                        val entries = viewModel.matchingEntries(playlist, song.videoId)
                        if (revision == viewModel.playlistRevision(id)) matches[id] = revision to entries
                    }
                }
            }
        }
    }

    // Pending edits need current entry IDs even when scrolled off screen.
    val pending = playlists.filter { it.playlistId in edits.changes }
    if (!device) pending.forEach { readRow(it) }
    fun ready() = device || pending.all { current(it.playlistId)?.second != null }

    fun save() {
        val added = pending.filter {
            edits.changes[it.playlistId] == true && (device || current(it.playlistId)?.second.isNullOrEmpty())
        }
        val removed = playlists.filter { edits.changes[it.playlistId] == false }
        if (device) {
            if (added.isNotEmpty()) OfflinePlaylists.add(added.map { it.playlistId }, listOf(song))
            local.filter { row -> removed.any { it.playlistId == row.id } }.forEach {
                OfflinePlaylists.remove(it.browseId, song)
            }
            drafts.forEach { (name, _) -> OfflinePlaylists.create(name, listOf(song)) }
            edits.like?.let { desired ->
                if (OfflinePlaylists.isLiked(song) != desired) OfflinePlaylists.toggleLike(song)
            }
        } else {
            if (added.isNotEmpty()) viewModel.addToPlaylists(added, song) { _, _, failed ->
                if (failed > 0) onFailure()
            }
            removed.forEach { playlist ->
                current(playlist.playlistId)?.second.orEmpty().forEach {
                    viewModel.removeFromPlaylist(playlist.browseId, it, onFailure)
                }
            }
            drafts.forEach { (name, privacy) ->
                viewModel.createPlaylist(name, privacy, listOf(song)) { _, _, failed ->
                    if (failed > 0) onFailure()
                }
            }
            edits.like?.let { viewModel.setLike(song.videoId, if (it) LikeStatus.LIKE else LikeStatus.INDIFFERENT) }
        }
    }

    // Keep the picker mounted through the exit and accept only the first tap.
    fun close(saveChanges: Boolean = false) {
        if (closing || (saveChanges && !ready())) return
        closing = true
        if (saveChanges) save()
        scope.launch { sheetState.hide() }.invokeOnCompletion { onDismiss() }
    }

    val shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)
    val surface = MaterialTheme.colorScheme.surface
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = shape,
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onSurface,
        dragHandle = null,
        properties = ModalBottomSheetProperties(shouldDismissOnBackPress = false),
    ) {
        BackHandler { if (creating) creating = false else close() }
        Column(
            Modifier.clip(shape).then(
                if (backdrop == null) Modifier.background(surface)
                else Modifier.menuBackdropFrost(backdrop, shape, surface.copy(alpha = 0.78f)),
            ),
        ) {
            if (creating) {
                NewPlaylistForm(
                    onBack = { creating = false },
                    onClose = { close() },
                    onCreate = { title, privacy ->
                        drafts = drafts + (title.trim() to privacy)
                        creating = false
                    },
                    offline = device,
                )
            } else {
                Box(
                    Modifier.align(Alignment.CenterHorizontally).padding(vertical = 10.dp)
                        .size(36.dp, 4.dp).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f), CircleShape),
                )
                LazyColumn(Modifier.weight(1f, fill = false).heightIn(max = 400.dp)) {
                    item {
                        Column(Modifier.padding(horizontal = 22.dp)) {
                            Text(
                                stringResource(R.string.player_add_to_playlists),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                listOf(song.title, song.artist).filter { it.isNotBlank() }.joinToString(" · "),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.height(12.dp))
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.09f))
                                    .clickable(enabled = !closing, role = Role.Button) { creating = true }
                                    .heightIn(min = 48.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    Modifier.size(44.dp).background(
                                        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f), RoundedCornerShape(9.dp),
                                    ),
                                    contentAlignment = Alignment.Center,
                                ) { Icon(BitChordIcons.Plus, null, Modifier.size(22.dp)) }
                                Text(stringResource(R.string.new_playlist), Modifier.padding(horizontal = 12.dp))
                            }
                            Spacer(Modifier.height(4.dp))
                        }
                    }
                    item {
                        LikeDestination(
                            title = stringResource(R.string.player_liked_music),
                            thumbnail = likedCover,
                            selected = edits.like ?: liked,
                            isLikedMusic = true,
                        ) { edits = edits.toggleLike(liked) }
                    }
                    items(drafts.size) { index ->
                        LikeDestination(drafts[index].first, null, true) {
                            drafts = drafts.filterIndexed { i, _ -> i != index }
                        }
                    }
                    if (!device && loading) item { CircularProgressIndicator(Modifier.padding(16.dp).size(24.dp)) }
                    items(playlists, key = { it.playlistId }) { playlist ->
                        val id = playlist.playlistId
                        // Only inspect visible rows. Serialize account reads and retain the exact
                        // entry IDs so removing a song cannot target a different playlist's row.
                        if (!device && id !in edits.changes) readRow(playlist)
                        val row = if (device) null else current(id)
                        val entries = if (device) {
                            local.firstOrNull { it.id == id }?.songs?.filter { it.localUri == song.localUri }
                        } else row?.second
                        if (entries == null) {
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 22.dp).heightIn(min = 60.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(playlist.title, Modifier.weight(1f))
                                if (row != null) {
                                    TextButton(onClick = { matches.remove(id) }) { Text(stringResource(R.string.retry)) }
                                } else CircularProgressIndicator(Modifier.size(20.dp))
                            }
                        } else {
                            val original = entries.isNotEmpty()
                            val checked = edits.changes[id] ?: original
                            LikeDestination(playlist.title, playlist.thumbnailUrl, checked) {
                                edits = edits.toggle(id, original)
                            }
                        }
                    }
                }
                Button(
                    onClick = { close(saveChanges = true) },
                    enabled = ready(),
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp)
                        .fillMaxWidth().heightIn(min = 48.dp),
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black),
                ) {
                    Text(stringResource(R.string.done), fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun LikeDestination(
    title: String,
    thumbnail: String?,
    selected: Boolean,
    isLikedMusic: Boolean = false,
    onToggle: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().toggleable(value = selected, role = Role.Checkbox, onValueChange = { onToggle() })
            .padding(horizontal = 22.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(44.dp).clip(RoundedCornerShape(8.dp)).background(colors.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            Icon(if (isLikedMusic) BitChordIcons.HeartFilled else BitChordIcons.MusicNote, null, Modifier.size(22.dp))
            AsyncImage(
                model = thumbnail.artworkAt(ROW_ART_PX),
                contentDescription = null,
                modifier = Modifier.size(44.dp),
            )
        }
        Text(
            title, Modifier.weight(1f).padding(horizontal = 12.dp),
            style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        val shape = RoundedCornerShape(5.dp)
        Box(
            Modifier.size(21.dp).then(
                if (selected) Modifier.background(Color(0xFFEB4966), shape)
                else Modifier.border(2.dp, colors.onSurfaceVariant, shape),
            ),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) Icon(BitChordIcons.Check, null, Modifier.size(16.dp), tint = Color.White)
        }
    }
}
