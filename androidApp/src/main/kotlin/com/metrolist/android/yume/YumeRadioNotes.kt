package com.metrolist.android.yume

import android.content.Context
import android.net.Uri
import android.util.AtomicFile
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement
import okio.buffer
import okio.source
import java.io.File
import java.io.FileNotFoundException
import java.io.InputStream
import java.util.UUID

@Serializable
internal data class YumeNote(
    val id: String = UUID.randomUUID().toString(),
    val title: String = "",
    val artist: String = "",
    val note: String = "",
    val station: String = "",
)

internal class YumeRadioNotes(
    context: Context,
) {
    private val resolver = context.contentResolver
    private val file = AtomicFile(File(context.filesDir, "yume-radio-notes.json"))

    @Synchronized
    fun read(): List<YumeNote> =
        try {
            parse(file.openRead())
        } catch (error: FileNotFoundException) {
            if (file.baseFile.exists()) throw error
            emptyList()
        }

    @Synchronized
    fun write(notes: List<YumeNote>): List<YumeNote> {
        read()
        val validated = validate(notes)
        val bytes = Json.encodeToString(validated).encodeToByteArray()
        require(bytes.size <= MAX_BYTES)
        writeYumeBytes(file, bytes)
        return validated
    }

    @Synchronized
    fun merge(uri: Uri): List<YumeNote> {
        val incoming = parse(checkNotNull(resolver.openInputStream(uri)))
        val existing = read()
        return write((existing + incoming).distinctBy(YumeNote::id))
    }

    fun export(
        uri: Uri,
        asJson: Boolean,
    ) {
        val notes = read()
        val text = if (asJson) Json.encodeToString(notes) else plainText(notes)
        checkNotNull(resolver.openOutputStream(uri, "wt")).bufferedWriter().use { it.write(text) }
    }

    private fun parse(input: InputStream): List<YumeNote> =
        input.source().buffer().use { source ->
            require(!source.request(MAX_BYTES + 1L))
            val content = source.readUtf8()
            val incoming = Json.parseToJsonElement(content)
            require(
                incoming is JsonArray &&
                    incoming.all { item ->
                        val id = (item as? JsonObject)?.get("id") as? JsonPrimitive
                        id?.isString == true
                    },
            )
            validate(Json.decodeFromJsonElement<List<YumeNote>>(incoming))
        }

    private fun validate(notes: List<YumeNote>): List<YumeNote> {
        require(notes.size <= MAX_NOTES)
        val ids = hashSetOf<String>()
        return notes.map {
            val note = it.copy(title = it.title.trim(), artist = it.artist.trim(), note = it.note.trim(), station = it.station.trim())
            require(note.id.matches(ID_FORMAT) && ids.add(note.id))
            require(note.title.length in 1..300 && note.artist.length <= 300 && note.note.length <= 3000 && note.station.length <= 180)
            note
        }
    }

    companion object {
        private const val MAX_BYTES = 5 * 1024 * 1024
        private const val MAX_NOTES = 2000
        private val ID_FORMAT = Regex("[A-Za-z0-9_-]{1,80}")

        fun plainText(notes: List<YumeNote>): String =
            notes.joinToString("\n") { note -> listOf(note.title, note.artist).filter(String::isNotBlank).joinToString(" — ") }
    }
}
