package com.metrolist.android.yume

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrolist.android.R
import com.metrolist.android.playback.PlayerConnection
import com.metrolist.shared.equalizer.EqualizerProfile
import com.metrolist.shared.equalizer.EqualizerProfiles
import com.metrolist.shared.equalizer.FilterType
import com.metrolist.shared.equalizer.ParametricEqBand
import com.metrolist.shared.settings.Settings
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt

internal class YumeAudioState(
    private val player: PlayerConnection,
) {
    private val settings = Settings.shared
    var amplifier by mutableStateOf(settings.yumeAmplifier)
        private set
    var attenuation by mutableStateOf(settings.yumeAttenuation)
        private set
    var protection by mutableStateOf(settings.yumePeakProtection)
        private set
    var animated by mutableStateOf(settings.yumeAnimatedArtwork)
        private set
    var dynamic by mutableStateOf(settings.yumeDynamicArtwork)
        private set
    var accent by mutableIntStateOf(settings.yumeAccent)
        private set
    var bands by mutableStateOf(
        EqualizerProfiles.activeProfile
            ?.takeIf { it.id == PROFILE_ID }
            ?.bands
            ?.map { it.gain.roundToInt() } ?: listOf(0, 0, 0),
    )
        private set
    var percent by mutableIntStateOf(
        if (amplifier && EqualizerProfiles.configuration.preampDb > 0) {
            (100 * 10.0.pow(EqualizerProfiles.configuration.preampDb / 20.0)).roundToInt().coerceIn(100, 200)
        } else {
            (settings.volume * 100).roundToInt().coerceIn(0, 100)
        },
    )
        private set

    fun setVolume(value: Int) {
        percent = value.coerceIn(0, if (amplifier) 200 else 100)
        val gain = (percent / 100f).coerceAtMost(1f)
        settings.volume = gain
        if (player.isConnected.value) player.setVolume(gain)
        if (percent > 100 || EqualizerProfiles.activeProfile?.id == PROFILE_ID) {
            applyProfile()
        }
    }

    fun changeAmplifier(enabled: Boolean) {
        amplifier = enabled
        settings.yumeAmplifier = enabled
        if (!enabled && percent > 100) setVolume(100)
    }

    fun changeAttenuation(enabled: Boolean) {
        attenuation = enabled
        settings.yumeAttenuation = enabled
        applyProfile()
    }

    fun changeProtection(enabled: Boolean) {
        protection = enabled
        settings.yumePeakProtection = enabled
    }

    fun changeAnimated(enabled: Boolean) {
        animated = enabled
        settings.yumeAnimatedArtwork = enabled
    }

    fun changeDynamic(enabled: Boolean) {
        dynamic = enabled
        settings.yumeDynamicArtwork = enabled
    }

    fun changeAccent(index: Int) {
        accent = index
        settings.yumeAccent = index
    }

    fun updateBands(values: List<Int>) {
        bands = values
        applyProfile()
    }

    private fun applyProfile() {
        val types = listOf(FilterType.LSC, FilterType.PK, FilterType.HSC)
        val frequencies = listOf(160.0, 1000.0, 6500.0)
        val profile =
            EqualizerProfile(
                id = PROFILE_ID,
                name = "Yume",
                bands = bands.mapIndexed { index, gain -> ParametricEqBand(frequencies[index], gain.toDouble(), 1.0, types[index]) },
                preamp = if (attenuation) 20.0 * log10(0.8) else 0.0,
                source = "yume",
            )
        val boost = 20.0 * log10((percent / 100.0).coerceAtLeast(1.0))
        if (EqualizerProfiles.activeProfile?.id == PROFILE_ID) {
            EqualizerProfiles.editCurrent(profile)
            EqualizerProfiles.setEnabled(true)
        } else {
            EqualizerProfiles.add(profile.copy(outputGainDb = boost))
        }
        EqualizerProfiles.setPreamp(boost)
    }

    private companion object {
        const val PROFILE_ID = "yume_three_band"
    }
}

@Composable
internal fun YumeSettingsPage(
    local: YumeLocalState,
    audio: YumeAudioState,
    covers: YumeCovers,
    pickFolder: () -> Unit,
    refresh: () -> Unit,
    onFolderEnabled: (YumeFolder, Boolean) -> Unit,
    onRemoveFolder: (YumeFolder) -> Unit,
    onRecursive: (Boolean) -> Unit,
    onTool: (YumeTool) -> Unit,
    requestNotifications: (() -> Unit)?,
    currentCover: (() -> Unit)?,
) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var recursive by remember { mutableStateOf(local.library.includeSubfolders) }
    var remove by remember { mutableStateOf<YumeFolder?>(null) }
    Column(Modifier.fillMaxSize()) {
        YumeHeading(stringResource(R.string.settings), stringResource(R.string.yume_personalize))
        YumeTabs(
            listOf(
                R.string.yume_audio,
                R.string.yume_appearance,
                R.string.yume_folders,
                R.string.yume_covers,
                R.string.yume_online_provider,
            ),
            tab,
            { tab = it },
            Modifier.padding(horizontal = 16.dp),
        )
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp)) {
            when (tab) {
                0 -> {
                    YumeVolume(audio)
                    YumeSetting(stringResource(R.string.equalizer), icon = R.drawable.yume_icon_sliders) {
                        YumeIconButton(R.drawable.yume_icon_chevron, stringResource(R.string.equalizer), { onTool(YumeTool.Equalizer) })
                    }
                    YumeSetting(
                        stringResource(R.string.yume_attenuation),
                        stringResource(R.string.yume_attenuation_desc),
                        R.drawable.yume_icon_bars,
                    ) {
                        YumeSwitch(audio.attenuation, audio::changeAttenuation)
                    }
                    YumeSetting(
                        stringResource(R.string.yume_peak_protection),
                        stringResource(R.string.yume_peak_protection_desc),
                        R.drawable.yume_icon_settings,
                    ) {
                        YumeSwitch(audio.protection, audio::changeProtection)
                    }
                }

                1 -> {
                    YumeSetting(stringResource(R.string.yume_accent), icon = R.drawable.yume_icon_grid)
                    YumeTabs(listOf(R.string.yume_rose, R.string.yume_violet, R.string.yume_cyan), audio.accent, audio::changeAccent)
                    YumeSetting(stringResource(R.string.yume_animate), icon = R.drawable.yume_icon_bars) {
                        YumeSwitch(audio.animated, audio::changeAnimated)
                    }
                }

                2 -> {
                    Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                        YumeButton(
                            stringResource(R.string.yume_add_music_folder),
                            pickFolder,
                            Modifier.fillMaxWidth(),
                            R.drawable.yume_icon_folder,
                            primary = true,
                        )
                        YumeButton(
                            stringResource(R.string.yume_rescan),
                            refresh,
                            Modifier.fillMaxWidth(),
                            R.drawable.yume_icon_repeat,
                            enabled = !local.scanning,
                        )
                        Text(
                            if (local.scanning) {
                                stringResource(R.string.yume_scanning)
                            } else {
                                stringResource(
                                    R.string.yume_scan_status,
                                    pluralStringResource(R.plurals.song_count, local.tracks.size, local.tracks.size),
                                    pluralStringResource(R.plurals.yume_authorized_folders, local.folders.size, local.folders.size),
                                )
                            },
                            color = YumeMuted,
                            fontSize = 12.sp,
                        )
                    }
                    local.folders.forEach { folder ->
                        YumeSetting(
                            folder.name,
                            pluralStringResource(R.plurals.song_count, folder.count, folder.count),
                            R.drawable.yume_icon_folder,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                YumeSwitch(folder.enabled) { onFolderEnabled(folder, it) }
                                YumeIconButton(R.drawable.yume_icon_x, stringResource(R.string.remove), { remove = folder })
                            }
                        }
                    }
                    YumeSetting(
                        stringResource(R.string.yume_allow_subfolders),
                        stringResource(R.string.yume_allow_subfolders_desc),
                        R.drawable.yume_icon_folder,
                    ) {
                        YumeSwitch(recursive) {
                            recursive = it
                            onRecursive(it)
                        }
                    }
                    Text(stringResource(R.string.yume_folders_note), Modifier.padding(8.dp), color = YumeMuted, fontSize = 11.sp)
                }

                3 -> {
                    YumeSetting(
                        stringResource(R.string.yume_covers_auto),
                        stringResource(R.string.yume_covers_auto_desc),
                        R.drawable.yume_icon_disc,
                    ) {
                        YumeSwitch(covers.automatic, covers::changeAutomatic)
                    }
                    YumeSetting(stringResource(R.string.yume_only_wifi), icon = R.drawable.yume_icon_settings) {
                        YumeSwitch(covers.wifi, covers::changeWifi)
                    }
                    YumeSetting(stringResource(R.string.yume_cover_mode))
                    YumeTabs(listOf(R.string.yume_automatic, R.string.album, R.string.yume_anime), covers.priority, covers::selectPriority)
                    YumeSetting(stringResource(R.string.yume_background), icon = R.drawable.yume_icon_disc)
                    YumeTabs(listOf(R.string.yume_background_dynamic, R.string.yume_background_anime), if (audio.dynamic) 0 else 1, {
                        audio.changeDynamic(it == 0)
                    })
                    if (currentCover != null) {
                        YumeButton(
                            stringResource(R.string.yume_choose_artwork),
                            currentCover,
                            icon = R.drawable.yume_icon_disc,
                            primary = true,
                        )
                    }
                }

                4 -> {
                    YumeSetting(stringResource(R.string.youtube_music), icon = R.drawable.yume_icon_globe)
                    requestNotifications?.let {
                        YumeButton(stringResource(R.string.yume_notifications), it, Modifier.padding(vertical = 10.dp))
                    }
                    Text(stringResource(R.string.yume_software_credits), Modifier.padding(top = 12.dp), color = YumeMuted, fontSize = 12.sp)
                }
            }
        }
    }
    remove?.let { folder ->
        YumeDialog(stringResource(R.string.remove), { remove = null }) {
            Text(stringResource(R.string.yume_remove_folder_prompt, folder.name), color = YumeMuted, fontSize = 13.sp)
            YumeButton(stringResource(R.string.remove), {
                onRemoveFolder(folder)
                remove = null
            }, Modifier.fillMaxWidth(), primary = true)
        }
    }
}

@Composable
internal fun YumeVolume(audio: YumeAudioState) {
    val range = if (audio.amplifier) 200 else 100
    val accent = LocalYumeAccent.current
    YumeSetting(stringResource(R.string.yume_amplifier), stringResource(R.string.yume_amplifier_desc), R.drawable.yume_icon_volume) {
        YumeSwitch(audio.amplifier, audio::changeAmplifier)
    }
    Column(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
        Text(
            stringResource(R.string.yume_percent, audio.percent, stringResource(R.string.percent_symbol)),
            Modifier.align(Alignment.End),
            color = accent,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
        )
        Slider(audio.percent.toFloat(), {
            audio.setVolume(it.roundToInt())
        }, valueRange = 0f..range.toFloat(), colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = accent))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            listOf(0, range / 2, range).forEach {
                Text(
                    stringResource(R.string.yume_percent, it, stringResource(R.string.percent_symbol)),
                    color = YumeMuted,
                    fontSize = 11.sp,
                )
            }
        }
    }
}

@Composable
internal fun YumeToolDialog(
    tool: YumeTool,
    player: PlayerConnection,
    audio: YumeAudioState,
    songTitle: String?,
    active: Boolean,
    close: () -> Unit,
) {
    YumeDialog(stringResource(tool.label), close) {
        when (tool) {
            YumeTool.Volume -> {
                YumeVolume(audio)
            }

            YumeTool.Equalizer -> {
                Text(stringResource(R.string.yume_eq_hint), color = YumeMuted, fontSize = 13.sp)
                listOf(R.string.yume_bass, R.string.yume_mid, R.string.yume_treble).forEachIndexed { index, label ->
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(stringResource(label), color = YumeText, fontSize = 12.sp)
                        Slider(audio.bands[index].toFloat(), {
                            audio.updateBands(audio.bands.toMutableList().apply { this[index] = it.roundToInt() })
                        }, Modifier.weight(1f), valueRange = -12f..12f)
                        Text(stringResource(R.string.yume_db, audio.bands[index]), color = YumeText, fontSize = 12.sp)
                    }
                }
                YumeButton(
                    stringResource(R.string.reset),
                    { audio.updateBands(listOf(0, 0, 0)) },
                    icon = R.drawable.yume_icon_repeat,
                    primary = true,
                )
            }

            YumeTool.Visualizer -> {
                val playing by player.isPlaying.collectAsState()
                val levels = rememberYumeSpectrum(active && playing && audio.animated)
                YumeWave(levels, 24, Modifier.fillMaxWidth().height(140.dp), tall = true)
                songTitle?.let { Text(it, Modifier.align(Alignment.CenterHorizontally), color = YumeText, fontSize = 13.sp) }
            }

            YumeTool.Timer -> {
                val timer by player.sleepTimerState.collectAsState()
                if (timer.isActive) {
                    YumeButton(stringResource(R.string.sleep_timer_cancel), {
                        player.cancelSleepTimer()
                        close()
                    }, Modifier.fillMaxWidth())
                }
                listOf(15, 30, 45, 60, 90).forEach { minutes ->
                    YumeButton(stringResource(R.string.yume_duration_minutes, minutes), {
                        player.startSleepTimer(minutes * 60_000L, fadeOut = false, finishCurrentSong = false)
                        close()
                    }, Modifier.fillMaxWidth(), enabled = songTitle != null)
                }
            }
        }
    }
}
