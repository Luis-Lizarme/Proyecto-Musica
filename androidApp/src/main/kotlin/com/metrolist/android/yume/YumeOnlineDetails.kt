package com.metrolist.android.yume

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.metrolist.android.R
import com.metrolist.shared.api.YouTubeRepository
import com.metrolist.shared.db.MusicDatabase
import com.metrolist.shared.db.entities.toSongItem
import com.metrolist.shared.model.AlbumItem
import com.metrolist.shared.model.ArtistItem
import com.metrolist.shared.model.ArtistPageResult
import com.metrolist.shared.model.HomeSection
import com.metrolist.shared.model.PlaylistItem
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.model.YTItem
import com.metrolist.shared.model.isPodcast
import com.metrolist.shared.model.isVideoSong
import com.metrolist.shared.viewmodels.BrowseViewModel
import kotlinx.coroutines.flow.first

@Composable
internal fun OnlineDetails(
    destination: OnlineDestination,
    repository: YouTubeRepository,
    database: MusicDatabase,
    actions: OnlineMediaActions,
    onPlay: (List<SongItem>, Int, Boolean) -> Unit,
    back: () -> Unit,
    navigate: (OnlineDestination) -> Unit,
    searchGenre: (term: String, label: String) -> Unit,
    modifier: Modifier,
) {
    when (destination) {
        OnlineDestination.Genres -> {
            OnlineGenres(searchGenre, back, modifier)
        }

        is OnlineDestination.Feed -> {
            OnlineBrowsePage(destination.title, destination.model, actions, back, navigate, modifier)
        }

        is OnlineDestination.Media -> {
            val media = destination.item
            if (media is ArtistItem) {
                OnlineArtist(media, repository, actions, onPlay, back, navigate, modifier)
            } else {
                OnlineAlbumOrPlaylist(media, repository, database, actions, onPlay, back, modifier)
            }
        }

        is OnlineDestination.Shelf -> {
            OnlineBrowse(destination, repository, actions, back, navigate, modifier)
        }
    }
}

@Composable
private fun OnlineArtist(
    artist: ArtistItem,
    repository: YouTubeRepository,
    actions: OnlineMediaActions,
    onPlay: (List<SongItem>, Int, Boolean) -> Unit,
    back: () -> Unit,
    navigate: (OnlineDestination) -> Unit,
    modifier: Modifier,
) {
    var result by remember(artist.id) { mutableStateOf<Result<ArtistPageResult>?>(null) }
    var songs by remember(artist.id) { mutableStateOf(emptyList<SongItem>()) }
    var attempt by remember(artist.id) { mutableIntStateOf(0) }
    LaunchedEffect(artist.id, attempt) {
        result = null
        val loaded = onlineRead { repository.getArtist(artist.id) }
        result = loaded
        loaded.getOrNull()?.let { page -> songs = repository.getArtistSongs(artist.id, page) }
    }
    val page = result?.getOrNull()
    val profile =
        page
            ?.sections
            ?.get("header")
            ?.filterIsInstance<ArtistItem>()
            ?.firstOrNull() ?: artist
    val topSection =
        page?.topTracksSection
            ?: page
                ?.sections
                ?.entries
                ?.firstOrNull { (title, values) ->
                    title != page.librarySection && title !in page.videoSections &&
                        values.isNotEmpty() && values.all { it is SongItem && !it.isPodcast && !it.isVideoSong }
                }?.key
    val preview =
        page
            ?.sections
            ?.get(topSection)
            ?.filterIsInstance<SongItem>()
            .orEmpty()
            .ifEmpty { songs }
    val withTracks = songs.ifEmpty { preview }
    LazyColumn(modifier, contentPadding = PaddingValues(bottom = 22.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item("artist-header") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.fillMaxWidth().heightIn(min = 218.dp)) {
                    OnlineArtwork(
                        profile.banner ?: profile.thumbnail ?: artist.thumbnail,
                        Modifier.matchParentSize(),
                        corner = 0.dp,
                    )
                    Box(
                        Modifier.matchParentSize().background(
                            Brush.verticalGradient(0f to YumeBackground.copy(alpha = .3f), .35f to Color.Transparent, 1f to YumeBackground),
                        ),
                    )
                    OnlineBack(back, Modifier.align(Alignment.TopStart))
                    val audience =
                        profile.monthlyListeners?.let {
                            stringResource(R.string.monthly_audience_short).let { label ->
                                "$it $label"
                            }
                        }
                    val subtitle =
                        listOfNotNull(stringResource(R.string.artist_type), audience ?: profile.subscribers ?: artist.subscribers)
                    OnlineDetailTitle(
                        profile.title.ifBlank { artist.title },
                        Modifier.align(Alignment.BottomStart).padding(top = 65.dp),
                        subtitle.joinToString(" · "),
                    )
                }
                OnlinePlaybackButtons(withTracks, onPlay)
            }
        }
        val release =
            page
                ?.sections
                ?.get("latest_release")
                ?.filterIsInstance<AlbumItem>()
                ?.firstOrNull()
        if (release != null) {
            item("latest-release") {
                Column {
                    OnlineSectionTitle(stringResource(R.string.artist_latest_release), R.drawable.yume_icon_disc)
                    OnlineResultRow(release, emptyList(), actions, Modifier.padding(OnlineInsets))
                }
            }
        }
        if (preview.isNotEmpty()) {
            item("top-tracks") {
                val title = stringResource(R.string.top_tracks)
                val endpoint = page?.sectionBrowseIds?.get(topSection)
                val trackActions =
                    OnlineMediaActions(
                        actions.currentId,
                        actions.favorites,
                        { entry, _ -> actions.open(entry, withTracks) },
                        actions.like,
                        actions.menu,
                    )
                OnlineTrackPreview(title, R.drawable.yume_icon_bars, preview, trackActions) {
                    navigate(OnlineDestination.Shelf(title, withTracks, endpoint?.first, endpoint?.second))
                }
            }
        }
        page?.sections?.entries?.forEachIndexed { index, (title, media) ->
            val entries = media.filter(YTItem::isOnlineVisible)
            if (title != "header" && title != "latest_release" && title != topSection && title != page.librarySection &&
                entries.isNotEmpty()
            ) {
                item("artist-shelf-$index") {
                    val endpoint = page.sectionBrowseIds[title]
                    OnlineCarousel(title, entries.first().onlineIcon, entries, actions) {
                        navigate(OnlineDestination.Shelf(title, entries, endpoint?.first, endpoint?.second))
                    }
                }
            }
        }
        when {
            result == null -> {
                item("artist-loading") { OnlineLoading() }
            }

            result?.isFailure == true -> {
                item("artist-error") { OnlineFeedback(R.string.yume_online_load_error) { attempt++ } }
            }

            page
                ?.sections
                .orEmpty()
                .filterKeys { it != "header" }
                .values
                .all { it.isEmpty() } && withTracks.isEmpty() -> {
                item("artist-empty") { OnlineFeedback(R.string.unavailable) }
            }
        }
    }
}

private data class OnlineTrackCollection(
    val media: YTItem,
    val songs: List<SongItem>,
)

@Composable
private fun OnlineAlbumOrPlaylist(
    media: YTItem,
    repository: YouTubeRepository,
    database: MusicDatabase,
    actions: OnlineMediaActions,
    onPlay: (List<SongItem>, Int, Boolean) -> Unit,
    back: () -> Unit,
    modifier: Modifier,
) {
    var result by remember(media.id) { mutableStateOf<Result<OnlineTrackCollection?>?>(null) }
    var attempt by remember(media.id) { mutableIntStateOf(0) }
    LaunchedEffect(media.id, attempt) {
        result = null
        result =
            onlineRead {
                when (media) {
                    is AlbumItem -> {
                        repository.getAlbum(media.id)?.let { OnlineTrackCollection(it.album, it.songs) }
                    }

                    is PlaylistItem -> {
                        if (media.isLocal) {
                            val songs =
                                database
                                    .dao()
                                    .playlistSongs(media.id)
                                    .first()
                                    .map { it.toSongItem() }
                            OnlineTrackCollection(media, songs)
                        } else {
                            val page = repository.completePlaylistPage(repository.getPlaylistPlaybackPage(media.id))
                            OnlineTrackCollection(
                                page.sections["header"]?.filterIsInstance<PlaylistItem>()?.firstOrNull() ?: media,
                                page.songs,
                            )
                        }
                    }

                    else -> {
                        null
                    }
                }
            }
    }

    val collection = result?.getOrNull()
    val header = collection?.media ?: media
    val songs = collection?.songs.orEmpty()
    LazyColumn(modifier, contentPadding = PaddingValues(bottom = 22.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item("collection-header") {
            Column(
                Modifier.fillMaxWidth().background(
                    Brush.verticalGradient(listOf(YumePurple.copy(alpha = .19f), Color.Transparent)),
                ),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OnlineBack(back)
                OnlineArtwork(
                    header.thumbnail ?: media.thumbnail,
                    Modifier.align(Alignment.CenterHorizontally).size(168.dp),
                    corner = 16.dp,
                )
                OnlineDetailTitle(header.title, subtitle = header.onlineSubtitle())
                OnlinePlaybackButtons(songs, onPlay)
            }
        }
        when {
            result == null -> {
                item("tracks-loading") { OnlineLoading() }
            }

            result?.isFailure == true || collection == null -> {
                item("tracks-error") { OnlineFeedback(R.string.yume_online_load_error) { attempt++ } }
            }

            songs.isEmpty() -> {
                item("tracks-empty") { OnlineFeedback(R.string.yume_no_songs) }
            }

            else -> {
                item("tracks-title") { OnlineSectionTitle(stringResource(R.string.songs), R.drawable.yume_icon_note) }
                onlineRows(songs, actions)
            }
        }
    }
}

@Composable
private fun OnlineBrowse(
    screen: OnlineDestination.Shelf,
    repository: YouTubeRepository,
    actions: OnlineMediaActions,
    back: () -> Unit,
    navigate: (OnlineDestination) -> Unit,
    modifier: Modifier,
) {
    val scope = rememberCoroutineScope()
    val model =
        remember(screen, repository, scope) {
            BrowseViewModel(
                screen.browseId,
                screen.params,
                screen.title,
                scope,
                repository,
                initialSection =
                    screen.entries.takeIf { it.isNotEmpty() }?.let {
                        HomeSection(
                            screen.title,
                            it,
                            browseId = screen.browseId,
                            params = screen.params,
                            continuation = screen.continuation,
                        )
                    },
            )
        }
    OnlineBrowsePage(screen.title, model, actions, back, navigate, modifier)
}

@Composable
private fun OnlineBrowsePage(
    title: String,
    model: BrowseViewModel,
    actions: OnlineMediaActions,
    back: () -> Unit,
    navigate: (OnlineDestination) -> Unit,
    modifier: Modifier,
) {
    val pageSections = model.page.sections
    val sections =
        remember(pageSections) {
            pageSections.mapNotNull { section ->
                val entries = section.items.filter(YTItem::isOnlineVisible)
                section.copy(items = entries).takeIf { entries.isNotEmpty() }
            }
        }
    LazyColumn(modifier, contentPadding = PaddingValues(bottom = 22.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item("browse-header") {
            Column {
                OnlineBack(back)
                OnlineDetailTitle(title)
            }
        }
        if (sections.size == 1) {
            onlineRows(sections.single().items, actions)
        } else {
            onlineBrowseShelves(sections, actions, navigate)
        }
        when {
            model.isLoading || model.isLoadingMore -> {
                item("browse-loading") { OnlineLoading() }
            }

            model.loadFailed -> {
                item("browse-error") { OnlineFeedback(R.string.yume_online_load_error, model::load) }
            }

            model.loadMoreFailed -> {
                item("browse-more-error") { OnlineFeedback(R.string.yume_online_load_error, model::loadMore) }
            }

            model.hasMore -> {
                item("browse-more") {
                    TextButton(onClick = model::loadMore, modifier = Modifier.fillMaxWidth().padding(OnlineInsets)) {
                        Text(stringResource(R.string.show_more))
                    }
                }
            }

            sections.isEmpty() -> {
                item("browse-empty") { OnlineFeedback(R.string.unavailable) }
            }
        }
    }
}

private fun LazyListScope.onlineBrowseShelves(
    sections: List<HomeSection>,
    actions: OnlineMediaActions,
    navigate: (OnlineDestination) -> Unit,
) {
    items(sections.size, key = { "browse-section-$it" }) { index ->
        val section = sections[index]
        OnlineCarousel(section.title, section.items.first().onlineIcon, section.items, actions) {
            navigate(section.asOnlineDestination())
        }
    }
}

@Composable
internal fun OnlineBack(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    YumeIconButton(
        R.drawable.yume_icon_back,
        stringResource(R.string.back),
        onClick,
        modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        glass = true,
    )
}

@Composable
internal fun OnlineDetailTitle(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String = "",
) {
    Column(modifier.fillMaxWidth().padding(OnlineInsets), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(
            title,
            Modifier.semantics { heading() },
            color = YumeText,
            style = MaterialTheme.typography.headlineLarge,
            fontWeight = FontWeight.Bold,
        )
        if (subtitle.isNotBlank()) {
            Text(subtitle, color = YumeMuted, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun OnlinePlaybackButtons(
    entries: List<SongItem>,
    onPlay: (List<SongItem>, Int, Boolean) -> Unit,
) {
    val queue = entries.filterNot(SongItem::isUnavailable)
    if (queue.isEmpty()) return
    val accent = LocalYumeAccent.current
    Row(
        Modifier.widthIn(max = 430.dp).fillMaxWidth().padding(OnlineInsets),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Button(
            onClick = { onPlay(queue, 0, queue.first().isYumeVideo()) },
            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
            colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = YumeBackground),
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
        ) {
            YumeIcon(R.drawable.yume_icon_play, size = 17.dp, color = YumeBackground)
            Text(stringResource(R.string.play), Modifier.padding(start = 5.dp))
        }
        OutlinedButton(
            onClick = {
                val shuffled = queue.shuffled()
                onPlay(shuffled, 0, shuffled.first().isYumeVideo())
            },
            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = YumeText),
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
        ) {
            YumeIcon(R.drawable.yume_icon_shuffle, size = 17.dp, color = accent)
            Text(stringResource(R.string.yume_online_shuffle), Modifier.padding(start = 5.dp))
        }
    }
}
