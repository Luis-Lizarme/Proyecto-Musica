package com.metrolist.android.yume

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.metrolist.android.R
import com.metrolist.shared.api.YouTubeRepository
import com.metrolist.shared.model.AlbumItem
import com.metrolist.shared.model.ArtistItem
import com.metrolist.shared.model.BrowseItem
import com.metrolist.shared.model.HomeSection
import com.metrolist.shared.model.PlaylistItem
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.model.YTItem
import com.metrolist.shared.state.GlobalYouTubeRepository
import com.metrolist.shared.viewmodels.BrowseViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope

private const val RELEASES_BROWSE_ID = "FEmusic_new_releases"

// Playlist endpoints published by YouTube Music Charts.
private const val TRENDING_BROWSE_ID = "VLOLAK5uy_kOhykI48RrrotDGkUMSgHmg_i0LI_TNgU"
private const val GLOBAL_WEEKLY_BROWSE_ID = "VLPL4fGSI1pDJn6puJdseH2Rt9sMvt9E2M4i"
private const val PERU_VIDEOS_BROWSE_ID = "VLPL4fGSI1pDJn61j743B9r2LNeLCUUZsRMV"
private const val GLOBAL_VIDEOS_BROWSE_ID = "VLPL4fGSI1pDJn5kI81J1fYWK5eZRl1zJ5kM"
private val OnlineTileWidth = 146.dp

private data class OnlineTrend(
    val label: Int,
    val icon: Int,
    val browseId: String,
)

private val trends =
    listOf(
        OnlineTrend(R.string.yume_online_current_hits, R.drawable.yume_icon_bars, TRENDING_BROWSE_ID),
        OnlineTrend(R.string.yume_online_global_weekly, R.drawable.yume_icon_note, GLOBAL_WEEKLY_BROWSE_ID),
        OnlineTrend(R.string.yume_online_peru_top, R.drawable.yume_icon_globe, PERU_VIDEOS_BROWSE_ID),
        OnlineTrend(R.string.yume_online_international_top, R.drawable.yume_icon_film, GLOBAL_VIDEOS_BROWSE_ID),
        OnlineTrend(R.string.new_releases, R.drawable.yume_icon_disc, RELEASES_BROWSE_ID),
    )

internal class OnlineExploreState(
    private val scope: CoroutineScope,
    private val repository: YouTubeRepository,
) {
    private val feeds = mutableMapOf<String, BrowseViewModel>()
    var releases by mutableStateOf<BrowseViewModel?>(null)
        private set

    fun feed(browseId: String): BrowseViewModel = feeds.getOrPut(browseId) { BrowseViewModel(browseId, null, null, scope, repository) }

    fun loadReleases() {
        if (releases == null) releases = feed(RELEASES_BROWSE_ID)
    }
}

@Composable
internal fun rememberOnlineExploreState(): OnlineExploreState {
    val scope = rememberCoroutineScope()
    val repository = GlobalYouTubeRepository.instance
    return remember(scope, repository) { OnlineExploreState(scope, repository) }
}

private data class OnlineGenre(
    val label: Int,
    val icon: Int,
    val artwork: Int? = null,
    val searchLabel: Int = label,
    val query: Int = searchLabel,
)

private val spanishRock =
    OnlineGenre(
        R.string.yume_online_spanish_rock,
        R.drawable.yume_icon_guitar,
        R.drawable.yume_genre_rock,
        query = R.string.yume_online_spanish_rock_search_term,
    )
private val classicReggaeton =
    OnlineGenre(
        R.string.yume_online_classic_reggaeton,
        R.drawable.yume_icon_note,
        R.drawable.yume_online_reggaeton,
        query = R.string.yume_online_classic_reggaeton_search_term,
    )
private val romantic =
    OnlineGenre(R.string.yume_online_romantic, R.drawable.yume_icon_heart, query = R.string.yume_online_romantic_search_term)
private val peruvian =
    OnlineGenre(R.string.yume_online_peruvian_music, R.drawable.yume_icon_globe, query = R.string.yume_online_peruvian_music_search_term)
private val anime =
    OnlineGenre(
        R.string.yume_anime,
        R.drawable.yume_icon_film,
        R.drawable.yume_genre_anime,
        searchLabel = R.string.yume_online_anime_query,
        query = R.string.yume_online_anime_search_term,
    )
private val englishPop =
    OnlineGenre(
        R.string.yume_online_english_pop,
        R.drawable.yume_icon_music,
        R.drawable.yume_online_pop,
        query = R.string.yume_online_english_pop_search_term,
    )

private val featuredGenres = listOf(spanishRock, classicReggaeton, peruvian, romantic, anime, englishPop)

private data class OnlineGenreGroup(
    val label: Int,
    val genres: List<OnlineGenre>,
)

private val genreGroups =
    listOf(
        OnlineGenreGroup(
            R.string.yume_online_rock_and_pop,
            listOf(
                spanishRock,
                OnlineGenre(
                    R.string.yume_online_english_rock,
                    R.drawable.yume_icon_guitar,
                    R.drawable.yume_genre_rock,
                    query = R.string.yume_online_english_rock_search_term,
                ),
                OnlineGenre(
                    R.string.yume_online_spanish_pop,
                    R.drawable.yume_icon_music,
                    R.drawable.yume_online_pop,
                    query = R.string.yume_online_spanish_pop_search_term,
                ),
                englishPop,
            ),
        ),
        OnlineGenreGroup(
            R.string.yume_online_latin,
            listOf(
                peruvian,
                classicReggaeton,
                OnlineGenre(
                    R.string.yume_online_current_reggaeton,
                    R.drawable.yume_icon_note,
                    R.drawable.yume_online_reggaeton,
                    query = R.string.yume_online_current_reggaeton_search_term,
                ),
                OnlineGenre(R.string.yume_genre_salsa, R.drawable.yume_icon_music, R.drawable.yume_online_salsa),
                OnlineGenre(R.string.yume_online_cumbia, R.drawable.yume_icon_note, R.drawable.yume_online_cumbia),
                OnlineGenre(R.string.yume_online_bachata, R.drawable.yume_icon_guitar, R.drawable.yume_online_bachata),
            ),
        ),
        OnlineGenreGroup(
            R.string.yume_online_romance_and_classics,
            listOf(
                romantic,
                OnlineGenre(
                    R.string.yume_online_spanish_ballads,
                    R.drawable.yume_icon_heart,
                    query = R.string.yume_online_spanish_ballads_search_term,
                ),
                OnlineGenre(
                    R.string.yume_online_english_ballads,
                    R.drawable.yume_icon_heart,
                    query = R.string.yume_online_english_ballads_search_term,
                ),
                OnlineGenre(R.string.yume_online_decades, R.drawable.yume_icon_disc, query = R.string.yume_online_decades_search_term),
            ),
        ),
        OnlineGenreGroup(
            R.string.yume_online_asian_music,
            listOf(
                anime,
                OnlineGenre(R.string.yume_online_kpop, R.drawable.yume_icon_music, R.drawable.yume_online_kpop),
                OnlineGenre(R.string.yume_jpop, R.drawable.yume_icon_music, R.drawable.yume_genre_jpop),
            ),
        ),
        OnlineGenreGroup(
            R.string.yume_genre_electronic,
            listOf(OnlineGenre(R.string.yume_genre_electronic, R.drawable.yume_icon_bars, R.drawable.yume_genre_electronic)),
        ),
    )

internal fun LazyListScope.onlineExplore(
    state: OnlineExploreState,
    actions: OnlineMediaActions,
    navigate: (OnlineDestination) -> Unit,
    searchGenre: (term: String, label: String) -> Unit,
) {
    item("trends") {
        Column {
            OnlineSectionTitle(stringResource(R.string.yume_online_trends), R.drawable.yume_icon_bars)
            LazyRow(contentPadding = OnlineInsets, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(trends, key = OnlineTrend::browseId) { trend ->
                    val title = stringResource(trend.label)
                    OnlineTile(title, trend.icon, Modifier.width(OnlineTileWidth)) {
                        navigate(OnlineDestination.Feed(title, state.feed(trend.browseId)))
                    }
                }
            }
        }
    }
    item("genres") {
        Column {
            OnlineSectionTitle(
                stringResource(R.string.genres),
                R.drawable.yume_icon_grid,
                viewAllLabel = R.string.yume_online_all_genres,
            ) { navigate(OnlineDestination.Genres) }
            LazyRow(contentPadding = OnlineInsets, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(featuredGenres, key = OnlineGenre::label) { genre ->
                    OnlineGenreTile(genre, searchGenre, Modifier.width(OnlineTileWidth))
                }
            }
        }
    }
    item("releases") {
        LaunchedEffect(state) { state.loadReleases() }
        val model = state.releases
        val sections = model?.page?.sections
        val albums =
            remember(sections) {
                sections
                    .orEmpty()
                    .asSequence()
                    .flatMap { it.items.asSequence() }
                    .filterIsInstance<AlbumItem>()
                    .distinctBy(AlbumItem::id)
                    .take(8)
                    .toList()
            }
        val title = stringResource(R.string.new_releases)
        when {
            albums.isNotEmpty() -> {
                OnlineCarousel(title, R.drawable.yume_icon_disc, albums, actions) {
                    if (model != null) navigate(OnlineDestination.Feed(title, model))
                }
            }

            model == null || model.isLoading -> {
                OnlineLoading()
            }

            model.loadFailed -> {
                OnlineFeedback(R.string.yume_online_load_error, model::load)
            }
        }
    }
}

@Composable
internal fun OnlineGenres(
    search: (term: String, label: String) -> Unit,
    back: () -> Unit,
    modifier: Modifier,
) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 145.dp),
        modifier = modifier,
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 22.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item("header", span = { GridItemSpan(maxLineSpan) }) {
            Column {
                OnlineBack(back)
                OnlineDetailTitle(stringResource(R.string.yume_online_all_genres))
            }
        }
        for (group in genreGroups) {
            item(group.label, span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    stringResource(group.label),
                    Modifier.padding(top = 10.dp, bottom = 2.dp),
                    color = YumeMuted,
                    style = MaterialTheme.typography.titleSmall,
                )
            }
            items(group.genres, key = { "genre-${it.label}" }) { genre ->
                OnlineGenreTile(genre, search, Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun OnlineGenreTile(
    genre: OnlineGenre,
    search: (term: String, label: String) -> Unit,
    modifier: Modifier,
) {
    val query = stringResource(genre.query)
    val searchLabel = stringResource(genre.searchLabel)
    OnlineTile(stringResource(genre.label), genre.icon, modifier, genre.artwork) { search(query, searchLabel) }
}

internal fun HomeSection.asOnlineDestination(): OnlineDestination.Shelf =
    OnlineDestination.Shelf(title, items, browseId, params, continuation)

internal suspend fun <T> onlineRead(read: suspend () -> T): Result<T> =
    try {
        Result.success(read())
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        Result.failure(error)
    }

internal fun YTItem.isOnlineVisible(): Boolean =
    this is SongItem || this is AlbumItem || this is ArtistItem || this is PlaylistItem || this is BrowseItem
