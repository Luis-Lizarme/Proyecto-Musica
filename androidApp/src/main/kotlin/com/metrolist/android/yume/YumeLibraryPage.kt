package com.metrolist.android.yume

import android.content.Context
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrolist.android.R
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.model.isVideoSong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.Collator

internal data class YumeFolder(
    val uri: Uri,
    val name: String,
    val enabled: Boolean,
    val count: Int,
)

internal class YumeLocalState(
    private val context: Context,
) {
    val library = YumeLibrary(context)
    var tracks by mutableStateOf(emptyList<YumeTrack>())
        private set
    var folders by mutableStateOf(emptyList<YumeFolder>())
        private set
    var scanning by mutableStateOf(false)
        private set

    private suspend fun readSnapshot() {
        val (found, info) =
            withContext(Dispatchers.IO) {
                val cache = library.cached()
                val tags = library.tags()
                val folders =
                    library.folders().map { folder ->
                        YumeFolder(folder, library.folderName(folder), library.isEnabled(folder), cache[folder.toString()].orEmpty().size)
                    }
                val collator = Collator.getInstance(context.resources.configuration.locales[0])
                val tracks =
                    folders
                        .asSequence()
                        .filter(YumeFolder::enabled)
                        .flatMap { cache[it.uri.toString()].orEmpty().asSequence() }
                        .distinctBy(YumeTrack::identity)
                        .map { tags[it.id]?.apply(it) ?: it }
                        .sortedWith(compareBy(collator, YumeTrack::title))
                        .toList()
                tracks to folders
            }
        folders = info
        tracks = found
    }

    suspend fun refresh(force: Boolean) {
        readSnapshot()
        scanning = true
        try {
            withContext(Dispatchers.IO) { library.scan(force) }
            readSnapshot()
        } finally {
            scanning = false
        }
    }

    suspend fun edit(
        track: YumeTrack,
        tags: YumeTrackTags,
        art: Uri?,
    ) {
        withContext(Dispatchers.IO) { library.edit(track, tags, art) }
        readSnapshot()
    }

    suspend fun saveArtwork(
        track: YumeTrack,
        image: ByteArray,
    ) {
        withContext(Dispatchers.IO) { library.saveArtwork(track, image) }
        readSnapshot()
    }

    fun register(tracks: List<YumeTrack>): List<SongItem> {
        YumePlaybackSources.registerTracks(context, tracks)
        return tracks.map { it.song(context) }
    }
}

private data class GenreTile(
    val label: Int,
    val icon: Int,
    val image: Int,
    val metadataTags: List<String> = emptyList(),
)

private val yumeGenres =
    listOf(
        GenreTile(R.string.yume_anime, R.drawable.yume_icon_music, R.drawable.yume_genre_anime),
        GenreTile(R.string.yume_genre_romantic, R.drawable.yume_icon_heart, R.drawable.yume_genre_jpop, listOf("romantic")),
        GenreTile(R.string.yume_genre_pop, R.drawable.yume_icon_music, R.drawable.yume_genre_anime),
        GenreTile(R.string.yume_jpop, R.drawable.yume_icon_disc, R.drawable.yume_genre_jpop),
        GenreTile(R.string.yume_genre_rock, R.drawable.yume_icon_guitar, R.drawable.yume_genre_rock),
        GenreTile(R.string.yume_genre_ballad, R.drawable.yume_icon_music, R.drawable.yume_genre_lofi, listOf("ballad", "balada")),
        GenreTile(R.string.yume_genre_salsa, R.drawable.yume_icon_music, R.drawable.yume_cover),
        GenreTile(
            R.string.yume_genre_reggaeton,
            R.drawable.yume_icon_bars,
            R.drawable.yume_genre_electronic,
            listOf("reggaeton", "reggaetón"),
        ),
        GenreTile(R.string.yume_genre_hiphop, R.drawable.yume_icon_music, R.drawable.yume_genre_rock, listOf("rap / hip hop")),
        GenreTile(R.string.yume_genre_jazz, R.drawable.yume_icon_disc, R.drawable.yume_genre_lofi),
        GenreTile(R.string.yume_genre_classical, R.drawable.yume_icon_music, R.drawable.yume_genre_ost, listOf("classical")),
        GenreTile(R.string.yume_genre_electronic, R.drawable.yume_icon_bars, R.drawable.yume_genre_electronic, listOf("electronic")),
        GenreTile(R.string.yume_genre_lofi, R.drawable.yume_icon_coffee, R.drawable.yume_genre_lofi),
        GenreTile(
            R.string.yume_genre_soundtrack,
            R.drawable.yume_icon_film,
            R.drawable.yume_genre_ost,
            listOf("ost / soundtrack", "soundtrack", "ost", "banda sonora"),
        ),
        GenreTile(R.string.yume_genre_empty, R.drawable.yume_icon_folder, R.drawable.yume_cover),
    )

@Composable
internal fun YumeLibraryPage(
    local: YumeLocalState,
    current: SongItem?,
    favorites: List<SongItem>,
    pickFolder: () -> Unit,
    onPlay: (List<SongItem>, Int, Boolean) -> Unit,
    onEdit: (YumeTrack) -> Unit,
    onLike: (SongItem) -> Unit,
    tuneFavorite: (SongItem) -> Unit,
) {
    var tab by rememberSaveable { mutableStateOf(0) }
    var query by rememberSaveable { mutableStateOf("") }
    var group by rememberSaveable { mutableStateOf<String?>(null) }
    var favoriteTab by rememberSaveable { mutableStateOf(0) }
    BackHandler(group != null) { group = null }

    val unknownArtist = stringResource(R.string.unknown_artist)
    val unknownAlbum = stringResource(R.string.yume_unknown_album)
    val noGenre = stringResource(R.string.yume_genre_empty)
    val genreGroups = yumeGenres.associateWith { stringResource(it.label) }
    val localizedGenres =
        buildMap {
            genreGroups.forEach { (tile, label) ->
                put(label.lowercase(), label)
                tile.metadataTags.forEach { put(it, label) }
            }
        }
    val liked = remember(favorites) { favorites.mapTo(hashSetOf(), SongItem::id) }
    val byId = remember(local.tracks) { local.tracks.associateBy(YumeTrack::id) }
    val filtered =
        remember(local.tracks, query) {
            local.tracks.filter { track ->
                listOf(track.title, track.artist, track.album, track.genre, track.folder).any { it?.contains(query.trim(), true) == true }
            }
        }
    val groups =
        when (tab) {
            1 -> {
                filtered.groupBy { it.album ?: unknownAlbum }
            }

            2 -> {
                filtered.groupBy { it.artist ?: unknownArtist }
            }

            3 -> {
                local.tracks.groupBy { track ->
                    val genre = track.genre ?: return@groupBy noGenre
                    localizedGenres[genre.lowercase()] ?: genre
                }
            }

            4 -> {
                filtered.groupBy(YumeTrack::folder)
            }

            else -> {
                emptyMap()
            }
        }
    val localFavorites = remember(favorites, byId) { favorites.mapNotNull { byId[it.id] } }
    val visible =
        when {
            tab == 5 -> {
                localFavorites
            }

            tab == 0 -> {
                filtered
            }

            group != null -> {
                groups.entries
                    .firstOrNull { it.key.equals(group, true) }
                    ?.value
                    .orEmpty()
            }

            else -> {
                emptyList()
            }
        }

    Column(Modifier.fillMaxSize()) {
        YumeHeading(stringResource(R.string.library), stringResource(R.string.yume_your_collection)) {
            YumeIconButton(R.drawable.yume_icon_plus, stringResource(R.string.yume_add_music_folder), pickFolder, glass = true)
        }
        YumeTabs(
            listOf(R.string.songs, R.string.albums, R.string.artists, R.string.genres, R.string.yume_folders, R.string.favorites),
            tab,
            {
                tab = it
                group = null
            },
            Modifier.padding(horizontal = 16.dp),
        )
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            if (tab in listOf(0, 1, 2, 4)) {
                item {
                    YumeInput(query, {
                        query = it
                        group = null
                    }, stringResource(R.string.search_songs))
                }
            }
            if (tab == 5) {
                item {
                    YumeTabs(listOf(R.string.yume_local_badge, R.string.search_online_short, R.string.yume_station_catalog), favoriteTab, {
                        favoriteTab =
                            it
                    })
                }
                if (favoriteTab == 0) {
                    item {
                        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).border(1.dp, YumeLine, RoundedCornerShape(18.dp))) {
                            Image(painterResource(R.drawable.yume_fav), null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
                            Box(
                                Modifier.matchParentSize().background(
                                    Brush.horizontalGradient(listOf(Color(0xDD121327), Color(0x330D0F26))),
                                ),
                            )
                            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                YumeIcon(R.drawable.yume_icon_heart)
                                Text(
                                    stringResource(R.string.yume_my_favorites),
                                    color = YumeText,
                                    fontSize = 24.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    pluralStringResource(R.plurals.song_count, localFavorites.size, localFavorites.size),
                                    color = YumeMuted,
                                    fontSize = 13.sp,
                                )
                                YumeButton(
                                    stringResource(R.string.yume_play_all),
                                    { onPlay(local.register(localFavorites), 0, false) },
                                    icon = R.drawable.yume_icon_play,
                                    primary = true,
                                    enabled = localFavorites.isNotEmpty(),
                                )
                            }
                        }
                    }
                } else {
                    val collection = favorites.filter { if (favoriteTab == 1) !it.id.isYumeSource() else it.id.isYumeRadio() }
                    if (collection.isEmpty()) item { YumeMessage(stringResource(R.string.yume_no_favorites)) }
                    items(collection, key = SongItem::id) { song ->
                        YumeRow(
                            song.title,
                            song.artists.joinToString { it.name },
                            song.thumbnail,
                            {
                                if (song.id.isYumeRadio()) {
                                    tuneFavorite(song)
                                } else {
                                    onPlay(collection, collection.indexOf(song), song.isYumeVideo())
                                }
                            },
                            active = current?.id == song.id,
                        ) { YumeHeart(true, { onLike(song) }) }
                    }
                }
            }
            if (group != null) {
                item { YumeButton(stringResource(R.string.back), { group = null }, icon = R.drawable.yume_icon_back) }
            }
            if (tab == 3 && group == null) {
                val names = genreGroups.values.map(String::lowercase).toSet()
                val extra = groups.keys.filterNot { it.lowercase() in names }
                val tiles =
                    genreGroups.entries.map { it.value to it.key } +
                        extra.map {
                            it to GenreTile(R.string.genres, R.drawable.yume_icon_music, R.drawable.yume_genre_electronic)
                        }
                items(tiles.chunked(2)) { pair ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        pair.forEach { (name, tile) ->
                            val count =
                                groups.entries
                                    .firstOrNull { it.key.equals(name, true) }
                                    ?.value
                                    ?.size ?: 0
                            Box(
                                Modifier
                                    .weight(1f)
                                    .aspectRatio(1.12f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .border(1.dp, YumeLine, RoundedCornerShape(12.dp))
                                    .clickable { group = name },
                                contentAlignment = Alignment.Center,
                            ) {
                                Image(painterResource(tile.image), null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
                                Box(
                                    Modifier.matchParentSize().background(
                                        Brush.verticalGradient(listOf(Color(0x4418152C), Color(0xF50C1020))),
                                    ),
                                )
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    YumeIcon(tile.icon, size = 29.dp)
                                    Text(name, color = YumeText, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                                    Text(
                                        pluralStringResource(R.plurals.song_count, count, count),
                                        color = Color(0xFFD5CDE7),
                                        fontSize = 12.sp,
                                    )
                                }
                            }
                        }
                        if (pair.size == 1) Box(Modifier.weight(1f))
                    }
                }
            } else if (tab in listOf(1, 2, 4) && group == null) {
                items(groups.entries.toList(), key = { it.key }) { (name, tracks) ->
                    YumeRow(
                        name,
                        pluralStringResource(R.plurals.song_count, tracks.size, tracks.size),
                        tracks.first().artworkForList(),
                        { group = name },
                    ) {
                        YumeIcon(R.drawable.yume_icon_chevron)
                    }
                }
                if (groups.isEmpty()) item { YumeMessage(stringResource(R.string.yume_no_songs)) }
            } else if (tab != 5 || favoriteTab == 0) {
                if (visible.isEmpty()) {
                    item {
                        YumeMessage(
                            stringResource(
                                if (local.scanning) {
                                    R.string.yume_scanning
                                } else if (tab ==
                                    5
                                ) {
                                    R.string.yume_no_favorites
                                } else {
                                    R.string.yume_no_songs
                                },
                            ),
                        )
                    }
                }
                items(visible, key = YumeTrack::id) { track ->
                    val context = LocalContext.current
                    YumeRow(
                        track.title,
                        listOfNotNull(
                            track.artist ?: unknownArtist,
                            track.durationSeconds?.let { yumeTime(it * 1000) },
                        ).joinToString(" · "),
                        track.artwork(context) ?: track.folderArtwork,
                        { onPlay(local.register(visible), visible.indexOf(track), false) },
                        active = current?.id == track.id,
                    ) {
                        YumeHeart(track.id in liked, { onLike(track.song(context)) })
                        YumeIconButton(R.drawable.yume_icon_more, stringResource(R.string.yume_edit_track), { onEdit(track) })
                    }
                }
            }
        }
    }
}

@Composable
private fun YumeTrack.artworkForList() = artwork(LocalContext.current) ?: folderArtwork

internal fun SongItem.isYumeVideo(): Boolean = !id.isYumeSource() && isVideoSong
