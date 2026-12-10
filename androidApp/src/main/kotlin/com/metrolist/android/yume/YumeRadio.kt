package com.metrolist.android.yume

import android.content.Context
import android.util.AtomicFile
import androidx.media3.common.MimeTypes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import timber.log.Timber
import java.io.File
import java.io.IOException
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

@Serializable
internal data class YumeStation(
    val name: String,
    val url: String,
    val logo: String? = null,
    val tags: String = "",
    val country: String = "",
)

internal fun yumeStationAddress(input: String): String? =
    input
        .trim()
        .takeIf { it.length <= 2048 }
        ?.toHttpUrlOrNull()
        ?.takeIf {
            it.isHttps && it.encodedUsername.isEmpty() && it.encodedPassword.isEmpty() && it.encodedFragment == null
        }?.toString()

internal data class YumeRadioStream(
    val url: String,
    val mimeType: String? = null,
)

private const val RADIO_USER_AGENT = "Yume (Android)"
private val plsEntry = Regex("File[0-9]+\\s*=\\s*(.+)", RegexOption.IGNORE_CASE)
private val radioHttpClient =
    OkHttpClient
        .Builder()
        .callTimeout(5, TimeUnit.SECONDS)
        .followSslRedirects(false)
        .build()

internal fun resolveYumeRadioStream(address: String): YumeRadioStream? {
    val url = yumeStationAddress(address)?.toHttpUrlOrNull() ?: return null
    val path = url.encodedPath.lowercase(Locale.ROOT)
    if (!path.endsWith(".m3u") && !path.endsWith(".pls")) return YumeRadioStream(url.toString())

    val request =
        Request
            .Builder()
            .url(url)
            .header("User-Agent", RADIO_USER_AGENT)
            .build()
    return try {
        radioHttpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            val source = response.body.source()
            if (source.request(32_769L)) return null
            val content = source.readUtf8().removePrefix("\uFEFF")
            if (content.lineSequence().any { it.startsWith("#EXT-X-") }) {
                return yumeStationAddress(response.request.url.toString())?.let { YumeRadioStream(it, MimeTypes.APPLICATION_M3U8) }
            }
            val entries =
                if (path.endsWith(".pls")) {
                    content.lineSequence().mapNotNull { line -> plsEntry.matchEntire(line.trim())?.groupValues?.get(1) }
                } else {
                    content.lineSequence().map(String::trim).filter { it.isNotEmpty() && !it.startsWith('#') }
                }
            entries
                .mapNotNull {
                    response.request.url
                        .resolve(it)
                        ?.toString()
                }.mapNotNull(::yumeStationAddress)
                .firstOrNull()
                ?.let { YumeRadioStream(it) }
        }
    } catch (error: IOException) {
        Timber.d(error, "Could not resolve the radio playlist")
        null
    }
}

internal class YumeRadio(
    private val context: Context,
) {
    private val customFile = AtomicFile(File(context.filesDir, "yume-custom-stations.json"))
    private val directoryFile = AtomicFile(File(context.cacheDir, "yume-radio-directory.json"))
    private val featured by lazy {
        context.assets
            .open("yume-radio-stations.json")
            .bufferedReader()
            .use { stations(JSONArray(it.readText()), remote = false) }
    }

    fun featuredStations(): List<YumeStation> = featured

    fun manual(): List<YumeStation> = readYumeFile(customFile, emptyList())

    fun cachedDirectory(): List<YumeStation> = readYumeFile(directoryFile, CachedDirectory()).stations

    suspend fun broadcastTrack(station: YumeStation): Pair<String, String>? {
        val source = station.url.toHttpUrlOrNull() ?: return null
        if (source.host == "radio.animeamaze.net") {
            return withContext(Dispatchers.IO) {
                val request = Request.Builder().url("https://api.animeamaze.net/api/v1/nowplaying").build()
                try {
                    radioHttpClient.newCall(request).execute().use { response ->
                        val content = response.body.source()
                        if (!response.isSuccessful || content.request(98_305L)) return@use null
                        val metadata = JSONObject(content.readUtf8()).optJSONObject("now") ?: return@use null
                        metadata.optString("title").takeIf(String::isNotBlank)?.let { it to metadata.optString("artist") }
                    }
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                    null
                }
            }
        }
        if (source.host != "listen.moe") return null
        val gateway =
            if (source.pathSegments.firstOrNull() ==
                "kpop"
            ) {
                "https://listen.moe/kpop/gateway_v2"
            } else {
                "https://listen.moe/gateway_v2"
            }
        return withTimeoutOrNull(5_500) {
            suspendCancellableCoroutine { result ->
                val socket =
                    radioHttpClient.newWebSocket(
                        Request.Builder().url(gateway).build(),
                        object : WebSocketListener() {
                            override fun onMessage(
                                webSocket: WebSocket,
                                text: String,
                            ) {
                                val data = runCatching { JSONObject(text) }.getOrNull() ?: return
                                if (data.optInt("op") != 1) return
                                val song = data.optJSONObject("d")?.optJSONObject("song") ?: return
                                val title = song.optString("title").takeIf(String::isNotBlank) ?: return
                                val list = song.optJSONArray("artists")
                                val artists =
                                    (0 until (list?.length() ?: 0)).mapNotNull { index ->
                                        list?.optJSONObject(index)?.let { it.optString("nameRomaji").ifBlank { it.optString("name") } }
                                    }
                                if (result.isActive) result.resume(title to artists.joinToString())
                                webSocket.close(1000, null)
                            }

                            override fun onFailure(
                                webSocket: WebSocket,
                                t: Throwable,
                                response: Response?,
                            ) {
                                if (result.isActive) result.resume(null)
                            }
                        },
                    )
                result.invokeOnCancellation { socket.cancel() }
            }
        }
    }

    fun add(
        name: String,
        address: String,
        logo: String,
    ): List<YumeStation>? {
        val url = yumeStationAddress(address) ?: return null
        val artwork = if (logo.isBlank()) null else yumeStationAddress(logo) ?: return null
        val station = YumeStation(name.trim().take(180).takeIf(String::isNotBlank) ?: return null, url, artwork)
        val updated = manual().filterNot { it.url == station.url } + station
        writeYumeFile(customFile, updated)
        return updated
    }

    fun remove(station: YumeStation): List<YumeStation> =
        manual().filterNot { it.url == station.url }.also { writeYumeFile(customFile, it) }

    suspend fun directory(
        countryCode: String,
        refresh: Boolean,
    ): List<YumeStation> =
        withContext(Dispatchers.IO) {
            val cache = readYumeFile(directoryFile, CachedDirectory())
            val now = System.currentTimeMillis()
            if (!refresh && cache.country == countryCode && now - cache.updatedAt in 0 until TimeUnit.DAYS.toMillis(1)) {
                return@withContext cache.stations
            }
            val queries =
                buildList {
                    add(mapOf("limit" to "60"))
                    if (countryCode.isNotBlank()) add(mapOf("countrycode" to countryCode, "limit" to "70"))
                    add(mapOf("tag" to "anime", "limit" to "50"))
                    add(mapOf("tag" to "j-pop", "limit" to "40"))
                    add(mapOf("tag" to "jpop", "limit" to "40"))
                }
            val results = mutableListOf<YumeStation>()
            for (parameters in queries) {
                val found = loadDirectory(parameters) ?: break
                results += found
            }
            if (results.isEmpty()) return@withContext cache.stations
            val updated = (results + cache.stations).distinctBy(YumeStation::url).take(450)
            writeYumeFile(directoryFile, CachedDirectory(countryCode, now, updated))
            updated
        }

    private fun loadDirectory(parameters: Map<String, String>): List<YumeStation>? {
        for (host in hosts) {
            val address =
                checkNotNull("https://$host/json/stations/search".toHttpUrlOrNull())
                    .newBuilder()
                    .addQueryParameter("hidebroken", "true")
                    .addQueryParameter("order", "votes")
                    .addQueryParameter("reverse", "true")
                    .apply { parameters.forEach { (key, value) -> addQueryParameter(key, value) } }
                    .build()
            val request =
                Request
                    .Builder()
                    .url(address)
                    .header("User-Agent", RADIO_USER_AGENT)
                    .build()
            try {
                radioHttpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@use
                    val source = response.body.source()
                    if (source.request(2L * 1024 * 1024 + 1)) return@use
                    return stations(JSONArray(source.readUtf8()), remote = true)
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Timber.d(error, "Could not refresh the radio directory")
            }
        }
        return null
    }

    private fun stations(
        json: JSONArray,
        remote: Boolean,
    ): List<YumeStation> =
        (0 until json.length()).mapNotNull { index ->
            val row = json.optJSONObject(index) ?: return@mapNotNull null
            val name =
                row
                    .optString("name")
                    .trim()
                    .take(180)
                    .takeIf(String::isNotBlank) ?: return@mapNotNull null
            val url =
                yumeStationAddress(row.optString(if (remote) "url_resolved" else "url").replace("&amp;", "&"))
                    ?: return@mapNotNull null
            YumeStation(
                name = name,
                url = url,
                logo = yumeStationAddress(row.optString(if (remote) "favicon" else "logo")),
                tags = row.optString("tags").take(300),
                country = row.optString(if (remote) "countrycode" else "country").take(2),
            )
        }

    @Serializable
    private data class CachedDirectory(
        val country: String = "",
        val updatedAt: Long = 0,
        val stations: List<YumeStation> = emptyList(),
    )

    companion object {
        private val hosts = listOf("de1.api.radio-browser.info", "de2.api.radio-browser.info", "nl1.api.radio-browser.info")
    }
}
