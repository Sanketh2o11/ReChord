package com.music.bitchord.ui.screens

import android.view.ViewGroup
import android.view.WindowManager
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import com.music.bitchord.R
import com.music.bitchord.data.YtMusicRepository
import com.music.bitchord.data.model.BrowseType
import com.music.bitchord.data.model.SearchFilter
import com.music.bitchord.data.model.SearchResult
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.LikeStatus
import com.music.bitchord.data.model.LibraryState
import com.music.bitchord.data.model.playingRowMatcher
import com.music.bitchord.ui.isLikedPage
import com.music.bitchord.ui.editableRows
import com.music.bitchord.data.model.DetailPage
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.ui.components.GLASS_EDGE_COLOR
import com.music.bitchord.ui.components.GLASS_EDGE_WIDTH
import com.music.bitchord.ui.components.LocalLiquidGlassEnabled
import com.music.bitchord.ui.components.glassContentColor
import com.music.bitchord.ui.components.isGlassSupported
import com.music.bitchord.ui.components.liquidGlassRim
import com.music.bitchord.ui.components.LocalSearchFieldOnSurface
import com.music.bitchord.ui.components.PAGE_GUTTER
import com.music.bitchord.ui.components.ROW_DIVIDER_INSET
import com.music.bitchord.ui.components.SearchField
import com.music.bitchord.ui.icons.SfIcons
import com.music.bitchord.ui.theme.ArtworkPalette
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

enum class AddRow { Ready, Adding, Added }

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

/**
 * The full-screen "Add songs" page: tabs of songs worth adding to one playlist,
 * or to Liked Music, with search pinned at the bottom.
 *
 * [existing] is the playlist as the page has it, or null while it loads.
 */
@Composable
internal fun AddSongsScreen(
    playlistName: String,
    palette: @Composable () -> ArtworkPalette,
    existing: List<Song>?,
    liked: Boolean,
    onAdd: (Song, (Int, Int, Int) -> Unit) -> Unit,
    onDismiss: () -> Unit,
    onPlay: (List<Song>, Int) -> Unit,
    visible: Boolean = true,
    ratings: Map<String, LikeStatus> = emptyMap(),
    currentSong: Song? = null,
    isPlaying: Boolean = false,
    search: suspend (String) -> Result<List<Song>> = ::searchSongs,
    suggest: suspend (playlist: List<Song>, liked: Set<String>) -> Result<List<Song>> = ::suggestSongs,
    recent: suspend () -> Result<List<Song>> = ::recentSongs,
    likedSongs: suspend (token: String?) -> Result<SongBatch> = ::likedBatch,
    radio: suspend (videoId: String) -> Result<List<Song>> = { YtMusicRepository.radio(it) },
) {
    // A write can finish after dismissal. Keep it guarded across quick reopens.
    val pending = remember { mutableStateMapOf<String, AddRow>() }
    if (!visible) return

    val confirmed = remember { mutableStateMapOf<String, AddRow>() }
    var input by remember { mutableStateOf("") }
    val query = input.trim()
    var retry by remember { mutableIntStateOf(0) }
    var results by remember(query, retry) { mutableStateOf<Result<SearchRows>?>(null) }
    val ids = remember(existing) { existing.orEmpty().mapTo(hashSetOf()) { it.videoId } }
    var failure by remember { mutableStateOf<Song?>(null) }

    // The playlist as it was on opening, and every id the tabs leave out.
    val opened = remember { arrayOfNulls<List<Song>>(1) }
    val heldSoFar = remember { arrayOfNulls<Set<String>>(1) }
    val held = remember(existing) {
        if (existing != null) {
            if (opened[0] == null) opened[0] = existing
            heldSoFar[0] = heldSongs(heldSoFar[0], existing, pending.keys + confirmed.keys)
        }
        heldSoFar[0]
    }
    val likedAtOpen = remember { ratings.filterValues { it == LikeStatus.LIKE }.keys.toSet() }
    val scope = rememberCoroutineScope()
    val tabs = remember {
        AddTabs(scope) { tab, token ->
            when (tab) {
                AddTab.Suggested -> suggest(opened[0].orEmpty(), likedAtOpen).map { SongBatch(it) }
                AddTab.Recent -> recent().map { SongBatch(it) }
                AddTab.Liked -> likedSongs(token)
            }
        }
    }
    var tab by remember { mutableStateOf(AddTab.Suggested) }
    val scrolls = AddTab.entries.associateWith { key(it) { rememberLazyListState() } }
    LaunchedEffect(tab, held != null) {
        if (held != null) tabs.show(tab)
    }

    LaunchedEffect(query, retry) {
        if (query.isBlank()) return@LaunchedEffect
        delay(300)
        val response = search(query)
        ensureActive()
        response.fold(
            onSuccess = { matches -> withSimilar(matches, radio) { results = Result.success(it) } },
            onFailure = { results = Result.failure(it) },
        )
    }
    LaunchedEffect(failure) {
        if (failure != null) {
            delay(3000)
            failure = null
        }
    }

    // Read through state so the callbacks below are the same objects for good.
    val latestIds by rememberUpdatedState(ids)
    val latestRatings by rememberUpdatedState(ratings)
    val latestOnAdd by rememberUpdatedState(onAdd)
    val latestOnPlay by rememberUpdatedState(onPlay)
    val rowState: (String) -> AddRow = remember {
        { id -> addRow(id in latestIds, pending[id] ?: confirmed[id], latestRatings[id]) }
    }
    val add: (Song) -> Unit = remember {
        add@{ song ->
            val id = song.videoId
            if (rowState(id) != AddRow.Ready) return@add
            pending[id] = AddRow.Adding
            if (failure == song) failure = null
            latestOnAdd(song) { added, duplicate, failed ->
                val state = addResult(added, duplicate, failed)
                pending.remove(id)
                confirmed[id] = state
                if (state == AddRow.Ready) failure = song
            }
        }
    }
    val play: (List<Song>, Int) -> Unit = remember { { songs, index -> latestOnPlay(songs, index) } }

    val colors = palette()
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        FullScreenWindow(lightBars = colors.background.luminance() > 0.5f)
        Surface(Modifier.fillMaxSize(), color = colors.background, contentColor = colors.onBackground) {
            Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                Header(playlistName, colors, onDismiss)
                if (query.isEmpty()) TabChips(addTabs(liked), tab, colors) { tab = it }
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    if (query.isEmpty()) {
                        val loaded = tabs[tab]
                        val rows = remember(loaded?.songs, held) {
                            offeredSongs(loaded?.songs.orEmpty(), held.orEmpty())
                        }
                        val scroll = scrolls.getValue(tab)
                        val nearEnd by remember(scroll) {
                            derivedStateOf {
                                val layout = scroll.layoutInfo
                                (layout.visibleItemsInfo.lastOrNull()?.index ?: -1) >= layout.totalItemsCount - 5
                            }
                        }
                        LaunchedEffect(tab, loaded, nearEnd) {
                            if (loaded?.next != null && (rows.isEmpty() || nearEnd)) tabs.more(tab)
                        }
                        val onRetry = { tabs.retry(tab) }
                        when {
                            loaded == null || (rows.isEmpty() && loaded.next != null && !loaded.failed) ->
                                Loading(colors)
                            rows.isEmpty() && loaded.failed ->
                                Message(stringResource(R.string.couldnt_load_tracks), colors, onRetry)
                            rows.isEmpty() -> Message(stringResource(tab.emptyMessage), colors)
                            else -> key(tab) {
                                SongRows(
                                    rows, scroll, colors, currentSong, isPlaying, rowState, add, play,
                                    onRetryMore = onRetry.takeIf { loaded.failed },
                                )
                            }
                        }
                    } else {
                        val response = results
                        when {
                            response == null -> Loading(colors)
                            response.isFailure ->
                                Message(stringResource(R.string.playlist_search_failed), colors) { retry++ }
                            response.getOrThrow().songs.isEmpty() ->
                                Message(stringResource(R.string.no_results), colors)
                            else -> key(query, retry) {
                                val found = response.getOrThrow()
                                SongRows(
                                    found.songs, rememberLazyListState(), colors,
                                    currentSong, isPlaying, rowState, add, play,
                                    search = found,
                                )
                            }
                        }
                    }
                    Column(
                        Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .background(Brush.verticalGradient(listOf(Color.Transparent, colors.background)))
                            .padding(horizontal = PAGE_GUTTER, vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        failure?.let {
                            Text(
                                stringResource(R.string.playlist_song_failed, it.title),
                                Modifier.padding(bottom = 8.dp),
                                color = MaterialTheme.colorScheme.error,
                                textAlign = TextAlign.Center,
                            )
                        }
                        SearchPill(input, colors) { input = it }
                    }
                }
            }
        }
    }
}

/** Stretches the dialog's window under the system bars and keeps their icons readable. */
@Composable
private fun FullScreenWindow(lightBars: Boolean) {
    val view = LocalView.current
    val window = (view.parent as? DialogWindowProvider)?.window ?: return
    SideEffect {
        window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        window.setDimAmount(0f)
        @Suppress("DEPRECATION")
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = lightBars
            isAppearanceLightNavigationBars = lightBars
        }
    }
}

@Composable
private fun Header(playlistName: String, palette: ArtworkPalette, onBack: () -> Unit) {
    Box(Modifier.fillMaxWidth().padding(horizontal = PAGE_GUTTER, vertical = 8.dp)) {
        BackButton(onBack, Modifier.align(Alignment.CenterStart))
        Column(
            Modifier.align(Alignment.Center).fillMaxWidth().padding(horizontal = 60.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                stringResource(R.string.add_songs),
                style = MaterialTheme.typography.titleLarge.copy(fontSize = 19.sp, fontWeight = FontWeight.Bold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                playlistName,
                style = MaterialTheme.typography.bodyMedium,
                color = palette.onBackgroundVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * The playlist page's round back button, drawn flat: its glass samples the
 * activity's window, which a dialog can't reach.
 */
@Composable
private fun BackButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val surface = MaterialTheme.colorScheme.surface
    val reduceDynamicBlur by AppSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    val useLiquidGlass = LocalLiquidGlassEnabled.current && isGlassSupported()
    IconButton(
        onClick = onClick,
        modifier = modifier
            // FrostedTopBar's TOP_CONTROL_SIZE.
            .size(44.dp)
            .clip(CircleShape)
            .background(if (surface.luminance() > 0.5f) surface else DARK_FILL)
            .liquidGlassRim(CircleShape)
            .border(GLASS_EDGE_WIDTH, GLASS_EDGE_COLOR, CircleShape),
    ) {
        Icon(
            SfIcons.ArrowBack,
            contentDescription = stringResource(R.string.back),
            tint = if (useLiquidGlass && !reduceDynamicBlur) {
                glassContentColor()
            } else {
                MaterialTheme.colorScheme.onSurface
            },
        )
    }
}

/** The Home page's chips, in the page's own colours. */
@Composable
private fun TabChips(tabs: List<AddTab>, selected: AddTab, palette: ArtworkPalette, onSelect: (AddTab) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .selectableGroup()
            .padding(horizontal = PAGE_GUTTER, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        tabs.forEach { tab ->
            val isSelected = tab == selected
            val fill by animateColorAsState(
                if (isSelected) palette.onBackground else palette.onBackground.copy(alpha = 0.1f),
                label = "addTabFill",
            )
            Box(
                Modifier
                    .height(34.dp)
                    .clip(CircleShape)
                    .background(fill)
                    .selectable(selected = isSelected, role = Role.Tab) { onSelect(tab) }
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    stringResource(tab.label),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (isSelected) palette.background else palette.onBackground,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun SongRows(
    songs: List<Song>,
    scroll: LazyListState,
    palette: ArtworkPalette,
    currentSong: Song?,
    isPlaying: Boolean,
    rowState: (String) -> AddRow,
    onAdd: (Song) -> Unit,
    onPlay: (List<Song>, Int) -> Unit,
    onRetryMore: (() -> Unit)? = null,
    search: SearchRows? = null,
) {
    val isCurrent = remember(songs, currentSong) { playingRowMatcher(songs, currentSong) }
    LazyColumn(Modifier.fillMaxSize(), state = scroll, contentPadding = PaddingValues(bottom = SEARCH_CLEARANCE)) {
        fun rows(from: Int, until: Int) = items(until - from, key = { songs[from + it].videoId }) {
            val index = from + it
            val song = songs[index]
            SuggestedSongRow(
                song = song,
                palette = palette,
                onClick = { onPlay(search?.queue ?: songs, index) },
                onLongPress = null,
                onAdd = { onAdd(song) },
                state = rowState(song.videoId),
                modifier = Modifier,
                isCurrent = isCurrent(song),
                isPlaying = isPlaying,
            )
            // Not after the last row, nor directly above a heading.
            val next = index + 1
            if (next < songs.size && next != search?.similarAt && next != search?.moreAt) {
                HorizontalDivider(
                    modifier = Modifier.padding(start = ROW_DIVIDER_INSET),
                    thickness = 0.5.dp,
                    color = palette.divider,
                )
            }
        }
        fun heading(title: Int) = item(key = "heading-$title") {
            SectionHeading(stringResource(title), palette)
        }
        val similarAt = search?.similarAt ?: songs.size
        val moreAt = search?.moreAt ?: songs.size
        rows(0, similarAt)
        if (search?.similarAt != null) heading(R.string.similar_songs)
        rows(similarAt, moreAt)
        if (search?.moreAt != null) heading(R.string.more_results)
        rows(moreAt, songs.size)
        if (search?.loading == true) {
            item(key = "similar-loading") {
                Box(
                    Modifier.fillMaxWidth().testTag("similarLoading").padding(vertical = 20.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    // Larger than in a row's button, as the design has them.
                    Box(Modifier.scale(1.5f)) { SuggestedAddDots(palette.accent) }
                }
            }
        }
        if (onRetryMore != null) {
            item(key = "retry-more") {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    TextButton(onClick = onRetryMore) {
                        Text(stringResource(R.string.retry), color = palette.accent)
                    }
                }
            }
        }
    }
}

@Composable
private fun Loading(palette: ArtworkPalette) {
    Box(Modifier.fillMaxSize().padding(bottom = SEARCH_CLEARANCE), contentAlignment = Alignment.Center) {
        SuggestedAddDots(palette.accent)
    }
}

@Composable
private fun Message(text: String, palette: ArtworkPalette, onRetry: (() -> Unit)? = null) {
    Column(
        Modifier.fillMaxSize().padding(start = 32.dp, end = 32.dp, bottom = SEARCH_CLEARANCE),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(text, color = palette.onBackgroundVariant, textAlign = TextAlign.Center)
        if (onRetry != null) {
            TextButton(onClick = onRetry) { Text(stringResource(R.string.retry), color = palette.accent) }
        }
    }
}

/** A dark pill in both themes, so the field's own colours are turned to suit it. */
@Composable
private fun SearchPill(query: String, palette: ArtworkPalette, onQueryChange: (String) -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(CircleShape)
            .background(DARK_FILL)
            .border(1.dp, Color.White.copy(alpha = 0.1f), CircleShape),
    ) {
        MaterialTheme(
            colorScheme = MaterialTheme.colorScheme.copy(
                onBackground = Color.White,
                onSurfaceVariant = Color.White.copy(alpha = 0.72f),
                primary = palette.accent,
            ),
            shapes = MaterialTheme.shapes,
            typography = MaterialTheme.typography,
        ) {
            CompositionLocalProvider(LocalSearchFieldOnSurface provides true) {
                SearchField(
                    query = query,
                    onQueryChange = onQueryChange,
                    onSubmit = {},
                    placeholder = stringResource(R.string.search_for_song),
                )
            }
        }
    }
}

/** The search pill, and the back button in the dark theme. */
private val DARK_FILL = Color(0xF5120D10)

/** Room under a list for its last row to clear the search pill. */
private val SEARCH_CLEARANCE = 80.dp
