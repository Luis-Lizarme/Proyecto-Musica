package com.metrolist.android.yume

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import com.metrolist.android.R
import com.metrolist.android.playback.PlayerConnection
import com.metrolist.shared.model.SongItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.Normalizer
import java.util.Locale

private val radioBackground = Color(0xFF100E22)
private val radioAccent = Color(0xFFFF66DA)

private fun String.radioSearchKey(): String =
    Normalizer.normalize(this, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").lowercase(Locale.ROOT)

@Composable
internal fun YumeRadioPage(
    radio: YumeRadio,
    player: PlayerConnection,
    current: SongItem?,
    audio: YumeAudioState,
    favorites: List<SongItem>,
    onLike: (SongItem) -> Unit,
    onTool: (YumeTool) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val notesStore = remember(context) { YumeRadioNotes(context) }
    var page by rememberSaveable { mutableIntStateOf(0) }
    var filter by rememberSaveable { mutableIntStateOf(0) }
    var query by rememberSaveable { mutableStateOf("") }
    var notesQuery by rememberSaveable { mutableStateOf("") }
    var directory by remember { mutableStateOf(emptyList<YumeStation>()) }
    var manual by remember { mutableStateOf(emptyList<YumeStation>()) }
    var notes by remember { mutableStateOf(emptyList<YumeNote>()) }
    var featured by remember { mutableStateOf(emptyList<YumeStation>()) }
    var custom by remember { mutableStateOf(false) }
    var refresh by remember { mutableIntStateOf(0) }
    var directoryLoading by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<YumeNote?>(null) }
    var deleting by remember { mutableStateOf(emptySet<String>()) }
    var selected by remember { mutableStateOf(emptySet<String>()) }
    var selecting by remember { mutableStateOf(false) }
    var noteOptions by remember { mutableStateOf(false) }
    var noteFileError by remember { mutableStateOf(false) }
    var descending by rememberSaveable { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    var detectionStatus by remember { mutableStateOf<Int?>(null) }
    val playing by player.isPlaying.collectAsState()
    val loading by player.isPlaybackLoading.collectAsState()
    val playerError by player.loadError.collectAsState()
    val tuned = current?.id?.takeIf(String::isYumeRadio)
    val saved = remember(favorites, context) { favorites.mapNotNull { YumePlaybackSources.station(context, it) } }
    val liked = remember(favorites) { favorites.mapTo(hashSetOf(), SongItem::id) }
    val stations = remember(featured, directory, manual, saved) { (featured + manual + saved + directory).distinctBy(YumeStation::url) }
    val active = stations.firstOrNull { it.mediaId() == tuned } ?: current?.let { YumePlaybackSources.station(context, it) }
    val visible =
        remember(stations, filter, query, liked) {
            val term = query.trim().radioSearchKey()
            stations.filter { station ->
                val matchesFilter =
                    when (filter) {
                        1 -> station.country.equals("PE", true)
                        2 -> station.tags.contains("Anime", true)
                        3 -> station.tags.contains("j-pop", true) || station.tags.contains("jpop", true)
                        4 -> station.mediaId() in liked
                        else -> true
                    }
                matchesFilter && listOf(station.name, station.tags, station.country).any { it.radioSearchKey().contains(term) }
            }
        }

    fun tune(
        station: YumeStation,
        collection: List<YumeStation>,
    ) {
        val lineup = collection.takeIf { station in it } ?: listOf(station)
        val songs = lineup.map { YumePlaybackSources.registerStation(context, it) }
        player.playQueue(songs, lineup.indexOf(station), finite = true, shuffleModeEnabled = false)
        page = 0
    }

    fun saveNotes(
        updated: List<YumeNote>,
        onSaved: () -> Unit,
    ) {
        scope.launch {
            try {
                notes = withContext(Dispatchers.IO) { notesStore.write(updated) }
                onSaved()
            } catch (failure: CancellationException) {
                throw failure
            } catch (_: Exception) {
                error = true
            }
        }
    }

    val label = stringResource(R.string.yume_notes)

    fun copy(items: List<YumeNote>) {
        val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return
        clipboard.setPrimaryClip(ClipData.newPlainText(label, YumeRadioNotes.plainText(items)))
    }

    val exportText =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
            if (uri != null) {
                scope.launch {
                    try {
                        withContext(Dispatchers.IO) { notesStore.export(uri, asJson = false) }
                    } catch (failure: CancellationException) {
                        throw failure
                    } catch (_: Exception) {
                        noteFileError = true
                    }
                }
            }
        }
    val exportJson =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
            if (uri != null) {
                scope.launch {
                    try {
                        withContext(Dispatchers.IO) { notesStore.export(uri, asJson = true) }
                    } catch (failure: CancellationException) {
                        throw failure
                    } catch (_: Exception) {
                        noteFileError = true
                    }
                }
            }
        }
    val importJson =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                scope.launch {
                    try {
                        notes = withContext(Dispatchers.IO) { notesStore.merge(uri) }
                        selected = emptySet()
                        selecting = false
                    } catch (failure: CancellationException) {
                        throw failure
                    } catch (_: Exception) {
                        noteFileError = true
                    }
                }
            }
        }

    val country =
        context.resources.configuration.locales[0]
            .country
    LaunchedEffect(radio) {
        val data =
            withContext(Dispatchers.IO) {
                radio.featuredStations() to radio.manual()
            }
        featured = data.first
        manual = data.second
        try {
            notes = withContext(Dispatchers.IO) { notesStore.read() }
        } catch (failure: CancellationException) {
            throw failure
        } catch (_: Exception) {
            noteFileError = true
        }
    }
    LaunchedEffect(radio, page == 1, refresh) {
        if (page != 1) return@LaunchedEffect
        directoryLoading = true
        try {
            directory = withContext(Dispatchers.IO) { radio.cachedDirectory() }
            directory = radio.directory(country, refresh > 0)
        } finally {
            directoryLoading = false
        }
    }
    BackHandler(page != 0 || selecting) {
        if (selecting) {
            selected = emptySet()
            selecting = false
        } else {
            page = 0
        }
    }
    Column(Modifier.fillMaxSize().background(radioBackground)) {
        when (page) {
            0 -> {
                val live = tuned != null && playing
                val levels = rememberYumeSpectrum(live && audio.animated)
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    val width = maxWidth
                    val cover = (width * .52f).coerceIn(158.dp, 275.dp)
                    val vignette = (width * 1.1f).coerceIn(350.dp, 560.dp)
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                        Box(Modifier.fillMaxWidth()) {
                            Image(
                                painterResource(R.drawable.yume_radio),
                                null,
                                Modifier.fillMaxWidth().height(vignette),
                                contentScale = ContentScale.Crop,
                            )
                            Box(
                                Modifier.fillMaxWidth().height(vignette).background(
                                    Brush.verticalGradient(
                                        0f to Color(0x50100E22),
                                        .31f to Color(0x1C100E22),
                                        .71f to Color(0xA0100E22),
                                        1f to radioBackground,
                                    ),
                                ),
                            )
                            Column(
                                Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 15.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    YumeIconButton(
                                        R.drawable.yume_icon_list,
                                        stringResource(R.string.yume_station_catalog),
                                        { page = 1 },
                                        glass = true,
                                    )
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        YumeIcon(R.drawable.yume_icon_antenna, color = radioAccent, size = 25.dp)
                                        Text(
                                            stringResource(R.string.yume_radio_brand),
                                            color = YumeText,
                                            fontSize = 25.sp,
                                            fontWeight = FontWeight.Black,
                                        )
                                        Text(
                                            stringResource(R.string.yume_radio_label).uppercase(),
                                            color = radioAccent,
                                            fontSize = 25.sp,
                                            fontWeight = FontWeight.Black,
                                        )
                                    }
                                    YumeIconButton(R.drawable.yume_icon_plus, stringResource(R.string.yume_add_station), {
                                        error = false
                                        custom =
                                            true
                                    }, glass = true)
                                }
                                Spacer(Modifier.height((width * .19f).coerceIn(64.dp, 116.dp)))
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(9.dp),
                                    verticalAlignment = Alignment.Bottom,
                                ) {
                                    YumeWave(levels, 7, Modifier.weight(1f).height(90.dp))
                                    val shape = RoundedCornerShape(22.dp)
                                    RadioArtwork(
                                        active,
                                        Modifier
                                            .size(cover)
                                            .shadow(18.dp, shape, ambientColor = radioAccent, spotColor = radioAccent)
                                            .clip(shape)
                                            .border(1.5.dp, Color(0xFFF38CDF), shape),
                                        hero = true,
                                    )
                                    YumeWave(levels, 7, Modifier.weight(1f).height(90.dp), reversed = true)
                                }
                                Spacer(Modifier.height(15.dp))
                                val status =
                                    when {
                                        tuned == null -> R.string.yume_radio_ready
                                        playerError != null -> R.string.yume_radio_error
                                        live -> R.string.yume_radio_live
                                        loading -> R.string.loading
                                        else -> R.string.yume_radio_paused
                                    }
                                Row(
                                    Modifier.background(Color(0xFF472144), CircleShape).padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Box(Modifier.size(7.dp).background(if (live) radioAccent else Color(0xFFA77CA9), CircleShape))
                                    Text(
                                        stringResource(status).uppercase(),
                                        color = Color(0xFFFFE2FA),
                                        letterSpacing = 1.1.sp,
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                                Text(
                                    active?.name ?: stringResource(R.string.yume_radio_title),
                                    Modifier.padding(top = 4.dp),
                                    color = YumeText,
                                    fontSize = 27.sp,
                                    fontWeight = FontWeight.Black,
                                    textAlign = TextAlign.Center,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                active?.tags?.takeIf(String::isNotBlank)?.let {
                                    Text(it, color = YumeMuted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                YumeWave(levels, 19, Modifier.width(166.dp).height(34.dp).padding(top = 7.dp))
                                val canSkipNext by player.canSkipNext.collectAsState()
                                val canSkipPrevious by player.canSkipPrevious.collectAsState()
                                Row(
                                    Modifier.fillMaxWidth().padding(bottom = 14.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    YumeIconButton(R.drawable.yume_icon_radio, stringResource(R.string.yume_station_catalog), { page = 1 })
                                    YumeIconButton(
                                        R.drawable.yume_icon_prev,
                                        stringResource(R.string.previous),
                                        player::skipToPrevious,
                                        enabled =
                                            tuned != null && canSkipPrevious,
                                    )
                                    YumePlayButton(live, player::togglePlayPause, radio = true, enabled = tuned != null)
                                    YumeIconButton(
                                        R.drawable.yume_icon_next,
                                        stringResource(R.string.next),
                                        player::skipToNext,
                                        enabled =
                                            tuned != null && canSkipNext,
                                    )
                                    YumeHeart(tuned in liked, { current?.let(onLike) }, enabled = tuned != null)
                                }
                                YumeToolBar(audio, player, onTool)
                            }
                        }
                        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                            Row(
                                Modifier.fillMaxWidth().padding(top = 13.dp, bottom = 15.dp),
                                horizontalArrangement = Arrangement.spacedBy(9.dp),
                            ) {
                                YumeButton(stringResource(R.string.yume_detect_song), {
                                    val station = active
                                    val id = tuned
                                    detectionStatus = if (id != null) R.string.yume_recognizing else R.string.yume_radio_no_metadata
                                    if (station != null && id != null) {
                                        scope.launch {
                                            val track =
                                                player.currentRadioTrackTitle()?.let { title ->
                                                    val fields = title.split(" - ", limit = 2)
                                                    if (fields.size == 2) fields[1] to fields[0] else title to ""
                                                } ?: radio.broadcastTrack(station)
                                            if (player.currentSong.value?.id != id) {
                                                detectionStatus = null
                                            } else if (track != null) {
                                                detectionStatus = null
                                                editing = YumeNote(title = track.first, artist = track.second, station = station.name)
                                            } else {
                                                detectionStatus = R.string.yume_radio_no_metadata
                                                editing = YumeNote(station = station.name)
                                            }
                                        }
                                    }
                                }, Modifier.weight(1f), R.drawable.yume_icon_search, enabled = tuned != null)
                                YumeButton(
                                    stringResource(R.string.yume_notes),
                                    { page = 2 },
                                    Modifier.weight(1f),
                                    R.drawable.yume_icon_note,
                                )
                            }
                            detectionStatus?.let { Text(stringResource(it), color = YumeMuted, fontSize = 12.sp) }
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Row(
                                    Modifier.weight(1f),
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    YumeIcon(R.drawable.yume_icon_antenna, size = 18.dp, color = radioAccent)
                                    Text(
                                        stringResource(R.string.yume_featured_heading),
                                        color = YumeText,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                                YumeButton(stringResource(R.string.yume_view_all), { page = 1 })
                            }
                            LazyRow(
                                Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 22.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                items(featured, key = YumeStation::url) { station ->
                                    val shape = RoundedCornerShape(11.dp)
                                    Column(
                                        Modifier
                                            .width(74.dp)
                                            .clip(shape)
                                            .border(
                                                1.dp,
                                                if (tuned ==
                                                    station.mediaId()
                                                ) {
                                                    radioAccent
                                                } else {
                                                    YumeLine
                                                },
                                                shape,
                                            ).background(Color(0xFF211935))
                                            .clickable { tune(station, featured) }
                                            .padding(5.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        RadioArtwork(station, Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(9.dp)))
                                        Text(
                                            station.name,
                                            color = YumeText,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            textAlign = TextAlign.Center,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            1 -> {
                RadioSubhead(stringResource(R.string.yume_station_catalog), { page = 0 }, R.string.yume_add_station, {
                    error = false
                    custom =
                        true
                })
                Column(Modifier.padding(horizontal = 16.dp)) {
                    YumeInput(query, { query = it }, stringResource(R.string.yume_search_stations))
                    YumeTabs(
                        listOf(
                            R.string.all,
                            R.string.yume_peru,
                            R.string.yume_anime,
                            R.string.yume_jpop,
                            R.string.favorites,
                        ),
                        filter,
                        {
                            filter =
                                it
                        },
                    )
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            pluralStringResource(R.plurals.yume_station_count, visible.size, visible.size),
                            Modifier.weight(1f),
                            color = YumeMuted,
                            fontSize = 12.sp,
                        )
                        YumeIconButton(
                            R.drawable.yume_icon_repeat,
                            stringResource(R.string.refresh),
                            { refresh++ },
                            enabled = !directoryLoading,
                        )
                    }
                }
                LazyColumn(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (visible.isEmpty()) {
                        item {
                            YumeMessage(
                                stringResource(if (directoryLoading) R.string.loading else R.string.yume_no_stations),
                            )
                        }
                    }
                    items(visible, key = YumeStation::url) { station ->
                        val shape = RoundedCornerShape(13.dp)
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(shape)
                                .background(
                                    Color(
                                        if (station.mediaId() ==
                                            tuned
                                        ) {
                                            0xFF3A1F3B
                                        } else {
                                            0xFF1B172B
                                        },
                                    ),
                                ).border(1.dp, YumeLine, shape)
                                .clickable { tune(station, visible) }
                                .padding(7.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioArtwork(station, Modifier.size(49.dp).clip(RoundedCornerShape(8.dp)))
                            YumeRowText(station.name, station.tags, Modifier.weight(1f), station.mediaId() == tuned)
                            YumeHeart(station.mediaId() in liked, { onLike(YumePlaybackSources.registerStation(context, station)) })
                            if (station in manual) {
                                YumeIconButton(R.drawable.yume_icon_x, stringResource(R.string.yume_remove_station), {
                                    scope.launch {
                                        manual = withContext(Dispatchers.IO) { radio.remove(station) }
                                    }
                                })
                            }
                        }
                    }
                }
            }

            else -> {
                RadioSubhead(stringResource(R.string.yume_notes), { page = 0 }, R.string.yume_note_new, {
                    error = false
                    editing =
                        YumeNote(station = active?.name.orEmpty())
                })
                val term = notesQuery.radioSearchKey().trim()
                val filtered =
                    notes
                        .filter { it.title.radioSearchKey().contains(term) || it.artist.radioSearchKey().contains(term) }
                        .sortedBy { it.title.radioSearchKey() }
                        .let { if (descending) it.asReversed() else it }
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.weight(1f)) {
                        YumeInput(notesQuery, { notesQuery = it }, stringResource(R.string.yume_note_search))
                    }
                    YumeButton(
                        stringResource(if (descending) R.string.yume_sort_za else R.string.yume_sort_az),
                        { descending = !descending },
                    )
                    YumeIconButton(R.drawable.yume_icon_more, stringResource(R.string.more), { noteOptions = true }, glass = true)
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        pluralStringResource(R.plurals.yume_notes_count, filtered.size, filtered.size),
                        Modifier.weight(1f),
                        color = YumeMuted,
                        fontSize = 12.sp,
                    )
                    YumeButton(stringResource(R.string.yume_select), { selecting = true }, enabled = notes.isNotEmpty())
                }
                LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (filtered.isEmpty()) item { YumeMessage(stringResource(R.string.yume_notes_empty)) }
                    items(filtered, key = YumeNote::id) { note ->
                        val picked = note.id in selected
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(
                                    RoundedCornerShape(12.dp),
                                ).background(if (picked) Color(0xFF3A1F3B) else Color(0xFF1B172B))
                                .combinedClickable(
                                    onClick = {
                                        if (selecting) {
                                            selected = if (picked) selected - note.id else selected + note.id
                                        } else {
                                            error = false
                                            editing = note
                                        }
                                    },
                                    onLongClick = {
                                        selecting = true
                                        selected = selected + note.id
                                    },
                                ).padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            YumeIcon(R.drawable.yume_icon_note, color = radioAccent)
                            YumeRowText(
                                note.title,
                                listOf(note.artist, note.station, note.note).filter(String::isNotBlank).joinToString(" · "),
                                Modifier.weight(1f),
                                picked,
                            )
                            if (!selecting) {
                                YumeIconButton(R.drawable.yume_icon_more, stringResource(R.string.more), {
                                    selected = setOf(note.id)
                                    selecting =
                                        true
                                })
                            }
                        }
                    }
                }
                if (selecting) {
                    Row(
                        Modifier.fillMaxWidth().background(Color(0xFF241A35)).padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            pluralStringResource(R.plurals.yume_selection_count, selected.size, selected.size),
                            Modifier.weight(1f),
                            color = YumeText,
                            fontSize = 12.sp,
                        )
                        YumeIconButton(R.drawable.yume_icon_list, stringResource(R.string.select_all), {
                            selected =
                                filtered.mapTo(hashSetOf(), YumeNote::id)
                        })
                        YumeIconButton(R.drawable.yume_icon_copy, stringResource(R.string.copied), {
                            copy(notes.filter { it.id in selected })
                        }, enabled = selected.isNotEmpty())
                        YumeIconButton(
                            R.drawable.yume_icon_trash,
                            stringResource(R.string.remove),
                            { deleting = selected },
                            enabled = selected.isNotEmpty(),
                        )
                        YumeIconButton(R.drawable.yume_icon_x, stringResource(R.string.close), {
                            selected = emptySet()
                            selecting = false
                        })
                    }
                }
            }
        }
    }

    if (custom) {
        var name by rememberSaveable { mutableStateOf("") }
        var url by rememberSaveable { mutableStateOf("") }
        var logo by rememberSaveable { mutableStateOf("") }
        YumeDialog(stringResource(R.string.yume_add_station), { custom = false }) {
            YumeInput(name, { name = it }, stringResource(R.string.yume_station_name))
            YumeInput(url, { url = it }, stringResource(R.string.yume_station_address))
            YumeInput(logo, { logo = it }, stringResource(R.string.yume_station_logo))
            if (error) Text(stringResource(R.string.yume_station_invalid), color = radioAccent, fontSize = 12.sp)
            YumeButton(stringResource(R.string.save), {
                scope.launch {
                    val updated = withContext(Dispatchers.IO) { radio.add(name, url, logo) }
                    if (updated == null) {
                        error = true
                    } else {
                        manual = updated
                        tune(updated.last(), updated)
                        custom = false
                        page = 0
                    }
                }
            }, Modifier.fillMaxWidth(), primary = true, enabled = name.isNotBlank() && url.isNotBlank())
        }
    }
    editing?.let { note ->
        var title by rememberSaveable(note.id) { mutableStateOf(note.title) }
        var artist by rememberSaveable(note.id) { mutableStateOf(note.artist) }
        var body by rememberSaveable(note.id) { mutableStateOf(note.note) }
        YumeDialog(stringResource(R.string.yume_note_new), { editing = null }) {
            YumeInput(title, { title = it }, stringResource(R.string.title))
            YumeInput(artist, { artist = it }, stringResource(R.string.artist))
            YumeInput(body, { body = it }, stringResource(R.string.yume_note_body))
            if (error) Text(stringResource(R.string.yume_radio_update_error), color = radioAccent, fontSize = 12.sp)
            YumeButton(stringResource(R.string.save), {
                val update = note.copy(title = title.trim(), artist = artist.trim(), note = body.trim())
                saveNotes(notes.filterNot { it.id == update.id } + update) { editing = null }
            }, Modifier.fillMaxWidth(), primary = true, enabled = title.isNotBlank())
        }
    }
    if (noteOptions) {
        YumeDialog(stringResource(R.string.yume_notes), { noteOptions = false }) {
            YumeButton(stringResource(R.string.export_as_format, "TXT"), {
                exportText.launch("radio_notes.txt")
                noteOptions = false
            }, Modifier.fillMaxWidth())
            YumeButton(stringResource(R.string.export_as_format, "JSON"), {
                exportJson.launch("radio_notes.json")
                noteOptions = false
            }, Modifier.fillMaxWidth())
            YumeButton(stringResource(R.string.import_from_file), {
                importJson.launch(arrayOf("application/json", "text/plain"))
                noteOptions = false
            }, Modifier.fillMaxWidth())
            YumeButton(stringResource(R.string.remove_all), {
                deleting = notes.mapTo(hashSetOf(), YumeNote::id)
                noteOptions = false
            }, Modifier.fillMaxWidth(), enabled = notes.isNotEmpty())
        }
    }
    if (noteFileError) {
        YumeDialog(stringResource(R.string.yume_notes), { noteFileError = false }) {
            Text(stringResource(R.string.yume_radio_update_error), color = YumeMuted, fontSize = 13.sp)
        }
    }
    if (deleting.isNotEmpty()) {
        YumeDialog(pluralStringResource(R.plurals.yume_delete_notes, deleting.size, deleting.size), { deleting = emptySet() }) {
            YumeButton(stringResource(R.string.remove), {
                saveNotes(notes.filterNot { it.id in deleting }) {
                    deleting = emptySet()
                    selected = emptySet()
                    selecting = false
                }
            }, Modifier.fillMaxWidth(), primary = true)
        }
    }
}

@Composable
private fun RadioSubhead(
    title: String,
    onBack: () -> Unit,
    action: Int,
    onAction: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        YumeIconButton(R.drawable.yume_icon_back, stringResource(R.string.back), onBack, glass = true)
        Text(
            title,
            Modifier.weight(1f),
            color = YumeText,
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
        YumeIconButton(R.drawable.yume_icon_plus, stringResource(action), onAction, glass = true)
    }
}

@Composable
private fun RadioArtwork(
    station: YumeStation?,
    modifier: Modifier,
    hero: Boolean = false,
) {
    var loaded by remember(station?.logo) { mutableStateOf(false) }
    Box(
        modifier.background(Brush.radialGradient(listOf(Color(0xFF743975), Color(0xFF251947), Color(0xFF161326)))),
        contentAlignment = Alignment.Center,
    ) {
        if (!loaded) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)) {
                YumeIcon(R.drawable.yume_icon_antenna, size = if (hero) 45.dp else 22.dp, color = Color(0xFFFFC2F4))
                if (hero) {
                    Text(
                        station?.name ?: stringResource(R.string.yume_radio_title),
                        Modifier.padding(horizontal = 8.dp),
                        color = Color(0xFFFFC2F4),
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
        station?.logo?.let { url ->
            AsyncImage(url, null, Modifier.matchParentSize(), contentScale = ContentScale.Fit, onState = {
                loaded =
                    it is AsyncImagePainter.State.Success
            })
        }
    }
}
