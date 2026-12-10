package com.metrolist.android.yume

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrolist.android.R
import com.metrolist.android.playback.PlayerConnection
import com.metrolist.shared.db.MusicDatabase
import com.metrolist.shared.db.entities.toPlaylistItem
import com.metrolist.shared.model.AlbumItem
import com.metrolist.shared.model.ArtistItem
import com.metrolist.shared.model.BrowseItem
import com.metrolist.shared.model.PlaylistItem
import com.metrolist.shared.model.SearchFilter
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.model.YTItem
import com.metrolist.shared.playlist.addSongsToLocalPlaylist
import com.metrolist.shared.playlist.createStoredLocalPlaylist
import com.metrolist.shared.state.GlobalYouTubeRepository
import com.metrolist.shared.viewmodels.BrowseViewModel
import kotlinx.coroutines.launch

private val onlineTabs = listOf(R.string.yume_explore, R.string.playlists, R.string.history)
private val onlineFilters =
    listOf(
        R.string.all to null,
        R.string.songs to SearchFilter.SONG,
        R.string.artists to SearchFilter.ARTIST,
        R.string.albums to SearchFilter.ALBUM,
        R.string.yume_videos to SearchFilter.VIDEO,
        R.string.playlists to SearchFilter.FEATURED_PLAYLIST,
    )

internal sealed interface OnlineDestination {
    data object Genres : OnlineDestination

    data class Feed(
        val title: String,
        val model: BrowseViewModel,
    ) : OnlineDestination

    data class Media(
        val item: YTItem,
    ) : OnlineDestination

    data class Shelf(
        val title: String,
        val entries: List<YTItem> = emptyList(),
        val browseId: String? = null,
        val params: String? = null,
        val continuation: String? = null,
    ) : OnlineDestination
}

@Composable
internal fun YumeOnlinePage(
    explore: OnlineExploreState,
    player: PlayerConnection,
    database: MusicDatabase,
    current: SongItem?,
    favorites: Set<String>,
    incomingQuery: String?,
    onPlay: (List<SongItem>, Int, Boolean) -> Unit,
    onLike: (SongItem) -> Unit,
) {
    val repository = GlobalYouTubeRepository.instance
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val pageStates = rememberSaveableStateHolder()
    val destinations = remember { mutableStateListOf<OnlineDestination>() }
    val destination = destinations.lastOrNull()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var filter by rememberSaveable { mutableIntStateOf(0) }
    var editQuery by rememberSaveable { mutableStateOf(incomingQuery.orEmpty()) }
    var query by rememberSaveable { mutableStateOf(editQuery) }
    var submittedText by rememberSaveable { mutableStateOf(editQuery) }
    var menu by remember { mutableStateOf<SongItem?>(null) }
    var addSong by remember { mutableStateOf<SongItem?>(null) }
    var creating by remember { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf("") }
    var actionFailed by remember { mutableStateOf(false) }
    val localPlaylists by remember(database) { database.dao().playlistsByCreateDateAsc() }.collectAsState(emptyList())
    val personal = remember(localPlaylists) { localPlaylists.map { it.playlist.toPlaylistItem(it.songCount) } }
    val errorLabel = stringResource(R.string.yume_online_load_error)

    fun clearDetails() {
        for (depth in destinations.indices) pageStates.removeState("detail-$depth")
        destinations.clear()
    }

    fun search(
        term: String,
        selected: SearchFilter? = null,
        keepGenres: Boolean = false,
        displayText: String = term,
    ) {
        focus.clearFocus()
        if (!keepGenres) clearDetails()
        tab = 0
        submittedText = displayText.trim()
        editQuery = submittedText
        filter = onlineFilters.indexOfFirst { it.second == selected }.coerceAtLeast(0)
        query = term.trim()
    }

    fun clearSearch() {
        focus.clearFocus()
        editQuery = ""
        submittedText = ""
        query = ""
        filter = 0
    }

    fun back() {
        if (destination == OnlineDestination.Genres && (query.isNotBlank() || editQuery.isNotBlank())) {
            clearSearch()
        } else if (destinations.isNotEmpty()) {
            pageStates.removeState("detail-" + destinations.lastIndex)
            destinations.removeAt(destinations.lastIndex)
        } else {
            clearSearch()
        }
    }

    fun navigate(screen: OnlineDestination) {
        focus.clearFocus()
        destinations.add(screen)
    }

    fun open(
        item: YTItem,
        queue: List<SongItem>,
    ) {
        when (item) {
            is SongItem -> {
                val index = queue.indexOfFirst { it.id == item.id }
                if (index >= 0) onPlay(queue, index, item.isYumeVideo()) else onPlay(listOf(item), 0, item.isYumeVideo())
            }

            is ArtistItem, is AlbumItem, is PlaylistItem -> {
                navigate(OnlineDestination.Media(item))
            }

            is BrowseItem -> {
                navigate(OnlineDestination.Shelf(item.title, browseId = item.id, params = item.params))
            }

            else -> {}
        }
    }

    BackHandler(destination != null || query.isNotBlank() || editQuery.isNotBlank(), onBack = ::back)
    LaunchedEffect(incomingQuery) {
        val incoming = incomingQuery?.takeIf(String::isNotBlank) ?: return@LaunchedEffect
        if (incoming != query) search(incoming)
    }

    val searching = query.isNotBlank()
    val searchResults = if (searching) rememberOnlineSearch(query, onlineFilters[filter].second, repository) else null
    val searchScroll = if (searching) key(query, filter) { rememberLazyListState() } else null
    val collection = if (!searching && tab != 0) rememberOnlineCollection(tab, repository, database) else null

    val actions = OnlineMediaActions(current?.id, favorites, ::open, onLike, { menu = it })
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val contentModifier = Modifier.widthIn(max = 920.dp).fillMaxSize()
        if (destination != null && (destination != OnlineDestination.Genres || !searching)) {
            pageStates.SaveableStateProvider("detail-" + destinations.lastIndex) {
                OnlineDetails(
                    destination,
                    repository,
                    database,
                    actions,
                    onPlay,
                    ::back,
                    ::navigate,
                    searchGenre = { term, label ->
                        search(term, SearchFilter.FEATURED_PLAYLIST, keepGenres = true, displayText = label)
                    },
                    modifier = contentModifier,
                )
            }
        } else {
            Column(contentModifier) {
                OnlineHeader(
                    editQuery,
                    { editQuery = it.take(100) },
                    onSubmit = {
                        if (searching && submittedText == editQuery.trim()) {
                            focus.clearFocus()
                            if (searchResults?.state?.failed == true) searchResults.state.retry()
                        } else {
                            search(editQuery, keepGenres = destination == OnlineDestination.Genres)
                        }
                    },
                    onClear = ::clearSearch,
                ) {
                    if (searching) {
                        OnlineChips(onlineFilters.map { it.first }, filter, { filter = it })
                    } else {
                        OnlineChips(onlineTabs, tab, {
                            tab = it
                            clearSearch()
                        })
                    }
                }
                pageStates.SaveableStateProvider(if (searching) "search" else "tab-$tab") {
                    LazyColumn(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        state = searchScroll ?: rememberLazyListState(),
                        contentPadding = PaddingValues(top = 8.dp, bottom = 22.dp),
                        verticalArrangement = Arrangement.spacedBy(if (searching || tab != 0) 4.dp else 16.dp),
                    ) {
                        when {
                            searchResults != null -> {
                                onlineSearchResults(searchResults, actions)
                            }

                            collection != null -> {
                                onlineCollection(tab, collection, personal, actions) {
                                    name = ""
                                    actionFailed = false
                                    creating = true
                                }
                            }

                            else -> {
                                onlineExplore(explore, actions, ::navigate) { term, label ->
                                    search(term, SearchFilter.FEATURED_PLAYLIST, displayText = label)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    menu?.let { song ->
        YumeDialog(song.title, { menu = null }) {
            YumeButton(stringResource(R.string.play_next), {
                player.playNext(song)
                menu = null
            }, Modifier.fillMaxWidth(), R.drawable.yume_icon_list)
            YumeButton(stringResource(R.string.add_to_playlist), {
                addSong = song
                actionFailed = false
                menu = null
            }, Modifier.fillMaxWidth(), R.drawable.yume_icon_plus)
            YumeButton(stringResource(if (song.id in favorites) R.string.remove_from_favorites else R.string.add_to_favorites), {
                onLike(song)
                menu = null
            }, Modifier.fillMaxWidth(), R.drawable.yume_icon_heart)
        }
    }
    addSong?.takeUnless { creating }?.let { song ->
        YumeDialog(stringResource(R.string.add_to_playlist), { addSong = null }) {
            personal.filter { it.isLocal && it.isEditable }.forEach { playlist ->
                YumeButton(playlist.title, {
                    scope.launch {
                        actionFailed = addSongsToLocalPlaylist(database, playlist.id, listOf(song)).failure != null
                        if (!actionFailed) addSong = null
                    }
                }, Modifier.fillMaxWidth())
            }
            YumeButton(stringResource(R.string.yume_new_playlist), {
                name = ""
                creating = true
            }, Modifier.fillMaxWidth(), R.drawable.yume_icon_plus)
            if (actionFailed) Text(errorLabel, color = YumeMuted, fontSize = 13.sp)
        }
    }
    if (creating) {
        YumeDialog(stringResource(R.string.yume_new_playlist), { creating = false }) {
            YumeInput(name, { name = it }, stringResource(R.string.yume_playlist_title))
            YumeButton(stringResource(R.string.save), {
                scope.launch {
                    val created = createStoredLocalPlaylist(database, name.trim())
                    actionFailed = created.isFailure
                    val playlist = created.getOrNull()
                    if (playlist != null) {
                        addSong?.let { actionFailed = addSongsToLocalPlaylist(database, playlist.id, listOf(it)).failure != null }
                        if (!actionFailed) {
                            creating = false
                            addSong = null
                        }
                    }
                }
            }, Modifier.fillMaxWidth(), primary = true, enabled = name.isNotBlank())
            if (actionFailed) Text(errorLabel, color = YumeMuted, fontSize = 13.sp)
        }
    }
}
