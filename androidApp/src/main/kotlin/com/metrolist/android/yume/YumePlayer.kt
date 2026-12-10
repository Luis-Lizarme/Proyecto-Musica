package com.metrolist.android.yume

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrolist.android.R
import com.metrolist.android.playback.PlayerConnection
import com.metrolist.shared.equalizer.AudioSpectrumMeter
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.model.isLive
import com.metrolist.shared.playback.PendingSeekPosition
import com.metrolist.shared.playback.PlaybackSeekSource
import com.metrolist.shared.ui.components.sliders.rememberPendingSeekPosition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlin.math.roundToLong
import kotlin.math.sin

internal enum class YumeTool(
    @param:DrawableRes val icon: Int,
    val label: Int,
) {
    Volume(R.drawable.yume_icon_volume, R.string.volume),
    Equalizer(R.drawable.yume_icon_sliders, R.string.equalizer),
    Visualizer(R.drawable.yume_icon_bars, R.string.yume_visualizer),
    Timer(R.drawable.yume_icon_timer, R.string.sleep_timer),
}

@Composable
internal fun YumePlayerPage(
    player: PlayerConnection,
    song: SongItem?,
    active: Boolean,
    audio: YumeAudioState,
    liked: Boolean,
    openLibrary: () -> Unit,
    pickFolder: () -> Unit,
    editCover: (() -> Unit)?,
    onPlay: () -> Unit,
    onLike: () -> Unit,
    onTool: (YumeTool) -> Unit,
    onQueue: () -> Unit,
) {
    val playing by player.isPlaying.collectAsState()
    val artist = song?.artists?.joinToString { it.name }?.takeIf(String::isNotBlank)
    val title = song?.title ?: stringResource(R.string.yume_empty_title)
    val subtitle =
        artist ?: stringResource(if (song == null) R.string.yume_empty_artist else R.string.unknown_artist)
    val accent = LocalYumeAccent.current
    val shuffle by player.shuffleModeEnabled.collectAsState()
    val repeat by player.repeatMode.collectAsState()
    val previous by player.canSkipPrevious.collectAsState()
    val next by player.canSkipNext.collectAsState()
    val buffering by player.isPlaybackLoading.collectAsState()
    val error by player.loadError.collectAsState()
    val levels = rememberYumeSpectrum(active && playing && audio.animated)

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val cover = minOf(maxWidth * 0.56f, maxHeight * 0.34f, 228.dp).coerceAtLeast(92.dp)
        val landscape = maxWidth > maxHeight && maxHeight < 500.dp
        val imageHeight = if (landscape) 276.dp else (maxHeight - 266.dp).coerceIn(256.dp, 440.dp)
        val controlsWidth = maxWidth.coerceAtMost(540.dp)
        val gutter = (controlsWidth * 0.05f).coerceIn(14.dp, 24.dp)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.fillMaxWidth().height(imageHeight)) {
                val dynamic = audio.dynamic && song?.thumbnail?.startsWith("android.resource://") == false
                if (dynamic) {
                    YumeArtwork(song?.thumbnail, Modifier.matchParentSize().blur(7.dp), corner = 0.dp)
                } else {
                    Image(
                        painterResource(R.drawable.yume_hero),
                        null,
                        Modifier.matchParentSize(),
                        alignment = BiasAlignment(0f, -.16f),
                        contentScale = ContentScale.Crop,
                    )
                }
                Box(
                    Modifier.matchParentSize().background(
                        Brush.verticalGradient(
                            0f to Color(0x330B0D19),
                            0.45f to Color.Transparent,
                            1f to Color(0xFF0E111F),
                        ),
                    ),
                )
                Column(Modifier.fillMaxSize().padding(start = gutter, end = gutter, top = 10.dp)) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        YumeIconButton(R.drawable.yume_icon_chevron, stringResource(R.string.library), openLibrary, glass = true)
                        Text(
                            stringResource(R.string.now_playing).uppercase(),
                            Modifier.weight(1f),
                            color = Color.White,
                            textAlign = TextAlign.Center,
                            fontSize = 10.sp,
                            letterSpacing = 2.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                        )
                        YumeIconButton(R.drawable.yume_icon_plus, stringResource(R.string.yume_add_music_folder), pickFolder, glass = true)
                    }
                    Box(Modifier.weight(1f).fillMaxWidth().padding(top = 8.dp, bottom = 16.dp), contentAlignment = Alignment.Center) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            YumeWave(levels, 8, Modifier.size((controlsWidth * 0.14f).coerceAtMost(76.dp), 94.dp))
                            val shape = RoundedCornerShape(16.dp)
                            YumeArtwork(
                                song?.thumbnail,
                                Modifier
                                    .size(cover)
                                    .shadow(16.dp, shape)
                                    .clip(shape)
                                    .border(1.dp, Color(0x88D4C0FF), shape)
                                    .then(if (editCover != null) Modifier.clickable(onClick = editCover) else Modifier),
                                corner = 16.dp,
                            )
                            YumeWave(levels, 8, Modifier.size((controlsWidth * 0.14f).coerceAtMost(76.dp), 94.dp), reversed = true)
                        }
                    }
                }
            }
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(listOf(Color(0xFF0E111F), Color(0xFF0B0E19))),
                    ).padding(start = gutter, end = gutter, bottom = 26.dp),
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    YumeIconButton(R.drawable.yume_icon_list, stringResource(R.string.queue), onQueue)
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            title,
                            color = YumeText,
                            fontSize = (controlsWidth.value * 0.056f).coerceIn(20f, 27f).sp,
                            lineHeight = 28.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            subtitle,
                            Modifier.padding(top = 3.dp),
                            color = YumeMuted,
                            fontSize = 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    YumeHeart(liked, onLike, song != null)
                }
                if (active && (error != null || buffering)) {
                    Text(
                        error ?: stringResource(R.string.loading),
                        Modifier.align(Alignment.CenterHorizontally),
                        color = YumeMuted,
                        fontSize = 11.sp,
                    )
                }
                YumeSeek(player, song, active)
                Row(
                    Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    YumeIconButton(
                        R.drawable.yume_icon_shuffle,
                        stringResource(R.string.shuffle),
                        player::toggleShuffle,
                        color = if (shuffle) accent else YumeText,
                        enabled = active,
                    )
                    YumeIconButton(
                        R.drawable.yume_icon_prev,
                        stringResource(R.string.previous),
                        player::skipToPrevious,
                        enabled =
                            active && previous,
                    )
                    YumePlayButton(active && playing, onPlay)
                    YumeIconButton(R.drawable.yume_icon_next, stringResource(R.string.next), player::skipToNext, enabled = active && next)
                    YumeIconButton(
                        R.drawable.yume_icon_repeat,
                        stringResource(
                            if (repeat ==
                                0
                            ) {
                                R.string.repeat_mode_off
                            } else if (repeat ==
                                1
                            ) {
                                R.string.repeat_mode_one
                            } else {
                                R.string.repeat_mode_all
                            },
                        ),
                        player::cycleRepeatMode,
                        color =
                            if (repeat !=
                                0
                            ) {
                                accent
                            } else {
                                YumeText
                            },
                        enabled = active,
                    )
                }
                YumeToolBar(audio, player, onTool)
            }
        }
    }
}

@Composable
private fun YumeSeek(
    player: PlayerConnection,
    song: SongItem?,
    active: Boolean,
) {
    val duration by player.duration.collectAsState()
    val activePosition by player.currentPosition.collectAsState()
    val position = if (active) activePosition else 0L
    val songId = song?.id
    val resolvedDuration = duration.takeIf { active && it > 0 } ?: (song?.duration ?: 0) * 1000
    val total = resolvedDuration.coerceAtLeast(1)
    val canSeek = active && song != null && !song.isLive && resolvedDuration > 0
    var progress by remember(songId, resolvedDuration, canSeek) { mutableStateOf<Float?>(null) }
    var pendingSeek by rememberPendingSeekPosition(songId, resolvedDuration, canSeek, position = { activePosition })
    val settledPosition = pendingSeek?.targetMs ?: position
    val fraction = progress ?: (settledPosition.toFloat() / total).coerceIn(0f, 1f)
    val elapsed = progress?.let { (it.toDouble() * total).roundToLong() } ?: settledPosition
    val elapsedSecond = elapsed / 1_000
    val seekLabel = stringResource(R.string.yume_seek)
    key(songId, resolvedDuration, canSeek) {
        Slider(
            fraction,
            { progress = it },
            Modifier.fillMaxWidth().semantics { contentDescription = seekLabel },
            enabled = canSeek,
            onValueChangeFinished = {
                val target = progress?.let { (it.toDouble() * total).roundToLong() }
                progress = null
                val currentPosition = player.currentPosition.value
                val currentDuration = player.duration.value
                if (target != null && canSeek && player.currentSong.value?.id == songId &&
                    (currentDuration <= 0 || currentDuration == resolvedDuration) &&
                    target != currentPosition && target != pendingSeek?.targetMs
                ) {
                    pendingSeek = PendingSeekPosition(target, currentPosition)
                    player.seekTo(target, PlaybackSeekSource("seek_bar"))
                }
            },
            colors =
                SliderDefaults.colors(
                    thumbColor = Color.White,
                    activeTrackColor = LocalYumeAccent.current,
                    inactiveTrackColor = Color(0xFF39354E),
                ),
        )
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(remember(elapsedSecond) { yumeTime(elapsed) }, color = YumeMuted, fontSize = 12.sp)
        Text(remember(resolvedDuration) { yumeTime(resolvedDuration) }, color = YumeMuted, fontSize = 12.sp)
    }
}

internal fun yumeTime(millis: Long): String {
    val seconds = millis.coerceAtLeast(0) / 1000
    return (seconds / 60).toString() + ":" + (seconds % 60).toString().padStart(2, '0')
}

@Composable
internal fun YumePlayButton(
    playing: Boolean,
    onPlay: () -> Unit,
    radio: Boolean = false,
    enabled: Boolean = true,
) {
    val size = if (radio) 68.dp else 62.dp
    val gradient = Brush.linearGradient(listOf(Color(0xFFBC58EF), Color.White, Color(0xFFFA64BA)))
    val label = stringResource(if (playing) R.string.pause else R.string.play)
    Box(
        Modifier
            .size(size)
            .shadow(15.dp, CircleShape, ambientColor = LocalYumeAccent.current, spotColor = LocalYumeAccent.current)
            .clip(CircleShape)
            .background(Brush.verticalGradient(listOf(Color(0xFF22162D), Color(0xFF27172B))))
            .border(2.dp, gradient, CircleShape)
            .clickable(enabled = enabled, onClickLabel = label, role = Role.Button, onClick = onPlay),
        contentAlignment = Alignment.Center,
    ) {
        YumeIcon(
            if (playing) R.drawable.yume_icon_pause else R.drawable.yume_icon_play,
            label,
            size = 30.dp,
            color = if (enabled) YumeText else YumeMuted.copy(alpha = .45f),
        )
    }
}

@Composable
internal fun YumeToolBar(
    audio: YumeAudioState,
    player: PlayerConnection,
    onTool: (YumeTool) -> Unit,
) {
    val timer by player.sleepTimerState.collectAsState()
    val shape = RoundedCornerShape(12.dp)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        YumeTool.entries.forEach { tool ->
            val enabled =
                when (tool) {
                    YumeTool.Volume -> audio.amplifier
                    YumeTool.Equalizer -> audio.bands.any { it != 0 }
                    YumeTool.Visualizer -> false
                    YumeTool.Timer -> timer.isActive
                }
            val accent = LocalYumeAccent.current
            Column(
                Modifier
                    .weight(1f)
                    .height(64.dp)
                    .clip(shape)
                    .background(if (enabled) Brush.linearGradient(listOf(Color(0x50A53988), Color(0xFF50274A))) else YumeToolFill)
                    .border(1.dp, if (enabled) accent.copy(alpha = 0.54f) else YumeLine, shape)
                    .clickable(role = Role.Button) { onTool(tool) }
                    .padding(horizontal = 2.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                YumeIcon(tool.icon, size = 21.dp, color = if (enabled) accent else YumeText)
                val text = stringResource(tool.label)
                Text(
                    if (tool ==
                        YumeTool.Volume
                    ) {
                        text + "\n" +
                            stringResource(R.string.yume_percent, audio.percent, stringResource(R.string.percent_symbol))
                    } else {
                        text
                    },
                    color = if (enabled) accent else YumeText,
                    textAlign = TextAlign.Center,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    lineHeight = 13.sp,
                    maxLines = 2,
                )
            }
        }
    }
}

@Composable
internal fun rememberYumeSpectrum(active: Boolean): State<FloatArray> {
    val levels = remember { mutableStateOf(FloatArray(0)) }
    DisposableEffect(active) {
        if (active) AudioSpectrumMeter.addConsumer()
        onDispose { if (active) AudioSpectrumMeter.removeConsumer() }
    }
    LaunchedEffect(active) {
        if (!active) {
            levels.value = FloatArray(0)
            return@LaunchedEffect
        }
        while (isActive) {
            levels.value = withContext(Dispatchers.Default) { AudioSpectrumMeter.levels() }
            delay(90)
        }
    }
    return levels
}

@Composable
internal fun YumeWave(
    levels: State<FloatArray>,
    bars: Int,
    modifier: Modifier,
    reversed: Boolean = false,
    tall: Boolean = false,
) {
    val pink = LocalYumeAccent.current
    val gradient = remember(pink) { Brush.verticalGradient(listOf(Color(0xFFAE70FF), pink)) }
    val frame = levels.value
    val amplitudes =
        (0 until bars).map { index ->
            val order = if (reversed) bars - index - 1 else index
            val amplitude = frame.getOrNull(order * frame.size / bars) ?: 0f
            val idle = if (tall) 0.15f else 0.21f + 0.1f * sin((index + 1) * Math.PI / (bars + 1)).toFloat()
            animateFloatAsState((idle + amplitude * 1.8f).coerceAtMost(1f), tween(125), label = "wave")
        }
    Canvas(modifier) {
        val step = size.width / bars
        val width = minOf(step * 0.63f, (if (tall) 8.dp else 4.dp).toPx())
        amplitudes.forEachIndexed { index, amplitude ->
            val height = size.height * amplitude.value
            val alpha = if (!tall && (index == 0 || index == bars - 1)) 0.43f else 0.9f
            drawRoundRect(
                gradient,
                topLeft = Offset(step * index + (step - width) / 2, (size.height - height) / 2),
                size = Size(width, height),
                cornerRadius = CornerRadius(width / 2),
                alpha = alpha,
            )
        }
    }
}

@Composable
internal fun YumeMiniPlayer(
    song: SongItem,
    player: PlayerConnection,
    toggle: () -> Unit,
    open: () -> Unit,
) {
    val shape = RoundedCornerShape(15.dp)
    val progress by player.progress.collectAsState()
    val playing by player.isPlaying.collectAsState()
    Box(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 5.dp)
            .clip(shape)
            .background(Brush.linearGradient(YumeMiniPlayerGradient))
            .border(1.dp, YumeLine, shape),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            YumeArtwork(song.thumbnail, Modifier.size(39.dp).clickable(onClick = open))
            YumeRowText(
                song.title,
                song.artists.joinToString { it.name },
                Modifier.weight(1f).clickable(onClick = open).padding(vertical = 5.dp),
            )
            YumeIconButton(
                if (playing) R.drawable.yume_icon_pause else R.drawable.yume_icon_play,
                stringResource(if (playing) R.string.pause else R.string.play),
                toggle,
            )
        }
        Box(
            Modifier
                .align(Alignment.BottomStart)
                .height(2.dp)
                .fillMaxWidth(progress.coerceIn(0f, 1f))
                .background(LocalYumeAccent.current),
        )
    }
}

@Composable
internal fun YumeQueue(
    player: PlayerConnection,
    active: Boolean,
    preview: List<SongItem>,
    playPreview: (Int) -> Unit,
    pick: () -> Unit,
    close: () -> Unit,
) {
    val queue by player.queueSongs.collectAsState()
    val index by player.currentMediaItemIndex.collectAsState()
    val current = if (active) queue else emptyList()
    val items = current.ifEmpty { preview }
    YumeDialog(stringResource(R.string.queue), close) {
        if (items.isEmpty()) YumeMessage(stringResource(R.string.yume_no_songs))
        LazyColumn(Modifier.height((items.size * 66 + 1).coerceAtMost(335).dp)) {
            itemsIndexed(items) { position, song ->
                YumeRow(song.title, song.artists.joinToString { it.name }, song.thumbnail, {
                    if (current.isEmpty()) playPreview(position) else player.skipToQueueItem(position)
                    close()
                }, active = active && position == index)
            }
        }
        YumeButton(stringResource(R.string.yume_add_music_folder), {
            close()
            pick()
        }, Modifier.fillMaxWidth(), R.drawable.yume_icon_plus, primary = true)
    }
}
