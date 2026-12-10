package com.metrolist.android.yume

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.metrolist.android.R
import com.metrolist.android.locale.AppLocale
import com.metrolist.android.playback.PlayerConnection
import com.metrolist.android.playback.resolveIncomingPlaybackSong
import com.metrolist.android.ui.IncomingDestination
import com.metrolist.android.ui.toIncomingDestination
import com.metrolist.shared.db.MusicDatabase
import com.metrolist.shared.model.SearchFilter
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.settings.Settings
import com.metrolist.shared.state.GlobalYouTubeRepository
import com.metrolist.shared.state.SongLikeState
import com.metrolist.shared.utils.BlockScreenshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

private enum class Page(
    val label: Int,
    val icon: Int,
) {
    Player(R.string.yume_player, R.drawable.yume_icon_home),
    Library(R.string.library, R.drawable.yume_icon_music),
    Online(R.string.yume_online_name, R.drawable.yume_icon_globe),
    Radio(R.string.yume_radio_label, R.drawable.yume_icon_radio),
    Settings(R.string.settings, R.drawable.yume_icon_settings),
}

@Composable
internal fun YumeApp(
    incoming: Intent?,
    preparedSong: Deferred<SongItem>?,
    onIntentConsumed: (Intent) -> Unit,
    player: PlayerConnection = koinInject(),
    database: MusicDatabase = koinInject(),
) {
    if (Settings.shared.blockScreenshots) BlockScreenshots()
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val application = context.applicationContext
    val local = remember(application) { YumeLocalState(application) }
    val radio = remember(application) { YumeRadio(application) }
    val covers = remember(application) { YumeCovers(application) }
    val audio = remember(player) { YumeAudioState(player) }
    var page by rememberSaveable { mutableStateOf(Page.Player) }
    var tool by rememberSaveable { mutableStateOf<YumeTool?>(null) }
    var queue by rememberSaveable { mutableStateOf(false) }
    var incomingQuery by rememberSaveable { mutableStateOf<String?>(null) }
    var scanVersion by remember { mutableIntStateOf(0) }
    var forceScan by remember { mutableStateOf(false) }
    var folderFailure by remember { mutableStateOf(false) }
    var edit by remember { mutableStateOf<YumeTrack?>(null) }
    val screenState = rememberSaveableStateHolder()
    val onlineExplore = rememberOnlineExploreState()
    val current by player.currentSong.collectAsState()
    val playing by player.isPlaying.collectAsState()
    val activeQueue by player.queueSongs.collectAsState()
    var previousMusic by remember { mutableStateOf<SongItem?>(null) }
    var previousMusicQueue by remember { mutableStateOf(emptyList<SongItem>()) }
    val favorites by SongLikeState.likedSongs.collectAsState()
    val liked = remember(favorites) { favorites.mapTo(hashSetOf(), SongItem::id) }
    val radioOwnsPlayback = current?.id?.isYumeRadio() == true
    val musicActive = current != null && !radioOwnsPlayback
    val music = if (radioOwnsPlayback) previousMusic else current
    val currentTrack =
        remember(music?.id, local.tracks) {
            if (music == null) local.tracks.firstOrNull() else local.tracks.firstOrNull { it.id == music.id }
        }
    val displayed = currentTrack?.song(context) ?: music
    LaunchedEffect(current, activeQueue) {
        val song = current ?: return@LaunchedEffect
        if (!song.id.isYumeRadio()) {
            previousMusic = song
            val musicQueue = activeQueue.filterNot { it.id.isYumeRadio() }
            if (musicQueue.any { it.id == song.id }) previousMusicQueue = musicQueue
        }
    }
    val provider = stringResource(R.string.youtube_music)
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val canRequestNotification =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED

    fun rescan(force: Boolean = false) {
        forceScan = forceScan || force
        scanVersion++
    }

    val folderPicker =
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val intent = result.data
            val uri = intent?.data
            if (result.resultCode == Activity.RESULT_OK && uri != null) {
                try {
                    local.library.addFolder(uri, intent.flags)
                    rescan()
                } catch (_: Exception) {
                    folderFailure = true
                }
            }
        }
    val pickFolder: () -> Unit = {
        folderPicker.launch(
            Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).addFlags(
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                    Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or Intent.FLAG_GRANT_PREFIX_URI_PERMISSION,
            ),
        )
    }
    DisposableEffect(owner) {
        val observer =
            LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) rescan()
            }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(scanVersion) {
        val force = forceScan
        try {
            local.refresh(force)
            if (force) forceScan = false
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            forceScan = false
            folderFailure = true
        }
    }

    fun navigate(target: Page) {
        page = target
    }

    fun play(
        songs: List<SongItem>,
        index: Int,
    ) {
        if (index !in songs.indices) return
        player.playQueue(songs, index, finite = songs[index].id.isYumeSource())
        if (songs[index].id.isYumeRadio()) navigate(Page.Radio)
    }

    // Yume's music player uses artwork even when the selected catalog entry is a video.
    val onTrackSelected: (List<SongItem>, Int, Boolean) -> Unit = { songs, index, _ -> play(songs, index) }

    fun toggleMusic() {
        if (musicActive) {
            player.togglePlayPause()
        } else if (currentTrack != null) {
            val tracks = local.register(local.tracks)
            play(tracks, tracks.indexOfFirst { it.id == currentTrack.id })
        } else if (displayed != null) {
            val songs = previousMusicQueue.takeIf { entries -> entries.any { it.id == displayed.id } } ?: listOf(displayed)
            play(songs, songs.indexOfFirst { it.id == displayed.id })
        } else {
            pickFolder()
        }
    }

    fun toggleFavorite(song: SongItem) {
        val track = local.tracks.find { it.id == song.id }
        if (track != null) local.register(listOf(track))
        scope.launch { SongLikeState.toggleLike(song) }
    }

    LaunchedEffect(incoming) {
        val intent = incoming ?: return@LaunchedEffect
        val destination = intent.toIncomingDestination()
        val repository = GlobalYouTubeRepository.instance
        AppLocale.applyContentRegion(context)
        when (destination) {
            IncomingDestination.Library, IncomingDestination.Downloads -> {
                navigate(Page.Library)
            }

            IncomingDestination.Settings, IncomingDestination.Login -> {
                navigate(Page.Settings)
            }

            IncomingDestination.Player -> {
                navigate(if (current?.id?.isYumeRadio() == true) Page.Radio else Page.Player)
            }

            is IncomingDestination.Search -> {
                incomingQuery = destination.query.orEmpty()
                navigate(Page.Online)
            }

            is IncomingDestination.PlaySearch -> {
                incomingQuery = destination.query
                navigate(Page.Online)
                val songs = repository.searchFiltered(destination.query, SearchFilter.SONG).items.filterIsInstance<SongItem>()
                if (songs.isNotEmpty()) play(songs, 0)
            }

            is IncomingDestination.PlayVideo -> {
                val song =
                    preparedSong?.await() ?: resolveIncomingPlaybackSong(
                        videoId = destination.videoId,
                        fallbackArtist = provider,
                        loadMetadata = repository::getSongMetadata,
                        loadPlayerInformation = repository::getSongPlayerInformation,
                    )
                player.playSong(song, "", startPositionMs = destination.startPositionMs)
                navigate(Page.Player)
            }

            else -> {
                Unit
            }
        }
        onIntentConsumed(intent)
    }
    LaunchedEffect(context) {
        AppLocale.applyContentRegion(context)
    }
    LaunchedEffect(currentTrack?.id, musicActive, playing, covers.automatic, covers.wifi, covers.priority) {
        val track = currentTrack ?: return@LaunchedEffect
        if (!musicActive || !playing || !covers.shouldSearch(track)) return@LaunchedEffect
        try {
            val match = covers.search(track, manual = false).firstOrNull() ?: return@LaunchedEffect
            local.saveArtwork(track, covers.download(match.url))
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            // Music can play while the external artwork catalogs are unavailable.
        }
    }

    BackHandler {
        navigate(if (page == Page.Player) Page.Library else Page.Player)
    }

    val accent =
        when (audio.accent) {
            1 -> Color(0xFFB692FF)
            2 -> Color(0xFF61E2EE)
            else -> YumePink
        }
    MaterialTheme(
        colorScheme = YumeDarkColors.copy(primary = accent),
        typography =
            Typography(
                bodyLarge = MaterialTheme.typography.bodyLarge.copy(lineHeight = TextUnit.Unspecified, letterSpacing = 0.sp),
            ),
    ) {
        CompositionLocalProvider(LocalYumeAccent provides accent) {
            val openTool: (YumeTool) -> Unit = { tool = it }
            Column(
                Modifier
                    .fillMaxSize()
                    .background(YumePage)
                    .windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.displayCutout).union(WindowInsets.navigationBars))
                    .imePadding(),
            ) {
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    screenState.SaveableStateProvider(page.name) {
                        when (page) {
                            Page.Player -> {
                                YumePlayerPage(
                                    player,
                                    displayed,
                                    musicActive,
                                    audio,
                                    displayed?.id in liked,
                                    openLibrary = { navigate(Page.Library) },
                                    pickFolder = pickFolder,
                                    editCover = currentTrack?.let { track -> { edit = track } },
                                    onPlay = ::toggleMusic,
                                    onLike = { displayed?.let(::toggleFavorite) },
                                    onTool = openTool,
                                    onQueue = { queue = true },
                                )
                            }

                            Page.Library -> {
                                YumeLibraryPage(local, displayed, favorites, pickFolder, onTrackSelected, { edit = it }, ::toggleFavorite, {
                                    play(listOf(it), 0)
                                })
                            }

                            Page.Online -> {
                                YumeOnlinePage(
                                    onlineExplore,
                                    player,
                                    database,
                                    displayed,
                                    liked,
                                    incomingQuery,
                                    onTrackSelected,
                                    ::toggleFavorite,
                                )
                            }

                            Page.Radio -> {
                                YumeRadioPage(radio, player, current, audio, favorites, ::toggleFavorite, openTool)
                            }

                            Page.Settings -> {
                                YumeSettingsPage(
                                    local,
                                    audio,
                                    covers,
                                    pickFolder,
                                    refresh = { rescan(true) },
                                    onFolderEnabled = { folder, enabled ->
                                        local.library.setEnabled(folder.uri, enabled)
                                        rescan()
                                    },
                                    onRemoveFolder = { folder ->
                                        try {
                                            local.library.removeFolder(folder.uri)
                                            rescan()
                                        } catch (_: Exception) {
                                            folderFailure = true
                                        }
                                    },
                                    onRecursive = {
                                        local.library.includeSubfolders = it
                                        rescan()
                                    },
                                    onTool = openTool,
                                    requestNotifications =
                                        if (canRequestNotification) {
                                            { notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS) }
                                        } else {
                                            null
                                        },
                                    currentCover = currentTrack?.let { track -> { edit = track } },
                                )
                            }
                        }
                    }
                }
                if (!radioOwnsPlayback && page != Page.Player && page != Page.Radio) {
                    displayed?.let {
                        YumeMiniPlayer(it, player, ::toggleMusic) { navigate(Page.Player) }
                    }
                }
                YumeNavigation(page, ::navigate)
            }

            tool?.let {
                val song = if (page == Page.Radio) current?.takeIf { track -> track.id.isYumeRadio() } else displayed
                YumeToolDialog(it, player, audio, song?.title, song != null && song.id == current?.id) { tool = null }
            }
            if (queue) {
                val preview = previousMusicQueue.ifEmpty { local.tracks.map { it.song(context) } }
                YumeQueue(player, musicActive, preview, { position ->
                    if (preview[position].id.isYumeSource()) local.register(local.tracks)
                    play(preview, position)
                }, pickFolder) { queue = false }
            }
            edit?.let { track ->
                YumeCoverEditor(track, local, covers) { edit = null }
            }
            if (folderFailure) {
                YumeDialog(stringResource(R.string.yume_folders), { folderFailure = false }) {
                    Text(stringResource(R.string.yume_local_read_error), color = YumeMuted, fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable
private fun YumeNavigation(
    page: Page,
    onSelect: (Page) -> Unit,
) {
    val accent = LocalYumeAccent.current
    Row(
        Modifier
            .fillMaxWidth()
            .background(Color(0xFF101321))
            .drawWithContent {
                drawContent()
                drawLine(YumeLine, Offset.Zero, Offset(size.width, 0f), 1.dp.toPx())
            }.padding(start = 6.dp, top = 5.dp, end = 6.dp, bottom = 7.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Page.entries.forEach { item ->
            val active = item == page
            val color = if (active) accent else YumeMuted
            Column(
                Modifier
                    .weight(1f)
                    .height(48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (active) Color(0x19E551A7) else Color.Transparent)
                    .drawWithContent {
                        drawContent()
                        if (active) drawLine(accent.copy(alpha = .47f), Offset.Zero, Offset(size.width, 0f), 1.dp.toPx())
                    }.selectable(active, role = Role.Tab, onClick = { onSelect(item) }),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
            ) {
                YumeIcon(item.icon, size = 21.dp, color = color)
                Text(stringResource(item.label), color = color, fontSize = 11.sp, maxLines = 1)
            }
        }
    }
}
