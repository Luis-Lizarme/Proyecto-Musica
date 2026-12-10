package com.metrolist.android.ui

import android.content.Intent
import android.nfc.NfcAdapter
import androidx.core.net.toUri
import com.metrolist.android.MainActivity
import com.metrolist.android.widget.PlaylistWidgetReceiver
import com.metrolist.innertubex.utils.YouTubeUrlParser
import com.metrolist.shared.listentogether.parseListenTogetherInvitation
import com.metrolist.shared.utils.extractListenTogetherRoomCode
import com.metrolist.shared.utils.parseYouTubePodcastId
import com.metrolist.shared.utils.parseYouTubeStartPositionMs
import com.metrolist.shared.utils.parseYouTubeUrl

sealed class IncomingDestination {
    data class Podcast(
        val id: String,
    ) : IncomingDestination()

    object Home : IncomingDestination()

    object Library : IncomingDestination()

    object Downloads : IncomingDestination()

    data class PlaylistImport(
        val resultMessage: String?,
    ) : IncomingDestination()

    object ListenTogetherRoom : IncomingDestination()

    data class Updates(
        val installError: String? = null,
        val attemptToken: String? = null,
    ) : IncomingDestination()

    object Settings : IncomingDestination()

    object Login : IncomingDestination()

    object BackupRestore : IncomingDestination()

    object Recognition : IncomingDestination()

    object LastFm : IncomingDestination()

    object Player : IncomingDestination()

    data class Search(
        val query: String?,
    ) : IncomingDestination()

    data class PlaySearch(
        val query: String,
    ) : IncomingDestination()

    data class Album(
        val id: String,
    ) : IncomingDestination()

    data class Artist(
        val id: String,
    ) : IncomingDestination()

    data class Playlist(
        val id: String,
    ) : IncomingDestination()

    data class AutoPlaylist(
        val type: String,
    ) : IncomingDestination()

    data class Browse(
        val id: String,
        val params: String?,
        val title: String?,
    ) : IncomingDestination()

    data class ListenTogether(
        val roomCode: String,
    ) : IncomingDestination()

    data class PlayVideo(
        val videoId: String,
        val playlistId: String?,
        val startPositionMs: Long = 0L,
    ) : IncomingDestination()
}

fun Intent.toIncomingDestination(): IncomingDestination? {
    if (action == MainActivity.ACTION_OPEN_WIDGET_TARGET) {
        return widgetTargetDestination()
    }

    val urls =
        when (action) {
            Intent.ACTION_VIEW, NfcAdapter.ACTION_NDEF_DISCOVERED -> {
                listOfNotNull(dataString)
            }

            Intent.ACTION_SEND -> {
                if (type == "text/plain") {
                    getCharSequenceExtra(Intent.EXTRA_TEXT)
                        ?.toString()
                        ?.trim()
                        ?.split(Regex("\\s+"))
                        .orEmpty()
                } else {
                    emptyList()
                }
            }

            else -> {
                emptyList()
            }
        }
    urls.firstNotNullOfOrNull(::incomingUrlDestination)?.let { return it }

    return when (action) {
        MainActivity.ACTION_SEARCH -> {
            IncomingDestination.Search(null)
        }

        MainActivity.ACTION_LIBRARY -> {
            IncomingDestination.Library
        }

        MainActivity.ACTION_PLAYLIST_IMPORT -> {
            IncomingDestination.PlaylistImport(getStringExtra(MainActivity.EXTRA_IMPORT_RESULT_MESSAGE))
        }

        MainActivity.ACTION_DOWNLOADS -> {
            IncomingDestination.Downloads
        }

        MainActivity.ACTION_LISTEN_TOGETHER -> {
            IncomingDestination.ListenTogetherRoom
        }

        MainActivity.ACTION_UPDATES -> {
            IncomingDestination.Updates(
                installError = getStringExtra(MainActivity.EXTRA_UPDATE_INSTALL_ERROR),
                attemptToken = getStringExtra(MainActivity.EXTRA_UPDATE_INSTALL_ATTEMPT),
            )
        }

        MainActivity.ACTION_LOGIN -> {
            IncomingDestination.Login
        }

        Intent.ACTION_APPLICATION_PREFERENCES -> {
            IncomingDestination.Settings
        }

        MainActivity.ACTION_BACKUP_RESTORE -> {
            IncomingDestination.BackupRestore
        }

        MainActivity.ACTION_RECOGNITION -> {
            IncomingDestination.Recognition
        }

        MainActivity.ACTION_LASTFM -> {
            IncomingDestination.LastFm
        }

        else -> {
            null
        }
    }
}

private fun incomingUrlDestination(rawUri: String): IncomingDestination? {
    parseYouTubePodcastId(rawUri)?.let { return IncomingDestination.Podcast(it) }
    parseListenTogetherInvitation(rawUri)?.let { return IncomingDestination.ListenTogether(it) }
    extractListenTogetherRoomCode(rawUri)?.let { return IncomingDestination.ListenTogether(it) }
    when (val parsed = parseYouTubeUrl(rawUri)) {
        is YouTubeUrlParser.ParsedUrl.Video -> {
            return IncomingDestination.PlayVideo(parsed.id, null, parseYouTubeStartPositionMs(rawUri))
        }

        is YouTubeUrlParser.ParsedUrl.Playlist -> {
            return IncomingDestination.Playlist(parsed.id)
        }

        is YouTubeUrlParser.ParsedUrl.Album -> {
            return IncomingDestination.Album(parsed.id)
        }

        is YouTubeUrlParser.ParsedUrl.Artist -> {
            return IncomingDestination.Artist(parsed.id)
        }

        null -> {}
    }
    val uri = rawUri.toUri()
    val host = uri.host?.lowercase()
    if ((uri.scheme == "https" || uri.scheme == "http") &&
        (host == "youtube.com" || host?.endsWith(".youtube.com") == true) &&
        uri.path == "/search"
    ) {
        return uri
            .getQueryParameter("q")
            ?.trim()
            ?.takeIf(String::isNotEmpty)
            ?.let(IncomingDestination::Search)
    }
    return null
}

fun Intent.widgetTargetDestination(): IncomingDestination? {
    val id = getStringExtra(MainActivity.EXTRA_WIDGET_TARGET_ID) ?: return null
    return when (getStringExtra(MainActivity.EXTRA_WIDGET_TARGET_TYPE)) {
        "ALBUM" -> IncomingDestination.Album(id)

        "ARTIST" -> IncomingDestination.Artist(id)

        "PLAYLIST" -> IncomingDestination.Playlist(id)

        "AUTO_PLAYLIST" -> IncomingDestination.AutoPlaylist(id)

        PlaylistWidgetReceiver.TARGET_TYPE_LOCAL,
        PlaylistWidgetReceiver.TARGET_TYPE_ONLINE,
        PlaylistWidgetReceiver.TARGET_TYPE_COLLECTION,
        -> IncomingDestination.Playlist(id)

        PlaylistWidgetReceiver.TARGET_TYPE_LIKED -> IncomingDestination.AutoPlaylist("liked")

        PlaylistWidgetReceiver.TARGET_TYPE_DOWNLOADED -> IncomingDestination.AutoPlaylist("downloaded")

        PlaylistWidgetReceiver.TARGET_TYPE_TOP -> IncomingDestination.AutoPlaylist("top100")

        "SONG" -> IncomingDestination.PlayVideo(id, null)

        else -> null
    }
}
