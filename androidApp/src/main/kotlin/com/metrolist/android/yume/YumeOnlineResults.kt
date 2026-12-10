package com.metrolist.android.yume

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.metrolist.android.R
import com.metrolist.shared.api.YouTubeRepository
import com.metrolist.shared.db.MusicDatabase
import com.metrolist.shared.db.history
import com.metrolist.shared.model.ArtistTiny
import com.metrolist.shared.model.PlaylistItem
import com.metrolist.shared.model.SearchFilter
import com.metrolist.shared.model.SearchResultPage
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.model.YTItem
import kotlinx.coroutines.launch

private const val RESULT_BATCH_SIZE = 20

internal class OnlineSearchState {
    var entries by mutableStateOf(emptyList<YTItem>())
    var continuation by mutableStateOf<String?>(null)
    var visibleLimit by mutableIntStateOf(RESULT_BATCH_SIZE)
    var loading by mutableStateOf(true)
    var loadingNext by mutableStateOf(false)
    var failed by mutableStateOf(false)
    var failedNext by mutableStateOf(false)
    var attempt by mutableIntStateOf(0)

    fun retry() {
        attempt++
    }
}

internal data class OnlineSearchResults(
    val state: OnlineSearchState,
    val more: () -> Unit,
)

@Composable
internal fun rememberOnlineSearch(
    query: String,
    filter: SearchFilter?,
    repository: YouTubeRepository,
): OnlineSearchResults =
    key(query, filter) {
        val state = remember { OnlineSearchState() }
        key(state.attempt) {
            val scope = rememberCoroutineScope()
            LaunchedEffect(repository) {
                state.loading = true
                state.loadingNext = false
                state.failedNext = false
                state.failed = false
                state.entries = emptyList()
                state.continuation = null
                state.visibleLimit = RESULT_BATCH_SIZE
                val result =
                    onlineRead {
                        if (filter == null) {
                            val page = repository.getSearchSummary(query, recordSearchHistory = true)
                            SearchResultPage(page.summaries.flatMap { it.items }, onlineSearchFailed = page.onlineSearchFailed)
                        } else {
                            repository.searchFiltered(query, filter, recordSearchHistory = true)
                        }
                    }.getOrNull()
                state.entries =
                    result
                        ?.items
                        .orEmpty()
                        .filter(YTItem::isOnlineVisible)
                        .distinctBy(YTItem::id)
                state.continuation = result?.continuation
                state.failed = result == null || (result.onlineSearchFailed && state.entries.isEmpty())
                state.loading = false
            }
            OnlineSearchResults(state) {
                val token = state.continuation
                if (state.visibleLimit < state.entries.size) {
                    state.visibleLimit += RESULT_BATCH_SIZE
                } else if (filter != null && token != null && !state.loadingNext) {
                    state.loadingNext = true
                    state.failedNext = false
                    scope.launch {
                        val page = onlineRead { repository.searchFiltered(query, filter, token) }.getOrNull()
                        if (page == null || page.onlineSearchFailed) {
                            state.failedNext = true
                        } else {
                            state.entries = (state.entries + page.items.filter(YTItem::isOnlineVisible)).distinctBy(YTItem::id)
                            state.continuation = page.continuation?.takeUnless { it == token }
                            state.visibleLimit += RESULT_BATCH_SIZE
                        }
                        state.loadingNext = false
                    }
                }
            }
        }
    }

internal fun LazyListScope.onlineSearchResults(
    results: OnlineSearchResults,
    actions: OnlineMediaActions,
) {
    val state = results.state
    onlineRows(state.entries, actions, limit = state.visibleLimit)
    when {
        state.loading || state.loadingNext -> {
            item("results-loading") { OnlineLoading() }
        }

        state.failed -> {
            item("results-error") { OnlineFeedback(R.string.search_online_failed, state::retry) }
        }

        state.failedNext -> {
            item("results-more-error") { OnlineFeedback(R.string.search_load_more_failed, results.more) }
        }

        state.entries.isEmpty() -> {
            item("results-empty") { OnlineFeedback(R.string.search_no_results) }
        }

        state.visibleLimit < state.entries.size || state.continuation != null -> {
            item("results-more") {
                TextButton(onClick = results.more, modifier = Modifier.fillMaxWidth().padding(OnlineInsets)) {
                    Text(stringResource(R.string.show_more))
                }
            }
        }
    }
}

internal data class OnlineCollection(
    val entries: Result<List<YTItem>>?,
    val retry: () -> Unit,
)

@Composable
internal fun rememberOnlineCollection(
    tab: Int,
    repository: YouTubeRepository,
    database: MusicDatabase,
): OnlineCollection {
    var result by remember(tab) { mutableStateOf<Result<List<YTItem>>?>(null) }
    var attempt by remember(tab) { mutableIntStateOf(0) }
    LaunchedEffect(tab, repository, database, attempt) {
        result =
            onlineRead {
                if (tab == 1) {
                    repository.getUserPlaylists()
                } else {
                    database
                        .history()
                        .asSequence()
                        .filterNot { it.songId.isYumeSource() }
                        .distinctBy { it.songId }
                        .map {
                            SongItem(
                                it.songId,
                                it.title,
                                it.thumbnailUrl,
                                (it.artistNames ?: listOf(it.artists)).filter(String::isNotBlank).map { artist ->
                                    ArtistTiny(null, artist)
                                },
                                null,
                                it.duration,
                            )
                        }.toList()
                }
            }
    }
    return OnlineCollection(result) {
        result = null
        attempt++
    }
}

internal fun LazyListScope.onlineCollection(
    tab: Int,
    collection: OnlineCollection,
    personal: List<PlaylistItem>,
    actions: OnlineMediaActions,
    onCreate: () -> Unit,
) {
    val entries = (if (tab == 1) personal + collection.entries?.getOrNull().orEmpty() else collection.entries?.getOrNull().orEmpty())
    item("collection-title") {
        val label = stringResource(if (tab == 1) R.string.playlists else R.string.history)
        val icon = if (tab == 1) R.drawable.yume_icon_list else R.drawable.yume_icon_note
        Column {
            OnlineSectionTitle(label, icon)
            if (tab == 1) {
                YumeButton(
                    stringResource(R.string.yume_new_playlist),
                    onCreate,
                    Modifier.padding(OnlineInsets),
                    icon = R.drawable.yume_icon_plus,
                )
            }
        }
    }
    onlineRows(entries, actions)
    when {
        collection.entries == null -> {
            item("collection-loading") { OnlineLoading() }
        }

        collection.entries.isFailure -> {
            item("collection-error") { OnlineFeedback(R.string.yume_online_load_error, collection.retry) }
        }

        entries.isEmpty() -> {
            item("collection-empty") {
                OnlineFeedback(if (tab == 1) R.string.yume_playlist_empty else R.string.yume_no_songs)
            }
        }
    }
}

internal fun LazyListScope.onlineRows(
    entries: List<YTItem>,
    actions: OnlineMediaActions,
    limit: Int = entries.size,
    queue: List<SongItem> = entries.filterIsInstance<SongItem>(),
) {
    items(entries.distinctBy(YTItem::id).take(limit), key = { "media-" + it.id }) { entry ->
        OnlineResultRow(entry, queue, actions, Modifier.animateItem().padding(OnlineInsets))
    }
}
