package com.metrolist.android.yume

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.AtomicFile
import androidx.core.content.edit
import androidx.core.net.toUri
import com.metrolist.android.R
import com.metrolist.shared.model.AlbumTiny
import com.metrolist.shared.model.ArtistTiny
import com.metrolist.shared.model.MUSIC_VIDEO_TYPE_LIVE
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.youtube.playback.PlaybackResource
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okio.buffer
import okio.source
import timber.log.Timber
import java.io.File
import java.io.FileNotFoundException
import java.security.MessageDigest
import java.util.Locale
import android.provider.DocumentsContract as Docs

private const val LOCAL_PREFIX = "local_yume_"
private const val RADIO_PREFIX = "local_yume_radio_"

internal fun String.isYumeSource(): Boolean = startsWith(LOCAL_PREFIX)

internal fun String.isYumeRadio(): Boolean = startsWith(RADIO_PREFIX)

internal fun YumeStation.mediaId(): String = RADIO_PREFIX + yumeMediaId(url)

internal fun yumeMediaId(value: String): String =
    MessageDigest.getInstance("SHA-256").digest(value.toByteArray()).joinToString("") { "%02x".format(it) }

@Serializable
internal data class YumeTrack(
    val uri: String,
    val identity: String,
    val fileName: String,
    val folder: String,
    val bytes: Long,
    val modified: Long,
    val mime: String?,
    val title: String,
    val artist: String?,
    val album: String?,
    val genre: String?,
    val durationSeconds: Long?,
    val folderArtwork: String? = null,
) {
    val id get() = LOCAL_PREFIX + yumeMediaId(identity)

    fun artwork(context: Context): File? =
        YumeLibrary.customCoverFile(context, id).takeIf(File::isFile)
            ?: YumeLibrary.coverFile(context, id).takeIf(File::isFile)

    fun song(context: Context): SongItem =
        SongItem(
            id = id,
            title = title,
            artists = artist?.let { listOf(ArtistTiny(null, it)) }.orEmpty(),
            album = album?.let { AlbumTiny(null, it) },
            genre = genre,
            thumbnail =
                artwork(context)?.toUri()?.toString() ?: folderArtwork
                    ?: "android.resource://${context.packageName}/${R.drawable.yume_cover}",
            duration = durationSeconds,
            isLocal = true,
        )
}

@Serializable
internal data class YumeTrackTags(
    val title: String,
    val artist: String?,
    val album: String?,
    val genre: String?,
) {
    fun apply(track: YumeTrack): YumeTrack = track.copy(title = title, artist = artist, album = album, genre = genre)
}

internal class YumeLibrary(
    private val context: Context,
) {
    private val resolver = context.contentResolver
    private val index = AtomicFile(File(context.filesDir, "yume-library.json"))
    private val userTags = AtomicFile(File(context.filesDir, "yume-local-tags.json"))
    private val preferences = context.getSharedPreferences("yume_local_folders", Context.MODE_PRIVATE)

    var includeSubfolders: Boolean
        get() = preferences.getBoolean("recursive", true)
        set(value) = preferences.edit { putBoolean("recursive", value) }

    fun isEnabled(uri: Uri): Boolean = uri.toString() !in disabledFolders()

    fun setEnabled(
        uri: Uri,
        enabled: Boolean,
    ) {
        val disabled = disabledFolders()
        preferences.edit { putStringSet("disabled", if (enabled) disabled - uri.toString() else disabled + uri.toString()) }
    }

    private fun disabledFolders(): Set<String> = preferences.getStringSet("disabled", emptySet()).orEmpty()

    fun folders(): List<Uri> =
        resolver.persistedUriPermissions
            .filter { it.isReadPermission && Docs.isTreeUri(it.uri) && it.uri.toString() in folderUris() }
            .map { it.uri }

    fun addFolder(
        uri: Uri,
        resultFlags: Int = Intent.FLAG_GRANT_READ_URI_PERMISSION,
    ) {
        require(Docs.isTreeUri(uri) && resultFlags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        resolver.takePersistableUriPermission(
            uri,
            resultFlags and (Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION),
        )
        saveFolders(folderUris() + uri.toString())
        setEnabled(uri, true)
    }

    fun removeFolder(uri: Uri) {
        val permission = resolver.persistedUriPermissions.firstOrNull { it.uri == uri }
        if (permission != null) {
            val read = if (permission.isReadPermission) Intent.FLAG_GRANT_READ_URI_PERMISSION else 0
            val write = if (permission.isWritePermission) Intent.FLAG_GRANT_WRITE_URI_PERMISSION else 0
            resolver.releasePersistableUriPermission(uri, read or write)
        }
        saveFolders(folderUris() - uri.toString())
        setEnabled(uri, true)
    }

    private fun folderUris(): Set<String> = preferences.getStringSet("folders", emptySet()).orEmpty()

    private fun saveFolders(folders: Set<String>) {
        preferences.edit { putStringSet("folders", folders) }
    }

    fun folderName(uri: Uri): String {
        val id = Docs.getTreeDocumentId(uri)
        val document = Docs.buildDocumentUriUsingTree(uri, id)
        return runCatching {
            resolver.query(document, arrayOf(Docs.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0) else null
            }
        }.getOrNull() ?: id.substringAfterLast('/').substringAfterLast(':')
    }

    fun cached(): Map<String, List<YumeTrack>> = readYumeFile(index, emptyMap())

    fun tags(): Map<String, YumeTrackTags> = readYumeFile(userTags, emptyMap())

    fun edit(
        track: YumeTrack,
        tags: YumeTrackTags,
        artwork: Uri?,
    ): Map<String, YumeTrackTags> {
        if (artwork != null) {
            val bytes =
                checkNotNull(resolver.openInputStream(artwork)).source().buffer().use { source ->
                    require(!source.request(8 * 1024 * 1024L + 1))
                    source.readByteArray()
                }
            saveArtwork(track, bytes)
        }
        val updated = tags() + (track.id to tags)
        writeYumeFile(userTags, updated)
        return updated
    }

    fun saveArtwork(
        track: YumeTrack,
        bytes: ByteArray,
    ) {
        require(bytes.size <= 8 * 1024 * 1024)
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        require(options.outWidth in 1..4096 && options.outHeight in 1..4096)
        val destination = customCoverFile(context, track.id)
        destination.parentFile?.mkdirs()
        writeYumeBytes(AtomicFile(destination), bytes)
    }

    suspend fun scan(refreshMetadata: Boolean): List<YumeTrack> {
        val saved = cached()
        val recursive = includeSubfolders
        val updated =
            folders().associate { tree ->
                val key = tree.toString()
                val previous = saved[key].orEmpty()
                val tracks =
                    try {
                        if (isEnabled(tree)) scanFolder(tree, previous, refreshMetadata, recursive) else previous
                    } catch (error: SecurityException) {
                        Timber.w(error, "Could not open the selected audio folder")
                        previous
                    } catch (error: IllegalStateException) {
                        Timber.w(error, "Could not read the selected audio folder")
                        previous
                    }
                key to tracks
            }
        writeYumeFile(index, updated)
        return updated
            .filterKeys { isEnabled(it.toUri()) }
            .values
            .flatten()
            .distinctBy(YumeTrack::identity)
    }

    private suspend fun scanFolder(
        tree: Uri,
        previous: List<YumeTrack>,
        refreshMetadata: Boolean,
        recursive: Boolean,
    ): List<YumeTrack> {
        val found = mutableListOf<YumeTrack>()
        val visited = mutableSetOf<String>()
        val directory = Docs.getTreeDocumentId(tree)
        val rootDocument = Docs.buildDocumentUriUsingTree(tree, directory)
        val rootName =
            resolver.query(rootDocument, arrayOf(Docs.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            } ?: directory
        val pending = ArrayDeque(listOf(directory to rootName))
        val old = previous.associateBy(YumeTrack::identity)
        while (pending.isNotEmpty()) {
            currentCoroutineContext().ensureActive()
            val (folder, path) = pending.removeLast()
            if (!visited.add(folder)) continue
            val children = Docs.buildChildDocumentsUriUsingTree(tree, folder)
            val firstTrack = found.size
            var folderCover: String? = null
            var coverPriority = Int.MAX_VALUE
            checkNotNull(resolver.query(children, columns, null, null, null)).use { cursor ->
                while (cursor.moveToNext()) {
                    currentCoroutineContext().ensureActive()
                    val documentId = cursor.getString(0) ?: continue
                    val name = cursor.getString(1) ?: continue
                    val mime = cursor.getString(2)
                    if (mime == Docs.Document.MIME_TYPE_DIR) {
                        if (recursive && name.lowercase(Locale.ROOT) !in excludedFolders && !name.startsWith('.')) {
                            pending.add(documentId to "$path/$name")
                        }
                        continue
                    }
                    if (mime?.startsWith("audio/") != true && name.substringAfterLast('.').lowercase(Locale.ROOT) !in audioExtensions) {
                        val ext = name.substringAfterLast('.').lowercase(Locale.ROOT)
                        val priority = coverNames.indexOf(name.substringBeforeLast('.').lowercase(Locale.ROOT))
                        if (ext in imageExtensions && priority in 0 until coverPriority) {
                            coverPriority = priority
                            folderCover = Docs.buildDocumentUriUsingTree(tree, documentId).toString()
                        }
                        continue
                    }
                    val uri = Docs.buildDocumentUriUsingTree(tree, documentId)
                    val identity = "${uri.authority}/$documentId"
                    val bytes = cursor.getLong(3)
                    val modified = cursor.getLong(4)
                    val cached = old[identity]
                    found +=
                        if (!refreshMetadata && cached?.bytes == bytes && cached.modified == modified &&
                            cached.fileName == name && cached.folder == path && cached.uri == uri.toString()
                        ) {
                            cached
                        } else {
                            readTrack(uri, identity, name, path, bytes, modified, mime)
                        }
                }
            }
            for (i in firstTrack until found.size) {
                found[i] = found[i].copy(folderArtwork = folderCover)
            }
        }
        return found
    }

    private fun readTrack(
        uri: Uri,
        identity: String,
        name: String,
        folder: String,
        bytes: Long,
        modified: Long,
        mime: String?,
    ): YumeTrack {
        val track =
            YumeTrack(uri.toString(), identity, name, folder, bytes, modified, mime, name.substringBeforeLast('.'), null, null, null, null)
        val reader = MediaMetadataRetriever()
        return try {
            reader.setDataSource(context, uri)
            val cover = coverFile(context, track.id)
            val art = reader.embeddedPicture
            if (art != null && art.size <= 8 * 1024 * 1024) {
                cover.parentFile?.mkdirs()
                writeYumeBytes(AtomicFile(cover), art)
            } else {
                cover.delete()
            }
            track.copy(
                title = reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)?.takeIf(String::isNotBlank) ?: track.title,
                artist = reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)?.takeIf(String::isNotBlank),
                album = reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)?.takeIf(String::isNotBlank),
                genre = reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_GENRE)?.takeIf(String::isNotBlank),
                durationSeconds = reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?.div(1000),
            )
        } catch (error: Exception) {
            Timber.d(error, "Could not read all audio tags")
            track
        } finally {
            runCatching { reader.release() }
        }
    }

    companion object {
        fun coverFile(
            context: Context,
            id: String,
        ) = File(context.filesDir, "yume-covers/$id.jpg")

        fun customCoverFile(
            context: Context,
            id: String,
        ) = File(context.filesDir, "yume-custom-covers/$id")

        private val columns =
            arrayOf(
                Docs.Document.COLUMN_DOCUMENT_ID,
                Docs.Document.COLUMN_DISPLAY_NAME,
                Docs.Document.COLUMN_MIME_TYPE,
                Docs.Document.COLUMN_SIZE,
                Docs.Document.COLUMN_LAST_MODIFIED,
            )
        private val audioExtensions = setOf("mp3", "flac", "m4a", "aac", "ogg", "oga", "opus", "wav", "aiff", "aif", "wma", "amr", "mka")
        private val imageExtensions = setOf("jpg", "jpeg", "png", "webp", "gif")
        private val coverNames = listOf("cover", "folder", "album", "front")
        private val excludedFolders =
            setOf(
                "alarms",
                "notifications",
                "ringtones",
                "recordings",
                "voice notes",
                "whatsapp",
                "telegram",
                "grabaciones",
                "notificaciones",
            )
    }
}

internal object YumePlaybackSources {
    private fun sources(context: Context) = context.getSharedPreferences("yume_playback_sources", Context.MODE_PRIVATE)

    fun registerTracks(
        context: Context,
        tracks: List<YumeTrack>,
    ) {
        sources(context)
            .edit()
            .apply {
                tracks.forEach { putString(it.id, it.uri) }
            }.apply()
    }

    fun registerStation(
        context: Context,
        station: YumeStation,
    ): SongItem {
        val id = station.mediaId()
        sources(context).edit().putString(id, station.url).apply()
        return SongItem(
            id = id,
            title = station.name,
            thumbnail = station.logo,
            artists =
                station.tags
                    .takeIf(String::isNotBlank)
                    ?.let { listOf(ArtistTiny(null, it)) }
                    .orEmpty(),
            album = null,
            musicVideoType = MUSIC_VIDEO_TYPE_LIVE,
            isLocal = true,
        )
    }

    fun station(
        context: Context,
        song: SongItem,
    ): YumeStation? {
        if (!song.id.isYumeRadio()) return null
        val url = sources(context).getString(song.id, null)?.let(::yumeStationAddress) ?: return null
        return YumeStation(song.title, url, song.thumbnail, song.artists.joinToString { it.name })
    }

    fun resolve(
        context: Context,
        song: SongItem,
    ): PlaybackResource? {
        val url = sources(context).getString(song.id, null) ?: return null
        val radio = song.id.isYumeRadio()
        val stream = if (radio) resolveYumeRadioStream(url) ?: return null else null
        if (!radio && url.toUri().scheme != ContentResolver.SCHEME_CONTENT) return null
        return PlaybackResource(
            videoId = song.id,
            url = stream?.url ?: url,
            headers = emptyMap(),
            loudnessDb = null,
            expiresAt = null,
            durationSeconds = song.duration,
            mimeType = stream?.mimeType,
            clientName = if (radio) "Yume Radio" else "Yume Local",
            requireBoundedRange = false,
            isLive = radio,
        )
    }
}

internal inline fun <reified T> readYumeFile(
    file: AtomicFile,
    fallback: T,
): T =
    try {
        Json.decodeFromString<T>(file.readFully().decodeToString())
    } catch (_: FileNotFoundException) {
        fallback
    } catch (error: Exception) {
        Timber.w(error, "Could not read the Yume collection")
        fallback
    }

internal inline fun <reified T> writeYumeFile(
    file: AtomicFile,
    value: T,
) = writeYumeBytes(file, Json.encodeToString(value).encodeToByteArray())

internal fun writeYumeBytes(
    file: AtomicFile,
    bytes: ByteArray,
) {
    val output = file.startWrite()
    try {
        output.write(bytes)
        file.finishWrite(output)
    } catch (error: Exception) {
        file.failWrite(output)
        throw error
    }
}
