package com.metrolist.android.yume

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrolist.android.R
import com.metrolist.shared.settings.Settings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

internal class YumeCovers(
    private val context: Context,
) {
    private val settings = Settings.shared

    var automatic by mutableStateOf(settings.yumeAutomaticCovers)
        private set
    var wifi by mutableStateOf(settings.yumeCoverWifiOnly)
        private set
    var priority by mutableIntStateOf(settings.yumeCoverPriority)
        private set

    fun changeAutomatic(value: Boolean) {
        automatic = value
        settings.yumeAutomaticCovers = value
    }

    fun changeWifi(value: Boolean) {
        wifi = value
        settings.yumeCoverWifiOnly = value
    }

    fun selectPriority(value: Int) {
        priority = value
        settings.yumeCoverPriority = value
    }

    fun shouldSearch(track: YumeTrack): Boolean {
        if (!automatic || track.artwork(context) != null || track.folderArtwork != null) return false
        if (!wifi) return true
        val network = context.getSystemService(ConnectivityManager::class.java) ?: return false
        return network.getNetworkCapabilities(network.activeNetwork)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
    }

    suspend fun search(
        track: YumeTrack,
        manual: Boolean,
    ): List<YumeCoverOption> =
        withContext(Dispatchers.IO) {
            val lookup = CoverSearch { url -> JSONObject(fetch(url, 2 * 1024 * 1024).decodeToString()) }
            val anime =
                animeTitle
                    .find(track.title + " " + track.album.orEmpty())
                    ?.groupValues
                    ?.get(1)
                    .orEmpty()
            val mode = listOf("auto", "album", "anime").getOrElse(priority) { "auto" }
            val found = lookup.find(track.title, track.artist.orEmpty(), track.album.orEmpty(), anime, mode, manual)
            found
                .filter { manual || it.trusted }
                .flatMap { match ->
                    val sourceLabel =
                        when (match.source) {
                            CoverSearch.Source.MUSIC_BRAINZ -> R.string.yume_cover_musicbrainz
                            CoverSearch.Source.JIKAN_ANIME -> R.string.yume_cover_jikan
                            CoverSearch.Source.WIKIMEDIA_ARTIST_PHOTO -> R.string.yume_cover_artist_photo
                            CoverSearch.Source.MUSIC_BRAINZ_ARTIST_COVER -> R.string.yume_cover_artist_artwork
                        }
                    match.images.mapNotNull(::yumeStationAddress).map { url ->
                        YumeCoverOption(match.name, match.artist, sourceLabel, url)
                    }
                }.distinctBy(YumeCoverOption::url)
                .take(10)
        }

    suspend fun download(url: String): ByteArray = withContext(Dispatchers.IO) { fetch(url, 8 * 1024 * 1024) }

    private fun fetch(
        url: String,
        limit: Int,
    ): ByteArray {
        val safe = requireNotNull(yumeStationAddress(url))
        val request =
            Request
                .Builder()
                .url(safe)
                .header("User-Agent", "YumeMusic/0.1 (personal music library)")
                .build()
        return artworkHttp.newCall(request).execute().use { response ->
            check(response.isSuccessful)
            val body = response.body.source()
            check(!body.request(limit + 1L))
            body.readByteArray()
        }
    }

    private companion object {
        val animeTitle = Regex("([^\\[\\]()]+?)\\s+(?:OP|ED|Opening|Ending)\\s*\\d*\\b", RegexOption.IGNORE_CASE)
        val artworkHttp =
            OkHttpClient
                .Builder()
                .callTimeout(8, TimeUnit.SECONDS)
                .followSslRedirects(false)
                .build()
    }
}

internal data class YumeCoverOption(
    val title: String,
    val artist: String,
    @param:StringRes val sourceLabel: Int,
    val url: String,
)

@Composable
internal fun YumeCoverEditor(
    track: YumeTrack,
    local: YumeLocalState,
    covers: YumeCovers,
    close: () -> Unit,
) {
    var title by rememberSaveable(track.id) { mutableStateOf(track.title) }
    var artist by rememberSaveable(track.id) { mutableStateOf(track.artist.orEmpty()) }
    var album by rememberSaveable(track.id) { mutableStateOf(track.album.orEmpty()) }
    var genre by rememberSaveable(track.id) { mutableStateOf(track.genre.orEmpty()) }
    var image by rememberSaveable(track.id) { mutableStateOf<Uri?>(null) }
    var options by remember(track.id) { mutableStateOf<List<YumeCoverOption>?>(null) }
    var candidate by remember(track.id) { mutableStateOf<YumeCoverOption?>(null) }
    var busy by remember(track.id) { mutableStateOf(false) }
    var error by remember(track.id) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) {
            if (it != null) {
                image = it
                candidate = null
            }
        }
    YumeDialog(stringResource(R.string.yume_edit_track), { if (!busy) close() }) {
        YumeInput(title, { title = it }, stringResource(R.string.title))
        YumeInput(artist, { artist = it }, stringResource(R.string.artist))
        YumeInput(album, { album = it }, stringResource(R.string.album))
        YumeInput(genre, { genre = it }, stringResource(R.string.genres))
        Text(stringResource(R.string.yume_covers), color = YumeText, fontSize = 16.sp)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            (image ?: candidate?.url)?.let { YumeArtwork(it, Modifier.size(46.dp)) }
            YumeButton(stringResource(R.string.yume_choose_artwork), {
                picker.launch("image/*")
            }, Modifier.weight(1f), icon = R.drawable.yume_icon_disc, enabled = !busy)
        }
        YumeButton(stringResource(R.string.yume_cover_search), {
            scope.launch {
                busy = true
                error = false
                try {
                    options = covers.search(track.copy(title = title, artist = artist, album = album), manual = true)
                } catch (failure: CancellationException) {
                    throw failure
                } catch (_: Exception) {
                    error = true
                } finally {
                    busy = false
                }
            }
        }, Modifier.fillMaxWidth(), R.drawable.yume_icon_search, enabled = !busy)
        if (options?.isEmpty() == true) Text(stringResource(R.string.search_no_results), color = YumeMuted, fontSize = 13.sp)
        options.orEmpty().forEach { item ->
            val subtitle = listOf(item.artist, stringResource(item.sourceLabel)).filter(String::isNotBlank).joinToString(" · ")
            YumeRow(item.title, subtitle, item.url, {
                candidate = item
                image = null
            }, active = item == candidate)
        }
        if (busy ||
            error
        ) {
            Text(stringResource(if (busy) R.string.loading else R.string.yume_track_edit_error), color = YumeMuted, fontSize = 13.sp)
        }
        YumeButton(stringResource(R.string.save), {
            scope.launch {
                busy = true
                error = false
                try {
                    val tags =
                        YumeTrackTags(
                            title.trim(),
                            artist.trim().ifBlank { null },
                            album.trim().ifBlank { null },
                            genre.trim().ifBlank { null },
                        )
                    candidate?.let { local.saveArtwork(track, covers.download(it.url)) }
                    local.edit(track, tags, image)
                    close()
                } catch (failure: CancellationException) {
                    throw failure
                } catch (_: Exception) {
                    error = true
                } finally {
                    busy = false
                }
            }
        }, Modifier.fillMaxWidth(), primary = true, enabled = title.isNotBlank() && !busy)
    }
}
